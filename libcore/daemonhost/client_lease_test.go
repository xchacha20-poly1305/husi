package daemonhost

import (
	"runtime"
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
	"github.com/xchacha20-poly1305/husi/libcore/v2/coresvc"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
)

const testConfig = `{
  "log": {"level": "warn"},
  "outbounds": [{"type": "direct", "tag": "direct"}]
}`

func newTestDaemonService(t *testing.T) *daemonDaemonService {
	t.Helper()
	// The instance may write cache.db into the process working directory.
	t.Chdir(t.TempDir())

	dir := t.TempDir()
	svc := newDaemonDaemonService(dir, t.TempDir(), "test", NewOwnerStore(NewPeerRegistry(), dir))
	svc.clientGrace = 50 * time.Millisecond

	hostCtx := sessionBaseContext(t.Context())
	host, err := coresvc.NewHost(coresvc.HostOptions{
		Context:     hostCtx,
		Version:     "test",
		LogMaxLines: 100,
	})
	require.NoError(t, err)
	t.Cleanup(func() { _ = host.Close() })
	svc.host = host
	return svc
}

func newRunningDaemonService(t *testing.T) *daemonDaemonService {
	t.Helper()
	svc := newTestDaemonService(t)
	require.NoError(t, svc.host.StartOrReload(t.Context(), testConfig))
	require.True(t, svc.host.HasInstance())
	return svc
}

func TestServiceStopsWhenTheLastClientDetaches(t *testing.T) {
	svc := newRunningDaemonService(t)
	require.NoError(t, SaveSnapshot(svc.workingDir, &Snapshot{Config: testConfig}))
	require.NoError(t, SetWasRunning(svc.workingDir, true))

	svc.clientAttached()
	svc.clientAttached()
	svc.clientDetached()

	time.Sleep(2 * svc.clientGrace)
	require.True(t, svc.host.HasInstance(), "a remaining client keeps the service running")

	svc.clientDetached()
	require.Eventually(t, func() bool {
		return !svc.host.HasInstance()
	}, 5*time.Second, 10*time.Millisecond)

	// Nobody asked for the service to end, so the boot restore keeps its input.
	require.True(t, WasRunning(svc.workingDir))
	snapshot, err := LoadSnapshot(svc.workingDir)
	require.NoError(t, err)
	require.NotNil(t, snapshot)
}

func TestClientReturningWithinGraceKeepsTheService(t *testing.T) {
	svc := newRunningDaemonService(t)

	svc.clientAttached()
	svc.clientDetached()
	svc.clientAttached()

	time.Sleep(4 * svc.clientGrace)
	require.True(t, svc.host.HasInstance(), "a client that came back keeps the service running")
}

func TestTakeOverStopsPreviousServiceAndClearsState(t *testing.T) {
	service := newRunningDaemonService(t)
	alice := PeerIdentity{UID: 1000, Username: "alice"}
	bob := PeerIdentity{UID: 1001, Username: "bob"}

	require.NoError(t, service.owner.Claim(alice))
	require.NoError(t, SaveSnapshot(service.workingDir, &Snapshot{Config: testConfig}))
	require.NoError(t, SetWasRunning(service.workingDir, true))
	service.metadata = &husiv1.ClientMetadata{ProfileId: 7, ProfileName: "alice-profile"}

	ctxBob := ContextWithPeerIdentity(t.Context(), bob)
	_, err := service.TakeOverService(ctxBob, &husiv1.TakeOverServiceRequest{})
	require.NoError(t, err)

	assert.False(t, service.host.HasInstance(), "previous owner's service must stop on takeover")
	assert.False(t, WasRunning(service.workingDir), "was_running marker must be cleared on takeover")

	snapshot, err := LoadSnapshot(service.workingDir)
	require.NoError(t, err)
	assert.Nil(t, snapshot, "previous owner's snapshot must be cleared on takeover")

	metaResp, err := service.GetClientMetadata(ctxBob, &husiv1.GetClientMetadataRequest{})
	require.NoError(t, err)
	assert.Nil(t, metaResp.GetClientMetadata(), "previous owner's metadata must be cleared on takeover")

	assert.True(t, service.owner.IsOwner(bob), "bob should own the service after takeover")
	savedOwner, err := LoadOwnerState(service.workingDir)
	require.NoError(t, err)
	require.NotNil(t, savedOwner)
	assert.True(t, savedOwner.Equal(bob))
}

