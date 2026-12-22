package balancer

import (
	"context"
	"net"
	"reflect"
	"testing"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/endpoint"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-box/schema"
	E "github.com/sagernet/sing/common/exceptions"
	"github.com/sagernet/sing/common/json"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

type stubOutbound struct {
	outbound.Adapter
}

func newStubOutbound(tag string) *stubOutbound {
	return &stubOutbound{
		Adapter: outbound.NewAdapter("stub", tag, []string{N.NetworkTCP, N.NetworkUDP}, nil),
	}
}

func (s *stubOutbound) DialContext(context.Context, string, M.Socksaddr) (net.Conn, error) {
	return nil, E.New("not implemented")
}

func (s *stubOutbound) ListenPacket(context.Context, M.Socksaddr) (net.PacketConn, error) {
	return nil, E.New("not implemented")
}

type stubParameterizedOutbound struct {
	*stubOutbound
}

func (s *stubParameterizedOutbound) DeriveOutbound(parameters json.RawMessage) (adapter.Outbound, error) {
	var params struct {
		Peer string `json:"peer"`
	}
	if err := json.Unmarshal(parameters, &params); err != nil {
		return nil, err
	}
	if params.Peer == "" {
		return nil, E.New("missing peer")
	}
	if params.Peer == "primary" {
		return s, nil
	}
	return &stubOutbound{
		Adapter: outbound.NewAdapter("stub", s.Tag()+"[peer="+params.Peer+"]", []string{N.NetworkTCP, N.NetworkUDP}, []string{s.Tag()}),
	}, nil
}

func newTestContext() (context.Context, *outbound.Manager) {
	outboundRegistry := outbound.NewRegistry()
	RegisterOutbound(outboundRegistry)
	outbound.Register[struct{}](outboundRegistry, "stub", func(_ context.Context, _ adapter.Router, _ log.ContextLogger, tag string, _ struct{}) (adapter.Outbound, error) {
		return newStubOutbound(tag), nil
	})
	outbound.Register[struct{}](outboundRegistry, "param", func(_ context.Context, _ adapter.Router, _ log.ContextLogger, tag string, _ struct{}) (adapter.Outbound, error) {
		return &stubParameterizedOutbound{stubOutbound: newStubOutbound(tag)}, nil
	})

	endpointManager := endpoint.NewManager(endpoint.NewRegistry())
	outboundManager := outbound.NewManager(outboundRegistry, endpointManager, option.OutboundReference{})

	ctx := context.Background()
	ctx = service.ContextWith[adapter.OutboundManager](ctx, outboundManager)
	return ctx, outboundManager
}

func TestBalancerPlainAndParameterizedReferences(t *testing.T) {
	ctx, manager := newTestContext()
	logger := log.NewNOPFactory().Logger()

	require.NoError(t, manager.Create(ctx, nil, logger, "plain", "stub", &struct{}{}))
	require.NoError(t, manager.Create(ctx, nil, logger, "wg", "param", &struct{}{}))

	var options pluginoption.BalancerOutboundOptions
	err := json.Unmarshal([]byte(`{
		"outbounds": [
			"plain",
			{"tag": "wg", "peer": "jp"},
			{"tag": "wg", "peer": "primary"}
		],
		"interval": "10s"
	}`), &options)
	require.NoError(t, err)

	require.NoError(t, manager.Create(ctx, nil, logger, "bal", pluginoption.TypeBalancer, &options))
	require.NoError(t, manager.Initialize(func() (adapter.Outbound, error) {
		return newStubOutbound("fallback"), nil
	}))

	balOutbound, loaded := manager.Outbound("bal")
	require.True(t, loaded)
	bal, ok := balOutbound.(*Outbound)
	require.True(t, ok)

	wantTags := []string{"plain", "wg[peer=jp]", "wg"}
	assert.Equal(t, wantTags, bal.All())
	assert.Equal(t, wantTags, bal.Dependencies())

	var scope adapter.Scope
	require.NoError(t, bal.Start(adapter.StartStateStart, &scope))
	defer bal.Close()

	assert.Equal(t, "plain", bal.Selected(N.NetworkTCP).Tag())
	bal.increaseIndex()
	assert.Equal(t, "wg[peer=jp]", bal.Selected(N.NetworkTCP).Tag())
	bal.increaseIndex()
	assert.Equal(t, "wg", bal.Selected(N.NetworkTCP).Tag())
}

func TestBalancerValidationErrors(t *testing.T) {
	t.Run("missing tags", func(t *testing.T) {
		ctx, manager := newTestContext()
		err := manager.Create(ctx, nil, log.NewNOPFactory().Logger(), "bal", pluginoption.TypeBalancer, &pluginoption.BalancerOutboundOptions{})
		require.Error(t, err)
		assert.Contains(t, err.Error(), "missing tags")
	})

	t.Run("duplicate plain tag", func(t *testing.T) {
		ctx, manager := newTestContext()
		err := manager.Create(ctx, nil, log.NewNOPFactory().Logger(), "bal", pluginoption.TypeBalancer, &pluginoption.BalancerOutboundOptions{
			Outbounds: []option.OutboundReference{
				{Tag: "direct"},
				{Tag: "direct"},
			},
		})
		require.Error(t, err)
		assert.Contains(t, err.Error(), "duplicate tag")
	})

	t.Run("duplicate resolved parameterized tag", func(t *testing.T) {
		ctx, manager := newTestContext()
		logger := log.NewNOPFactory().Logger()
		require.NoError(t, manager.Create(ctx, nil, logger, "wg", "param", &struct{}{}))

		var options pluginoption.BalancerOutboundOptions
		require.NoError(t, json.Unmarshal([]byte(`{
			"outbounds": [
				"wg",
				{"tag": "wg", "peer": "primary"}
			]
		}`), &options))
		require.NoError(t, manager.Create(ctx, nil, logger, "bal", pluginoption.TypeBalancer, &options))

		err := manager.Initialize(func() (adapter.Outbound, error) {
			return newStubOutbound("fallback"), nil
		})
		require.Error(t, err)
		assert.Contains(t, err.Error(), "duplicate tag in outbound group[bal]: wg")
	})
}

func TestBalancerOptionsSchemaUsesOutboundReference(t *testing.T) {
	ctx, _ := newTestContext()
	content, err := schema.Generate(ctx, reflect.TypeFor[pluginoption.BalancerOutboundOptions]())
	require.NoError(t, err)
	assert.Contains(t, string(content), `"$ref": "#/$defs/OutboundReference"`)
}
