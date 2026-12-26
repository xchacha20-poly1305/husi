package mieru

import (
	"context"
	"net"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/common/dialer"
	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"
	"github.com/sagernet/sing/common/logger"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
	"github.com/xchacha20-poly1305/sing-mieru"
)

func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.MieruOutboundOptions](registry, pluginoption.TypeMieru, NewOutbound)
}

var (
	_ adapter.OutboundWithMultiplex   = (*Outbound)(nil)
	_ adapter.InterfaceUpdateListener = (*Outbound)(nil)
	_ adapter.IdleConnectionKeeper    = (*Outbound)(nil)
)

type Outbound struct {
	outbound.Adapter
	logger    logger.ContextLogger
	client    *mieru.Client
	multiplex bool
}

func NewOutbound(ctx context.Context, _ adapter.Router, logger log.ContextLogger, tag string, options pluginoption.MieruOutboundOptions) (adapter.Outbound, error) {
	outboundDialer, err := dialer.NewWithOptions(dialer.Options{
		Context:        ctx,
		Options:        options.DialerOptions,
		RemoteIsDomain: options.ServerIsDomain(),
	})
	if err != nil {
		return nil, err
	}
	clientOptions := mieru.ClientOptions{
		Dialer:        outboundDialer,
		ServerAddress: options.Build(),
		Username:      options.Username,
		Password:      options.Password,
		HandshakeMode: mieru.HandshakeNoWait,
		Logger:        logger,
	}
	switch options.Multiplexing {
	case "", "default":
		clientOptions.Multiplexing = mieru.MultiplexingDefault
	case "off":
		clientOptions.Multiplexing = mieru.MultiplexingOff
	case "low":
		clientOptions.Multiplexing = mieru.MultiplexingLow
	case "middle":
		clientOptions.Multiplexing = mieru.MultiplexingMiddle
	case "high":
		clientOptions.Multiplexing = mieru.MultiplexingHigh
	default:
		return nil, E.New("unknown mieru multiplexing level: ", options.Multiplexing)
	}
	if options.TrafficPattern != "" {
		clientOptions.TrafficPattern, err = mieru.ParseTrafficPatternBase64(options.TrafficPattern)
		if err != nil {
			return nil, E.Cause(err, "parse mieru traffic pattern")
		}
	}
	client, err := mieru.NewClient(clientOptions)
	if err != nil {
		return nil, err
	}
	return &Outbound{
		Adapter:   outbound.NewAdapterWithDialerOptions(pluginoption.TypeMieru, tag, []string{N.NetworkTCP, N.NetworkUDP}, options.DialerOptions),
		logger:    logger,
		client:    client,
		multiplex: clientOptions.Multiplexing != mieru.MultiplexingOff,
	}, nil
}

func (o *Outbound) DialContext(ctx context.Context, network string, destination M.Socksaddr) (net.Conn, error) {
	ctx, metadata := adapter.ExtendContext(ctx)
	metadata.Outbound = o.Tag()
	metadata.Destination = destination
	o.logger.InfoContext(ctx, "outbound ", network, " connection to ", destination)
	return o.client.DialContext(keepSessionContext(ctx), network, destination)
}

func (o *Outbound) ListenPacket(ctx context.Context, destination M.Socksaddr) (net.PacketConn, error) {
	ctx, metadata := adapter.ExtendContext(ctx)
	metadata.Outbound = o.Tag()
	metadata.Destination = destination
	o.logger.InfoContext(ctx, "outbound packet connection to ", destination)
	return o.client.ListenPacket(keepSessionContext(ctx), destination)
}

func keepSessionContext(ctx context.Context) context.Context {
	if adapter.KeepSessionFromContext(ctx) {
		return mieru.ContextWithKeepSession(ctx)
	}
	return ctx
}

func (o *Outbound) InterfaceUpdated(context.Context) {
	o.client.Reset()
}

func (o *Outbound) MultiplexEnabled() bool {
	return o.multiplex
}

func (o *Outbound) SetKeepIdleConnections(keep bool) {
	o.client.SetKeepIdleConnections(keep)
}

func (o *Outbound) CloseIdleConnections() {
	o.client.CloseIdleConnections()
}

func (o *Outbound) Start(stage adapter.StartStage, scope *adapter.Scope) error {
	if stage == adapter.StartStateInitialize {
		scope.Add(o.client.Close)
	}
	return nil
}
