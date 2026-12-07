//go:build unix && !android

package appupdate

import (
	"context"
	"errors"
	"os"
	"os/exec"
	"os/signal"
	"syscall"
	"time"

	"golang.org/x/sys/unix"
)

func ignoreHangup() {
	signal.Ignore(syscall.SIGHUP)
}

func waitForProcessExit(ctx context.Context, pid int) error {
	for processExists(pid) {
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(processPollInterval):
		}
	}
	return nil
}

func waitForAppRootProcessesExit(context.Context, string) {}

func processExists(pid int) bool {
	if pid <= 0 {
		return false
	}
	err := unix.Kill(pid, 0)
	return err == nil || errors.Is(err, unix.EPERM)
}

func launchDetached(executable string, env []string, logPath string) error {
	command := exec.Command(executable)
	if env != nil {
		command.Env = env
	}
	if home, err := os.UserHomeDir(); err == nil && home != "" {
		command.Dir = home
	} else {
		command.Dir = "/"
	}
	if devNull, err := os.Open(os.DevNull); err == nil {
		command.Stdin = devNull
		defer devNull.Close()
	}
	if logPath != "" {
		if logFile, err := os.OpenFile(logPath, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o600); err == nil {
			command.Stdout = logFile
			command.Stderr = logFile
			defer logFile.Close()
		}
	}
	command.SysProcAttr = &syscall.SysProcAttr{
		Setsid: true,
	}
	return command.Start()
}
