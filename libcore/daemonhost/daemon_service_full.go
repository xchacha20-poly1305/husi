package daemonhost

import (
	"context"
	"maps"
	"sync"
	"syscall"
	"time"

	"github.com/sagernet/sing-box/adapter"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/daemon"
	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"

	"github.com/xchacha20-poly1305/husi/libcore/v2/coresvc"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pluginpool"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
	"google.golang.org/protobuf/types/known/emptypb"
)

const lastClientGrace = 5 * time.Second

type daemonDaemonService struct {
	husiv1.UnimplementedDaemonServiceServer

	host       *coresvc.Host
	workingDir string
	pluginDir  string
	version    string
	owner      *OwnerStore

	access             sync.Mutex
	proxyAccess        sync.Mutex
	plugins            *pluginpool.PluginPool
	metadata           *husiv1.ClientMetadata
	bootRestorePending bool
	// lastCredentialAttr holds the Windows token (if any) for the active pool.
	lastCredentialAttr *syscall.SysProcAttr

	clientAccess     sync.Mutex
	clientsReference int
	// idleStopTimer stops instance if all client detached.
	idleStopTimer *time.Timer
	clientGrace   time.Duration
}

func newDaemonDaemonService(workingDir, pluginDir, version string, owner *OwnerStore) *daemonDaemonService {
	s := &daemonDaemonService{
		workingDir:         workingDir,
		pluginDir:          pluginDir,
		version:            version,
		owner:              owner,
		bootRestorePending: true,
		clientGrace:        lastClientGrace,
	}
	s.plugins = s.newPluginPool()
	return s
}

func (s *daemonDaemonService) newPluginPool() *pluginpool.PluginPool {
	plugins := pluginpool.NewPluginPool(s.pluginDir, s.handlePluginFatal)
	plugins.SetProcessCredential(s.pluginCredentials)
	return plugins
}

func (s *daemonDaemonService) pluginCredentials() (*syscall.SysProcAttr, error) {
	if !NeedsProcessCredential() {
		return nil, nil
	}
	identity := s.owner.Owner()
	if identity == nil {
		return nil, E.New("no owner for plugin credentials")
	}
	return ProcessCredentialForOwner(*identity)
}

func (s *daemonDaemonService) GetDaemonInfo(ctx context.Context, _ *husiv1.GetDaemonInfoRequest) (*husiv1.GetDaemonInfoResponse, error) {
	var caller *PeerIdentity
	if identity, err := PeerIdentityFromContext(ctx); err == nil {
		caller = &identity
	}
	return &husiv1.GetDaemonInfoResponse{
		Version:    s.version,
		ApiVersion: daemon.APIVersion,
		Hosting:    husiv1.Hosting_HOSTING_DAEMON,
		Ownership:  s.owner.OwnershipInfo(caller),
		Capabilities: &husiv1.Capabilities{
			Tun:               hasNetworkAdminCapability(),
			NetworkManagerTun: supportsNetworkManagerTun,
			StartAtBoot:       true,
			SystemProxy:       supportsDaemonSystemProxy(),
		},
		StartAtBoot: StartAtBoot(s.workingDir),
	}, nil
}

func (s *daemonDaemonService) ClaimService(ctx context.Context, _ *husiv1.ClaimServiceRequest) (*husiv1.ClaimServiceResponse, error) {
	identity, err := PeerIdentityFromContext(ctx)
	if err != nil {
		return nil, status.Error(codes.Unauthenticated, err.Error())
	}
	if err := s.owner.Claim(identity); err != nil {
		return nil, err
	}
	return &husiv1.ClaimServiceResponse{}, nil
}

