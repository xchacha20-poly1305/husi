//go:build windows

package daemonhost

import (
	"errors"
	"strings"
	"unsafe"

	"github.com/sagernet/sing-box/log"

	"golang.org/x/sys/windows"
)

// A saved session ID alone does not tell us whether the owner has logged in
// since boot. Check for an active session even when its ID has not changed.
func syncOwnerWindowsSession(owner *OwnerStore) bool {
	current := owner.Owner()
	if current == nil || current.SID == "" {
		return false
	}
	sessionID, found, err := findActiveWindowsSession(current.SID)
	if err != nil {
		log.Warn("enumerate Windows user sessions: ", err)
		return false
	}
	if !found || sessionID == 0 {
		return false
	}
	owner.RefreshSession(PeerIdentity{SID: current.SID, SessionID: sessionID})
	// An incoming RPC may have already applied the same update.
	updated := owner.Owner()
	return updated != nil && updated.Equal(*current) && updated.SessionID == sessionID
}

func isSessionUnavailable(err error) bool {
	return errors.Is(err, windows.ERROR_NO_TOKEN) || errors.Is(err, windows.ERROR_CTX_WINSTATION_NOT_FOUND)
}

func findActiveWindowsSession(ownerSID string) (uint32, bool, error) {
	var sessions *windows.WTS_SESSION_INFO
	var count uint32
	if err := windows.WTSEnumerateSessions(0, 0, 1, &sessions, &count); err != nil {
		return 0, false, err
	}
	defer windows.WTSFreeMemory(uintptr(unsafe.Pointer(sessions)))

	for _, session := range unsafe.Slice(sessions, count) {
		if session.State != windows.WTSActive {
			continue
		}
		var token windows.Token
		err := windows.WTSQueryUserToken(session.SessionID, &token)
		if err != nil {
			continue
		}
		tokenUser, queryErr := token.GetTokenUser()
		_ = token.Close()
		if queryErr != nil || tokenUser == nil || tokenUser.User.Sid == nil {
			continue
		}
		if strings.EqualFold(tokenUser.User.Sid.String(), ownerSID) {
			return session.SessionID, true, nil
		}
	}
	return 0, false, nil
}
