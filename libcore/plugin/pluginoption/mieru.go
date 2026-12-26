package pluginoption

import "github.com/sagernet/sing-box/option"

type MieruOutboundOptions struct {
	option.DialerOptions
	option.ServerOptions
	Username       string `json:"username,omitempty"`
	Password       string `json:"password,omitempty"`
	Multiplexing   string `json:"multiplexing,omitempty"`
	TrafficPattern string `json:"traffic_pattern,omitempty"`
}
