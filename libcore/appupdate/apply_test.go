//go:build !android

package appupdate

import (
	"archive/tar"
	"archive/zip"
	"os"
	"path/filepath"
	"slices"
	"testing"

	"github.com/klauspost/compress/zstd"
	"github.com/stretchr/testify/require"
)

func TestFilterAppImageEnv(t *testing.T) {
	input := []string{
		"PATH=/usr/bin",
		"APPDIR=/tmp/.mount_husi",
		"APPIMAGE=/home/user/husi.AppImage",
		"OWD=/home/user",
		"ARGV0=husi",
		"LD_LIBRARY_PATH=/tmp/.mount_husi/usr/lib",
		"LD_PRELOAD=/tmp/preload.so",
		"QT_PLUGIN_PATH=/tmp/qt",
		"GTK_PATH=/tmp/gtk",
		"GIO_MODULE_DIR=/tmp/gio",
		"HOME=/home/user",
	}

	filtered := filterAppImageEnv(input)

	require.Contains(t, filtered, "PATH=/usr/bin")
	require.Contains(t, filtered, "HOME=/home/user")
	require.Contains(t, filtered, "APPIMAGE_SILENT_INSTALL=true")
	for _, blocked := range []string{
		"APPDIR=/tmp/.mount_husi",
		"APPIMAGE=/home/user/husi.AppImage",
		"OWD=/home/user",
		"ARGV0=husi",
		"LD_LIBRARY_PATH=/tmp/.mount_husi/usr/lib",
		"LD_PRELOAD=/tmp/preload.so",
		"QT_PLUGIN_PATH=/tmp/qt",
		"GTK_PATH=/tmp/gtk",
		"GIO_MODULE_DIR=/tmp/gio",
	} {
		require.False(t, slices.Contains(filtered, blocked), "expected %s to be stripped", blocked)
	}
}

func TestApplyAppImageReplacesDestination(t *testing.T) {
	dir := t.TempDir()
	newFile := filepath.Join(dir, "new.AppImage")
	destFile := filepath.Join(dir, "husi.AppImage")
	require.NoError(t, os.WriteFile(newFile, []byte("new-image"), 0o644))
	require.NoError(t, os.WriteFile(destFile, []byte("old-image"), 0o755))

	err := Apply(t.Context(), Options{
		Kind:        KindAppImage,
		PackagePath: newFile,
		Destination: destFile,
		Restart:     false,
	})
	require.NoError(t, err)

	content, err := os.ReadFile(destFile)
	require.NoError(t, err)
	require.Equal(t, "new-image", string(content))
	require.NoFileExists(t, newFile)
}

func TestApplyLinuxTarballPreservesConfAndReplacesPayload(t *testing.T) {
	dir := t.TempDir()
	appRoot := filepath.Join(dir, "app-root")
	require.NoError(t, os.MkdirAll(filepath.Join(appRoot, "bin"), 0o755))
	require.NoError(t, os.MkdirAll(filepath.Join(appRoot, "app"), 0o755))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "bin", "fr.husi"), []byte("old-launcher"), 0o755))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "bin", "husi-core"), []byte("old-core"), 0o755))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "bin", "stale"), []byte("stale"), 0o644))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "app", "husi.cfg"), []byte("old-cfg"), 0o644))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "app", "custom.conf"), []byte("user-conf"), 0o644))

	archivePath := filepath.Join(dir, "update.tar.zst")
	writeTestTarZst(t, archivePath, map[string]string{
		"fr.husi-2.5.0/bin/fr.husi":   "new-launcher",
		"fr.husi-2.5.0/bin/husi-core": "new-core",
		"fr.husi-2.5.0/app/husi.cfg":  "new-cfg",
	})

	err := Apply(t.Context(), Options{
		Kind:         KindLinuxTarball,
		PackagePath:  archivePath,
		AppRoot:      appRoot,
		LauncherPath: filepath.Join(appRoot, "bin", "fr.husi"),
		Restart:      false,
	})
	require.NoError(t, err)

	launcherData, err := os.ReadFile(filepath.Join(appRoot, "bin", "fr.husi"))
	require.NoError(t, err)
	require.Equal(t, "new-launcher", string(launcherData))

	coreData, err := os.ReadFile(filepath.Join(appRoot, "bin", "husi-core"))
	require.NoError(t, err)
	require.Equal(t, "new-core", string(coreData))

	cfgData, err := os.ReadFile(filepath.Join(appRoot, "app", "husi.cfg"))
	require.NoError(t, err)
	require.Equal(t, "new-cfg", string(cfgData))

	confData, err := os.ReadFile(filepath.Join(appRoot, "app", "custom.conf"))
	require.NoError(t, err)
	require.Equal(t, "user-conf", string(confData))

	require.NoFileExists(t, filepath.Join(appRoot, "bin", "stale"))
	require.NoFileExists(t, archivePath)
}