func (s *daemonDaemonService) TakeOverService(ctx context.Context, _ *husiv1.TakeOverServiceRequest) (*husiv1.TakeOverServiceResponse, error) {
	identity, err := PeerIdentityFromContext(ctx)
	if err != nil {
		return nil, status.Error(codes.Unauthenticated, err.Error())
	}
	s.access.Lock()
	defer s.access.Unlock()

	if s.owner.IsOwner(identity) {
		return &husiv1.TakeOverServiceResponse{}, nil
	}
	if err := s.stopLocked(true); err != nil {
		return nil, status.Error(codes.Internal, err.Error())
	}
	if s.host != nil {
		_, _ = s.host.Started().ClearLogs(context.Background(), &emptypb.Empty{})
	}
	if err := s.owner.TakeOver(identity); err != nil {
		return nil, err
	}
	return &husiv1.TakeOverServiceResponse{}, nil
}

func (s *daemonDaemonService) AttachClient(_ *husiv1.AttachClientRequest, stream grpc.ServerStreamingServer[husiv1.AttachClientResponse]) error {
	s.clientAttached()
	defer s.clientDetached()
	err := stream.Send(&husiv1.AttachClientResponse{})
	if err != nil {
		return err
	}
	<-stream.Context().Done()
	return nil
}

func (s *daemonDaemonService) clientAttached() {
	s.clientAccess.Lock()
	defer s.clientAccess.Unlock()
	s.clientsReference++
	if s.idleStopTimer != nil {
		s.idleStopTimer.Stop()
		s.idleStopTimer = nil
	}
	log.Debug("client attached, ", s.clientsReference, " attached now")
}

func (s *daemonDaemonService) clientDetached() {
	s.clientAccess.Lock()
	defer s.clientAccess.Unlock()
	s.clientsReference--
	log.Debug("client detached, ", s.clientsReference, " attached now")
	if s.clientsReference > 0 {
		return
	}
	s.idleStopTimer = time.AfterFunc(s.clientGrace, s.stopWithoutClients)
}

func (s *daemonDaemonService) stopWithoutClients() {
	s.clientAccess.Lock()
	if s.clientsReference > 0 {
		s.clientAccess.Unlock()
		return
	}
	s.idleStopTimer = nil
	s.clientAccess.Unlock()

	s.access.Lock()
	defer s.access.Unlock()
	if s.host == nil || !s.host.HasInstance() {
		return
	}
	log.Info("the last client detached, stopping the service")
	err := s.stopLocked(false)
	if err != nil {
		log.Warn("stop after the last client detached: ", err)
	}
}

func (s *daemonDaemonService) StartService(ctx context.Context, req *husiv1.StartServiceRequest) (*husiv1.StartServiceResponse, error) {
	if req == nil {
		return nil, status.Error(codes.InvalidArgument, "missing start service request")
	}
	config := req.GetConfig()
	if config == "" {
		return nil, status.Error(codes.InvalidArgument, "missing config")
	}
	if err := validateServiceOptions(req.GetOptions()); err != nil {
		return nil, err
	}
	s.access.Lock()
	defer s.access.Unlock()

	// A takeover may have completed while this request waited for the lock.
	if identity, err := PeerIdentityFromContext(ctx); err == nil {
		if !s.owner.IsOwner(identity) {
			// Auto-claim if unclaimed (first StartService without explicit Claim).
			if !s.owner.HasOwner() {
				if claimErr := s.owner.Claim(identity); claimErr != nil {
					return nil, claimErr
				}
			} else {
				return nil, status.Error(codes.PermissionDenied, "the service is owned by another user")
			}
		}
	}

	if err := s.stopLocked(false); err != nil {
		return nil, status.Error(codes.Internal, err.Error())
	}
	s.refreshPluginCredentialLocked()

	snapshot := &Snapshot{
		Config:         config,
		Plugins:        clonePluginSpecs(req.GetPlugins()),
		ClientMetadata: cloneClientMetadata(req.GetClientMetadata()),
		Options:        req.GetOptions(),
	}
	if err := SaveSnapshot(s.workingDir, snapshot); err != nil {
		return nil, status.Error(codes.Internal, E.Cause(err, "save snapshot").Error())
	}
	if err := SetWasRunning(s.workingDir, true); err != nil {
		return nil, status.Error(codes.Internal, E.Cause(err, "set was_running").Error())
	}

	applyRootCertificates(req.GetOptions())
	if err := s.plugins.StartAll(req.GetPlugins()); err != nil {
		_ = SetWasRunning(s.workingDir, false)
		return nil, status.Error(codes.Internal, E.Cause(err, "start plugins").Error())
	}

	if err := startServiceWithOptions(ctx, s.host, config, req.GetOptions(), s.handleTunnelLost); err != nil {
		_ = s.plugins.Close()
		s.plugins = s.newPluginPool()
		_ = SetWasRunning(s.workingDir, false)
		return nil, status.Error(codes.Internal, E.Cause(err, "start service").Error())
	}

	s.metadata = cloneClientMetadata(req.GetClientMetadata())
	return &husiv1.StartServiceResponse{}, nil
}

