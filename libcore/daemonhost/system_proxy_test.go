package daemonhost

import (
	"testing"

	"github.com/stretchr/testify/require"
	husiv1 "github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

func TestValidateSystemProxyRequest(t *testing.T) {
	t.Parallel()

	require.Error(t, validateSystemProxyRequest(nil))
	require.NoError(t, validateSystemProxyRequest(&husiv1.SetSystemProxyRequest{ApplyPending: true}))

	valid := &husiv1.SetSystemProxyRequest{
		Services: []*husiv1.SystemProxyServiceUpdate{
			{
				ServiceId: "service-1",
				Http:      &husiv1.SystemProxyEndpoint{Enabled: true, Host: "127.0.0.1", Port: 2080},
				Https:     &husiv1.SystemProxyEndpoint{Enabled: true, Host: "127.0.0.1", Port: 2080},
				Socks:     &husiv1.SystemProxyEndpoint{Enabled: false},
			},
		},
	}
	require.NoError(t, validateSystemProxyRequest(valid))

	cases := []struct {
		name string
		req  *husiv1.SetSystemProxyRequest
	}{
		{
			name: "nil service entry",
			req: &husiv1.SetSystemProxyRequest{
				Services: []*husiv1.SystemProxyServiceUpdate{nil},
			},
		},
		{
			name: "missing service id",
			req: &husiv1.SetSystemProxyRequest{
				Services: []*husiv1.SystemProxyServiceUpdate{{}},
			},
		},
		{
			name: "enabled http missing host",
			req: &husiv1.SetSystemProxyRequest{
				Services: []*husiv1.SystemProxyServiceUpdate{
					{
						ServiceId: "service-1",
						Http:      &husiv1.SystemProxyEndpoint{Enabled: true, Port: 2080},
					},
				},
			},
		},
		{
			name: "enabled https zero port",
			req: &husiv1.SetSystemProxyRequest{
				Services: []*husiv1.SystemProxyServiceUpdate{
					{
						ServiceId: "service-1",
						Https:     &husiv1.SystemProxyEndpoint{Enabled: true, Host: "127.0.0.1", Port: 0},
					},
				},
			},
		},
		{
			name: "enabled socks port out of range",
			req: &husiv1.SetSystemProxyRequest{
				Services: []*husiv1.SystemProxyServiceUpdate{
					{
						ServiceId: "service-1",
						Socks:     &husiv1.SystemProxyEndpoint{Enabled: true, Host: "127.0.0.1", Port: 65536},
					},
				},
			},
		},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			t.Parallel()
			require.Error(t, validateSystemProxyRequest(tc.req))
		})
	}
}

func TestSessionSetSystemProxyUnimplemented(t *testing.T) {
	t.Parallel()

	service := &sessionDaemonService{}
	_, err := service.SetSystemProxy(t.Context(), &husiv1.SetSystemProxyRequest{})
	require.Equal(t, codes.Unimplemented, status.Code(err))
}
