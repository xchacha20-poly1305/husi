package pluginoption

import (
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/common/json/badoption"
)

type BalancerOutboundOptions struct {
	Outbounds []option.OutboundReference `json:"outbounds"`
	Interval  badoption.Duration         `json:"interval,omitempty"`
}
