//go:build with_netbird

package distro

import (
	"github.com/sagernet/sing-box/adapter/endpoint"
	"github.com/sagernet/sing-box/dns"
	"github.com/sagernet/sing-box/protocol/netbird"
)

func registerNetBirdEndpoint(registry *endpoint.Registry) {
	netbird.RegisterEndpoint(registry)
}

func registerNetBirdDNSTransport(registry *dns.TransportRegistry) {
	netbird.RegisterTransport(registry)
}
