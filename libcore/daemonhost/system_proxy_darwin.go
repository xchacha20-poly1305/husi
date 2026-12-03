//go:build darwin && cgo

package daemonhost

/*
#cgo LDFLAGS: -framework CoreFoundation -framework SystemConfiguration
#include <CoreFoundation/CoreFoundation.h>
#include <SystemConfiguration/SystemConfiguration.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>

typedef struct {
	bool present;
	bool enabled;
	const char *host;
	int32_t port;
} husi_sc_proxy_endpoint;

static SCPreferencesRef husi_sc_open(void) {
	return SCPreferencesCreate(kCFAllocatorDefault, CFSTR("Husi"), NULL);
}

static bool husi_sc_apply_endpoint(
	CFMutableDictionaryRef dict,
	CFStringRef enable_key,
	CFStringRef host_key,
	CFStringRef port_key,
	husi_sc_proxy_endpoint endpoint
) {
	if (!endpoint.present) {
		return true;
	}
	int32_t enable_val = endpoint.enabled ? 1 : 0;
	CFNumberRef cf_enable = CFNumberCreate(kCFAllocatorDefault, kCFNumberSInt32Type, &enable_val);
	if (cf_enable == NULL) {
		return false;
	}
	CFDictionarySetValue(dict, enable_key, cf_enable);
	CFRelease(cf_enable);

	if (!endpoint.enabled) {
		return true;
	}

	CFStringRef cf_host = CFStringCreateWithCString(kCFAllocatorDefault, endpoint.host, kCFStringEncodingUTF8);
	CFNumberRef cf_port = CFNumberCreate(kCFAllocatorDefault, kCFNumberSInt32Type, &endpoint.port);
	if (cf_host == NULL || cf_port == NULL) {
		if (cf_host != NULL) CFRelease(cf_host);
		if (cf_port != NULL) CFRelease(cf_port);
		return false;
	}
	CFDictionarySetValue(dict, host_key, cf_host);
	CFDictionarySetValue(dict, port_key, cf_port);
	CFRelease(cf_host);
	CFRelease(cf_port);
	return true;
}

static bool husi_sc_set_service_proxies(
	SCPreferencesRef prefs,
	const char *service_id,
	husi_sc_proxy_endpoint http,
	husi_sc_proxy_endpoint https,
	husi_sc_proxy_endpoint socks,
	bool *updated
) {
	CFStringRef cf_service_id = CFStringCreateWithCString(kCFAllocatorDefault, service_id, kCFStringEncodingUTF8);
	if (cf_service_id == NULL) {
		return false;
	}
	SCNetworkServiceRef service = SCNetworkServiceCopy(prefs, cf_service_id);
	CFRelease(cf_service_id);
	if (service == NULL) {
		// Service may have been removed between read and write.
		return true;
	}
	SCNetworkProtocolRef protocol = SCNetworkServiceCopyProtocol(service, kSCNetworkProtocolTypeProxies);
	CFRelease(service);
	if (protocol == NULL) {
		return true;
	}
	CFDictionaryRef original = SCNetworkProtocolGetConfiguration(protocol);
	CFMutableDictionaryRef dict = NULL;
	if (original != NULL) {
		dict = CFDictionaryCreateMutableCopy(kCFAllocatorDefault, 0, original);
	} else {
		dict = CFDictionaryCreateMutable(
			kCFAllocatorDefault,
			0,
			&kCFTypeDictionaryKeyCallBacks,
			&kCFTypeDictionaryValueCallBacks
		);
	}
	if (dict == NULL) {
		CFRelease(protocol);
		return false;
	}

	bool ok = husi_sc_apply_endpoint(dict, kSCPropNetProxiesHTTPEnable, kSCPropNetProxiesHTTPProxy, kSCPropNetProxiesHTTPPort, http)
		&& husi_sc_apply_endpoint(dict, kSCPropNetProxiesHTTPSEnable, kSCPropNetProxiesHTTPSProxy, kSCPropNetProxiesHTTPSPort, https)
		&& husi_sc_apply_endpoint(dict, kSCPropNetProxiesSOCKSEnable, kSCPropNetProxiesSOCKSProxy, kSCPropNetProxiesSOCKSPort, socks);

	if (ok) {
		ok = SCNetworkProtocolSetConfiguration(protocol, dict);
		if (ok) {
			*updated = true;
		}
	}
	CFRelease(dict);
	CFRelease(protocol);
	return ok;
}
*/
import "C"

import (
	"os"
	"unsafe"

	E "github.com/sagernet/sing/common/exceptions"

	husiv1 "github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
)

func supportsDaemonSystemProxy() bool {
	return os.Geteuid() == 0
}

func applySystemProxy(req *husiv1.SetSystemProxyRequest) error {
	if len(req.GetServices()) == 0 && !req.GetApplyPending() {
		return nil
	}

	preferences := C.husi_sc_open()
	if preferences == 0 {
		return scError("open network preferences")
	}
	defer C.CFRelease(C.CFTypeRef(preferences))

	if C.SCPreferencesLock(preferences, 1) == 0 {
		return scError("lock network preferences")
	}
	defer C.SCPreferencesUnlock(preferences)

	anyUpdated := false
	for _, service := range req.GetServices() {
		if service.GetHttp() == nil && service.GetHttps() == nil && service.GetSocks() == nil {
			continue
		}
		updated, err := setServiceProxies(preferences, service)
		if err != nil {
			return err
		}
		if updated {
			anyUpdated = true
		}
	}

	if anyUpdated {
		if C.SCPreferencesCommitChanges(preferences) == 0 {
			return scError("commit network preferences")
		}
	}
	if anyUpdated || req.GetApplyPending() {
		if C.SCPreferencesApplyChanges(preferences) == 0 {
			return scError("apply network preferences")
		}
	}
	return nil
}

func setServiceProxies(preferences C.SCPreferencesRef, service *husiv1.SystemProxyServiceUpdate) (bool, error) {
	cServiceID := C.CString(service.GetServiceId())
	defer C.free(unsafe.Pointer(cServiceID))

	var allocations []unsafe.Pointer
	defer func() {
		for _, ptr := range allocations {
			C.free(ptr)
		}
	}()

	toEndpoint := func(ep *husiv1.SystemProxyEndpoint) C.husi_sc_proxy_endpoint {
		if ep == nil {
			return C.husi_sc_proxy_endpoint{}
		}
		result := C.husi_sc_proxy_endpoint{
			present: C.bool(true),
			enabled: C.bool(ep.GetEnabled()),
			port:    C.int32_t(ep.GetPort()),
		}
		if ep.GetEnabled() {
			cHost := C.CString(ep.GetHost())
			allocations = append(allocations, unsafe.Pointer(cHost))
			result.host = cHost
		}
		return result
	}

	var updated C.bool
	ok := C.husi_sc_set_service_proxies(
		preferences,
		cServiceID,
		toEndpoint(service.GetHttp()),
		toEndpoint(service.GetHttps()),
		toEndpoint(service.GetSocks()),
		&updated,
	)
	if !ok {
		return false, scError("set proxy configuration for " + service.GetServiceId())
	}
	return bool(updated), nil
}

func scError(operation string) error {
	code := int(C.SCError())
	message := C.GoString(C.SCErrorString(C.int(code)))
	return E.New("could not ", operation, " (", code, "): ", message)
}
