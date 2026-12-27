package external

import (
	"context"
	"io"
	"net"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing/common/json/badjson"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/common/x/linkedhashmap"

	"github.com/stretchr/testify/require"
	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

func TestTemplates(t *testing.T) {
	options := pluginoption.PluginOutboundOptions{
		Server:     "::1",
		ServerPort: 443,
		Protect:    true,
	}
	pluginRuntime := &husiv1.PluginRuntime{
		LogLevel:    "warn",
		CacheDir:    "cache",
		ProtectPath: "sock",
		CaPath:      "ca",
		CaContent:   "a\n{{config}}",
	}
	values := placeholders(options, pluginRuntime, 1080, 7654)
	require.Equal(t, "127.0.0.1 1080 127.0.0.1:1080 127.0.0.1 7654 127.0.0.1:7654 ::1 443 sock ca a\n{{config}} a\\n{{config}} warn cache {{config}}", expand("{{listen_host}} {{listen_port}} {{listen_addr}} {{final_host}} {{final_port}} {{final_addr}} {{server_host}} {{server_port}} {{protect_path}} {{ca_path}} {{ca_content}} {{ca_content_json}} {{log_level}} {{cache_dir}} {{config}}", values))
	values["{{config}}"] = "file"
	require.Equal(t, "{{{listen_host}}} file", expand("{{{listen_host}}} {{config}}", values))
	require.Equal(t, "{{bad file {{unknown}} {{", expand("{{bad {{config}} {{unknown}} {{", values))
	require.Equal(t, "[::1]:443", placeholders(options, pluginRuntime, 1, 0)["{{final_addr}}"])
	expanded := expand(`{"socks5Port":{{listen_port}},"profiles":[{"servers":[{"portBindings":[{"port":{{final_port}}}]}]}]}`, values)
	require.JSONEq(t, `{"socks5Port":1080,"profiles":[{"servers":[{"portBindings":[{"port":7654}]}]}]}`, expanded)
}

func TestRelayTCPAndUDP(t *testing.T) {
	tcpServer, err := net.ListenTCP("tcp4", &net.TCPAddr{IP: net.IPv4(127, 0, 0, 1)})
	require.NoError(t, err)
	defer tcpServer.Close()

	tcpDone := make(chan struct{})
	go func() {
		defer close(tcpDone)
		conn, acceptErr := tcpServer.AcceptTCP()
		if acceptErr != nil {
			return
		}
		defer conn.Close()
		payload, readErr := io.ReadAll(conn)
		if readErr != nil {
			return
		}
		_, _ = conn.Write(append([]byte("echo:"), payload...))
		_ = conn.CloseWrite()
	}()

	tcpDestination := M.SocksaddrFromNet(tcpServer.Addr())
	tcpRelay, err := startRelay(t.Context(), log.NewNOPFactory().Logger(), N.SystemDialer, tcpDestination)
	require.NoError(t, err)
	defer tcpRelay.close()

	tcpClient, err := net.DialTCP("tcp4", nil, &net.TCPAddr{IP: net.IPv4(127, 0, 0, 1), Port: int(tcpRelay.port())})
	require.NoError(t, err)
	defer tcpClient.Close()
	require.NoError(t, tcpClient.SetDeadline(time.Now().Add(3*time.Second)))
	_, err = tcpClient.Write([]byte("hello"))
	require.NoError(t, err)
	require.NoError(t, tcpClient.CloseWrite())
	reply, err := io.ReadAll(tcpClient)
	require.NoError(t, err)
	require.Equal(t, "echo:hello", string(reply))
	<-tcpDone
	require.NoError(t, tcpRelay.close())

	udpServer, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1)})
	require.NoError(t, err)
	defer udpServer.Close()

	go func() {
		var buffer [1024]byte
		for {
			n, addr, readErr := udpServer.ReadFromUDP(buffer[:])
			if readErr != nil {
				return
			}
			_, _ = udpServer.WriteToUDP(append([]byte("udp:"), buffer[:n]...), addr)
		}
	}()

	udpDestination := M.SocksaddrFromNet(udpServer.LocalAddr())
	udpRelay, err := startRelay(t.Context(), log.NewNOPFactory().Logger(), N.SystemDialer, udpDestination)
	require.NoError(t, err)
	defer udpRelay.close()

	udpClient, err := net.DialUDP("udp4", nil, &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: int(udpRelay.port())})
	require.NoError(t, err)
	defer udpClient.Close()
	require.NoError(t, udpClient.SetDeadline(time.Now().Add(3*time.Second)))
	_, err = udpClient.Write([]byte("ping"))
	require.NoError(t, err)
	var response [64]byte
	n, err := udpClient.Read(response[:])
	require.NoError(t, err)
	require.Equal(t, "udp:ping", string(response[:n]))
	require.NoError(t, udpRelay.close())
}

