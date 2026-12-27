package libcore

import (
	"sync"

	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing/common"

	"github.com/xchacha20-poly1305/husi/libcore/v2/coresvc"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/external"
)

type Service struct {
	access             sync.RWMutex
	version            string
	platformInterface  PlatformInterface
	appHandler         coresvc.AppHandler
	host               *coresvc.Host
	plugins            *external.Runtime
	pluginFatalHandler PluginFatalHandler
	pluginWorkingDir   string
}

func (s *Service) SetPluginWorkingDir(dir string) {
	s.access.Lock()
	defer s.access.Unlock()
	s.pluginWorkingDir = dir
}

func (s *Service) buildHost() (*coresvc.Host, error) {
	ctx := baseContext(s.platformInterface)
	registerPlatformInterface(ctx, s.platformInterface, false)

	application := NewApplicationService(s.platformInterface, func() external.Host {
		s.access.RLock()
		defer s.access.RUnlock()
		return external.Host{Dir: s.pluginWorkingDir}
	})
	opts := coresvc.HostOptions{
		Context:          ctx,
		Version:          s.version,
		LogMaxLines:      currentLogMaxLines(),
		AppHandler:       s.appHandler,
		Services:         []coresvc.ServiceRegistrar{application},
		FileLogSink:      fileLogSink(),
		OOMKillerEnabled: true,
		OnStuck:          s.hostStuck,
	}
	return coresvc.NewHost(opts)
}

func (s *Service) Start() error {
	s.access.Lock()
	defer s.access.Unlock()
	if s.host != nil {
		return nil
	}
	host, err := s.buildHost()
	if err != nil {
		return err
	}
	if err = host.Start(apiPath("")); err != nil {
		_ = host.Close()
		return err
	}
	s.host = host
	return nil
}

func (s *Service) Close() error {
	s.access.Lock()
	defer s.access.Unlock()
	s.plugins = nil
	return common.Close(
		common.PtrOrNil(s.host),
	)
}

func (s *Service) StopService() error {
	s.access.Lock()
	s.plugins = nil
	host := s.host
	s.access.Unlock()
	if host == nil || !host.HasInstance() {
		return nil
	}
	return host.CloseService(C.StopTimeout)
}

func (s *Service) HasInstance() bool {
	s.access.RLock()
	defer s.access.RUnlock()
	if s.host == nil {
		return false
	}
	return s.host.HasInstance()
}

func apiPath(basePath string) string {
	if basePath == "" {
		basePath = internalAssetsPath
	}
	return coresvc.SocketPath(basePath)
}
