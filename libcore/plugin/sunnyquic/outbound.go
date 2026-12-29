package sunnyquic

import (
	"context"
	"net"
	"net/netip"
	"os"

	"github.com/sagernet/quic-go/http3"
	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/common/dialer"
	"github.com/sagernet/sing-box/common/tls"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-quic"
	"github.com/sagernet/sing/common/bufio"
	E "github.com/sagernet/sing/common/exceptions"
	"github.com/sagernet/sing/common/logger"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
	"github.com/xchacha20-poly1305/sing-shadowquic"
)

func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.SunnyQUICOutboundOptions](registry, pluginoption.TypeSunnyQUIC, NewOutbound)
}

var (
	_ adapter.OutboundWithMultiplex   = (*Outbound)(nil)
	_ adapter.InterfaceUpdateListener = (*Outbound)(nil)
	_ adapter.IdleConnectionKeeper    = (*Outbound)(nil)
)

type Outbound struct {
	outbound.Adapter
	logger logger.ContextLogger
	client *shadowquic.SunnyClient
}

func NewOutbound(ctx context.Context, _ adapter.Router, logger log.ContextLogger, tag string, options pluginoption.SunnyQUICOutboundOptions) (adapter.Outbound, error) {
	if options.TLS == nil || !options.TLS.Enabled {
		return nil, C.ErrTLSRequired
	}
	outboundDialer, err := dialer.NewWithOptions(dialer.Options{
		Context:        ctx,
		Options:        options.DialerOptions,
		RemoteIsDomain: options.ServerIsDomain(),
	})
	if err != nil {
		return nil, err
	}
	tlsOptions := *options.TLS
	if tlsOptions.ALPN == nil {
		tlsOptions.ALPN = []string{http3.NextProtoH3}
	}
	tlsConfig, err := tls.NewSTDClient(ctx, logger, options.Server, tlsOptions)
	if err != nil {
		return nil, err
	}
	extraPaths, err := buildExtraPaths(ctx, options)
	if err != nil {
		return nil, err
	}
	var brutalOptions shadowquic.BrutalOptions
	if brutal := options.Brutal; brutal != nil {
		brutalOptions = shadowquic.BrutalOptions{
			Bandwidth:      brutal.Bandwidth,
			MinWindow:      brutal.MinWindow,
			CWNDGain:       brutal.CWNDGain,
			MinACKRate:     brutal.MinACKRate,
			MinSampleCount: brutal.MinSampleCount,
			ACKCompensate:  brutal.ACKCompensate,
		}
	}
	sunnyClient, err := shadowquic.NewSunnyClient(shadowquic.SunnyClientOptions{
		ExtraPaths:        extraPaths,
		MaxPaths:          options.MaxPaths,
		Context:           ctx,
		Dialer:            outboundDialer,
		ServerAddress:     options.Build(),
		TLSConfig:         tlsConfig,
		Username:          options.Username,
		Password:          options.Password,
		UDPStream:         options.UDPOverStream,
		ZeroRTTHandshake:  options.ZeroRTTHandshake,
		CongestionControl: normalizeCongestionControl(options.CongestionControl),
		Brutal:            &brutalOptions,
		QUICOptions: qtls.QUICOptions{
			KeepAlivePeriod:         options.KeepAlivePeriod.Build(),
			InitialPacketSize:       options.InitialPacketSize,
			DisablePathMTUDiscovery: options.DisablePathMTUDiscovery,
		},
		MinPacketSize: options.MinPacketSize,
		Logger:        logger,
	})
	if err != nil {
		return nil, err
	}
	return &Outbound{
		Adapter: outbound.NewAdapterWithDialerOptions(pluginoption.TypeSunnyQUIC, tag, []string{N.NetworkTCP, N.NetworkUDP}, options.DialerOptions),
		logger:  logger,
		client:  sunnyClient,
	}, nil
}

func (o *Outbound) DialContext(ctx context.Context, network string, destination M.Socksaddr) (net.Conn, error) {
	switch N.NetworkName(network) {
	case N.NetworkTCP:
		ctx, metadata := adapter.ExtendContext(ctx)
		metadata.Outbound = o.Tag()
		metadata.Destination = destination
		o.logger.InfoContext(ctx, "outbound connection to ", destination)
		return o.client.DialConn(ctx, destination)
	case N.NetworkUDP:
		conn, err := o.ListenPacket(ctx, destination)
		if err != nil {
			return nil, err
		}
		return bufio.NewBindPacketConn(conn, destination), nil
	default:
		return nil, E.New("unsupported network: ", network)
	}
}

func (o *Outbound) ListenPacket(ctx context.Context, destination M.Socksaddr) (net.PacketConn, error) {
	ctx, metadata := adapter.ExtendContext(ctx)
	metadata.Outbound = o.Tag()
	metadata.Destination = destination
	o.logger.InfoContext(ctx, "outbound packet connection to ", destination)
	return o.client.ListenPacket(ctx)
}

func (o *Outbound) InterfaceUpdated(context.Context) {
	_ = o.client.CloseWithError(E.New("network changed"))
}

func (o *Outbound) MultiplexEnabled() bool {
	return true
}

func (o *Outbound) SetKeepIdleConnections(keep bool) {
	o.client.SetKeepIdleConnections(keep)
}

func (o *Outbound) CloseIdleConnections() {
	o.client.CloseIdleConnections()
}

func (o *Outbound) Start(stage adapter.StartStage, scope *adapter.Scope) error {
	if stage != adapter.StartStateInitialize {
		return nil
	}
	scope.Add(func() error {
		return o.client.CloseWithError(os.ErrClosed)
	})
	return nil
}

func normalizeCongestionControl(name string) string {
	if name == "new-reno" {
		return "new_reno"
	}
	return name
}

func buildExtraPaths(ctx context.Context, options pluginoption.SunnyQUICOutboundOptions) ([]shadowquic.SunnyExtraPath, error) {
	if len(options.ExtraPaths) == 0 {
		return nil, nil
	}
	extraPaths := make([]shadowquic.SunnyExtraPath, 0, len(options.ExtraPaths))
	for _, path := range options.ExtraPaths {
		extraPath := shadowquic.SunnyExtraPath{
			ServerAddress: path.Build(),
		}
		if path.BindInterface != "" || path.Inet4BindAddress != nil || path.Inet6BindAddress != nil {
			childDialerOptions := options.DialerOptions
			if path.BindInterface != "" {
				childDialerOptions.BindInterface = path.BindInterface
			}
			if path.Inet4BindAddress != nil {
				childDialerOptions.Inet4BindAddress = &option.BindAddress{Addr: path.Inet4BindAddress.Build(netip.Addr{})}
			}
			if path.Inet6BindAddress != nil {
				childDialerOptions.Inet6BindAddress = &option.BindAddress{Addr: path.Inet6BindAddress.Build(netip.Addr{})}
			}
			remoteIsDomain := options.ServerIsDomain()
			if path.Server != "" {
				remoteIsDomain = path.ServerIsDomain()
			}
			pathDialer, err := dialer.NewWithOptions(dialer.Options{
				Context:        ctx,
				Options:        childDialerOptions,
				RemoteIsDomain: remoteIsDomain,
			})
			if err != nil {
				return nil, E.Cause(err, "create extra path dialer")
			}
			extraPath.Dialer = pathDialer
		}
		extraPaths = append(extraPaths, extraPath)
	}
	return extraPaths, nil
}
