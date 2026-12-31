module github.com/xchacha20-poly1305/husi/libcore/v2

go 1.27.4

godebug multipathtcp=0

tool (
	github.com/goreleaser/nfpm/v2/cmd/nfpm
	github.com/jetbrains/go-dmg-packer/cmd/dmg-packer
	github.com/sagernet/sing-ffi/cmd/sing-ffi
	google.golang.org/grpc/cmd/protoc-gen-go-grpc
	google.golang.org/protobuf/cmd/protoc-gen-go
)

replace (
	github.com/sagernet/sing-vmess => github.com/xchacha20-poly1305/sing-vmess v0.2.9-0.20261231084427-f98f835d0ad6

// github.com/sagernet/sing-box => ../../sing-box
)

require (
	github.com/coder/websocket v1.8.15
	github.com/exclavenetwork/sing-juicity v0.4.0-beta.4
	github.com/godbus/dbus/v5 v5.2.2
	github.com/google/licensecheck v0.3.1
	github.com/miekg/dns v1.1.72
	github.com/oschwald/geoip2-golang v1.13.0
	github.com/oschwald/maxminddb-golang v1.13.1
	github.com/sagernet/cors v1.2.1
	github.com/sagernet/quic-go v0.66.0-sing-box-mod.1.0.20261224143104-80da2e178c54
	github.com/sagernet/sing v0.9.7-0.20261230095702-6616830d5bce
	github.com/sagernet/sing-anytls v0.0.0-20261130041010-3d7db6ab4eb1
	github.com/sagernet/sing-box v1.15.0-beta.8
	github.com/sagernet/sing-mux v0.3.10-0.20261230102436-9441b211b848
	github.com/sagernet/sing-quic v0.7.2-0.20261230081702-dcf9ddea54ea
	github.com/sagernet/sing-snell v0.0.0-20261222102955-6be4ed9421fb
	github.com/sagernet/sing-tun v0.9.7-0.20261231030758-d68d7f3ac45d
	github.com/sagernet/sing-vmess v0.2.9-0.20261223024356-cfd88b812f47
	github.com/spf13/cobra v1.10.2
	github.com/stretchr/testify v1.12.1
	github.com/tailscale/go-winio v0.0.0-20231025203758-c4f33415bf55
	github.com/xchacha20-poly1305/TLS-scribe v0.13.1
	github.com/xchacha20-poly1305/anchor v0.9.0
	github.com/xchacha20-poly1305/libping v0.10.5
	github.com/xchacha20-poly1305/protect-go v0.2.0
	github.com/xchacha20-poly1305/sing-mieru v0.0.0-20261226085320-552f44172676
	github.com/xchacha20-poly1305/sing-shadowquic v0.0.0-20261231121940-6bae74a0e6e8
	github.com/xchacha20-poly1305/sing-trusttunnel v0.4.0-beta.3.0.20261221071530-d817664099a9
	github.com/xchacha20-poly1305/stunuri-go v0.2.0
	go4.org/netipx v0.0.0-20260823151212-3075585bcbeb
	golang.org/x/exp/collection v0.0.0-20261201173642-769317750722
	golang.org/x/mod v0.43.0
	golang.org/x/net v0.65.0
	golang.org/x/sys v0.51.0
	golang.org/x/text v0.45.0
	google.golang.org/grpc v1.85.0
	google.golang.org/protobuf v1.36.12
	howett.net/plist v1.0.1
)

