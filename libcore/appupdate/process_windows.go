//go:build windows

package appupdate

import (
	"context"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
)

func ignoreHangup() {}

func waitForProcessExit(ctx context.Context, pid int) error {
	if pid <= 0 {
		return nil
	}
	handle, err := windows.OpenProcess(windows.SYNCHRONIZE|windows.PROCESS_QUERY_LIMITED_INFORMATION, false, uint32(pid))
	if err != nil {
		return nil
	}
	defer windows.CloseHandle(handle)

	for {
		event, waitErr := windows.WaitForSingleObject(handle, uint32(processPollInterval/time.Millisecond))
		if waitErr != nil || event == windows.WAIT_OBJECT_0 || event == windows.WAIT_FAILED {
			return nil
		}
		if ctx.Err() != nil {
			return ctx.Err()
		}
	}
}

func waitForAppRootProcessesExit(ctx context.Context, appRoot string) {
	prefix := strings.TrimRight(filepath.Clean(appRoot), `\/`) + `\`
	for range windowsLockMaxRetries {
		if !hasRunningProcessUnderPrefix(prefix) {
			return
		}
		select {
		case <-ctx.Done():
			return
		case <-time.After(replaceRetryDelay):
		}
	}
}

func hasRunningProcessUnderPrefix(prefix string) bool {
	snapshot, err := windows.CreateToolhelp32Snapshot(windows.TH32CS_SNAPPROCESS, 0)
	if err != nil {
		return false
	}
	defer windows.CloseHandle(snapshot)

	var entry windows.ProcessEntry32
	entry.Size = uint32(unsafe.Sizeof(entry))
	if err := windows.Process32First(snapshot, &entry); err != nil {
		return false
	}
	selfPID := uint32(os.Getpid())
	for {
		if entry.ProcessID != 0 && entry.ProcessID != selfPID {
			if exePath, loaded := queryProcessImagePath(entry.ProcessID); loaded {
				if len(exePath) >= len(prefix) && strings.EqualFold(exePath[:len(prefix)], prefix) {
					return true
				}
			}
		}
		if err := windows.Process32Next(snapshot, &entry); err != nil {
			break
		}
	}
	return false
}

func queryProcessImagePath(pid uint32) (string, bool) {
	handle, err := windows.OpenProcess(windows.PROCESS_QUERY_LIMITED_INFORMATION, false, pid)
	if err != nil {
		return "", false
	}
	defer windows.CloseHandle(handle)

	buf := make([]uint16, windows.MAX_PATH*2)
	size := uint32(len(buf))
	if err := windows.QueryFullProcessImageName(handle, 0, &buf[0], &size); err != nil {
		return "", false
	}
	return windows.UTF16ToString(buf[:size]), true
}

func launchDetached(executable string, env []string, _ string) error {
	command := exec.Command(executable)
	if env != nil {
		command.Env = env
	}
	command.Dir = filepath.Dir(executable)
	command.SysProcAttr = &windows.SysProcAttr{
		CreationFlags: windows.DETACHED_PROCESS | windows.CREATE_NEW_PROCESS_GROUP,
	}
	return command.Start()
}
