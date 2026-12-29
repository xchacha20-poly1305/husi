//go:build android

package libcore

// PlatformInterface also named "iif".
type PlatformInterface interface {
	LocalDNSTransport() LocalDNSTransport
	AutoDetectInterfaceControl(fd int32) bool
	OpenTun() (int32, error)
	FindConnectionOwner(ipProtocol int32, sourceAddress string, sourcePort int32, destinationAddress string, destinationPort int32) (ConnectionOwner, error)
	ReadWIFIState() WIFIState
	StartDefaultInterfaceMonitor(listener InterfaceUpdateListener) error
	CloseDefaultInterfaceMonitor(listener InterfaceUpdateListener) error
	GetInterfaces() ([]NetworkInterface, error)
	// DeviceHostname is the device name a Tailscale or NetBird endpoint registers with when its
	// hostname is unset.
	DeviceHostname() string
}
