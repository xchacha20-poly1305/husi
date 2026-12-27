//go:build windows

package external

import (
	"os"
	"syscall"

	"golang.org/x/sys/windows"
)

func signalTerminate(process *os.Process) error {
	// Windows has no SIGTERM; TerminateProcess is the only portable option.
	return process.Kill()
}

// The service and the interactive session run as different users. Never
// inherit a shared temporary directory's permissions for plugin key files.
func assignOwner(path string, attr *syscall.SysProcAttr) error {
	if attr == nil || attr.Token == 0 {
		return nil
	}
	user, err := windows.Token(attr.Token).GetTokenUser()
	if err != nil {
		return err
	}
	sd, err := windows.SecurityDescriptorFromString("D:P(A;;FA;;;SY)(A;;FA;;;" + user.User.Sid.String() + ")")
	if err != nil {
		return err
	}
	acl, _, err := sd.DACL()
	if err != nil {
		return err
	}
	return windows.SetNamedSecurityInfo(path, windows.SE_FILE_OBJECT, windows.DACL_SECURITY_INFORMATION|windows.PROTECTED_DACL_SECURITY_INFORMATION, nil, nil, acl, nil)
}
