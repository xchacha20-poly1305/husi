package pluginoption

import (
	"context"
	"reflect"

	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing-box/schema"
	"github.com/sagernet/sing/common/auth"
	"github.com/sagernet/sing/common/json"
	"github.com/sagernet/sing/common/json/badjson"
	"github.com/sagernet/sing/common/json/badoption"
)

type shadowQUICTLSExtraOptions struct {
	JLS *auth.User `json:"jls,omitempty"`
}

type ShadowQUICTLSOptions struct {
	option.OutboundTLSOptions
	JLS *auth.User `json:"jls,omitempty"`
}

func (o ShadowQUICTLSOptions) MarshalJSON() ([]byte, error) {
	return o.MarshalJSONContext(context.Background())
}

func (o ShadowQUICTLSOptions) MarshalJSONContext(ctx context.Context) ([]byte, error) {
	return badjson.MarshallObjectsContext(ctx, o.OutboundTLSOptions, shadowQUICTLSExtraOptions{
		JLS: o.JLS,
	})
}

func (o *ShadowQUICTLSOptions) UnmarshalJSON(data []byte) error {
	return o.UnmarshalJSONContext(context.Background(), data)
}

func (o *ShadowQUICTLSOptions) UnmarshalJSONContext(ctx context.Context, data []byte) error {
	var extra shadowQUICTLSExtraOptions
	err := json.UnmarshalContext(ctx, data, &extra)
	if err != nil {
		return err
	}
	o.JLS = extra.JLS
	return badjson.UnmarshallExcludedContext(ctx, data, extra, &o.OutboundTLSOptions)
}

func (o ShadowQUICTLSOptions) DescribeSchema(builder schema.Builder) (*schema.Node, error) {
	return builder.Define("ShadowQUICTLSOptions", func() (*schema.Node, error) {
		node := schema.StrictObject()
		err := builder.FlattenStruct(node, reflect.TypeFor[ShadowQUICTLSOptions]())
		if err != nil {
			return nil, err
		}
		return node, nil
	})
}

type ShadowQUICBrutalOptions struct {
	Bandwidth      uint64  `json:"bandwidth,omitempty"`
	MinWindow      uint64  `json:"min_window,omitempty"`
	CWNDGain       float64 `json:"cwnd_gain,omitempty"`
	MinACKRate     float64 `json:"min_ack_rate,omitempty"`
	MinSampleCount uint64  `json:"min_sample_count,omitempty"`
	ACKCompensate  bool    `json:"ack_compensate,omitempty"`
}

type ShadowQUICFECOptions struct {
	TX *ShadowQUICFECDirectionOptions `json:"tx,omitempty"`
	RX *ShadowQUICFECDirectionOptions `json:"rx,omitempty"`
}

type ShadowQUICFECDirectionOptions struct {
	Enable       *bool               `json:"enable,omitempty"`
	Initial      bool                `json:"initial,omitempty"`
	Adaptive     bool                `json:"adaptive,omitempty"`
	N            *uint8              `json:"n,omitempty"`
	K            *uint8              `json:"k,omitempty"`
	Redundancy   *float64            `json:"redundancy,omitempty"`
	FlushTimeout *badoption.Duration `json:"flush_timeout,omitempty"`
}

type ShadowQUICOutboundOptions struct {
	option.DialerOptions
	option.ServerOptions
	TLS                         *ShadowQUICTLSOptions    `json:"tls,omitempty"`
	CongestionControl           string                   `json:"congestion_control,omitempty" enum:"bbr,cubic,new_reno,new-reno,brutal"`
	Brutal                      *ShadowQUICBrutalOptions `json:"brutal,omitempty"`
	ZeroRTTHandshake            bool                     `json:"zero_rtt_handshake,omitempty"`
	UDPOverStream               bool                     `json:"udp_over_stream,omitempty"`
	InitialPacketSize           int                      `json:"initial_packet_size,omitempty"`
	MinPacketSize               uint16                   `json:"min_packet_size,omitempty"`
	KeepAlivePeriod             badoption.Duration       `json:"keep_alive_period,omitempty"`
	DisablePathMTUDiscovery     bool                     `json:"disable_path_mtu_discovery,omitempty"`
	EnableMTUBlackHoleDetection bool                     `json:"enable_mtu_black_hole_detection,omitempty"`
	HopInterval                 badoption.Duration       `json:"hop_interval,omitempty"`
	HopIntervalJitter           badoption.Duration       `json:"hop_interval_jitter,omitempty"`
	FEC                         *ShadowQUICFECOptions    `json:"fec,omitempty"`
}
