# AGENTS.md

Read [docs/code-style.md](./docs/code-style.md) before writing code. For full release packaging and cross-compilation details, see [docs/build.md](./docs/build.md).

## Hard rule: do not touch the real environment

- Never connect to, start, stop, restart, install, or reconfigure the user's real Husi daemon.
- Never change the host's system proxy, network settings (including TUN and routes), system
  services, or real Husi configuration and data.
- Before running the app, scripts, or tests, verify that they cannot reach the real daemon or
  modify host settings or data. A temporary app data directory alone is insufficient. This rule
  applies to all commands below, including `make test`, `make test_gradle`, and `make desktop`.
- Run verification that needs a live app or service only in an isolated environment with its
  own services and settings. When isolation cannot be established, use static checks only.

## Tools & commands

### Build and test through the Makefile

Never hand-roll a `./gradlew` / `go` / `golangci-lint` invocation when a `make` target already
covers it. The Makefile is the orchestration layer: it encodes the GOOS matrix, the zig cross
compiler, the plugin exclusions and the right task names. Improvised command lines get those
wrong.

| Instead of                                     | Run                     |
|------------------------------------------------|-------------------------|
| `./gradlew :composeApp:allTests` / `:desktopTest` | `make test_gradle`      |
| `:composeApp:wasmJsBrowserTest` (web dashboard tests) | `make test_web`    |
| `:composeApp:compileKotlinDesktop` (compile check) | `make test_gradle`      |
| `:composeApp:compileAndroidMain` (compile check)   | `make apk_debug`        |
| `cd libcore && go test ./...`                  | `make test_go`          |
| `golangci-lint run` (per GOOS)                 | `make lint_go`          |
| `golangci-lint fmt`                            | `make fmt_go`           |
| `:composeApp:lintAndroidMain` (NewApi check)   | `make lint_android`     |
| everything at once                             | `make test`             |

Reach for `./gradlew` only for something no target expresses, and only in the forms below,
such as running one test class: `./gradlew :composeApp:desktopTest --tests fr.husi.SomeTest`.

First-time setup — run once after a fresh clone or when submodules/assets are missing:

```
./run lib source     # git submodule update --init --recursive
make assets          # geoip/geosite into composeApp resources
make core_desktop    # host husi-core binary — the desktop app runs it as its core process
```

Common targets:

| Target | Purpose |
|---|---|
| `make assets` | Download geoip/geosite (once before first build) |
| `make libcore_android` | Go core into `composeApp/libs/libcore.aar` (required for Android) |
| `make core_desktop [DESKTOP_TARGETS=...]` | Go `husi-core` binary into `libcore/build/<os>_<arch>/` (default: host) |
| `make apk` / `make apk_debug` | Android APK (foss release/debug) |
| `make desktop` / `make desktop_release` | Run Compose desktop app |
| `make desktop_uberjar` | Release jar (needs `husi-core` beside it or on `PATH`) |
| `make desktop_package[_linux/_macos/_windows]` | Native packages |
| `make desktop_package_windows_jbr DESKTOP_TARGET=...` | Windows zip/MSI plus a -jbr pair with jlink JetBrains Runtime |
| `make launcher` | Zig native UI launcher from `launcher/` |
| `make plugin PLUGIN=<name>` | Plugin APK; valid: `hysteria2 juicity mieru shadowquic` |
| `make icon` | Regenerate all icons from `art/` (needs `rsvg-convert` + ImageMagick) |
| `make aboutlibraries` | Regenerate OSS license JSON |
| `make generate_options` | Regenerate `SingBoxOptions.kt` directly from sing-box options |
| `make proto` | Re-vendor sing-box/Mieru schemas and regenerate Go gRPC stubs |
| `make test` | `test_gradle` + `test_web` + `test_go` + `test_zig` |
| `make test_gradle` | `./gradlew :composeApp:desktopTest` (JUnit5) |
| `make test_web` | `./gradlew :composeApp:wasmJsBrowserTest` (`commonTest` + `wasmJsTest` in headless Chrome) |
| `make test_go` | `cd libcore && go test -v -count=1 -tags with_quic,badlinkname -ldflags=-checklinkname=0 ./...` |
| `make test_zig` | zig build test in `launcher/` |
| `make lint_go` | golangci-lint for linux + android + windows + darwin |
| `make fmt_go` | golangci-lint fmt |
| `make lint_android` | Android lint (NewApi only) over composeApp's `commonMain` + `jvmMain` + `androidMain` |

