package daemonhost

import (
	"sync"
	"testing"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
)

func TestOwnerStoreClaimAndTakeOver(t *testing.T) {
	store := NewOwnerStore(nil, t.TempDir())
	alice := PeerIdentity{UID: 1000, Username: "alice"}
	bob := PeerIdentity{UID: 1001, Username: "bob"}

	require.False(t, store.HasOwner(), "expected unclaimed store")
	require.NoError(t, store.Claim(alice))
	assert.True(t, store.IsOwner(alice), "alice should be owner")
	assert.False(t, store.IsOwner(bob), "bob should not be owner")
	require.Error(t, store.Claim(bob), "Claim bob should fail while alice owns")

	// Re-claim by same user refreshes metadata.
	alice2 := PeerIdentity{UID: 1000, Username: "alice", PID: 42}
	require.NoError(t, store.Claim(alice2))
	assert.Equal(t, int32(42), store.Owner().PID)

	require.NoError(t, store.TakeOver(bob))
	assert.True(t, store.IsOwner(bob), "bob should own after takeover")
	info := store.OwnershipInfo(&bob)
	assert.True(t, info.GetClaimed())
	assert.True(t, info.GetOwnedByCaller())
	assert.Equal(t, "1001", info.GetOwnerId())
	infoAlice := store.OwnershipInfo(&alice)
	assert.False(t, infoAlice.GetOwnedByCaller(), "alice should not own by caller after takeover")
}

func TestOwnerStoreWindowsSID(t *testing.T) {
	store := NewOwnerStore(nil, t.TempDir())
	a := PeerIdentity{SID: "S-1-5-21-1", Username: "alice"}
	b := PeerIdentity{SID: "S-1-5-21-2", Username: "bob"}
	require.NoError(t, store.Claim(a))
	assert.True(t, store.IsOwner(PeerIdentity{SID: "s-1-5-21-1"}), "SID comparison should be case-insensitive")
	assert.False(t, store.IsOwner(b), "different SID should not match")
}

func TestPeerIdentityEqual(t *testing.T) {
	a := PeerIdentity{UID: 1}
	b := PeerIdentity{UID: 1}
	c := PeerIdentity{UID: 2}
	assert.True(t, a.Equal(b), "same uid")
	assert.False(t, a.Equal(c), "different uid")
	sidA := PeerIdentity{SID: "S-1"}
	sidB := PeerIdentity{SID: "s-1"}
	assert.True(t, sidA.Equal(sidB), "sid case")
}

func TestOwnerStoreRefreshSession(t *testing.T) {
	store := NewOwnerStore(nil, t.TempDir())
	alice := PeerIdentity{SID: "S-1-5-21-1", SessionID: 1, Username: "alice"}
	bob := PeerIdentity{SID: "S-1-5-21-2", SessionID: 2, Username: "bob"}

	require.NoError(t, store.Claim(alice))

	assert.False(t, store.RefreshSession(PeerIdentity{SID: "S-1-5-21-1", SessionID: 0}), "zero session id is ignored")
	assert.False(t, store.RefreshSession(PeerIdentity{SID: "S-1-5-21-1", SessionID: 1}), "same session id is a no-op")
	assert.False(t, store.RefreshSession(bob), "other user cannot refresh owner session")
	assert.Equal(t, uint32(1), store.Owner().SessionID)

	assert.True(t, store.RefreshSession(PeerIdentity{SID: "s-1-5-21-1", SessionID: 3}), "new session for same SID updates")
	assert.Equal(t, uint32(3), store.Owner().SessionID)
	assert.Equal(t, "alice", store.Owner().Username, "empty username keeps existing username")
}

func TestOwnerAuthorizerRefreshesWindowsSession(t *testing.T) {
	store := NewOwnerStore(nil, t.TempDir())
	alice := PeerIdentity{SID: "S-1-5-21-1", SessionID: 1, Username: "alice"}
	require.NoError(t, store.Claim(alice))

	authorizer := NewOwnerAuthorizer(store, false)
	alice.SessionID = 4
	ctx := ContextWithPeerIdentity(t.Context(), alice)
	require.NoError(t, authorizer.Authorize(ctx, "/husi.v1.DaemonService/StopService"))
	saved, err := LoadOwnerState(store.workingDir)
	require.NoError(t, err)
	require.Equal(t, &alice, saved)
	require.Equal(t, saved, store.Owner())
}

func TestConcurrentSessionRefreshAndTakeOver(t *testing.T) {
	store := NewOwnerStore(nil, t.TempDir())
	alice := PeerIdentity{SID: "S-1-5-21-1", SessionID: 1}
	bob := PeerIdentity{SID: "S-1-5-21-2", SessionID: 2}
	require.NoError(t, store.Claim(alice))

	var updates sync.WaitGroup
	for id := uint32(3); id < 20; id++ {
		updates.Go(func() {
			store.RefreshSession(PeerIdentity{SID: alice.SID, SessionID: id})
		})
	}
	err := store.TakeOver(bob)
	updates.Wait()
	require.NoError(t, err)
	saved, err := LoadOwnerState(store.workingDir)
	require.NoError(t, err)
	require.Equal(t, &bob, saved)
	require.Equal(t, saved, store.Owner())
}
