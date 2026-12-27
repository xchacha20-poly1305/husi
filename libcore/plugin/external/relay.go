package external

import (
	"context"
	"net"
	"net/netip"
	"sync"
	"sync/atomic"

	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing/common"
	"github.com/sagernet/sing/common/buf"
	"github.com/sagernet/sing/common/bufio"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/common/udpnat2"
)

type relay struct {
	ctx         context.Context
	cancel      context.CancelFunc
	logger      log.ContextLogger
	dialer      N.Dialer
	destination M.Socksaddr
	listenPort  uint16
	tcpListener *net.TCPListener
	udpConn     *net.UDPConn
	udpNat      *udpnat.Service
	closed      atomic.Bool
	closeOnce   sync.Once
	closeErr    error
}

func startRelay(ctx context.Context, logger log.ContextLogger, outboundDialer N.Dialer, destination M.Socksaddr) (*relay, error) {
	tcpListener, udpConn, listenPort, err := listenLoopbackPair()
	if err != nil {
		return nil, err
	}
	relayCtx, cancel := context.WithCancel(ctx)
	r := &relay{
		ctx:         relayCtx,
		cancel:      cancel,
		logger:      logger,
		dialer:      outboundDialer,
		destination: destination,
		listenPort:  listenPort,
		tcpListener: tcpListener,
		udpConn:     udpConn,
	}
	r.udpNat = udpnat.New(r, r.preparePacketConnection, C.UDPTimeout, false)
	go r.loopTCP()
	go r.loopUDP()
	return r, nil
}

func listenLoopbackPair() (*net.TCPListener, *net.UDPConn, uint16, error) {
	for range 16 {
		tcpListener, err := net.ListenTCP("tcp4", &net.TCPAddr{IP: net.IPv4(127, 0, 0, 1)})
		if err != nil {
			return nil, nil, 0, err
		}
		port := uint16(tcpListener.Addr().(*net.TCPAddr).Port)
		udpConn, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: int(port)})
		if err != nil {
			_ = tcpListener.Close()
			continue
		}
		return tcpListener, udpConn, port, nil
	}
	return nil, nil, 0, E.New("no free plugin relay port")
}

func (r *relay) port() uint16 {
	return r.listenPort
}

func (r *relay) close() error {
	r.closeOnce.Do(func() {
		r.closed.Store(true)
		r.cancel()
		r.udpNat.Purge()
		r.closeErr = common.Close(r.tcpListener, r.udpConn)
	})
	return r.closeErr
}

func (r *relay) interfaceUpdated() {
	r.udpNat.Purge()
}

func (r *relay) loopTCP() {
	for {
		conn, err := r.tcpListener.Accept()
		if err != nil {
			if !r.closed.Load() {
				r.logger.Error("plugin relay tcp accept: ", err)
			}
			return
		}
		go r.handleTCP(conn)
	}
}

func (r *relay) handleTCP(conn net.Conn) {
	defer conn.Close()
	ctx := log.ContextWithNewID(r.ctx)
	outboundConn, err := r.dialer.DialContext(ctx, N.NetworkTCP, r.destination)
	if err != nil {
		if !r.closed.Load() {
			r.logger.WarnContext(ctx, "plugin relay tcp dial ", r.destination, ": ", err)
		}
		return
	}
	_ = bufio.CopyConn(ctx, conn, outboundConn)
}

func (r *relay) loopUDP() {
	buffer := buf.NewPacket()
	defer buffer.Release()
	for {
		n, addrPort, err := r.udpConn.ReadFromUDPAddrPort(buffer.FreeBytes())
		if err != nil {
			if !r.closed.Load() {
				r.logger.Error("plugin relay udp read: ", err)
			}
			return
		}
		source := M.SocksaddrFromNetIP(addrPort)
		r.udpNat.NewPacket([][]byte{buffer.To(n)}, source, r.destination, nil)
		buffer.Reset()
	}
}

func (r *relay) preparePacketConnection(source M.Socksaddr, _ M.Socksaddr, _ any) (bool, context.Context, N.PacketWriter, N.CloseHandlerFunc) {
	return true, log.ContextWithNewID(r.ctx), &relayPacketWriter{
		conn:   r.udpConn,
		source: source.AddrPort(),
	}, nil
}

func (r *relay) NewPacketConnectionEx(ctx context.Context, conn N.PacketConn, _ M.Socksaddr, destination M.Socksaddr, onClose N.CloseHandlerFunc) {
	defer common.Close(conn)
	outboundConn, err := r.dialer.ListenPacket(ctx, destination)
	if err != nil {
		if !r.closed.Load() {
			r.logger.WarnContext(ctx, "plugin relay udp dial ", destination, ": ", err)
		}
		if onClose != nil {
			onClose(err)
		}
		return
	}
	err = bufio.CopyPacketConn(ctx, conn, bufio.NewPacketConn(outboundConn))
	if onClose != nil {
		onClose(err)
	}
}

type relayPacketWriter struct {
	conn   *net.UDPConn
	source netip.AddrPort
}

func (w *relayPacketWriter) WritePacket(buffer *buf.Buffer, _ M.Socksaddr) error {
	defer buffer.Release()
	_, err := w.conn.WriteToUDPAddrPort(buffer.Bytes(), w.source)
	return err
}
