#!/usr/bin/env python3
"""Vendor Mieru's traffic-pattern and client-config schemas from the pinned plugin submodule."""

from pathlib import Path
import re
import subprocess

root = Path(__file__).resolve().parent.parent
module = root / "plugin/mieru/src/main/go/mieru"
base_source = module / "pkg/appctl/proto/base.proto"
clientcfg_source = module / "pkg/appctl/proto/clientcfg.proto"

traffic_pattern_names = {
    "TrafficPattern", "TCPFragment", "TCPFragmentTarget", "NoncePattern", "NonceType",
    "PaddingPattern", "LowEntropyPattern", "LowEntropyMode", "LowEntropyMaskRotation",
}
client_config_base_names = {
    "LoggingLevel", "PortBinding", "TransportProtocol", "ProxyProtocol",
    "User", "Quota", "Auth",
}
client_config_names = {
    "ClientConfig", "ClientProfile", "ClientDialer", "ServerEndpoint",
    "MultiplexingConfig", "MultiplexingLevel", "HandshakeMode", "ClientAdvancedSettings",
}


def extract_blocks(text: str, names: set[str], label: str) -> list[str]:
    blocks = []
    for match in re.finditer(r"^(message|enum) (\w+) \{", text, re.MULTILINE):
        kind, name = match.groups()
        if name not in names:
            continue
        depth = 1
        end = match.end()
        while depth:
            if text[end] == "{":
                depth += 1
            elif text[end] == "}":
                depth -= 1
            end += 1
        block = text[match.start():end]
        if kind == "enum":
            block = block.replace("{", '{\n    option (wire.enum_mode) = "sealed_class";', 1)
        blocks.append(block)
    if len(blocks) != len(names):
        raise SystemExit(f"Mieru {label} schema changed: expected types are missing")
    return blocks


def write_proto(output: Path, license_header: str, version: str, imports: list[str], blocks: list[str]) -> None:
    import_lines = "".join(f'import "{path}";\n' for path in imports)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(
        license_header
        + f"// Vendored from mieru {version} by buildScript/mieru_proto.py. Do not edit.\n"
        + 'syntax = "proto3";\n\npackage mieru.appctl;\n\n'
        + import_lines + "\n"
        + 'option java_package = "fr.husi.proto.mieru";\n\n'
        + "\n\n".join(blocks) + "\n"
    )


base_text = base_source.read_text()
clientcfg_text = clientcfg_source.read_text()
version = subprocess.check_output(["git", "-C", str(module), "rev-parse", "HEAD"], text=True).strip()

base_license = base_text[:base_text.index("syntax =")]
clientcfg_license = clientcfg_text[:clientcfg_text.index("syntax =")]

write_proto(
    root / "proto/mieru/traffic_pattern.proto",
    base_license,
    version,
    ["wire/extensions.proto"],
    extract_blocks(base_text, traffic_pattern_names, "traffic-pattern"),
)

write_proto(
    root / "proto/mieru/client_config.proto",
    clientcfg_license,
    version,
    ["wire/extensions.proto", "mieru/traffic_pattern.proto"],
    extract_blocks(base_text, client_config_base_names, "client-config base")
    + extract_blocks(clientcfg_text, client_config_names, "client-config"),
)
