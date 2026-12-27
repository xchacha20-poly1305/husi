package libcore

import (
	"context"
	"crypto/rand"
	"syscall"
	"time"

	"github.com/sagernet/sing-box"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing/common/control"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	"github.com/sagernet/sing/service"

	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/external"
	"github.com/xchacha20-poly1305/husi/libcore/v2/urltest"
	"github.com/xchacha20-poly1305/libping"
	"github.com/xchacha20-poly1305/protect-go"
)

func ignoreProtectError() control.Func {
	protectControl := protect.Control(protectSocketPath)
	return func(network, address string, conn syscall.RawConn) error {
		// Pings must bypass the VPN this process may be running,
		// but must not fail when no protect service answers.
		_ = protectControl(network, address, conn)
		return nil
	}
}

// icmpPing probes address with an ICMP echo. timeout is in milliseconds.
func icmpPing(ctx context.Context, address string, timeout int32) (latency int32, err error) {
	payload := make([]byte, 40)
	_, _ = rand.Read(payload)

	ctx, cancel := context.WithTimeout(ctx, time.Duration(timeout)*time.Millisecond)
	defer cancel()

	t, err := libping.IcmpPing(ctx, M.ParseSocksaddr(address), payload, ignoreProtectError())
	if err != nil {
		return -1, err
	}

	return int32(t.Milliseconds()), nil
}

// tcpPing measures how long a TCP connection to host:port takes to open.
// timeout is in milliseconds.
func tcpPing(ctx context.Context, host string, port uint16, timeout int32) (latency int32, err error) {
	ctx, cancel := context.WithTimeout(ctx, time.Duration(timeout)*time.Millisecond)
	defer cancel()

	l, err := libping.TcpPing(ctx, M.ParseSocksaddrHostPort(host, port), ignoreProtectError())
	if err != nil {
		return -1, err
	}

	return int32(l.Milliseconds()), nil
}

// standaloneURLTest measures an outbound in a throwaway instance,
// leaving the running instance untouched.
func standaloneURLTest(parent context.Context, req *husiv1.StandaloneURLTestRequest, host external.Host, platformInterface PlatformInterface) (latency int32, err error) {
	defer catchPanic("standaloneURLTest", func(panicErr error) {
		latency, err = -1, panicErr
	})

	ctx, fail := context.WithCancelCause(parent)
	defer fail(nil)
	plugins := external.NewRuntime(req.GetPluginRuntime(), host, fail)
	latency, err = measureStandalone(ctx, req, plugins, platformInterface)
	if cause := context.Cause(ctx); cause != nil {
		return -1, cause
	}
	return latency, err
}

func measureStandalone(parent context.Context, req *husiv1.StandaloneURLTestRequest, plugins *external.Runtime, platformInterface PlatformInterface) (int32, error) {
	ctx := baseContext(platformInterface)
	ctx, cancel := context.WithCancel(ctx)
	defer cancel()
	stop := context.AfterFunc(parent, cancel)
	defer stop()
	if err := plugins.Validate(); err != nil {
		return -1, err
	}
	service.MustRegister(ctx, plugins)
	boxOptions, err := parseConfig(ctx, req.GetConfig())
	if err != nil {
		return -1, err
	}

	registerPlatformInterface(ctx, platformInterface, true)

	instance, err := box.New(box.Options{
		Options: boxOptions,
		Context: ctx,
	})
	if err != nil {
		cancel()
		return -1, E.Cause(err, "create instance")
	}
	defer closeBoxTimeout(instance, cancel)

	err = instance.Start()
	if err != nil {
		return -1, E.Cause(err, "start instance")
	}
	return urltest.RunTag(ctx, instance.Outbound(), req.GetOutboundTag(), req.GetLink(), req.GetTimeoutMs(), urltest.FlagsFromProto(req.GetOptions()))
}

func closeBoxTimeout(instance *box.Box, cancel context.CancelFunc) {
	done := make(chan struct{})
	go func() {
		defer catchPanic("box.Close", func(error) {})
		defer close(done)
		cancel()
		_ = instance.Close()
	}()
	select {
	case <-done:
	case <-time.After(C.StopTimeout):
		// What can I do?
	}
}
