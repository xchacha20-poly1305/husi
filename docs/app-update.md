# Application Update Configuration

Husi checks GitHub Releases on the upstream repository by default. You can override the update source by placing an `app-update.json` file in the application's configuration directory.

## Configuration File Location

Place `app-update.json` at the path corresponding to your platform:

| Platform | Default Path |
|---|---|
| Linux | `${XDG_CONFIG_HOME:-~/.config}/husi/app-update.json` |
| Windows | `%APPDATA%\husi\app-update.json` |
| macOS | `~/Library/Application Support/husi/app-update.json` |
| Android | `<app internal storage>/files/app-update.json` (`Context.filesDir`) |

On Desktop, if a custom data directory is configured via `--data-dir`, the file is read from `<dataDir>/app-update.json`.

Behavior:
- If `app-update.json` does not exist, Husi uses the default upstream GitHub Releases source.
- If `app-update.json` exists but is not a regular file, cannot be parsed, or fails validation, update checks fail with an error describing the problem.
- JSON comments (`//` and `/* ... */`) and unknown keys are accepted.

On Linux (following the XDG Base Directory Specification when `--data-dir` is not set), downloaded update packages, blockmap caches, and updater staging directories are stored under `${XDG_CACHE_HOME:-~/.cache}/husi/`, and desktop update installer logs are written to `${XDG_STATE_HOME:-~/.local/state}/husi/husi-update.log`.

## `app-update.json` Schema

Top-level fields (`AppUpdateSourceConfig`):

| Field | Type | Required | Description |
|---|---|---|---|
| `provider` | string | Yes | Update provider: `"github"` or `"generic"` (case-insensitive). |
| `owner` | string | No (`github`) | GitHub repository owner override. Must be set together with `repo`. |
| `repo` | string | No (`github`) | GitHub repository name override. Must be set together with `owner`. |
| `apiBaseUrl` | string | No (`github`) | Custom GitHub-compatible REST API base URL (`http://` or `https://`), e.g. for GitHub Enterprise or a mirror. Note: when `apiBaseUrl` is set, automatic fallback fetching of the *currently installed* version's `.blockmap` from `github.com` is skipped. |
| `token` | string | No (`github`) | Bearer token sent in `Authorization` headers when querying the API and downloading assets. Overrides the token in app settings. |
| `allowPrerelease` | boolean | No (`github`) | Whether pre-releases are eligible. Overrides the pre-release toggle in app settings when specified. |
| `url` | string | Yes (`generic`) | Base HTTP/HTTPS URL of the generic update feed directory. |
| `channel` | string | No (`generic`) | Release channel prefix for manifest lookup. Defaults to `"latest"`. |
| `headers` | map&lt;string, string&gt; | No (`generic`) | Extra HTTP headers sent when fetching the generic manifest, package files, and `.blockmap` files. |

### `github` Provider Example

```json
{
  // Point updates to a fork or GitHub Enterprise mirror
  "provider": "github",
  "owner": "example-org",
  "repo": "husi",
  "apiBaseUrl": "https://git.example.com/api/v3",
  "token": "ghp_xxxxxxxxxxxxxxxxxxxx",
  "allowPrerelease": false
}
```

### `generic` Provider Example

```json
{
  "provider": "generic",
  "url": "https://updates.example.com/husi",
  "channel": "latest",
  "headers": {
    "Authorization": "Bearer update-feed-token"
  }
}
```

## Generic Feed Manifest Format

When `provider` is `"generic"`, Husi fetches a platform-specific JSON manifest from:

```text
<url>/<channel>-<platform>.json
```

Platform identifiers:

| Platform | `<platform>` | Example (`channel = "latest"`) |
|---|---|---|
| Linux | `linux` | `https://updates.example.com/husi/latest-linux.json` |
| Windows | `windows` | `https://updates.example.com/husi/latest-windows.json` |
| macOS | `mac` | `https://updates.example.com/husi/latest-mac.json` |
| Android | `android` | `https://updates.example.com/husi/latest-android.json` |

### Manifest Schema (`GenericUpdateManifest`)

| Field | Type | Required | Description |
|---|---|---|---|
| `version` | string | Yes | Target version string (e.g. `"2.5.0"` or `"v2.5.0"`). Update is offered only when newer than the installed version. |
| `releaseNotes` | string | No | Release notes shown in the update dialog. Defaults to `""`. |
| `releaseUrl` | string | No | Link opened by "View release". Defaults to `app-update.json`'s `url`. |
| `files` | array | Yes | List of downloadable package entries (`GenericUpdateFile`). |

### File Entry Schema (`GenericUpdateFile`)