Run a single Gradle test class: `./gradlew :composeApp:desktopTest --tests fr.husi.SomeTest`.
Run a single Go test: `cd libcore && go test -tags with_quic,badlinkname -ldflags=-checklinkname=0 -run TestName ./pkg/...`.
Install Go tooling: `make lint_go_install`.

`lint_go` runs one pass per shipped GOOS (`lint_go_linux`, `lint_go_android`, `lint_go_windows`, `lint_go_darwin`); the Linux and Windows passes run with `CGO_ENABLED=0`, as those builds ship.

`BUILD_PLUGIN=none` (what the Makefile sets for app-only builds) excludes all plugin modules to speed up Gradle.

## Workflow requirements

### sing-ffi export surface

Package `libcore` is what `sing-ffi` binds (`libcore/ffi.json`). Unlike gomobile, `sing-ffi` fails on any exported symbol it cannot bind (external named types, proto slices, func values) unless listed in `exclude` in `libcore/ffi.json`. Nothing Kotlin does not call belongs in `libcore`'s exported surface; put shared Go-side types in a sibling package. Go object handles (`Service`, `*Ref`) are `AutoCloseable` on Kotlin — close transient handles promptly (e.g. `.use { ... }`). Blocking methods annotated with `//ffi:async` (first parameter `context.Context`, last result `error`) are generated as Kotlin `suspend` functions with cancellation propagation.

### Proto workflow

- `daemon/started_service.proto` is vendored from the pinned sing-box by `make proto` — never edit it by hand.
- `KEEP_STARTED_SERVICE_RPCS` in `buildScript/proto.sh` is the allowlist of upstream RPCs. Using a new upstream RPC means adding it to that list and re-running `make proto`; an allowlisted RPC that upstream renamed or dropped fails the run.
- Adding a husi message means editing `husi/v1/`, then `make proto`.
- `mieru/*.proto` are vendored from the pinned Mieru plugin submodule by `buildScript/mieru_proto.py` (also run by `make proto`). Never edit them by hand.
- Kotlin messages and RPC clients are generated by Wire in `:proto` commonMain for Android, Desktop and Wasm. Android and Desktop use Wire with OkHttp, and Wasm uses the gRPC-Web bridge in `composeApp/browser`. Kotlin generation needs no protoc.
- Go stubs are regenerated for `husi/v1` only — a second copy of `daemon/started_service.proto` in the binary would panic the protobuf registry.

### Room database migrations

`database/SagerDatabase` uses an explicit `AutoMigration` chain plus custom `Migration` specs in `database/Migrations.kt`. Add a new entry every time you bump the schema or KSP will fail.

### aboutlibraries

Run `exportLibraryDefinitions`, `exportLibraryDefinitionsDesktop`, and `exportLibraryDefinitionsWasmJs` in separate Gradle invocations: `configPath` is chosen from the start-parameter task names, so exports in the same invocation would share one platform's presets. `aboutlibraries_go` scans the local module cache — run `go mod download` in `libcore` first. `make aboutlibraries_web` collects Wasm dependencies and browser RPC production dependencies with npm's `license-checker-rseidelsohn`; web CI runs it before packaging.

### Icon pipeline

- `art/icon.svg` is the full mark; `art/icon-small.svg` is the simplified variant (triangle + outer bowl) used at or below 96px — they serve different size ranges and must not be merged.
- `buildScript/icon.py` rejects anything but `<path>` elements in the SVG.
- Never hand-edit generated icon files (Android `<vector>` XML included) — edit the SVG and re-run `make icon`.

### Desktop has no Go in the JVM

The desktop UI loads no Go code: there is no libcore jar. Anything that needs Go — sing-box internals, ICMP sockets, the embedded root bundles — is an `ApplicationService` RPC served by the `husi-core` process; plain logic lives in Kotlin `commonMain`, shared with Android. `commonMain` must not reference `fr.husi.libcore`, which only the Android aar provides.

### Windows signing

Windows payloads (launcher, `husi-core.exe`, `libcronet.dll`, installer) are Authenticode signed with the self-signed certificate in `release/windows/`. Keep WireGuard LLC’s signature on `wintun.dll` intact. Re-signing changes the SHA-256 digest that sing-tun verifies at load time. Building without a certificate requires explicit `WINDOWS_NO_SIGN=1`.

