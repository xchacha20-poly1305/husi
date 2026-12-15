package daemonhost

import (
	"sync"

	"github.com/sagernet/sing-box/log"

	husiv1 "github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

type OwnerStore struct {
	access     sync.RWMutex
	owner      *PeerIdentity
	registry   *PeerRegistry
	workingDir string
}

func NewOwnerStore(registry *PeerRegistry, workingDir string) *OwnerStore {
	return &OwnerStore{registry: registry, workingDir: workingDir}
}

// Keep the file replacement under the same lock as the in-memory update.
// Otherwise an earlier session refresh can finish writing after a takeover.
func (o *OwnerStore) saveLocked(identity PeerIdentity) error {
	if err := SaveOwnerState(o.workingDir, identity); err != nil {
		return status.Errorf(codes.Internal, "save owner state: %v", err)
	}
	o.owner = &identity
	return nil
}

func (o *OwnerStore) Claim(identity PeerIdentity) error {
	o.access.Lock()
	defer o.access.Unlock()
	if o.owner != nil && !o.owner.Equal(identity) {
		return status.Error(codes.Aborted, "the service was claimed by another user")
	}
	return o.saveLocked(identity)
}

func (o *OwnerStore) TakeOver(identity PeerIdentity) error {
	o.access.Lock()
	err := o.saveLocked(identity)
	registry := o.registry
	o.access.Unlock()
	if err != nil {
		return err
	}
	if registry != nil {
		registry.DisconnectExcept(identity)
	}
	return nil
}

func (o *OwnerStore) IsOwner(identity PeerIdentity) bool {
	o.access.RLock()
	defer o.access.RUnlock()
	return o.owner != nil && o.owner.Equal(identity)
}

// RefreshSession updates the stored Windows session ID when the current owner
// reconnects from a new session (for example after RDP or re-login).
// Returns true if the stored session ID changed.
func (o *OwnerStore) RefreshSession(identity PeerIdentity) bool {
	if identity.SessionID == 0 {
		return false
	}
	o.access.RLock()
	needsUpdate := o.owner != nil && o.owner.Equal(identity) && o.owner.SessionID != identity.SessionID
	o.access.RUnlock()
	if !needsUpdate {
		return false
	}
	o.access.Lock()
	defer o.access.Unlock()
	if o.owner == nil || !o.owner.Equal(identity) || o.owner.SessionID == identity.SessionID {
		return false
	}
	updated := *o.owner
	updated.SessionID = identity.SessionID
	if identity.Username != "" {
		updated.Username = identity.Username
	}
	if err := o.saveLocked(updated); err != nil {
		log.Warn("refresh owner session: ", err)
		return false
	}
	return true
}

func (o *OwnerStore) HasOwner() bool {
	o.access.RLock()
	defer o.access.RUnlock()
	return o.owner != nil
}

func (o *OwnerStore) Owner() *PeerIdentity {
	o.access.RLock()
	defer o.access.RUnlock()
	if o.owner == nil {
		return nil
	}
	cloned := *o.owner
	return &cloned
}

func (o *OwnerStore) SetOwner(identity PeerIdentity) {
	o.access.Lock()
	defer o.access.Unlock()
	cloned := identity
	o.owner = &cloned
}

func (o *OwnerStore) Clear() {
	o.access.Lock()
	defer o.access.Unlock()
	o.owner = nil
}

func (o *OwnerStore) OwnershipInfo(caller *PeerIdentity) *husiv1.Ownership {
	o.access.RLock()
	defer o.access.RUnlock()
	if o.owner == nil {
		return &husiv1.Ownership{}
	}
	info := &husiv1.Ownership{
		Claimed:   true,
		OwnerId:   o.owner.ID(),
		OwnerName: o.owner.Username,
	}
	if caller != nil && o.owner.Equal(*caller) {
		info.OwnedByCaller = true
	}
	return info
}
