package main

import (
	"flag"
	"os"

	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/common/auth"
	"github.com/sagernet/sing/common/memory"
	"github.com/sagernet/sing/common/x/collections"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

var output string

func main() {
	flag.StringVar(&output, "o", "", "Output file.")
	flag.Parse()

	content := generateOptions()
	var err error
	switch output {
	case "", "stdout":
		_, err = os.Stdout.Write(content)
	case "stderr":
		_, err = os.Stderr.Write(content)
	default:
		err = os.WriteFile(output, content, 0o644)
	}
	if err != nil {
		log.Fatal(err)
	}

	log.Debug("Constant cap: ", mainBuilderSize, ", Final mainBuilder cap: ", mainBuilder.Cap())
	log.Debug("Used memory: ", memory.Total())
}

var baseClasses = []baseClassSpec{
	{name: extendsBox},
	{name: "Inbound", parent: extendsBox, fields: []string{"type", "tag"}},
	{name: "Outbound", parent: extendsBox, fields: []string{"type", "tag"}},
	{name: "Endpoint", parent: "Outbound"},
	{name: "Rule", parent: extendsBox, fields: []string{"type"}},
	{name: "DNSRule", parent: extendsBox, fields: []string{"type"}},
	{name: "V2RayTransportOptions", parent: extendsBox, fields: []string{"type"}},
	{name: "NewDNSServerOptions", parent: extendsBox, fields: []string{"type", "tag"}},
	{name: "Service", parent: extendsBox, fields: []string{"type", "tag"}},
}

var optionGroups = []collections.MapEntry[string, []any]{
	{Key: extendsBox, Value: boxList},
	{Key: "Rule", Value: ruleList},
	{Key: "DNSRule", Value: dnsRuleList},
	{Key: "RuleSet", Value: ruleSetList},
	{Key: "V2RayTransportOptions", Value: transportList},
	{Key: "Inbound", Value: inboundList},
	{Key: "Outbound", Value: outboundList},
	{Key: "Endpoint", Value: endpointList},
	{Key: "Service", Value: serviceList},
	{Key: "NewDNSServerOptions", Value: newDNSServerList},
}

var boxList = []any{
	auth.User{},
	option.Options{},
	option.LogOptions{},
	option.NTPOptions{},
	option.CertificateOptions{},
	option.APIDashboardOptions{},

	// DNS
	option.DNSOptions{},
	// option.NewDNSServerOptions{},
	option.DNSClientOptions{},
	// option.DNSRule{},
	option.OptimisticDNSOptions{},

	// Experimental
	option.ExperimentalOptions{},
	option.CacheFileOptions{},
	option.ClashAPIOptions{},
	option.V2RayAPIOptions{},
	option.V2RayStatsServiceOptions{},
	option.DebugOptions{},

	// Route
	option.RouteOptions{},
	// option.Rule{},
	// option.RuleAction{},
	option.RuleSet{},
	option.HeadlessRule{},

	// Shared
	option.DialerOptions{},
	option.UDPOverTCPOptions{},
	option.OutboundMultiplexOptions{},
	option.BrutalOptions{},
	option.OutboundTLSOptions{},
	option.OutboundUTLSOptions{},
	option.OutboundRealityOptions{},
	option.OutboundECHOptions{},
	option.InboundTLSOptions{},
	option.Hysteria2Obfs{},
	option.Hysteria2Realm{},
	option.Hysteria2RealmPortMapping{},
	option.WireGuardPeer{},
	option.OpenConnectTLSOptions{},
	option.OpenConnectTokenOptions{},
	option.OpenConnectCSDOptions{},
	option.OpenConnectHIPOptions{},
	option.OpenConnectTNCCOptions{},
	option.OpenConnectTNCCCertificateOptions{},
	option.OpenConnectFormEntryOptions{},
	option.OpenConnectFortinetHostCheckOptions{},
	option.OpenConnectMobileOptions{},
	option.OpenVPNOutboundTLSOptions{},
	option.OpenVPNControlWrapOptions{},
	option.OpenVPNRemoteOptions{},
	option.OpenVPNPullFilterOptions{},
	option.TailscaleSSHServerOptions{},
	option.DERPServerOptions{},
	option.IKEv2ClientEAPTLSOptions{},
	option.SSTPClientEAPTLSOptions{},
	// option.V2RayTransportOptions{},
	option.DomainResolveOptions{},
	option.CertificateProvider{},
	option.CertificateProviderOptions{},
	option.HTTPClient{},
	option.HTTPClientOptions{},
	option.NetworkNamespace{},
	pluginoption.ShadowQUICTLSOptions{},
	pluginoption.ShadowQUICBrutalOptions{},
	pluginoption.ShadowQUICFECOptions{},
	pluginoption.ShadowQUICFECDirectionOptions{},
	pluginoption.SunnyQUICExtraPathOptions{},

	// MITM
	// option.MITMOptions{},
	// option.TLSDecryptionOptions{},
	// option.MITMRouteOptions{},
	// option.Script{},
	// option.LocalScriptSource{},
	// option.RemoteScriptSource{},
}

var ruleList = []any{
	option.DefaultRule{},
	option.LogicalRule{},
}

var dnsRuleList = []any{
	option.DefaultDNSRule{},
	option.LogicalDNSRule{},
}

var ruleSetList = []any{
	option.PlainRuleSet{},
	option.LocalRuleSet{},
	option.RemoteRuleSet{},
}

var transportList = []any{
	option.V2RayHTTPOptions{},
	option.V2RayWebsocketOptions{},
	option.V2RayQUICOptions{},
	option.V2RayGRPCOptions{},
	option.V2RayHTTPUpgradeOptions{},
}

var inboundList = []any{
	option.HTTPMixedInboundOptions{},
	option.TunInboundOptions{},
	option.TunPlatformOptions{},
	option.HTTPProxyOptions{},
	option.DirectInboundOptions{},
}

var outboundList = []any{
	option.DirectOutboundOptions{},
	option.ShadowsocksOutboundOptions{},
	option.ShadowTLSOutboundOptions{},
	option.SelectorOutboundOptions{},
	option.URLTestOutboundOptions{},
	option.SOCKSOutboundOptions{},
	option.HTTPOutboundOptions{},
	option.SSHOutboundOptions{},
	option.TrojanOutboundOptions{},
	option.HysteriaOutboundOptions{},
	option.Hysteria2OutboundOptions{},
	option.TUICOutboundOptions{},
	// option.VLESSOutboundOptions{},
	pluginoption.VLESSOutboundOptions{},
	option.VMessOutboundOptions{},
	option.AnyTLSOutboundOptions{},
	pluginoption.JuicityOutboundOptions{},
	pluginoption.MieruOutboundOptions{},
	pluginoption.ShadowQUICOutboundOptions{},
	pluginoption.SunnyQUICOutboundOptions{},
	option.NaiveOutboundOptions{},
	pluginoption.TrustTunnelOutboundOptions{},
	option.SnellOutboundOptions{},
	option.TailcatOutboundOptions{},
	option.BridgeOutboundOptions{},
	pluginoption.BalancerOutboundOptions{},
	pluginoption.PluginOutboundOptions{},
}

var endpointList = []any{
	option.WireGuardEndpointOptions{},
	option.OpenConnectEndpointOptions{},
	option.OpenVPNClientEndpointOptions{},
	option.MASQUEClientEndpointOptions{},
	option.TailscaleEndpointOptions{},
	option.NetBirdEndpointOptions{},
	option.IKEv2ClientEndpointOptions{},
	option.SSTPClientEndpointOptions{},
}

var serviceList = []any{
	option.APIServiceOptions{},
	pluginoption.ProtectServiceOptions{},
	pluginoption.AnchorServiceOptions{},
}

type inlineExtensionSpec struct {
	target     any
	belongs    string
	extensions []any
}

// inlineExtensions lists struct types whose JSON fields are flattened into another class via
// custom Marshal/Unmarshal (e.g., sing-box uses badjson.MarshallObjects to inline
// Hysteria2ObfsGecko fields into Hysteria2Obfs based on the obfs type).
var inlineExtensions = buildInlineExtensions([]inlineExtensionSpec{
	{
		target:     option.Hysteria2Obfs{},
		belongs:    extendsBox,
		extensions: []any{option.Hysteria2ObfsGecko{}},
	},
	{
		target:     option.HeadlessRule{},
		belongs:    extendsBox,
		extensions: []any{option.DefaultHeadlessRule{}, option.LogicalHeadlessRule{}},
	},
	{
		target:     option.HTTPClient{},
		belongs:    extendsBox,
		extensions: []any{option.QUICOptions{}},
	},
	{
		target:     option.HTTPClientOptions{},
		belongs:    extendsBox,
		extensions: []any{option.QUICOptions{}},
	},
	{
		target:     option.SnellOutboundOptions{},
		belongs:    "Outbound",
		extensions: []any{option.SnellObfsClientOptions{}, option.SnellV6Options{}},
	},
	{
		target:     option.NetworkNamespace{},
		belongs:    extendsBox,
		extensions: []any{option.DefaultNetworkNamespaceOptions{}, option.UnshareNetworkNamespaceOptions{}},
	},
})

func buildInlineExtensions(specs []inlineExtensionSpec) map[string][]any {
	extensions := make(map[string][]any, len(specs))
	for _, spec := range specs {
		key := generatedClassNameOf(spec.target, spec.belongs)
		if _, exists := extensions[key]; exists {
			panic("duplicate inline extension target: " + key)
		}
		extensions[key] = spec.extensions
	}
	return extensions
}

var newDNSServerList = []any{
	option.HostsDNSServerOptions{},
	option.LocalDNSServerOptions{},
	option.RemoteDNSServerOptions{},
	option.RemoteTLSDNSServerOptions{},
	option.RemoteHTTPSDNSServerOptions{},
	option.FakeIPDNSServerOptions{},
	option.MDNSDNSServerOptions{},
	option.OpenConnectDNSServerOptions{},
	option.OpenVPNDNSServerOptions{},
	option.TailscaleDNSServerOptions{},
	option.NetBirdDNSServerOptions{},
	option.IKEv2DNSServerOptions{},
	option.SSTPDNSServerOptions{},
}
