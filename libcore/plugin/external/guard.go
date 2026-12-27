package external

import (
	"bytes"
	"context"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"

	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

const (
	readyTimeout  = 3 * time.Second
	probeTimeout  = 250 * time.Millisecond
	probeInterval = 25 * time.Millisecond
)

type guard struct {
	ctx             context.Context
	cancel          context.CancelFunc
	done            chan struct{}
	dir, name, addr string
	command, env    []string
	attr            *syscall.SysProcAttr
	runtime         *Runtime
	close           func() error
	readyOnce       sync.Once
	readyErr        error
}

func startGuard(r *Runtime, o pluginoption.PluginOutboundOptions, port, relayPort uint16) (*guard, error) {
	g := &guard{
		name:    o.Name,
		runtime: r,
		done:    make(chan struct{}),
	}
	var err error
	if r.host.Credential != nil {
		g.attr, err = r.host.Credential()
		if err != nil {
			return nil, err
		}
	}
	g.ctx, g.cancel = context.WithCancel(context.Background())
	g.close = sync.OnceValue(func() error {
		g.cancel()
		<-g.done
		if r.host.Release != nil {
			r.host.Release(g.attr)
		}
		return os.RemoveAll(g.dir)
	})
	err = g.prepare(o, port, relayPort)
	if err != nil {
		close(g.done)
		_ = g.close()
		return nil, err
	}
	cmd, err := g.start()
	if err != nil {
		close(g.done)
		_ = g.close()
		return nil, err
	}
	go g.supervise(cmd)
	return g, nil
}

func (g *guard) prepare(o pluginoption.PluginOutboundOptions, port, relayPort uint16) error {
	parent := g.runtime.host.Dir
	if parent == "" {
		return E.New("missing plugin directory")
	}
	// A dropped Unix child cannot traverse the privileged daemon's state directory.
	if g.attr != nil {
		parent = os.TempDir()
	}
	parent, err := filepath.Abs(parent)
	if err != nil {
		return err
	}
	err = os.MkdirAll(parent, 0o700)
	if err != nil {
		return err
	}
	g.dir, err = os.MkdirTemp(parent, "plugin-")
	if err != nil {
		return err
	}
	r := g.runtime
	values := placeholders(o, r.PluginRuntime, port, relayPort)
	g.addr = values["{{listen_addr}}"]
	write := func(name, content string) error {
		if !filepath.IsLocal(name) {
			return E.New("invalid plugin file name")
		}
		path := filepath.Join(g.dir, name)
		if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
			return err
		}
		values["${file:"+name+"}"] = filepath.ToSlash(path)
		return assignOwner(path, g.attr)
	}
	if o.Files != nil {
		for _, entry := range o.Files.Entries() {
			err := write(entry.Key, entry.Value)
			if err != nil {
				return err
			}
		}
	}
	content := expand(o.Config, values)
	if strings.TrimSpace(content) != "" {
		err := write(o.ConfigName, content)
		if err != nil {
			return err
		}
		values["{{config}}"] = values["${file:"+o.ConfigName+"}"]
	} else {
		values["{{config}}"] = ""
	}
	if err := assignOwner(g.dir, g.attr); err != nil {
		return err
	}
	g.command = []string{o.Command[0]}
	for _, arg := range o.Command[1:] {
		g.command = append(g.command, expand(arg, values))
	}
	g.env = os.Environ()
	if r.GetCaPath() != "" {
		g.env = append(g.env, "SSL_CERT_FILE="+r.GetCaPath(), "SSL_CERT_DIR=/not_exists")
	}
	if o.Environment != nil {
		for _, entry := range o.Environment.Entries() {
			g.env = append(g.env, entry.Key+"="+expand(entry.Value, values))
		}
	}
	return nil
}

func (g *guard) Write(p []byte) (int, error) {
	log.Debug("[", g.name, "] ", string(bytes.TrimSpace(p)))
	return len(p), nil
}

func (g *guard) start() (*exec.Cmd, error) {
	cmd := exec.CommandContext(g.ctx, g.command[0], g.command[1:]...)
	cmd.Dir, cmd.Env, cmd.SysProcAttr = g.dir, g.env, g.attr
	cmd.Stdout, cmd.Stderr = g, g
	cmd.Cancel = func() error {
		return signalTerminate(cmd.Process)
	}
	cmd.WaitDelay = time.Second
	if err := cmd.Start(); err != nil {
		return nil, E.Cause(err, "start plugin ", g.name)
	}
	return cmd, nil
}

func (g *guard) supervise(cmd *exec.Cmd) {
	defer close(g.done)
	defer g.cancel()
	for {
		start := time.Now()
		_ = cmd.Wait()
		if g.ctx.Err() != nil {
			return
		}
		var err error
		if time.Since(start) < time.Second {
			err = E.New(g.name, " exited too quickly, code ", cmd.ProcessState.ExitCode())
		} else {
			log.Warn("restarting plugin ", g.name)
			cmd, err = g.start()
		}
		if err != nil {
			if g.ctx.Err() == nil && g.runtime.fatal != nil {
				go g.runtime.fatal(err)
			}
			return
		}
	}
}

func (g *guard) waitReady(ctx context.Context) error {
	if err := ctx.Err(); err != nil {
		return err
	}
	g.readyOnce.Do(func() {
		waitCtx, cancel := context.WithTimeout(g.ctx, readyTimeout)
		defer cancel()
		dialer := &net.Dialer{Timeout: probeTimeout}
		for {
			conn, err := dialer.DialContext(waitCtx, "tcp4", g.addr)
			if err == nil {
				_ = conn.Close()
				return
			}
			if waitCtx.Err() != nil {
				g.readyErr = waitCtx.Err()
				return
			}
			select {
			case <-waitCtx.Done():
				g.readyErr = waitCtx.Err()
				return
			case <-time.After(probeInterval):
			}
		}
	})
	if g.readyErr != nil {
		return g.readyErr
	}
	return ctx.Err()
}
