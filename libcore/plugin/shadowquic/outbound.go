package shadowquic

import (
	"context"
	"crypto/x509"
	"net"
	"os"
	"strings"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/common/dialer"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-quic"
	"github.com/sagernet/sing/common/bufio"
	E "github.com/sagernet/sing/common/exceptions"
	"github.com/sagernet/sing/common/logger"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service/filemanager"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
	"github.com/xchacha20-poly1305/sing-shadowquic"
)

func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.ShadowQUICOutboundOptions](registry, pluginoption.TypeShadowQUIC, NewOutbound)
}

var (
	_ adapter.OutboundWithMultiplex   = (*Outbound)(nil)
	_ adapter.InterfaceUpdateListener = (*Outbound)(nil)
	_ adapter.IdleConnectionKeeper    = (*Outbound)(nil)
)

type Outbound struct {
	outbound.Adapter
	logger logger.ContextLogger
	client *shadowquic.Client
}

func NewOutbound(ctx context.Context, _ adapter.Router, logger log.ContextLogger, tag string, options pluginoption.ShadowQUICOutboundOptions) (adapter.Outbound, error) {
	if options.TLS == nil || !options.TLS.Enabled {
		return nil, C.ErrTLSRequired
	}
	if options.TLS.JLS == nil {
		return nil, E.New("missing JLS options")
	}
	outboundDialer, err := dialer.NewWithOptions(dialer.Options{
		Context:        ctx,
		Options:        options.DialerOptions,
		RemoteIsDomain: options.ServerIsDomain(),
	})
	if err != nil {
		return nil, err
	}
	rootCAs, err := buildRootCAs(ctx, options.TLS.OutboundTLSOptions)
	if err != nil {
		return nil, err
	}
	var fecOptions shadowquic.FECOptions
	if fec := options.FEC; fec != nil {
		fecOptions = shadowquic.FECOptions{
			TX: buildFECDirectionOptions(fec.TX),
			RX: buildFECDirectionOptions(fec.RX),
		}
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
	shadowClient, err := shadowquic.NewClient(shadowquic.ClientOptions{
		Context:                     ctx,
		FEC:                         &fecOptions,
		Dialer:                      outboundDialer,
		ServerAddress:               options.Build(),
		HopInterval:                 options.HopInterval.Build(),
		HopIntervalJitter:           options.HopIntervalJitter.Build(),
		Username:                    options.TLS.JLS.Username,
		Password:                    options.TLS.JLS.Password,
		ServerName:                  options.TLS.ServerName,
		ALPN:                        options.TLS.ALPN,
		UDPStream:                   options.UDPOverStream,
		ZeroRTTHandshake:            options.ZeroRTTHandshake,
		CongestionControl:           normalizeCongestionControl(options.CongestionControl),
		Brutal:                      &brutalOptions,
		EnableMTUBlackHoleDetection: options.EnableMTUBlackHoleDetection,
		MinPacketSize:               options.MinPacketSize,
		QUICOptions: qtls.QUICOptions{
			KeepAlivePeriod:         options.KeepAlivePeriod.Build(),
			InitialPacketSize:       options.InitialPacketSize,
			DisablePathMTUDiscovery: options.DisablePathMTUDiscovery,
		},
		RootCAs: rootCAs,
		Logger:  logger,
	})
	if err != nil {
		return nil, err
	}
	return &Outbound{
		Adapter: outbound.NewAdapterWithDialerOptions(pluginoption.TypeShadowQUIC, tag, []string{N.NetworkTCP, N.NetworkUDP}, options.DialerOptions),
		logger:  logger,
		client:  shadowClient,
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

func buildRootCAs(ctx context.Context, tlsOptions option.OutboundTLSOptions) (*x509.CertPool, error) {
	rootPool := adapter.RootPoolFromContext(ctx)
	var certificate []byte
	if len(tlsOptions.Certificate) > 0 {
		certificate = []byte(strings.Join(tlsOptions.Certificate, "\n"))
	} else if tlsOptions.CertificatePath != "" {
		content, err := filemanager.ReadFile(ctx, tlsOptions.CertificatePath)
		if err != nil {
			return nil, E.Cause(err, "read certificate")
		}
		certificate = content
	}
	if len(certificate) == 0 {
		return rootPool, nil
	}
	if rootPool != nil {
		rootPool = rootPool.Clone()
	} else {
		rootPool = x509.NewCertPool()
	}
	if !rootPool.AppendCertsFromPEM(certificate) {
		return nil, E.New("failed to parse certificate:\n\n", string(certificate))
	}
	return rootPool, nil
}

func buildFECDirectionOptions(options *pluginoption.ShadowQUICFECDirectionOptions) *shadowquic.FECDirectionOptions {
	if options == nil {
		return nil
	}
	result := &shadowquic.FECDirectionOptions{
		Enable:     options.Enable,
		Initial:    options.Initial,
		Adaptive:   options.Adaptive,
		N:          options.N,
		K:          options.K,
		Redundancy: options.Redundancy,
	}
	if options.FlushTimeout != nil {
		result.FlushTimeout = new(options.FlushTimeout.Build())
	}
	return result
}
