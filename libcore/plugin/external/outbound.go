package external

import (
	"context"
	"net"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/common/dialer"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-box/protocol/socks"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.PluginOutboundOptions](registry, pluginoption.TypePlugin, NewOutbound)
}

var _ adapter.InterfaceUpdateListener = (*Outbound)(nil)

type Outbound struct {
	outbound.Adapter
	ctx         context.Context
	router      adapter.Router
	logger      log.ContextLogger
	options     pluginoption.PluginOutboundOptions
	runtime     *Runtime
	dialer      N.Dialer
	destination M.Socksaddr
	relay       *relay
	client      adapter.Outbound
	guard       *guard
}

func NewOutbound(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, options pluginoption.PluginOutboundOptions) (adapter.Outbound, error) {
	if len(options.Command) == 0 || options.Command[0] == "" {
		return nil, E.New("empty plugin command")
	}
	var (
		outboundDialer N.Dialer
		destination    M.Socksaddr
		err            error
	)
	shouldRelay := options.Server != "" && options.ServerPort != 0 && (!options.Direct || options.Detour.Tag != "")
	if shouldRelay {
		destination = M.ParseSocksaddrHostPort(options.Server, options.ServerPort)
		outboundDialer, err = dialer.New(ctx, options.DialerOptions, destination.IsDomain())
		if err != nil {
			return nil, err
		}
	}
	return &Outbound{
		Adapter:     outbound.NewAdapterWithDialerOptions(pluginoption.TypePlugin, tag, []string{N.NetworkTCP, N.NetworkUDP}, options.DialerOptions),
		ctx:         ctx,
		router:      router,
		logger:      logger,
		options:     options,
		runtime:     service.FromContext[*Runtime](ctx),
		dialer:      outboundDialer,
		destination: destination,
	}, nil
}

func (o *Outbound) Start(stage adapter.StartStage, scope *adapter.Scope) error {
	if stage != adapter.StartStateStart {
		return nil
	}
	if o.runtime == nil {
		return E.New("plugin execution is not authorized")
	}
	port, err := o.runtime.port()
	if err != nil {
		return err
	}
	var options option.SOCKSOutboundOptions
	options.Server = loopback
	options.ServerPort = port
	options.UDPOverTCP = o.options.UDPOverTCP
	client, err := socks.NewOutbound(o.ctx, o.router, o.logger, o.Tag(), options)
	if err != nil {
		return err
	}
	var relayPort uint16
	if o.dialer != nil {
		o.relay, err = startRelay(o.ctx, o.logger, o.dialer, o.destination)
		if err != nil {
			return err
		}
		relayPort = o.relay.port()
	}
	o.guard, err = startGuard(o.runtime, o.options, port, relayPort)
	if err != nil {
		if o.relay != nil {
			_ = o.relay.close()
			o.relay = nil
		}
		return err
	}
	o.client = client
	scope.Add(o.Close)
	return nil
}

func (o *Outbound) InterfaceUpdated(_ context.Context) {
	if o.relay != nil {
		o.relay.interfaceUpdated()
	}
}

func (o *Outbound) Close() error {
	var guardErr, relayErr error
	if o.guard != nil {
		guardErr = o.guard.close()
	}
	if o.relay != nil {
		relayErr = o.relay.close()
	}
	return E.Errors(guardErr, relayErr)
}

func (o *Outbound) DialContext(ctx context.Context, network string, destination M.Socksaddr) (net.Conn, error) {
	err := o.guard.waitReady(ctx)
	if err != nil {
		return nil, err
	}
	return o.client.DialContext(ctx, network, destination)
}

func (o *Outbound) ListenPacket(ctx context.Context, destination M.Socksaddr) (net.PacketConn, error) {
	err := o.guard.waitReady(ctx)
	if err != nil {
		return nil, err
	}
	return o.client.ListenPacket(ctx, destination)
}
