//go:build !with_quic

package distro

import (
	"context"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

func registerSunnyQUICOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.SunnyQUICOutboundOptions](registry, pluginoption.TypeSunnyQUIC, func(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, options pluginoption.SunnyQUICOutboundOptions) (adapter.Outbound, error) {
		return nil, E.New(`SunnyQUIC is not included in this build, rebuild with -tags with_quic`)
	})
}
