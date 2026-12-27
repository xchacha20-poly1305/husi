package pluginoption

import (
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/common/json/badjson"
	"github.com/sagernet/sing/common/json/badoption"
)

type PluginOutboundOptions struct {
	option.DialerOptions
	Name        string                            `json:"name"`
	Command     badoption.Listable[string]        `json:"command"`
	Environment *badjson.TypedMap[string, string] `json:"environment,omitempty"`
	Config      string                            `json:"config,omitempty"`
	ConfigName  string                            `json:"config_name,omitempty"`
	Files       *badjson.TypedMap[string, string] `json:"files,omitempty"`
	Server      string                            `json:"server,omitempty"`
	ServerPort  uint16                            `json:"server_port,omitempty"`
	Direct      bool                              `json:"direct,omitempty"`
	Protect     bool                              `json:"protect,omitempty"`
	UDPOverTCP  *option.UDPOverTCPOptions         `json:"udp_over_tcp,omitempty"`
}
