package external

import (
	"net"
	"sync"
	"syscall"

	E "github.com/sagernet/sing/common/exceptions"

	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"golang.org/x/exp/collection/set"
)

const loopback = "127.0.0.1"

type Host struct {
	Dir        string
	Credential func() (*syscall.SysProcAttr, error)
	Release    func(*syscall.SysProcAttr)
}

// Runtime belongs to a single box. Only the outbounds own child processes.
type Runtime struct {
	*husiv1.PluginRuntime
	host   Host
	fatal  func(error)
	access sync.Mutex
	used   set.Set[uint16]
}

func NewRuntime(spec *husiv1.PluginRuntime, host Host, fatal func(error)) *Runtime {
	if spec == nil {
		return nil
	}
	return &Runtime{
		PluginRuntime: spec,
		host:          host,
		fatal:         fatal,
		used:          set.Of[uint16](),
	}
}

func (r *Runtime) Validate() error {
	if r == nil {
		return nil
	}
	if r.host.Dir == "" {
		return E.New("host cannot start plugins")
	}
	return nil
}

func (r *Runtime) port() (uint16, error) {
	r.access.Lock()
	defer r.access.Unlock()
	for range 16 {
		listener, err := net.ListenTCP("tcp4", &net.TCPAddr{IP: net.IPv4(127, 0, 0, 1)})
		if err != nil {
			return 0, err
		}
		port := uint16(listener.Addr().(*net.TCPAddr).Port)
		_ = listener.Close()
		if r.used.Contains(port) {
			continue
		}
		packet, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: int(port)})
		if err != nil {
			continue
		}
		_ = packet.Close()
		r.used.Insert(port)
		return port, nil
	}
	return 0, E.New("no free plugin port")
}