### String resources & localization

When adding new string resources, place them in the appropriate source set (`commonMain`, `jvmMain`, `androidMain`, `desktopMain`, or `wasmJsMain`) under `composeApp/src/<sourceSet>/composeResources/` and only add English (`values/strings.xml`) and the user's own language — never add translations for other languages.

## Project-specific context

### Desktop core binary

`gradlew run` looks for `husi-core` under `libcore/build/<os>_<arch>/` (relative to the launch directory), then next to a packaged launcher, then on `PATH`. Build it with `make core_desktop`.

### Demo API

`husi-core demo` runs a simulated API. It provides live traffic, connections, proxy groups and logs
without starting a proxy, loading user configuration or requiring administrator access.

```sh
make core_desktop
# Linux amd64 example; use the matching libcore/build/<os>_<arch>/ directory.
./libcore/build/linux_amd64/husi-core demo
# Optional LAN access and Bearer authentication:
./libcore/build/linux_amd64/husi-core demo --listen 0.0.0.0:9090 --secret demo-secret
```

The default address is `http://127.0.0.1:9090`, with no secret

### Android two-process model

The app runs in two processes: UI and `:bg`. Only `:bg` loads libcore (`initCore`, `boxService.start()`); the UI process must not touch any `fr.husi.libcore` class, and reaches Go the way the desktop does, through `CoreClient`. The binder (`SagerConnection`) is lifecycle-only — `BIND_AUTO_CREATE` starts/keeps `:bg` alive; the data plane is gRPC over `<filesDir>/api.sock`. Main-process work that no activity covers (WorkManager updates) uses `withBackgroundProcess` for core calls. App HTTP and WebDAV use OkHttp in the calling process. The Android app uses the binder for initial certificate export. Subscription age decryption uses yan in the calling process.

### Desktop core host

Each UI instance needs its own host directory. The single-instance lock holder uses `<dataDir>/core/`; a `--many` instance gets `<dataDir>/core/instances/<pid>/` (deleted on exit, stale dirs pruned). `coresvc.Host.Start` refuses a socket another host still answers on rather than unlinking it.

`DaemonService.AttachClient` is a lease: the daemon stops the service once the last lease ends (after a grace period). A service the daemon restored on boot keeps running until a client attaches and leaves.

### Android signing

A release build with no signing credentials produces an unsigned APK. Incomplete or invalid signing configuration fails the build.

### Cross-compiling husi-core

Linux and Windows `husi-core` builds use no cgo: Cronet is loaded through purego from `libcronet.so` / `libcronet.dll`, which `build.sh` copies next to the binary. Windows also requires `wintun.dll` next to `husi-core.exe` regardless of Cronet build tags. Packaging and `daemonhost` service installation must copy all required libraries with the core (see `coreLibraries`).

Darwin keeps cgo (Cronet has no purego build there, and sing-box reads the system certificate store and DNS configuration through cgo). It builds natively on macOS with Xcode; on non-Darwin hosts it needs `zig` and `DARWIN_SDK=/path/to/MacOSX.sdk`.


### Kotlin source sets

`commonMain` holds only what the native app and the web dashboard both use: the shared
dashboard and remote-tool UI and presentation models. `jvmMain` is shared by Android and
Desktop and owns native gRPC sessions, Room/DataStore, local configuration, and native service
integration. `skikoMain` is shared by Desktop and Wasm and owns Skia image and pointer
implementations. `wasmJsMain` owns the web dashboard: its RPC session, presenters, screen
bindings, Koin module, routes, browser JS interop and entrypoint; the same module also owns
the static packaging.

The source set is the platform boundary, so no package is named after a platform. Web code
goes in the same feature package as its `jvmMain` counterpart (`ui.dashboard`, `ui.tools`,
`tailscale`, ...).

Pure tests belong in `commonTest`; tests using JVM services belong in `jvmTest`; portable Wire-message tests belong in `commonTest`;
tests of web dashboard code belong in `wasmJsTest`. `make test_gradle` runs `commonTest` and
`jvmTest` on the desktop JVM; `make test_web` runs `commonTest` and `wasmJsTest` in the browser.
