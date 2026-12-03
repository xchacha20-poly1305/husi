package daemonhost

import (
	E "github.com/sagernet/sing/common/exceptions"

	husiv1 "github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
)

const (
	minProxyPort = 1
	maxProxyPort = 65535
)

func validateSystemProxyRequest(request *husiv1.SetSystemProxyRequest) error {
	if request == nil {
		return E.New("missing set system proxy request")
	}
	for _, service := range request.GetServices() {
		if service == nil {
			return E.New("nil system proxy service update")
		}
		if service.GetServiceId() == "" {
			return E.New("missing system proxy service id")
		}
		if err := validateSystemProxyEndpoint("http", service.GetHttp()); err != nil {
			return err
		}
		if err := validateSystemProxyEndpoint("https", service.GetHttps()); err != nil {
			return err
		}
		if err := validateSystemProxyEndpoint("socks", service.GetSocks()); err != nil {
			return err
		}
	}
	return nil
}

func validateSystemProxyEndpoint(protocol string, endpoint *husiv1.SystemProxyEndpoint) error {
	if endpoint == nil || !endpoint.GetEnabled() {
		return nil
	}
	if endpoint.GetHost() == "" {
		return E.New("missing ", protocol, " proxy host")
	}
	port := endpoint.GetPort()
	if port < minProxyPort || port > maxProxyPort {
		return E.New("invalid ", protocol, " proxy port: ", port)
	}
	return nil
}
