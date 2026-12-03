package caseinsensitive

import (
	"hash/maphash"
	"strings"
)

var _ maphash.Hasher[string] = hasher{}

type hasher struct{}

func Hasher() maphash.Hasher[string] {
	return hasher{}
}

func (c hasher) Hash(hash *maphash.Hash, value string) {
	_, _ = hash.WriteString(strings.ToLower(value))
}

func (c hasher) Equal(x, y string) bool {
	// Keep equality consistent with Hash.
	// strings.EqualFold uses simple fold fast path. do not use it.
	return strings.ToLower(x) == strings.ToLower(y) //nolint:staticcheck
}