func (s *daemonDaemonService) StopService(context.Context, *husiv1.StopServiceRequest) (*husiv1.StopServiceResponse, error) {
	s.access.Lock()
	defer s.access.Unlock()
	if err := s.stopLocked(true); err != nil {
		return nil, status.Error(codes.Internal, err.Error())
	}
	return &husiv1.StopServiceResponse{}, nil
}

func (s *daemonDaemonService) GetClientMetadata(context.Context, *husiv1.GetClientMetadataRequest) (*husiv1.GetClientMetadataResponse, error) {
	s.access.Lock()
	defer s.access.Unlock()
	return &husiv1.GetClientMetadataResponse{
		ClientMetadata: cloneClientMetadata(s.metadata),
	}, nil
}

func (s *daemonDaemonService) SetStartAtBoot(_ context.Context, req *husiv1.SetStartAtBootRequest) (*husiv1.SetStartAtBootResponse, error) {
	if req == nil {
		return nil, status.Error(codes.InvalidArgument, "missing set start at boot request")
	}
	s.access.Lock()
	defer s.access.Unlock()
	if err := SetStartAtBoot(s.workingDir, req.GetEnabled()); err != nil {
		return nil, status.Error(codes.Internal, err.Error())
	}
	if !req.GetEnabled() {
		s.bootRestorePending = false
	}
	return &husiv1.SetStartAtBootResponse{}, nil
}

func (s *daemonDaemonService) SetSystemProxy(_ context.Context, req *husiv1.SetSystemProxyRequest) (*husiv1.SetSystemProxyResponse, error) {
	if !supportsDaemonSystemProxy() {
		return nil, status.Error(codes.Unimplemented, "daemon system proxy is not supported on this platform")
	}
	if err := validateSystemProxyRequest(req); err != nil {
		return nil, status.Error(codes.InvalidArgument, err.Error())
	}
	s.proxyAccess.Lock()
	defer s.proxyAccess.Unlock()
	if err := applySystemProxy(req); err != nil {
		return nil, status.Error(codes.Internal, err.Error())
	}
	return &husiv1.SetSystemProxyResponse{}, nil
}

func (s *daemonDaemonService) attemptBootRestore(ctx context.Context, sessionReady bool) {
	s.access.Lock()
	defer s.access.Unlock()

	if !s.bootRestorePending || ctx.Err() != nil {
		return
	}
	s.bootRestorePending = false
	if !StartAtBoot(s.workingDir) || !WasRunning(s.workingDir) {
		return
	}
	snapshot, err := LoadSnapshot(s.workingDir)
	if err != nil {
		log.Warn("load snapshot for boot restore: ", err)
		return
	}
	if snapshot == nil || snapshot.Config == "" {
		log.Warn("was_running set but no usable snapshot found")
		return
	}
	if len(snapshot.Plugins) > 0 && !sessionReady {
		s.bootRestorePending = true
		log.Info("waiting for the owner's Windows session to restore plugins")
		return
	}
	log.Info("restoring service from snapshot")
	if err := s.restoreLocked(ctx, snapshot); err != nil {
		log.Error("boot restore failed: ", err)
	}
}

