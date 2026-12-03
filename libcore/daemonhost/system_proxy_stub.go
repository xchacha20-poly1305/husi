//go:build !(darwin && cgo)

package daemonhost

import (
	"errors"

	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
)

func supportsDaemonSystemProxy() bool {
	return false
}

func applySystemProxy(*husiv1.SetSystemProxyRequest) error {
	return errors.ErrUnsupported
}