func TestRepeatedTakeOverKeepsRunningService(t *testing.T) {
	service := newRunningDaemonService(t)
	alice := PeerIdentity{SID: "S-1-5-21-1", SessionID: 1}
	require.NoError(t, service.owner.Claim(alice))
	require.NoError(t, SaveSnapshot(service.workingDir, &Snapshot{Config: testConfig}))
	require.NoError(t, SetWasRunning(service.workingDir, true))

	alice.SessionID = 4
	ctx := ContextWithPeerIdentity(t.Context(), alice)
	_, err := service.TakeOverService(ctx, &husiv1.TakeOverServiceRequest{})
	require.NoError(t, err)
	require.True(t, service.host.HasInstance())
	require.True(t, WasRunning(service.workingDir))
	snapshot, err := LoadSnapshot(service.workingDir)
	require.NoError(t, err)
	require.NotNil(t, snapshot)
	assert.Equal(t, testConfig, snapshot.Config)
}

func TestPendingBootRestore(t *testing.T) {
	for _, action := range []string{"login", "stop", "takeover", "disable", "manual start", "no plugins"} {
		t.Run(action, func(t *testing.T) {
			service := newTestDaemonService(t)
			alice := PeerIdentity{SID: "S-1-5-21-1", SessionID: 1}
			ctx := ContextWithPeerIdentity(t.Context(), alice)
			require.NoError(t, service.owner.Claim(alice))
			snapshot := &Snapshot{Config: testConfig, ClientMetadata: &husiv1.ClientMetadata{ProfileId: 7}}
			if action != "no plugins" {
				snapshot.Config = `{"outbounds":[{"type":"plugin","name":"sleeper","tag":"p","command":["/bin/sleep","60"]}]}`
				snapshot.PluginRuntime = &husiv1.PluginRuntime{}
			}
			require.NoError(t, SaveSnapshot(service.workingDir, snapshot))
			require.NoError(t, SetStartAtBoot(service.workingDir, true))
			require.NoError(t, SetWasRunning(service.workingDir, true))
			service.attemptBootRestore(ctx, false)
			if action == "no plugins" {
				require.True(t, service.host.HasInstance())
				return
			}
			require.False(t, service.host.HasInstance())
			require.True(t, service.bootRestorePending)

			switch action {
			case "login":
				if runtime.GOOS == "windows" {
					t.Skip("the test plugin uses /bin/sleep")
				}
				service.attemptBootRestore(ctx, true)
				require.True(t, service.host.HasInstance())
				require.EqualValues(t, 7, service.metadata.GetProfileId())
				instance := service.host.Started().Instance()
				service.attemptBootRestore(ctx, true)
				require.Same(t, instance, service.host.Started().Instance())
				return
			case "stop":
				_, err := service.StopService(ctx, &husiv1.StopServiceRequest{})
				require.NoError(t, err)
			case "takeover":
				bob := PeerIdentity{SID: "S-1-5-21-2", SessionID: 2}
				_, err := service.TakeOverService(ContextWithPeerIdentity(ctx, bob), &husiv1.TakeOverServiceRequest{})
				require.NoError(t, err)
			case "disable":
				_, err := service.SetStartAtBoot(ctx, &husiv1.SetStartAtBootRequest{Enabled: false})
				require.NoError(t, err)
				_, err = service.SetStartAtBoot(ctx, &husiv1.SetStartAtBootRequest{Enabled: true})
				require.NoError(t, err)
			case "manual start":
				_, err := service.StartService(ctx, &husiv1.StartServiceRequest{Config: testConfig})
				require.NoError(t, err)
				instance := service.host.Started().Instance()
				service.attemptBootRestore(ctx, true)
				require.Same(t, instance, service.host.Started().Instance())
				return
			}
			require.False(t, service.bootRestorePending)
			service.attemptBootRestore(ctx, true)
			require.False(t, service.host.HasInstance())
		})
	}
}
