package daemonhost

import (
	"syscall"

	"github.com/xchacha20-poly1305/husi/libcore/v2"
	"github.com/xchacha20-poly1305/husi/libcore/v2/coresvc"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/external"
	"google.golang.org/grpc"
	"google.golang.org/grpc/health"
)

func newApplicationService(workingDir string, credential func() (*syscall.SysProcAttr, error)) coresvc.ServiceRegistrar {
	return libcore.NewApplicationService(nil, func() external.Host {
		return external.Host{
			Dir:        workingDir,
			Credential: credential,
			Release:    closeProcessCredential,
		}
	})
}

func registerDaemonService(server *grpc.Server, healthServer *health.Server, svc husiv1.DaemonServiceServer) {
	husiv1.RegisterDaemonServiceServer(server, svc)
	coresvc.ServingStatus(healthServer, husiv1.DaemonService_ServiceDesc.ServiceName)
}

func (s *sessionDaemonService) RegisterServices(server *grpc.Server, healthServer *health.Server) {
	registerDaemonService(server, healthServer, s)
}

func (s *daemonDaemonService) RegisterServices(server *grpc.Server, healthServer *health.Server) {
	registerDaemonService(server, healthServer, s)
}
