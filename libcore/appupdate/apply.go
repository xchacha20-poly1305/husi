//go:build !android

package appupdate

import (
	"archive/tar"
	"archive/zip"
	"cmp"
	"context"
	"errors"
	"io"
	"io/fs"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"

	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing/common"
	"github.com/sagernet/sing/common/bufio"
	E "github.com/sagernet/sing/common/exceptions"
	"github.com/sagernet/sing/common/rw"

	"github.com/klauspost/compress/zstd"
)

const (
	KindAppImage     = "appimage"
	KindLinuxTarball = "linux-tarball"
	KindWindowsMSI   = "windows-msi"
	KindWindowsZip   = "windows-zip"

	processPollInterval   = 500 * time.Millisecond
	replaceRetryAttempts  = 10
	replaceRetryDelay     = 500 * time.Millisecond
	windowsLockMaxRetries = 20
)

type Options struct {
	Kind            string
	PackagePath     string
	Destination     string
	AppRoot         string
	LauncherPath    string
	WaitPID         int
	AlreadyReplaced bool
	Restart         bool
	LogFile         string
	WorkDir         string
}

// IgnoreHangup prevents SIGHUP from terminating the detached updater when the parent app exits.
func IgnoreHangup() {
	ignoreHangup()
}

func Apply(ctx context.Context, options Options) error {
	if options.WaitPID > 0 {
		log.InfoContext(ctx, "waiting for pid ", options.WaitPID)
		err := waitForProcessExit(ctx, options.WaitPID)
		if err != nil {
			log.ErrorContext(ctx, "wait for pid ", options.WaitPID, " failed: ", err)
			return err
		}
	}

	var err error
	switch options.Kind {
	case KindAppImage:
		err = applyAppImage(ctx, options)
	case KindLinuxTarball:
		err = applyLinuxTarball(ctx, options)
	case KindWindowsMSI:
		err = applyWindowsMSI(ctx, options)
	case KindWindowsZip:
		err = applyWindowsZip(ctx, options)
	default:
		err = E.New("unsupported update kind: ", options.Kind)
	}

	if err != nil {
		log.ErrorContext(ctx, "apply update failed: ", err)
		return err
	}

	if options.WorkDir != "" && options.LogFile == "" {
		_ = os.RemoveAll(options.WorkDir)
	}
	return nil
}

func applyAppImage(ctx context.Context, options Options) error {
	if options.Destination == "" {
		return E.New("destination path is required for appimage update")
	}
	if options.WaitPID > 0 {
		// Give FUSE/loop mounts a moment to tear down after process exit.
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(time.Second):
		}
	}

	if !options.AlreadyReplaced || fileExists(options.PackagePath) {
		if options.PackagePath == "" {
			return E.New("package path is required for appimage update")
		}
		var replaced bool
		for attempt := range replaceRetryAttempts {
			if attempt > 0 {
				select {
				case <-ctx.Done():
					return ctx.Err()
				case <-time.After(replaceRetryDelay):
				}
			}
			if tryReplaceAppImage(options.PackagePath, options.Destination) {
				replaced = true
				break
			}
		}
		if !replaced {
			return E.New("failed to install AppImage at ", options.Destination)
		}
		log.InfoContext(ctx, "AppImage installed at ", options.Destination)
	}

	_ = os.Chmod(options.Destination, 0o755)

	if options.Restart {
		log.InfoContext(ctx, "relaunching ", options.Destination)
		env := filterAppImageEnv(os.Environ())
		err := launchDetached(options.Destination, env, options.LogFile)
		if err != nil {
			return E.Cause(err, "relaunch AppImage")
		}
	}
	return nil
}

func tryReplaceAppImage(newFile, destination string) bool {
	if fileExists(newFile) {
		err := os.Rename(newFile, destination)
		if err == nil {
			return true
		}
		_ = os.Remove(destination)
		err = os.Rename(newFile, destination)
		if err == nil {
			return true
		}
		err = copyFile(newFile, destination, 0o755)
		if err == nil {
			_ = os.Remove(newFile)
			return true
		}
		return false
	}
	info, err := os.Stat(destination)
	return err == nil && !info.IsDir()
}

func filterAppImageEnv(environments []string) []string {
	blockedPrefixes := []string{
		"APPDIR=",
		"APPIMAGE=",
		"OWD=",
		"ARGV0=",
		"LD_LIBRARY_PATH=",
		"LD_PRELOAD=",
		"QT_PLUGIN_PATH=",
		"GTK_PATH=",
		"GIO_MODULE_DIR=",
		"APPIMAGE_SILENT_INSTALL=",
	}
	filtered := common.Filter(environments, func(environment string) bool {
		return common.All(blockedPrefixes, func(it string) bool {
			return !strings.HasPrefix(environment, it)
		})
	})
	return append(filtered, "APPIMAGE_SILENT_INSTALL=true")
}