| Field | Type | Required | Description |
|---|---|---|---|
| `name` | string | Yes | Asset filename used for platform/architecture selection (see below). |
| `url` | string | Yes | Download URL for the package, or a path relative to `app-update.json`'s `url`. |
| `size` | number | No | Expected byte length. When `> 0`, Husi verifies exact size after download/assembly. |
| `sha256` | string | No* | **Base64-encoded** SHA-256 digest of the package (32 raw bytes, 44 Base64 characters). |
| `sha512` | string | No* | **Base64-encoded** SHA-512 digest of the package (64 raw bytes, 88 Base64 characters). |
| `blockmapUrl` | string | No | URL (or path relative to `app-update.json`'s `url`) of the `.blockmap` file for delta downloads. |

\* At least one of `sha256` or `sha512` is required to enable differential (blockmap) downloads. Hex-encoded checksums are not accepted in generic manifests.

### Generic Manifest Example (`latest-linux.json`)

```json
{
  "version": "2.5.0",
  "releaseNotes": "Bug fixes and performance improvements.",
  "releaseUrl": "https://updates.example.com/husi/releases/2.5.0",
  "files": [
    {
      "name": "fr.husi-2.5.0-linux-x86_64.AppImage",
      "url": "2.5.0/fr.husi-2.5.0-linux-x86_64.AppImage",
      "size": 84123456,
      "sha512": "z4PhNX7vuL3xVChQ1m2AB9Yg5AULVxXcg/SpIdNs6c5H0NE8XYXysP+DGNKHfuwvY7kxvUdBeoGlODJ6+SfaPg==",
      "blockmapUrl": "2.5.0/fr.husi-2.5.0-linux-x86_64.AppImage.blockmap"
    },
    {
      "name": "fr.husi-2.5.0-linux-amd64.tar.zst",
      "url": "2.5.0/fr.husi-2.5.0-linux-amd64.tar.zst",
      "size": 79456123,
      "sha256": "rX+sslhvxulmwATX0dFrAk9YBf98tHx6hdq9i0iJLKc="
    }
  ]
}
```

## Computing Base64 Checksums

Generic manifests expect standard **Base64** digests (matching `electron-builder` / `openssl`):

```sh
openssl dgst -sha512 -binary fr.husi-2.5.0-linux-x86_64.AppImage | base64 -w 0
openssl dgst -sha256 -binary fr.husi-2.5.0-linux-amd64.tar.zst | base64 -w 0
```

(When using the `github` provider, GitHub Releases' `sha256:<hex>` asset digest is converted to Base64 automatically.)

## Asset Naming & Delta Updates

Husi selects an asset from `files` (or GitHub Release assets) by matching the `name` suffix for the current install type and CPU architecture:

| Platform / Install Kind | Expected `name` Suffix | Delta (`.blockmap`) Support |
|---|---|---|
| Android APK | `-<abi>.apk` (`x86_64`, `x86`, `arm64-v8a`, `armeabi-v7a`) | No |
| Linux AppImage | `-linux-<arch>.AppImage` (`x86_64`, `aarch64`) | Yes |
| Linux Tarball | `-linux-<arch>.tar.zst` (`amd64`, `arm64`) | No |
| Windows MSI (bundled JBR) | `-windows-<arch>-jbr.msi` (`amd64`, `arm64`) | No |
| Windows MSI (thin) | `-windows-<arch>.msi` (`amd64`, `arm64`) | No |
| Windows ZIP (bundled JBR) | `-windows-<arch>-jbr.zip` (`amd64`, `arm64`) | Yes |
| Windows ZIP (thin) | `-windows-<arch>.zip` (`amd64`, `arm64`) | No |
| macOS DMG | `-<arch>.dmg` (`arm64`, `amd64`) | No |

### Generating `.blockmap` Files

For Linux AppImage and Windows `-jbr.zip` packages, generate gzipped blockmaps with `app-builder` (from `app-builder-bin`):

```sh
app-builder blockmap --input fr.husi-2.5.0-linux-x86_64.AppImage --output fr.husi-2.5.0-linux-x86_64.AppImage.blockmap
```

Notes for generic feeds with blockmaps:
- If `blockmapUrl` is omitted in a `GenericUpdateFile`, Husi also looks for an entry in `files` named `<matched.name>.blockmap` (or embeds/fetches the blockmap URL if provided).
- For Linux AppImages without an embedded blockmap or cached basis, Husi resolves the current version's blockmap at `<url>/fr.husi-<installedVersion>-linux-<arch>.AppImage.blockmap`.
- Range requests (`HTTP 206 Partial Content`) must be supported by the file server for delta downloads; if unavailable or verification fails, Husi falls back to downloading the full package.
