package fr.husi.tailscale

import androidx.compose.ui.util.fastCoerceAtLeast
import fr.husi.ktx.asOkioSource
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.size
import okio.Buffer
import okio.Source

const val TAILDROP_UNKNOWN_SIZE = -1L

class TaildropSource(
    val name: String,
    val size: Long,
    private val onClose: () -> Unit = {},
    private val openSource: () -> Source,
) : AutoCloseable {
    fun open(): Source = openSource()

    override fun close() {
        onClose()
    }
}

fun TaildropSource(name: String, text: String): TaildropSource {
    val bytes = text.encodeToByteArray()
    return TaildropSource(name, bytes.size.toLong()) { Buffer().write(bytes) }
}

fun TaildropSource(file: PlatformFile): TaildropSource {
    return TaildropSource(
        name = file.name,
        size = file.size().fastCoerceAtLeast(TAILDROP_UNKNOWN_SIZE),
    ) {
        file.asOkioSource()
    }
}
