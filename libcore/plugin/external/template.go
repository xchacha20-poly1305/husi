package external

import (
	"encoding/json"
	"net"
	"strconv"
	"strings"

	"github.com/xchacha20-poly1305/husi/libcore/v2/pb/husi/v1"
	"github.com/xchacha20-poly1305/husi/libcore/v2/plugin/pluginoption"
)

func portString(port uint16) string {
	if port == 0 {
		return ""
	}
	return strconv.Itoa(int(port))
}

func placeholders(options pluginoption.PluginOutboundOptions, pluginRuntime *husiv1.PluginRuntime, listen, relayPort uint16) map[string]string {
	host, port := options.Server, options.ServerPort
	if relayPort != 0 {
		host, port = loopback, relayPort
	}
	var addr, protect string
	if host != "" && port != 0 {
		addr = net.JoinHostPort(host, portString(port))
	}
	if options.Protect {
		protect = pluginRuntime.GetProtectPath()
	}
	ca, _ := json.Marshal(pluginRuntime.GetCaContent())
	return map[string]string{
		"{{listen_host}}":     loopback,
		"{{listen_port}}":     portString(listen),
		"{{listen_addr}}":     net.JoinHostPort(loopback, portString(listen)),
		"{{final_host}}":      host,
		"{{final_port}}":      portString(port),
		"{{final_addr}}":      addr,
		"{{server_host}}":     options.Server,
		"{{server_port}}":     portString(options.ServerPort),
		"{{protect_path}}":    protect,
		"{{log_level}}":       pluginRuntime.GetLogLevel(),
		"{{cache_dir}}":       pluginRuntime.GetCacheDir(),
		"{{ca_path}}":         pluginRuntime.GetCaPath(),
		"{{ca_content}}":      pluginRuntime.GetCaContent(),
		"{{ca_content_json}}": string(ca[1 : len(ca)-1]),
	}
}

// A single pass keeps tokens in substituted values literal, including paths.
func expand(text string, values map[string]string) string {
	var builder strings.Builder
	for len(text) > 0 {
		i := strings.IndexAny(text, "{$")
		if i < 0 {
			builder.WriteString(text)
			break
		}
		builder.WriteString(text[:i])
		text = text[i:]
		var prefix, suffix string
		switch {
		case strings.HasPrefix(text, "{{"):
			prefix, suffix = "{{", "}}"
		case strings.HasPrefix(text, "${file:"):
			prefix, suffix = "${file:", "}"
		default:
			builder.WriteByte(text[0])
			text = text[1:]
			continue
		}
		n := strings.IndexAny(text[len(prefix):], "{}$")
		if n < 0 {
			builder.WriteString(text)
			break
		}
		end := len(prefix) + n
		if strings.HasPrefix(text[end:], suffix) {
			end += len(suffix)
		}
		token := text[:end]
		if v, loaded := values[token]; loaded {
			builder.WriteString(v)
		} else {
			builder.WriteString(token)
		}
		text = text[end:]
	}
	return builder.String()
}
