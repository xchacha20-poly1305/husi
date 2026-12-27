//go:build unix

package daemonhost

import (
	"os"
	"testing"
	"time"

	E "github.com/sagernet/sing/common/exceptions"

	"github.com/stretchr/testify/require"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
)

func TestSessionPluginReloadAndRollback(t *testing.T) {
	dir := t.TempDir()
	svc := &sessionDaemonService{host: newTestDaemonService(t).host, workingDir: dir}
	checkClean := func() {
		entries, err := os.ReadDir(dir)
		require.NoError(t, err)
		require.Empty(t, entries)
	}
	const sleeper = `{"type":"plugin","tag":"a","name":"sleeper","command":["/bin/sleep","60"]}`
	request := func() *husiv1.StartServiceRequest {
		return &husiv1.StartServiceRequest{Config: `{"outbounds":[` + sleeper + `]}`, PluginRuntime: &husiv1.PluginRuntime{}}
	}
	_, err := svc.StartService(t.Context(), request())
	require.NoError(t, err)
	previous := svc.plugins
	_, err = svc.StartService(t.Context(), request())
	require.NoError(t, err)
	svc.handlePluginFatal(previous, E.New("late failure"))
	require.True(t, svc.host.HasInstance())
	_, err = svc.StopService(t.Context(), &husiv1.StopServiceRequest{})
	require.NoError(t, err)
	checkClean()
	for _, executable := range []string{"/missing-husi-plugin", "/bin/false"} {
		req := request()
		req.Config = `{"outbounds":[` + sleeper + `,{"type":"plugin","tag":"b","name":"failure","command":["` + executable + `"]}]}`
		_, err = svc.StartService(t.Context(), req)
		if executable == "/bin/false" {
			require.NoError(t, err)
			require.Eventually(t, func() bool {
				svc.access.Lock()
				defer svc.access.Unlock()
				return svc.plugins == nil
			}, 4*time.Second, 20*time.Millisecond)
		} else {
			require.Error(t, err)
		}
		require.False(t, svc.host.HasInstance())
		checkClean()
	}
}