func applyLinuxTarball(ctx context.Context, options Options) error {
	if options.PackagePath == "" || options.AppRoot == "" {
		return E.New("package and app-root are required for linux-tarball update")
	}
	stagingBase, err := os.MkdirTemp(options.WorkDir, "tarball-stage-")
	if err != nil {
		return E.Cause(err, "create staging directory")
	}
	defer os.RemoveAll(stagingBase)

	extractDir := filepath.Join(stagingBase, "extract")
	confBackupDir := filepath.Join(stagingBase, "conf-backup")
	err = os.MkdirAll(extractDir, 0o755)
	if err != nil {
		return err
	}
	err = os.MkdirAll(confBackupDir, 0o755)
	if err != nil {
		return err
	}
	err = extractTarZstd(options.PackagePath, extractDir)
	if err != nil {
		return E.Cause(err, "extract tarball ", options.PackagePath)
	}
	payloadDir, err := findPayloadDir(extractDir, true)
	if err != nil {
		return err
	}
	err = backupConfFiles(options.AppRoot, confBackupDir)
	if err != nil {
		return E.Cause(err, "backup configuration files")
	}

	for _, dirName := range []string{"bin", "app"} {
		targetDir := filepath.Join(options.AppRoot, dirName)
		err := os.RemoveAll(targetDir)
		if err != nil {
			return E.Cause(err, "remove ", targetDir)
		}
		err = copyTree(filepath.Join(payloadDir, dirName), targetDir)
		if err != nil {
			return E.Cause(err, "install ", dirName)
		}
	}

	srcShare := filepath.Join(payloadDir, "share")
	dstShare := filepath.Join(options.AppRoot, "share")
	if dirExists(dstShare) && dirExists(srcShare) {
		err := os.RemoveAll(dstShare)
		if err != nil {
			return E.Cause(err, "remove ", dstShare)
		}
		err = copyTree(srcShare, dstShare)
		if err != nil {
			return E.Cause(err, "install share")
		}
	}

	for _, scriptName := range []string{"install.sh", "uninstall.sh"} {
		srcScript := filepath.Join(payloadDir, scriptName)
		dstScript := filepath.Join(options.AppRoot, scriptName)
		if fileExists(srcScript) && fileExists(dstScript) {
			err := copyFile(srcScript, dstScript, 0o755)
			if err != nil {
				return E.Cause(err, "update ", scriptName)
			}
		}
	}

	err = restoreConfFiles(confBackupDir, options.AppRoot)
	if err != nil {
		return E.Cause(err, "restore configuration files")
	}

	if options.LauncherPath != "" {
		_ = os.Chmod(options.LauncherPath, 0o755)
	}
	_ = os.Chmod(filepath.Join(options.AppRoot, "bin", "husi-core"), 0o755)
	_ = os.Remove(options.PackagePath)

	if options.Restart && options.LauncherPath != "" {
		log.InfoContext(ctx, "relaunching ", options.LauncherPath)
		err := launchDetached(options.LauncherPath, nil, options.LogFile)
		if err != nil {
			return E.Cause(err, "relaunch launcher")
		}
	}
	return nil
}

func applyWindowsMSI(ctx context.Context, options Options) error {
	if options.PackagePath == "" {
		return E.New("package path is required for windows-msi update")
	}
	if options.AppRoot != "" {
		waitForAppRootProcessesExit(ctx, options.AppRoot)
	}

	command := exec.CommandContext(ctx, "msiexec.exe", "/i", options.PackagePath, "/passive", "/norestart")
	err := command.Run()
	_ = os.Remove(options.PackagePath)
	if err != nil {
		return E.Cause(err, "run msiexec")
	}

	if options.Restart && options.LauncherPath != "" && fileExists(options.LauncherPath) {
		log.InfoContext(ctx, "relaunching ", options.LauncherPath)
		err := launchDetached(options.LauncherPath, nil, "")
		if err != nil {
			return E.Cause(err, "relaunch launcher")
		}
	}
	return nil
}

