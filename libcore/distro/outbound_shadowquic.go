//go:build with_quic && with_utls

package distro

import (
	"github.com/sagernet/sing-box/adapter/outbound"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/shadowquic"
)

func registerShadowQUICOutbound(registry *outbound.Registry) {
	shadowquic.RegisterOutbound(registry)
}