require (
	charm.land/lipgloss/v2 v2.0.4 // indirect
	dario.cat/mergo v1.0.2 // indirect
	filippo.io/bigmod v0.1.0 // indirect
	filippo.io/edwards25519 v1.2.0 // indirect
	github.com/AlekSi/pointer v1.2.0 // indirect
	github.com/Masterminds/goutils v1.1.1 // indirect
	github.com/Masterminds/semver/v3 v3.5.0 // indirect
	github.com/Masterminds/sprig/v3 v3.3.0 // indirect
	github.com/Microsoft/go-winio v0.6.2 // indirect
	github.com/ProtonMail/go-crypto v1.5.2 // indirect
	github.com/RyuaNerin/go-krypto v1.3.0 // indirect
	github.com/abemedia/go-cfb v0.2.0 // indirect
	github.com/ajg/form v1.5.1 // indirect
	github.com/anchore/ar v0.0.0-20261211142333-3987d8d4c456 // indirect
	github.com/anchore/go-lzo v0.1.0 // indirect
	github.com/andybalholm/brotli v1.3.0 // indirect
	github.com/anmitsu/go-shlex v0.0.0-20200514113438-38f4b401e2be // indirect
	github.com/bahlo/generic-list-go v0.2.0 // indirect
	github.com/buger/jsonparser v1.2.0 // indirect
	github.com/caarlos0/go-version v0.2.2 // indirect
	github.com/caddyserver/certmagic v0.25.3-0.20260421143802-60d9d8b415d6 // indirect
	github.com/caddyserver/zerossl v0.1.5 // indirect
	github.com/charmbracelet/colorprofile v0.4.3 // indirect
	github.com/charmbracelet/fang v1.0.1 // indirect
	github.com/charmbracelet/ultraviolet v0.0.0-20260622092850-f39628c8a989 // indirect
	github.com/charmbracelet/x/ansi v0.11.7 // indirect
	github.com/charmbracelet/x/exp/charmtone v0.0.0-20260622092256-25656177ba8e // indirect
	github.com/charmbracelet/x/term v0.2.2 // indirect
	github.com/charmbracelet/x/termios v0.1.1 // indirect
	github.com/charmbracelet/x/windows v0.2.2 // indirect
	github.com/cilium/ebpf v0.22.0 // indirect
	github.com/clipperhouse/displaywidth v0.11.0 // indirect
	github.com/clipperhouse/uax29/v2 v2.7.0 // indirect
	github.com/cloudflare/circl v1.6.5 // indirect
	github.com/cpuguy83/go-md2man/v2 v2.0.7 // indirect
	github.com/creack/pty v1.1.24 // indirect
	github.com/cyphar/filepath-securejoin v0.7.0 // indirect
	github.com/database64128/netx-go v0.1.1 // indirect
	github.com/database64128/tfo-go/v2 v2.4.2 // indirect
	github.com/dblohm7/wingoes v0.0.0-20260526185140-fb298caac7ca // indirect
	github.com/dgryski/go-camellia v0.0.0-20191119043421-69a8a13fb23d // indirect
	github.com/ebitengine/purego v0.11.3 // indirect
	github.com/emirpasic/gods v1.18.1 // indirect
	github.com/florianl/go-nfqueue/v2 v2.1.0 // indirect
	github.com/flynn/noise v1.1.0 // indirect
	github.com/fsnotify/fsnotify v1.10.1 // indirect
	github.com/fxamacker/cbor/v2 v2.9.3 // indirect
	github.com/gaissmai/bart v0.29.0 // indirect
	github.com/go-chi/chi/v5 v5.2.5 // indirect
	github.com/go-chi/render v1.0.3 // indirect
	github.com/go-git/gcfg v1.5.1-0.20230307220236-3a3c6141e376 // indirect
	github.com/go-git/go-billy/v5 v5.9.2 // indirect
	github.com/go-git/go-git/v5 v5.19.3 // indirect
	github.com/go-ole/go-ole v1.3.0 // indirect
	github.com/gobwas/glob v0.2.3 // indirect
	github.com/gobwas/httphead v0.1.0 // indirect
	github.com/gobwas/pool v0.2.1 // indirect
	github.com/gofrs/uuid/v5 v5.5.1 // indirect
	github.com/golang/groupcache v0.0.0-20241129210726-2c02b8208cf8 // indirect
	github.com/google/btree v1.1.3 // indirect
	github.com/google/certificate-transparency-go v1.3.2 // indirect
	github.com/google/go-cmp v0.7.0 // indirect
	github.com/google/uuid v1.6.0 // indirect
	github.com/goreleaser/chglog v0.7.6 // indirect
	github.com/goreleaser/fileglob v1.4.1 // indirect
	github.com/goreleaser/nfpm/v2 v2.49.2 // indirect
	github.com/hashicorp/yamux v0.1.2 // indirect
	github.com/hdevalence/ed25519consensus v0.2.0 // indirect
	github.com/huandu/xstrings v1.5.0 // indirect
	github.com/inconshreveable/mousetrap v1.1.0 // indirect
	github.com/insomniacslk/dhcp v0.0.0-20260901064844-234b97448fae // indirect
	github.com/invopop/jsonschema v0.14.0 // indirect
	github.com/jbenet/go-context v0.0.0-20150711004518-d14ea06fba99 // indirect
	github.com/jetbrains/go-dmg-packer v0.1.0 // indirect
	github.com/jetbrains/go-dmg-writer v0.0.0-20260907121604-149c5f3195fe // indirect
	github.com/jsimonetti/rtnetlink v1.4.2 // indirect
	github.com/kevinburke/ssh_config v1.6.0 // indirect
	github.com/klauspost/compress v1.20.5 // indirect
	github.com/klauspost/cpuid/v2 v2.3.0 // indirect
	github.com/klauspost/pgzip v1.3.0 // indirect
	github.com/kr/fs v0.1.0 // indirect
	github.com/libdns/acmedns v0.5.0 // indirect
	github.com/libdns/alidns v1.0.6 // indirect
	github.com/libdns/cloudflare v0.2.2 // indirect
	github.com/libdns/libdns v1.1.1 // indirect
	github.com/logrusorgru/aurora v2.0.3+incompatible // indirect
	github.com/lucasb-eyer/go-colorful v1.4.0 // indirect
	github.com/mattn/go-runewidth v0.0.24 // indirect
	github.com/mdlayher/netlink v1.11.2 // indirect
	github.com/mdlayher/socket v0.7.0 // indirect
	github.com/metacubex/utls v1.9.0-alpha.1 // indirect
	github.com/mholt/acmez/v3 v3.1.6 // indirect
	github.com/mitchellh/copystructure v1.2.0 // indirect
	github.com/mitchellh/reflectwalk v1.0.2 // indirect
	github.com/muesli/cancelreader v0.2.2 // indirect
	github.com/muesli/mango v0.2.0 // indirect
	github.com/muesli/mango-cobra v1.3.0 // indirect
	github.com/muesli/mango-pflag v0.2.0 // indirect
	github.com/muesli/roff v0.1.0 // indirect
	github.com/pb33f/ordered-map/v2 v2.3.1 // indirect
	github.com/pierrec/lz4/v4 v4.1.26 // indirect
	github.com/pion/dtls/v3 v3.1.16 // indirect
	github.com/pion/logging v0.2.4 // indirect
	github.com/pion/transport/v5 v5.0.0 // indirect
	github.com/pjbgf/sha1cd v0.7.0 // indirect
	github.com/pkg/sftp v1.13.10 // indirect
	github.com/quic-go/qpack v0.6.0 // indirect
	github.com/rivo/uniseg v0.4.7 // indirect
	github.com/rogpeppe/go-internal v1.16.0 // indirect
	github.com/russross/blackfriday/v2 v2.1.0 // indirect
	github.com/sagernet/bbolt v0.0.0-20261124060517-2ab7bd6d2bff // indirect
	github.com/sagernet/cronet-go v0.0.0-20261219121230-29b0a1b87e3e // indirect
	github.com/sagernet/cronet-go/all v0.0.0-20261219121230-29b0a1b87e3e // indirect
	github.com/sagernet/cronet-go/lib/android_386 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/android_amd64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/android_arm v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/android_arm64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/darwin_amd64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/darwin_arm64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/ios_amd64_simulator v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/ios_arm64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/ios_arm64_simulator v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_386 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_386_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_amd64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_amd64_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_arm v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_arm64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_arm64_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_arm_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_loong64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_loong64_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_mips64le v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_mipsle v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_mipsle_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_riscv64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/linux_riscv64_musl v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/tvos_amd64_simulator v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/tvos_arm64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/tvos_arm64_simulator v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/windows_amd64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/cronet-go/lib/windows_arm64 v0.0.0-20261219120536-6931229edef8 // indirect
	github.com/sagernet/fswatch v0.1.3-0.20261206004412-0f3da2cc8c36 // indirect
	github.com/sagernet/gliderssh v0.3.4-0.20261220033922-3c435f70482b // indirect
	github.com/sagernet/gvisor v0.0.0-20260727.0-sing-box-mod.1 // indirect
	github.com/sagernet/netlink v0.0.0-20261125120807-b006b90aa077 // indirect
	github.com/sagernet/nftables v0.3.0-mod.4.0.20261114074246-0b310c3e010b // indirect
	github.com/sagernet/sing-ffi v0.1.0-beta.10 // indirect
	github.com/sagernet/sing-ikev2 v0.0.0-20261228091829-f5e460948da9 // indirect
	github.com/sagernet/sing-netbird v0.0.0-20261229025045-42d272757dbb // indirect
	github.com/sagernet/sing-openconnect v0.1.1-0.20261228091728-e3b3a9a14116 // indirect
	github.com/sagernet/sing-openvpn v0.1.1-0.20261230132037-4465ea607577 // indirect
	github.com/sagernet/sing-shadowsocks v0.2.9-0.20261222105445-c2a6315dad87 // indirect
	github.com/sagernet/sing-shadowsocks2 v0.2.2-0.20261222105445-5a07ac6276e6 // indirect
	github.com/sagernet/sing-shadowtls v0.2.2-0.20261230081606-84bf1aa59bd2 // indirect
	github.com/sagernet/sing-sstp v0.0.0-20261228091910-f006d98ef71e // indirect
	github.com/sagernet/sing-tailscale v0.0.0-20261231022127-4f42be399a89 // indirect
	github.com/sagernet/sing-usbip v0.0.0-20261221003954-546702904739 // indirect
	github.com/sagernet/sing-wireguard v0.0.0-20261230081613-60c18057d1a0 // indirect
	github.com/sagernet/smux v1.5.50-sing-box-mod.1 // indirect
	github.com/sagernet/ws v0.0.0-20231204124109-acfe8907c854 // indirect
	github.com/sergi/go-diff v1.4.0 // indirect
	github.com/shopspring/decimal v1.4.0 // indirect
	github.com/skeema/knownhosts v1.3.2 // indirect
	github.com/smallstep/pkcs7 v0.1.1 // indirect
	github.com/spf13/cast v1.10.0 // indirect
	github.com/spf13/pflag v1.0.10 // indirect
	github.com/tjfoc/gmsm v1.4.1 // indirect
	github.com/u-root/uio v0.0.0-20240224005618-d2acac8f3701 // indirect
	github.com/ulikunitz/xz v0.5.18 // indirect
	github.com/vishvananda/netns v0.0.5 // indirect
	github.com/x448/float16 v0.8.4 // indirect
	github.com/xanzy/ssh-agent v0.3.3 // indirect
	github.com/xo/terminfo v0.0.0-20220910002029-abceb7e1c41e // indirect
	github.com/youmark/pkcs8 v0.0.0-20240726163527-a2c0da244d78 // indirect
	github.com/zeebo/blake3 v0.2.4 // indirect
	gitlab.com/digitalxero/go-conventional-commit v1.0.7 // indirect
	go.digitalxero.dev/go-msi v0.6.1 // indirect
	go.digitalxero.dev/go-msix v1.0.1 // indirect
	go.digitalxero.dev/rpm v0.3.4 // indirect
	go.mozilla.org/pkcs7 v0.9.0 // indirect
	go.uber.org/multierr v1.11.0 // indirect
	go.uber.org/zap v1.28.0 // indirect
	go.uber.org/zap/exp v0.3.0 // indirect
	go.yaml.in/yaml/v3 v3.0.6 // indirect
	go.yaml.in/yaml/v4 v4.0.0-rc.6 // indirect
	golang.org/x/crypto v0.62.0 // indirect
	golang.org/x/exp v0.0.0-20261201173642-769317750722 // indirect
	golang.org/x/sync v0.25.0 // indirect
	golang.org/x/time v0.16.0 // indirect
	golang.org/x/tools v0.53.1-0.20261126161324-9b1bd87ef490 // indirect
	golang.zx2c4.com/wireguard/windows v1.0.1 // indirect
	google.golang.org/genproto/googleapis/rpc v0.0.0-20260817212433-ac3dfec99bb1 // indirect
	google.golang.org/grpc/cmd/protoc-gen-go-grpc v1.6.2 // indirect
	gopkg.in/warnings.v0 v0.1.2 // indirect
	lukechampine.com/blake3 v1.4.1 // indirect
	software.sslmate.com/src/go-pkcs12 v0.8.0 // indirect
)

replace github.com/sagernet/quic-go => github.com/xchacha20-poly1305/quic-go-jls v0.66.0-sing-box-mod.1.0.20261229071427-76eff75f11be