func TestApplyLinuxTarballRejectsPathTraversal(t *testing.T) {
	dir := t.TempDir()
	appRoot := filepath.Join(dir, "app-root")
	require.NoError(t, os.MkdirAll(appRoot, 0o755))

	archivePath := filepath.Join(dir, "bad.tar.zst")
	writeTestTarZst(t, archivePath, map[string]string{
		"../escape.txt": "bad",
	})

	err := Apply(t.Context(), Options{
		Kind:        KindLinuxTarball,
		PackagePath: archivePath,
		AppRoot:     appRoot,
	})
	require.Error(t, err)
}

func TestApplyWindowsZipPreservesConfAndReplacesPayload(t *testing.T) {
	dir := t.TempDir()
	appRoot := filepath.Join(dir, "Husi")
	require.NoError(t, os.MkdirAll(filepath.Join(appRoot, "app"), 0o755))
	require.NoError(t, os.MkdirAll(filepath.Join(appRoot, "runtime"), 0o755))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "app", "old.jar"), []byte("old"), 0o644))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "runtime", "old.dll"), []byte("old-rt"), 0o644))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "Husi.exe"), []byte("old-exe"), 0o755))
	require.NoError(t, os.WriteFile(filepath.Join(appRoot, "user.conf"), []byte("keep-me"), 0o644))

	zipPath := filepath.Join(dir, "update.zip")
	writeTestZip(t, zipPath, map[string]string{
		"husi-2.5.0/app/new.jar":     "new",
		"husi-2.5.0/runtime/new.dll": "new-rt",
		"husi-2.5.0/Husi.exe":        "new-exe",
		"husi-2.5.0/user.conf":       "overwrite-attempt",
	})

	err := Apply(t.Context(), Options{
		Kind:         KindWindowsZip,
		PackagePath:  zipPath,
		AppRoot:      appRoot,
		LauncherPath: filepath.Join(appRoot, "Husi.exe"),
		Restart:      false,
	})
	require.NoError(t, err)

	jarData, err := os.ReadFile(filepath.Join(appRoot, "app", "new.jar"))
	require.NoError(t, err)
	require.Equal(t, "new", string(jarData))
	require.NoFileExists(t, filepath.Join(appRoot, "app", "old.jar"))

	rtData, err := os.ReadFile(filepath.Join(appRoot, "runtime", "new.dll"))
	require.NoError(t, err)
	require.Equal(t, "new-rt", string(rtData))
	require.NoFileExists(t, filepath.Join(appRoot, "runtime", "old.dll"))

	exeData, err := os.ReadFile(filepath.Join(appRoot, "Husi.exe"))
	require.NoError(t, err)
	require.Equal(t, "new-exe", string(exeData))

	confData, err := os.ReadFile(filepath.Join(appRoot, "user.conf"))
	require.NoError(t, err)
	require.Equal(t, "keep-me", string(confData))

	require.NoFileExists(t, zipPath)
}

func TestApplyWindowsZipRejectsZipSlip(t *testing.T) {
	dir := t.TempDir()
	appRoot := filepath.Join(dir, "Husi")
	require.NoError(t, os.MkdirAll(appRoot, 0o755))

	zipPath := filepath.Join(dir, "bad.zip")
	writeTestZip(t, zipPath, map[string]string{
		"../../escape.txt": "bad",
	})

	err := Apply(t.Context(), Options{
		Kind:        KindWindowsZip,
		PackagePath: zipPath,
		AppRoot:     appRoot,
	})
	require.Error(t, err)
}

func writeTestTarZst(t *testing.T, archivePath string, files map[string]string) {
	t.Helper()
	file, err := os.Create(archivePath)
	require.NoError(t, err)
	defer file.Close()

	zstdWriter, err := zstd.NewWriter(file)
	require.NoError(t, err)
	tarWriter := tar.NewWriter(zstdWriter)

	for name, content := range files {
		require.NoError(t, tarWriter.WriteHeader(&tar.Header{
			Name: name,
			Mode: 0o644,
			Size: int64(len(content)),
		}))
		_, err := tarWriter.Write([]byte(content))
		require.NoError(t, err)
	}
	require.NoError(t, tarWriter.Close())
	require.NoError(t, zstdWriter.Close())
}

func writeTestZip(t *testing.T, archivePath string, files map[string]string) {
	t.Helper()
	file, err := os.Create(archivePath)
	require.NoError(t, err)
	defer file.Close()

	zipWriter := zip.NewWriter(file)
	for name, content := range files {
		writer, err := zipWriter.Create(name)
		require.NoError(t, err)
		_, err = writer.Write([]byte(content))
		require.NoError(t, err)
	}
	require.NoError(t, zipWriter.Close())
}