func (s *daemonDaemonService) restoreLocked(ctx context.Context, snapshot *Snapshot) error {
	if err := s.stopLocked(false); err != nil {
		return err
	}
	s.refreshPluginCredentialLocked()

	applyRootCertificates(snapshot.Options)
	if err := s.plugins.StartAll(snapshot.Plugins); err != nil {
		// The session can end between the WTS scan and starting a plugin.
		s.bootRestorePending = isSessionUnavailable(err)
		return E.Cause(err, "restore plugins")
	}
	if err := startServiceWithOptions(ctx, s.host, snapshot.Config, snapshot.Options, s.handleTunnelLost); err != nil {
		_ = s.plugins.Close()
		s.plugins = s.newPluginPool()
		return E.Cause(err, "restore service")
	}
	s.metadata = cloneClientMetadata(snapshot.ClientMetadata)
	return nil
}

// stopLocked stops plugins and the box instance.
// clearPersistence also clears was_running and the snapshot when true.
func (s *daemonDaemonService) stopLocked(clearPersistence bool) error {
	s.bootRestorePending = false
	var errs []error
	if s.plugins != nil {
		if err := s.plugins.Close(); err != nil {
			errs = append(errs, E.Cause(err, "stop plugins"))
		}
	}
	closeProcessCredential(s.lastCredentialAttr)
	s.lastCredentialAttr = nil

	s.plugins = s.newPluginPool()

	if s.host != nil {
		if err := s.host.CloseService(C.FatalStopTimeout); err != nil {
			errs = append(errs, E.Cause(err, "stop service"))
		}
	}
	s.metadata = nil
	if clearPersistence {
		if err := SetWasRunning(s.workingDir, false); err != nil {
			errs = append(errs, err)
		}
		if err := ClearSnapshot(s.workingDir); err != nil {
			errs = append(errs, err)
		}
	}
	return E.Errors(errs...)
}

func (s *daemonDaemonService) refreshPluginCredentialLocked() {
	closeProcessCredential(s.lastCredentialAttr)
	s.lastCredentialAttr = nil
	// Pre-acquire Windows token so StartAll does not open it per-plugin; the
	// ProcessCredentialFunc still builds SysProcAttr each Start call.
}

func (s *daemonDaemonService) handlePluginFatal(err error) {
	log.Error("plugin fatal, stopping service: ", err)
	s.access.Lock()
	defer s.access.Unlock()
	if stopErr := s.stopLocked(true); stopErr != nil {
		log.Warn("stop after plugin fatal: ", stopErr)
	}
}

func clonePluginSpecs(src []*husiv1.PluginProcessSpec) []*husiv1.PluginProcessSpec {
	if len(src) == 0 {
		return nil
	}
	out := make([]*husiv1.PluginProcessSpec, 0, len(src))
	for _, spec := range src {
		if spec == nil {
			continue
		}
		cloned := &husiv1.PluginProcessSpec{
			Name:    spec.GetName(),
			Command: append([]string(nil), spec.GetCommand()...),
		}
		if env := spec.GetEnvironment(); len(env) > 0 {
			cloned.Environment = make(map[string]string, len(env))
			maps.Copy(cloned.Environment, env)
		}
		if files := spec.GetFiles(); len(files) > 0 {
			cloned.Files = make([]*husiv1.PluginFile, 0, len(files))
			for _, f := range files {
				if f == nil {
					continue
				}
				cloned.Files = append(cloned.Files, &husiv1.PluginFile{
					Name:    f.GetName(),
					Content: append([]byte(nil), f.GetContent()...),
				})
			}
		}
		out = append(out, cloned)
	}
	return out
}

func (s *daemonDaemonService) handleTunnelLost(platform adapter.PlatformInterface) {
	s.access.Lock()
	defer s.access.Unlock()
	if s.host.UsesPlatform(platform) {
		log.Warn("NetworkManager connection lost, stopping service")
		if err := s.stopLocked(true); err != nil {
			log.Warn("stop after interface loss: ", err)
		}
	}
}