func applyWindowsZip(ctx context.Context, options Options) error {
	if options.PackagePath == "" || options.AppRoot == "" {
		return E.New("package and app-root are required for windows-zip update")
	}
	waitForAppRootProcessesExit(ctx, options.AppRoot)

	stagingBase, err := os.MkdirTemp(options.WorkDir, "zip-stage-")
	if err != nil {
		return E.Cause(err, "create staging directory")
	}
	defer os.RemoveAll(stagingBase)

	extractDir := filepath.Join(stagingBase, "extract")
	err = extractZip(options.PackagePath, extractDir)
	if err != nil {
		return E.Cause(err, "extract zip ", options.PackagePath)
	}
	payloadDir, err := findPayloadDir(extractDir, false)
	if err != nil {
		return err
	}
	err = replaceTreeWithRetry(ctx, filepath.Join(payloadDir, "app"), filepath.Join(options.AppRoot, "app"))
	if err != nil {
		return E.Cause(err, "install app directory")
	}

	srcRuntime := filepath.Join(payloadDir, "runtime")
	if dirExists(srcRuntime) {
		err := replaceTreeWithRetry(ctx, srcRuntime, filepath.Join(options.AppRoot, "runtime"))
		if err != nil {
			return E.Cause(err, "install runtime directory")
		}
	}
	entries, err := os.ReadDir(payloadDir)
	if err != nil {
		return err
	}
	for _, entry := range entries {
		if entry.IsDir() {
			continue
		}
		if strings.EqualFold(filepath.Ext(entry.Name()), ".conf") {
			continue
		}
		src := filepath.Join(payloadDir, entry.Name())
		dst := filepath.Join(options.AppRoot, entry.Name())
		info, err := entry.Info()
		if err != nil {
			return err
		}
		err = copyFile(src, dst, info.Mode().Perm())
		if err != nil {
			return E.Cause(err, "copy ", entry.Name())
		}
	}

	_ = os.Remove(options.PackagePath)

	if options.Restart && options.LauncherPath != "" && fileExists(options.LauncherPath) {
		log.InfoContext(ctx, "relaunching ", options.LauncherPath)
		err := launchDetached(options.LauncherPath, nil, "")
		if err != nil {
			return E.Cause(err, "relaunch launcher")
		}
	}
	return nil
}

func replaceTreeWithRetry(ctx context.Context, src, dst string) error {
	var lastErr error
	for attempt := range windowsLockMaxRetries {
		if attempt > 0 {
			select {
			case <-ctx.Done():
				return ctx.Err()
			case <-time.After(replaceRetryDelay):
			}
		}
		err := os.RemoveAll(dst)
		if err != nil {
			lastErr = err
			continue
		}
		err = copyTree(src, dst)
		if err != nil {
			lastErr = err
			continue
		}
		return nil
	}
	return lastErr
}

func extractTarZstd(archivePath, destDir string) error {
	file, err := os.Open(archivePath)
	if err != nil {
		return err
	}
	defer file.Close()

	zstdReader, err := zstd.NewReader(file)
	if err != nil {
		return err
	}
	defer zstdReader.Close()

	tarReader := tar.NewReader(zstdReader)
	for {
		header, err := tarReader.Next()
		if errors.Is(err, io.EOF) {
			return nil
		}
		if err != nil {
			return err
		}

		target, err := resolveArchiveTarget(destDir, header.Name)
		if err != nil {
			return err
		}

		switch header.Typeflag {
		case tar.TypeDir:
			err := os.MkdirAll(target, fs.FileMode(header.Mode)&fs.ModePerm|0o755)
			if err != nil {
				return err
			}
		case tar.TypeReg:
			err := os.MkdirAll(filepath.Dir(target), 0o755)
			if err != nil {
				return err
			}
			mode := cmp.Or(fs.FileMode(header.Mode)&fs.ModePerm, 0o644)
			out, err := os.OpenFile(target, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, mode)
			if err != nil {
				return err
			}
			_, copyErr := bufio.Copy(out, tarReader)
			closeErr := out.Close()
			if copyErr != nil {
				return copyErr
			}
			if closeErr != nil {
				return closeErr
			}
		case tar.TypeSymlink:
			err := os.MkdirAll(filepath.Dir(target), 0o755)
			if err != nil {
				return err
			}
			_ = os.Remove(target)
			err = os.Symlink(header.Linkname, target)
			if err != nil {
				return err
			}
		case tar.TypeLink:
			linkTarget, err := resolveArchiveTarget(destDir, header.Linkname)
			if err != nil {
				return err
			}
			err = os.MkdirAll(filepath.Dir(target), 0o755)
			if err != nil {
				return err
			}
			_ = os.Remove(target)
			err = os.Link(linkTarget, target)
			if err != nil {
				return err
			}
		}
	}
}

