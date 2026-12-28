package daemonhost

import (
	"os"
	"path/filepath"
	"testing"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
)

func TestInstallCoreStopsBeforeReplacing(t *testing.T) {
	useCoreLibraries(t)
	sourceDir := t.TempDir()
	destinationDir := t.TempDir()
	source := filepath.Join(sourceDir, "husi-core")
	destination := filepath.Join(destinationDir, "bin", "husi-core")
	require.NoError(t, os.WriteFile(source, []byte("new"), 0o755))
	require.NoError(t, os.MkdirAll(filepath.Dir(destination), 0o755))
	require.NoError(t, os.WriteFile(destination, []byte("old"), 0o755))

	stopped := false
	err := installCore(source, destination, func() error {
		content, err := os.ReadFile(destination)
		require.NoError(t, err)
		assert.Equal(t, []byte("old"), content)
		stopped = true
		return nil
	})
	require.NoError(t, err)
	assert.True(t, stopped)

	content, err := os.ReadFile(destination)
	require.NoError(t, err)
	assert.Equal(t, []byte("new"), content)
}

func TestInstallCoreMissingSource(t *testing.T) {
	destination := filepath.Join(t.TempDir(), "husi-core")
	err := installCore(filepath.Join(t.TempDir(), "husi-core"), destination, nil)
	require.Error(t, err)
	_, err = os.Stat(destination)
	assert.True(t, os.IsNotExist(err))
}

func TestRemoveCore(t *testing.T) {
	useCoreLibraries(t)
	path := filepath.Join(t.TempDir(), "husi-core")
	require.NoError(t, os.WriteFile(path, []byte("binary"), 0o755))

	require.NoError(t, removeCore(path))
	_, err := os.Stat(path)
	assert.True(t, os.IsNotExist(err))
	// Removing again is not an error.
	require.NoError(t, removeCore(path))
}

func useCoreLibraries(t *testing.T, libraries ...string) {
	original := coreLibraries
	coreLibraries = libraries
	t.Cleanup(func() {
		coreLibraries = original
	})
}

func TestRequiredCoreLibraries(t *testing.T) {
	assert.Equal(t, []string{"libcronet.so"}, requiredCoreLibraries("linux", true))
	assert.Empty(t, requiredCoreLibraries("linux", false))
	assert.Equal(t, []string{"libcronet.dll", "wintun.dll"}, requiredCoreLibraries("windows", true))
	assert.Equal(t, []string{"wintun.dll"}, requiredCoreLibraries("windows", false))
	assert.Empty(t, requiredCoreLibraries("darwin", true))
	assert.Empty(t, requiredCoreLibraries("darwin", false))
}

func TestInstallAndRemoveWindowsCoreLibraries(t *testing.T) {
	libraries := []string{
		"libcronet.dll",
		"wintun.dll",
	}
	useCoreLibraries(t, libraries...)
	sourceDir := t.TempDir()
	destinationDir := filepath.Join(t.TempDir(), "bin")
	source := filepath.Join(sourceDir, "husi-core.exe")
	destination := filepath.Join(destinationDir, "husi-core.exe")
	require.NoError(t, os.WriteFile(source, []byte("binary"), 0o755))
	for _, library := range libraries {
		path := filepath.Join(sourceDir, library)
		require.NoError(t, os.WriteFile(path, []byte(library), 0o644))
	}

	require.NoError(t, installCore(source, destination, nil))
	require.FileExists(t, destination)
	for _, library := range libraries {
		content, err := os.ReadFile(filepath.Join(destinationDir, library))
		require.NoError(t, err)
		assert.Equal(t, []byte(library), content)
	}

	require.NoError(t, removeCore(destination))
	assert.NoFileExists(t, destination)
	for _, library := range libraries {
		assert.NoFileExists(t, filepath.Join(destinationDir, library))
	}
}

func TestInstallCoreMissingLibraryLeavesNoBinary(t *testing.T) {
	useCoreLibraries(t, "libcronet.so")
	source := filepath.Join(t.TempDir(), "husi-core")
	destination := filepath.Join(t.TempDir(), "husi-core")
	require.NoError(t, os.WriteFile(source, []byte("binary"), 0o755))

	require.Error(t, installCore(source, destination, nil))
	_, err := os.Stat(destination)
	assert.True(t, os.IsNotExist(err))
}