func TestProcessLifecycle(t *testing.T) {
	for _, mode := range []string{"fatal", "restart", "close"} {
		t.Run(mode, func(t *testing.T) {
			dir := t.TempDir()
			exe, err := os.Executable()
			require.NoError(t, err)
			fatal := make(chan error, 1)
			runtime := NewRuntime(&husiv1.PluginRuntime{}, Host{Dir: dir}, func(err error) {
				fatal <- err
			})
			envs := linkedhashmap.Map[string, string]{}
			envs.Put("PLUGIN_CHILD", mode)
			envs.Put("FILE", "${file:note}")
			filesMap := linkedhashmap.Map[string, string]{}
			filesMap.Put("note", "hello")
			options := pluginoption.PluginOutboundOptions{
				Name:        "test",
				Command:     []string{exe, "-test.run=^TestProcessChild$", "--", "{{config}}"},
				ConfigName:  "test.txt",
				Config:      "{{listen_addr}}",
				Environment: &badjson.TypedMap[string, string]{Map: envs},
				Files:       &badjson.TypedMap[string, string]{Map: filesMap},
			}
			g, err := startGuard(runtime, options, 1234, 0)
			require.NoError(t, err)
			defer g.close()
			if mode == "fatal" {
				select {
				case <-fatal:
				case <-time.After(5 * time.Second):
					t.Fatal("missing fatal")
				}
			} else {
				require.Eventually(t, func() bool {
					_, err := os.Stat(filepath.Join(g.dir, "ready"))
					return err == nil
				}, 6*time.Second, 20*time.Millisecond)
				ctx, cancel := context.WithCancel(t.Context())
				cancel()
				require.Error(t, g.waitReady(ctx))
			}
			require.NoError(t, g.close())
			require.NoError(t, g.close())
			files, err := os.ReadDir(dir)
			require.NoError(t, err)
			require.Empty(t, files)
		})
	}
}

func TestProcessChild(t *testing.T) {
	mode := os.Getenv("PLUGIN_CHILD")
	if mode == "" {
		return
	}
	if mode == "fatal" {
		os.Exit(1)
	}
	data, err := os.ReadFile(os.Args[len(os.Args)-1])
	require.NoError(t, err)
	require.Equal(t, "127.0.0.1:1234", string(data))
	data, err = os.ReadFile(os.Getenv("FILE"))
	require.NoError(t, err)
	require.Equal(t, "hello", string(data))
	if mode == "restart" {
		if _, err := os.Stat("first"); os.IsNotExist(err) {
			require.NoError(t, os.WriteFile("first", nil, 0o600))
			time.Sleep(1200 * time.Millisecond)
			os.Exit(1)
		}
	}
	require.NoError(t, os.WriteFile("ready", nil, 0o600))
	time.Sleep(20 * time.Second)
}

func TestInvalidFilesRollback(t *testing.T) {
	for _, name := range []string{"../test", ".", "..", "a/b", ""} {
		dir := t.TempDir()
		runtime := NewRuntime(&husiv1.PluginRuntime{}, Host{Dir: dir}, nil)
		_, err := startGuard(
			runtime,
			pluginoption.PluginOutboundOptions{
				ConfigName: name,
				Config:     "text",
				Command:    []string{"unused"},
			},
			1234,
			0,
		)
		require.Error(t, err)
		entries, err := os.ReadDir(dir)
		require.NoError(t, err)
		require.Empty(t, entries)
	}
}
