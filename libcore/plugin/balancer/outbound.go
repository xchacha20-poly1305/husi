package balancer

import (
	"context"
	"io"
	"net"
	"sync/atomic"
	"time"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	"github.com/sagernet/sing/service"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
	"golang.org/x/exp/collection/set"
)

func RegisterOutbound(registry *outbound.Registry) {
	outbound.Register[pluginoption.BalancerOutboundOptions](registry, pluginoption.TypeBalancer, NewOutbound)
}

var (
	_ adapter.OutboundGroup = (*Outbound)(nil)
	_ adapter.Referrer      = (*Outbound)(nil)
)

type Outbound struct {
	outbound.Adapter
	ctx       context.Context
	outbound  adapter.OutboundManager
	tags      []string
	index     atomic.Int64
	outbounds []adapter.Outbound
	interval  time.Duration
	cancel    context.CancelFunc
}

func bindMembers(ctx context.Context, references []option.OutboundReference) ([]string, error) {
	if len(references) == 0 {
		return nil, E.New("missing tags")
	}
	tags := make([]string, len(references))
	seen := set.Of[string]()
	for i, reference := range references {
		if len(reference.Parameters) == 0 {
			if !seen.Insert(reference.Tag) {
				return nil, E.New("duplicate tag: ", reference.Tag)
			}
		}
		err := adapter.BindOutboundReference(ctx, reference, &tags[i])
		if err != nil {
			return nil, E.Cause(err, "outbounds[", i, "]")
		}
	}
	return tags, nil
}

func NewOutbound(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, options pluginoption.BalancerOutboundOptions) (adapter.Outbound, error) {
	tags, err := bindMembers(ctx, options.Outbounds)
	if err != nil {
		return nil, err
	}
	interval := options.Interval.Build()
	if interval <= 0 {
		interval = 5 * time.Second
	}
	ctx, cancel := context.WithCancel(ctx)
	return &Outbound{
		Adapter:  outbound.NewAdapter(pluginoption.TypeBalancer, tag, nil, tags),
		ctx:      ctx,
		outbound: service.FromContext[adapter.OutboundManager](ctx),
		tags:     tags,
		interval: interval,
		cancel:   cancel,
	}, nil
}

func (o *Outbound) Start(stage adapter.StartStage, scope *adapter.Scope) error {
	if stage != adapter.StartStateStart {
		return nil
	}
	outbounds := make([]adapter.Outbound, len(o.tags))
	for i, tag := range o.tags {
		detour, loaded := o.outbound.Outbound(tag)
		if !loaded {
			return E.New("outbound ", i, " not found: ", tag)
		}
		outbounds[i] = detour
	}
	o.outbounds = outbounds
	go o.loopRotate()
	return nil
}

func (o *Outbound) loopRotate() {
	timer := time.NewTimer(o.interval)
	defer timer.Stop()
	for {
		select {
		case <-o.ctx.Done():
			return
		case <-timer.C:
			o.increaseIndex()
			timer.Reset(o.interval)
		}
	}
}

func (o *Outbound) increaseIndex() int {
	for {
		old := o.index.Load()
		newValue := old + 1
		if int(newValue) >= len(o.outbounds) {
			newValue = 0
		}
		if o.index.CompareAndSwap(old, newValue) {
			return int(newValue)
		}
	}
}

func (o *Outbound) selected() adapter.Outbound {
	return o.outbounds[o.index.Load()]
}

func (o *Outbound) Close() error {
	o.cancel()
	return nil
}

func (o *Outbound) Network() []string {
	return o.selected().Network()
}

func (o *Outbound) Selected(network string) adapter.Outbound {
	return o.selected()
}

func (o *Outbound) AttachConnection(closer io.Closer) func() {
	return func() {}
}

func (o *Outbound) All() []string {
	return o.tags
}

func (o *Outbound) References() (outbounds []string, dnsServers []string) {
	return []string{o.selected().Tag()}, nil
}

func (o *Outbound) DialContext(ctx context.Context, network string, destination M.Socksaddr) (net.Conn, error) {
	return o.selected().DialContext(ctx, network, destination)
}

func (o *Outbound) ListenPacket(ctx context.Context, destination M.Socksaddr) (net.PacketConn, error) {
	return o.selected().ListenPacket(ctx, destination)
}