func extractZip(archivePath, destDir string) error {
	reader, err := zip.OpenReader(archivePath)
	if err != nil {
		return err
	}
	defer reader.Close()

	for _, entry := range reader.File {
		target, err := resolveArchiveTarget(destDir, entry.Name)
		if err != nil {
			return err
		}
		if entry.FileInfo().IsDir() {
			err := os.MkdirAll(target, 0o755)
			if err != nil {
				return err
			}
			continue
		}
		err = os.MkdirAll(filepath.Dir(target), 0o755)
		if err != nil {
			return err
		}
		src, err := entry.Open()
		if err != nil {
			return err
		}
		mode := cmp.Or(entry.Mode().Perm(), 0o644)
		dst, err := os.OpenFile(target, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, mode)
		if err != nil {
			_ = src.Close()
			return err
		}
		_, copyErr := bufio.Copy(dst, src)
		closeDstErr := dst.Close()
		_ = src.Close()
		if copyErr != nil {
			return copyErr
		}
		if closeDstErr != nil {
			return closeDstErr
		}
	}
	return nil
}

func resolveArchiveTarget(destDir, rawName string) (string, error) {
	cleaned := filepath.Clean(filepath.FromSlash(rawName))
	if cleaned == "." {
		return destDir, nil
	}
	if filepath.IsAbs(cleaned) || cleaned == ".." || strings.HasPrefix(cleaned, ".."+string(filepath.Separator)) {
		return "", E.New("unsafe archive entry path: ", rawName)
	}
	target := filepath.Join(destDir, cleaned)
	rel, err := filepath.Rel(destDir, target)
	if err != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
		return "", E.New("archive entry escapes destination: ", rawName)
	}
	return target, nil
}

func findPayloadDir(extractDir string, requireBin bool) (string, error) {
	hasPayload := func(dir string) bool {
		if !dirExists(filepath.Join(dir, "app")) {
			return false
		}
		return !requireBin || dirExists(filepath.Join(dir, "bin"))
	}
	if hasPayload(extractDir) {
		return extractDir, nil
	}
	entries, err := os.ReadDir(extractDir)
	if err != nil {
		return "", err
	}
	for _, entry := range entries {
		if !entry.IsDir() {
			continue
		}
		candidate := filepath.Join(extractDir, entry.Name())
		if hasPayload(candidate) {
			return candidate, nil
		}
	}
	return "", E.New("payload directory not found in ", extractDir)
}

func backupConfFiles(appRoot, backupDir string) error {
	return filepath.WalkDir(appRoot, func(path string, entry fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return walkErr
		}
		if entry.IsDir() || !strings.EqualFold(filepath.Ext(entry.Name()), ".conf") {
			return nil
		}
		rel, err := filepath.Rel(appRoot, path)
		if err != nil {
			return err
		}
		info, err := entry.Info()
		if err != nil {
			return err
		}
		return copyFile(path, filepath.Join(backupDir, rel), info.Mode().Perm())
	})
}

func restoreConfFiles(backupDir, appRoot string) error {
	return filepath.WalkDir(backupDir, func(path string, entry fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return walkErr
		}
		if entry.IsDir() {
			return nil
		}
		rel, err := filepath.Rel(backupDir, path)
		if err != nil {
			return err
		}
		info, err := entry.Info()
		if err != nil {
			return err
		}
		return copyFile(path, filepath.Join(appRoot, rel), info.Mode().Perm())
	})
}

func copyTree(src, dst string) error {
	return filepath.WalkDir(src, func(path string, entry fs.DirEntry, walkErr error) error {
		if walkErr != nil {
			return walkErr
		}
		rel, err := filepath.Rel(src, path)
		if err != nil {
			return err
		}
		target := filepath.Join(dst, rel)
		info, err := os.Lstat(path)
		if err != nil {
			return err
		}
		if info.Mode()&os.ModeSymlink != 0 {
			linkTarget, err := os.Readlink(path)
			if err != nil {
				return err
			}
			err = os.MkdirAll(filepath.Dir(target), 0o755)
			if err != nil {
				return err
			}
			_ = os.Remove(target)
			return os.Symlink(linkTarget, target)
		}
		if entry.IsDir() {
			perm := info.Mode().Perm()
			if perm == 0 {
				perm = 0o755
			}
			return os.MkdirAll(target, perm)
		}
		return copyFile(path, target, info.Mode().Perm())
	})
}

func copyFile(src, dst string, mode fs.FileMode) error {
	err := os.MkdirAll(filepath.Dir(dst), 0o755)
	if err != nil {
		return err
	}
	in, err := os.Open(src)
	if err != nil {
		return err
	}
	defer in.Close()

	mode = cmp.Or(mode, 0o644)
	out, err := os.OpenFile(dst, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, mode)
	if err != nil {
		return err
	}
	_, copyErr := bufio.Copy(out, in)
	closeErr := out.Close()
	if copyErr != nil {
		return copyErr
	}
	if closeErr != nil {
		return closeErr
	}
	return os.Chmod(dst, mode)
}

func fileExists(path string) bool {
	if path == "" {
		return false
	}
	return rw.IsFile(path)
}

func dirExists(path string) bool {
	if path == "" {
		return false
	}
	return rw.IsDir(path)
}
