//go:build !android

package libcore

import "github.com/xchacha20-poly1305/husi/libcore/v2/coresvc"

func NewService(version string) *Service {
	return &Service{
		version: version,
	}
}

type AppHandler = coresvc.AppHandler

// SetAppHandler registers the desktop AppService handler. Call before Start.
func (s *Service) SetAppHandler(handler AppHandler) {
	s.access.Lock()
	defer s.access.Unlock()
	s.appHandler = handler
	if s.host != nil {
		s.host.SetAppHandler(handler)
	}
}
