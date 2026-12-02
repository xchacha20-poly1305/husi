#!/usr/bin/env python3
"""Supply missing WebKit libraries in Playwright's cache on Linux x86_64.

On distributions Playwright does not officially support, it falls back to its
Ubuntu build, whose WebKit links against Ubuntu library versions the host may
lack. This extracts those libraries from Ubuntu packages into the WebKit cache
only; nothing is installed system-wide.
"""

import argparse
import hashlib
import lzma
import os
import platform
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request

UBUNTU_RELEASE = "noble"
PACKAGES = {"libicu74", "libxml2", "libflite1", "libwoff1"}
WEBKIT_BUILDS = ("minibrowser-gtk", "minibrowser-wpe")


def download(url):
    with urllib.request.urlopen(url, timeout=120) as response:
        return response.read()


def find_webkit():
    browsers = os.environ.get("PLAYWRIGHT_BROWSERS_PATH")
    root = Path(browsers) if browsers else Path.home() / ".cache/ms-playwright"
    candidates = [path for path in root.glob("webkit-*") if path.name.removeprefix("webkit-").isdigit()]
    if not candidates:
        return None
    return max(candidates, key=lambda path: int(path.name.removeprefix("webkit-")))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument(
        "webkit",
        type=Path,
        nargs="?",
        help="Playwright webkit-<revision> directory (default: newest in the Playwright cache)",
    )
    parser.add_argument("--archive", default="https://mirrors.edge.kernel.org/ubuntu/", help="Ubuntu package mirror URL")
    args = parser.parse_args()
    if platform.system() != "Linux" or platform.machine() != "x86_64":
        parser.error("this workaround supports Linux x86_64 only")
    webkit = args.webkit or find_webkit()
    if webkit is None:
        parser.error("no WebKit found in the Playwright cache; run make test_web first")
    targets = [webkit / name / "sys/lib" for name in WEBKIT_BUILDS]
    if not all((webkit / name / "MiniBrowser").is_file() for name in WEBKIT_BUILDS):
        parser.error(f"{webkit} is not a Playwright WebKit directory")
    if not shutil.which("dpkg-deb"):
        parser.error("dpkg-deb is required to extract packages (usually provided by the dpkg package)")

    packages = set(PACKAGES)
    archive = args.archive.rstrip("/") + "/"
    with tempfile.TemporaryDirectory(prefix="husi-playwright-libs-") as temporary:
        temporary = Path(temporary)
        extracted = temporary / "extracted"
        for component in ("main", "universe"):
            print(f"Reading Ubuntu {UBUNTU_RELEASE} {component} package index", flush=True)
            index = lzma.decompress(download(f"{archive}dists/{UBUNTU_RELEASE}/{component}/binary-amd64/Packages.xz"))
            for paragraph in index.decode().split("\n\n"):
                fields = dict(line.split(": ", 1) for line in paragraph.splitlines() if ": " in line and not line.startswith(" "))
                name = fields.get("Package")
                if name not in packages:
                    continue
                print(f"Extracting {name} {fields['Version']}", flush=True)
                data = download(archive + fields["Filename"])
                if hashlib.sha256(data).hexdigest() != fields["SHA256"]:
                    raise RuntimeError(f"Checksum mismatch for {name}")
                package = temporary / f"{name}.deb"
                package.write_bytes(data)
                subprocess.run(["dpkg-deb", "--extract", str(package), str(extracted)], check=True)
                packages.remove(name)
        if packages:
            raise RuntimeError(f"Packages missing from Ubuntu index: {sorted(packages)}")
        libraries = extracted / "usr/lib/x86_64-linux-gnu"
        for target in targets:
            target.mkdir(parents=True, exist_ok=True)
            for library in libraries.glob("*.so*"):
                shutil.copy2(library, target / library.name, follow_symlinks=True)
            print(f"Installed compatibility libraries in {target}")


if __name__ == "__main__":
    main()
