package fr.husi.ktx

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption

fun PlatformFile.toNioPath(): Path = toJavaFile().toPath()
fun PlatformFile.toJavaUri(): URI = toJavaFile().toURI()

fun PlatformFile.isWritable(): Boolean = Files.isWritable(toNioPath())

fun PlatformFile.setExecutable(executable: Boolean, ownerOnly: Boolean = false): Boolean {
    return toJavaFile().setExecutable(executable, ownerOnly)
}

fun PlatformFile.writeBytesBlocking(bytes: ByteArray) {
    outputStream().use { it.write(bytes) }
}

fun PlatformFile.copyReplacingTo(destination: PlatformFile) {
    Files.copy(toNioPath(), destination.toNioPath(), StandardCopyOption.REPLACE_EXISTING)
}

fun PlatformFile.hardLinkOrCopyTo(destination: PlatformFile) {
    val src = toNioPath()
    val dst = destination.toNioPath()
    Files.deleteIfExists(dst)
    try {
        Files.createLink(dst, src)
    } catch (_: Exception) {
        Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING)
    }
}

fun createPlatformTempDirectory(prefix: String, directory: PlatformFile? = null): PlatformFile {
    if (directory != null) {
        directory.createDirectories()
        return PlatformFile(Files.createTempDirectory(directory.toNioPath(), prefix).toFile())
    }
    return PlatformFile(Files.createTempDirectory(prefix).toFile())
}

fun PlatformFile.openInputStreamIfExists(): InputStream? {
    return try {
        Files.newInputStream(toNioPath())
    } catch (_: NoSuchFileException) {
        null
    }
}

fun PlatformFile.writeAndSync(bytes: ByteArray) {
    FileOutputStream(toJavaFile()).use { stream ->
        stream.write(bytes)
        stream.fd.sync()
    }
}

fun PlatformFile.moveAtomically(destination: PlatformFile) {
    Files.move(toNioPath(), destination.toNioPath(), StandardCopyOption.ATOMIC_MOVE)
}

fun PlatformFile.moveReplacing(destination: PlatformFile) {
    Files.move(toNioPath(), destination.toNioPath(), StandardCopyOption.REPLACE_EXISTING)
}

fun PlatformFile.deleteIfExists() {
    Files.deleteIfExists(toNioPath())
}

/** Desktop entry search follows symlinked directories and skips unreadable subtrees. */
fun PlatformFile.walkFollowingDirectoryLinks(): Sequence<PlatformFile> {
    return toJavaFile().walkTopDown().map(::PlatformFile)
}
