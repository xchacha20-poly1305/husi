package libcore

import (
	"context"
	"net/netip"
	"syscall"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/dns"
	"github.com/sagernet/sing/common"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"

	mDNS "github.com/miekg/dns"
	"github.com/xchacha20-poly1305/husi/libcore/v2/ipprobe"
)

type LocalDNSExchangeResult struct {
	Message []byte
	Rcode   int32
	Errno   int32
}

type LocalDNSLookupResult struct {
	Addresses []string
	Rcode     int32
	Errno     int32
}

type LocalDNSTransport interface {
	Raw() bool
	Lookup(ctx context.Context, network string, domain string) (LocalDNSLookupResult, error)
	Exchange(ctx context.Context, message []byte) (LocalDNSExchangeResult, error)
}

var _ ipprobe.Resolver = platformIPResolver{}

type platformIPResolver struct {
	transport LocalDNSTransport
}

func (r platformIPResolver) Exchange(ctx context.Context, message *mDNS.Msg, _ adapter.DNSQueryOptions) (*mDNS.Msg, error) {
	if !r.transport.Raw() {
		return new(mDNS.Msg).SetReply(message), nil
	}
	return exchangePlatformDNS(ctx, r.transport, message)
}

func exchangePlatformDNS(ctx context.Context, transport LocalDNSTransport, message *mDNS.Msg) (*mDNS.Msg, error) {
	messageBytes, err := message.Copy().Pack()
	if err != nil {
		return nil, err
	}
	result, err := transport.Exchange(ctx, messageBytes)
	if err != nil {
		return nil, err
	}
	if result.Errno != 0 {
		return nil, syscall.Errno(result.Errno)
	}
	if result.Rcode != 0 {
		return nil, dns.RcodeError(result.Rcode)
	}
	var response mDNS.Msg
	err = response.Unpack(result.Message)
	if err != nil {
		return nil, E.Cause(err, "parse response")
	}
	return &response, nil
}

func lookupPlatformDNS(ctx context.Context, transport LocalDNSTransport, network string, domain string) ([]netip.Addr, error) {
	result, err := transport.Lookup(ctx, network, domain)
	if err != nil {
		return nil, err
	}
	if result.Errno != 0 {
		return nil, syscall.Errno(result.Errno)
	}
	if result.Rcode != 0 {
		return nil, dns.RcodeError(result.Rcode)
	}
	addresses := common.Filter(common.Map(result.Addresses, func(it string) netip.Addr {
		return M.ParseSocksaddrHostPort(it, 0).Unwrap().Addr
	}), netip.Addr.IsValid)
	return addresses, nil
}

func (r platformIPResolver) Lookup(ctx context.Context, domain string, _ adapter.DNSQueryOptions) ([]netip.Addr, error) {
	return lookupPlatformDNS(ctx, r.transport, N.NetworkIP, domain)
}
