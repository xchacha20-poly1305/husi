package external

import (
	"encoding/json"
	"io"
	"net"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/stretchr/testify/require"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
	"google.golang.org/protobuf/proto"
)

// Opt in only with a trusted directory of local binaries and requests emitted
// by ConfigBuilderTest. All children must be run in an isolated network.
func TestKotlinPluginRequests(t *testing.T) {
	dir := os.Getenv("HUSI_PLUGIN_FIXTURES")
	if dir == "" {
		t.Skip("set HUSI_PLUGIN_FIXTURES for plugin binary interoperability")
	}
	for _, name := range []string{"mieru", "naive", "hysteria", "juicity", "shadowquic"} {
		t.Run(name, func(t *testing.T) {
			data, err := os.ReadFile(filepath.Join(dir, name+".pb"))
			require.NoError(t, err)
			var req husiv1.StartServiceRequest
			require.NoError(t, proto.Unmarshal(data, &req))
			fatal := make(chan error, 1)
			runtime := NewRuntime(req.PluginRuntime, Host{Dir: t.TempDir()}, func(err error) {
				fatal <- err
			})
			var root struct {
				Outbounds []struct {
					Type string
					Tag  string
					pluginoption.PluginOutboundOptions
				}
			}
			require.NoError(t, json.Unmarshal([]byte(req.Config), &root))
			for _, outbound := range root.Outbounds {
				if outbound.Type != "plugin" {
					continue
				}
				require.Equal(t, filepath.Join(dir, name), outbound.Command[0])
				port, err := runtime.port()
				require.NoError(t, err)
				g, err := startGuard(runtime, outbound.PluginOutboundOptions, port, 0)
				require.NoError(t, err)
				defer g.close()
				if err := g.waitReady(t.Context()); err != nil {
					select {
					case failure := <-fatal:
						t.Fatal(failure)
					default:
						t.Fatal(err)
					}
				}
				conn, err := net.DialTimeout("tcp4", g.addr, time.Second)
				require.NoError(t, err)
				defer conn.Close()
				require.NoError(t, conn.SetDeadline(time.Now().Add(3*time.Second)))
				_, err = conn.Write([]byte{5, 1, 0})
				require.NoError(t, err)
				var answer [2]byte
				_, err = io.ReadFull(conn, answer[:])
				require.NoError(t, err)
				require.Equal(t, [2]byte{5, 0}, answer)
				return
			}
			t.Fatal("no plugin in generated config")
		})
	}
}
