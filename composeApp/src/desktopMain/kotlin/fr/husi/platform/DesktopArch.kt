package fr.husi.platform

enum class DesktopArch(
    val goArch: String,
    val freedesktopArch: String,
) {
    Amd64(goArch = "amd64", freedesktopArch = "x86_64"),
    Arm64(goArch = "arm64", freedesktopArch = "aarch64"),
}
