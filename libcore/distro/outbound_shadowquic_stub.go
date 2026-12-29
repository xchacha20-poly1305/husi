//go:build !(with_quic && with_utls)

package distro

import (
	"context"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

func registerShadowQUICOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.ShadowQUICOutboundOptions](registry, pluginoption.TypeShadowQUIC, func(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, options pluginoption.ShadowQUICOutboundOptions) (adapter.Outbound, error) {
		return nil, E.New(`ShadowQUIC is not included in this build, rebuild with -tags with_quic,with_utls`)
	})
}
