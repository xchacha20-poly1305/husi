//go:build with_quic

package distro

import (
	"github.com/sagernet/sing-box/adapter/outbound"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/sunnyquic"
)

func registerSunnyQUICOutbound(registry *outbound.Registry) {
	sunnyquic.RegisterOutbound(registry)
}
