//go:build !windows

package daemonhost

func syncOwnerWindowsSession(*OwnerStore) bool { return true }

func isSessionUnavailable(error) bool { return false }
