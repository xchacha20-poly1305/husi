package ipprobe

import (
	"cmp"
	"context"
	"math/rand/v2"
	"net"
	"net/netip"
	"slices"
	"strings"

	"github.com/sagernet/sing-box/adapter"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing/common"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"

	mDNS "github.com/miekg/dns"
)

type Resolver interface {
	Exchange(ctx context.Context, message *mDNS.Msg, options adapter.DNSQueryOptions) (*mDNS.Msg, error)
	Lookup(ctx context.Context, domain string, options adapter.DNSQueryOptions) ([]netip.Addr, error)
}

func discoverServers(ctx context.Context, resolver Resolver, server stunServer) ([]M.Socksaddr, error) {
	if server.address.IsIP() {
		return []M.Socksaddr{server.address}, nil
	}

	srvCtx, cancelSRV := context.WithTimeout(ctx, C.DNSTimeout)
	records := lookupSRV(srvCtx, resolver, server)
	cancelSRV()
	if err := ctx.Err(); err != nil {
		return nil, err
	}

	var targets []M.Socksaddr
	for _, record := range orderSRV(records) {
		if record.Target == "." {
			continue
		}
		target := M.ParseSocksaddrHostPort(strings.TrimSuffix(record.Target, "."), record.Port)
		if target.IsValid() {
			targets = append(targets, target)
		}
	}
	if len(targets) == 0 {
		targets = []M.Socksaddr{server.address}
	}

	lookupCtx, cancelLookup := context.WithTimeout(ctx, C.DNSTimeout)
	defer cancelLookup()
	var addresses []M.Socksaddr
	var lookupErrors []error
	for _, target := range targets {
		var ips []netip.Addr
		var err error
		if resolver == nil {
			ips, err = net.DefaultResolver.LookupNetIP(lookupCtx, N.NetworkIP, target.Fqdn)
		} else {
			ips, err = resolver.Lookup(lookupCtx, target.Fqdn, adapter.DNSQueryOptions{})
		}
		if err != nil {
			lookupErrors = append(lookupErrors, err)
			continue
		}
		for _, ip := range ips {
			addresses = append(addresses, M.Socksaddr{Addr: ip.Unmap(), Port: target.Port})
		}
	}
	if err := lookupCtx.Err(); err != nil {
		return nil, err
	}
	if len(addresses) == 0 {
		return nil, E.Cause(E.Errors(lookupErrors...), "no STUN server addresses")
	}
	return addresses, nil
}

// Some environment blocks SRV, so looking up failure does not mean cancelling probing.
func lookupSRV(ctx context.Context, resolver Resolver, server stunServer) []*mDNS.SRV {
	if resolver == nil {
		// LookupSRV orders SRV so we don't need to order again.
		_, records, err := net.DefaultResolver.LookupSRV(ctx, server.scheme, server.transport, server.address.Fqdn)
		if err != nil {
			return nil
		}
		return common.Map(records, func(it *net.SRV) *mDNS.SRV {
			return &mDNS.SRV{
				Target:   it.Target,
				Port:     it.Port,
				Priority: it.Priority,
				Weight:   it.Weight,
			}
		})
	}

	question := new(mDNS.Msg)
	question.SetQuestion(mDNS.Fqdn("_"+server.scheme+"._"+server.transport+"."+server.address.Fqdn), mDNS.TypeSRV)
	response, err := resolver.Exchange(ctx, question, adapter.DNSQueryOptions{})
	if err != nil || response == nil || response.Rcode != mDNS.RcodeSuccess {
		return nil
	}
	return common.FilterIsInstance(response.Answer, func(it mDNS.RR) (*mDNS.SRV, bool) {
		srv, isSRV := it.(*mDNS.SRV)
		return srv, isSRV
	})
}

// RFC 2782: select by priority, then weighted random selection without replacement.
func orderSRV(records []*mDNS.SRV) []*mDNS.SRV {
	records = slices.Clone(records)
	slices.SortStableFunc(records, func(a, b *mDNS.SRV) int {
		return cmp.Compare(a.Priority, b.Priority)
	})
	ordered := make([]*mDNS.SRV, 0, len(records))
	for len(records) > 0 {
		end := 1
		for end < len(records) && records[end].Priority == records[0].Priority {
			end++
		}
		group := records[:end]
		slices.SortStableFunc(group, func(a, b *mDNS.SRV) int {
			return cmp.Compare(a.Weight, b.Weight)
		})
		for len(group) > 0 {
			total := 0
			for _, record := range group {
				total += int(record.Weight)
			}
			choice := rand.IntN(total + 1)
			index := 0
			for ; index < len(group)-1; index++ {
				choice -= int(group[index].Weight)
				if choice <= 0 {
					break
				}
			}
			ordered = append(ordered, group[index])
			group = slices.Delete(group, index, index+1)
		}
		records = records[end:]
	}
	return ordered
}
