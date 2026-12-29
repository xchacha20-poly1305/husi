package pluginoption

import (
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/common/json/badoption"
)

type SunnyQUICExtraPathOptions struct {
	option.ServerOptions
	BindInterface    string          `json:"bind_interface,omitempty"`
	Inet4BindAddress *badoption.Addr `json:"inet4_bind_address,omitempty"`
	Inet6BindAddress *badoption.Addr `json:"inet6_bind_address,omitempty"`
}

type SunnyQUICOutboundOptions struct {
	option.DialerOptions
	option.ServerOptions
	option.OutboundTLSOptionsContainer
	Username                string                      `json:"username,omitempty"`
	Password                string                      `json:"password,omitempty"`
	ExtraPaths              []SunnyQUICExtraPathOptions `json:"extra_paths,omitempty"`
	MaxPaths                uint32                      `json:"max_paths,omitempty"`
	CongestionControl       string                      `json:"congestion_control,omitempty" enum:"bbr,cubic,new_reno,new-reno,brutal"`
	Brutal                  *ShadowQUICBrutalOptions    `json:"brutal,omitempty"`
	ZeroRTTHandshake        bool                        `json:"zero_rtt_handshake,omitempty"`
	UDPOverStream           bool                        `json:"udp_over_stream,omitempty"`
	InitialPacketSize       int                         `json:"initial_packet_size,omitempty"`
	MinPacketSize           uint16                      `json:"min_packet_size,omitempty"`
	KeepAlivePeriod         badoption.Duration          `json:"keep_alive_period,omitempty"`
	DisablePathMTUDiscovery bool                        `json:"disable_path_mtu_discovery,omitempty"`
}
