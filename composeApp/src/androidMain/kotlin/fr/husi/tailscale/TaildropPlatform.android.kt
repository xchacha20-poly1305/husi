package fr.husi.tailscale

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import fr.husi.ktx.Logs
import fr.husi.repository.resolveAndroidRepository
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.name

actual object TaildropPlatform {
    actual fun receiveDirectory(): PlatformFile? =
        TaildropDocumentRoot.Receive.directory(resolveAndroidRepository().context)

    actual fun downloadDirectory(): PlatformFile =
        TaildropDocumentRoot.Downloads.directory(resolveAndroidRepository().context)

    actual fun canShareReceivedFile(): Boolean = true

    actual fun openDirectory(directory: PlatformFile): Boolean {
        val context = resolveAndroidRepository().context
        val root = TaildropDocumentRoot.ofDirectory(context, directory) ?: return false
        if (runCatching { directory.createDirectories() }.isFailure) return false
        val authority = taildropDocumentsAuthority(context)
        // The provider omits a root while its directory is missing; DocumentsUI caches roots.
        context.contentResolver.notifyChange(DocumentsContract.buildRootsUri(authority), null)
        val rootIntent = Intent(Intent.ACTION_VIEW).setDataAndType(
            DocumentsContract.buildRootUri(authority, root.rootId),
            "vnd.android.document/root",
        )
        val directoryIntent = Intent(Intent.ACTION_VIEW).setDataAndType(
            DocumentsContract.buildDocumentUri(authority, root.rootId),
            DocumentsContract.Document.MIME_TYPE_DIR,
        )
        return context.startViewer(rootIntent) || context.startViewer(directoryIntent)
    }

    actual fun openReceivedFile(file: PlatformFile): Boolean {
        val context = resolveAndroidRepository().context
        val uri = taildropDocumentUri(context, file) ?: return false
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, taildropMimeType(file.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return context.startViewer(intent)
    }

    actual fun shareReceivedFile(file: PlatformFile): Boolean {
        val context = resolveAndroidRepository().context
        val uri = taildropDocumentUri(context, file) ?: return false
        val intent = Intent(Intent.ACTION_SEND)
            .setType(taildropMimeType(file.name))
            .putExtra(Intent.EXTRA_STREAM, uri)
            // The chooser forwards the grant only through ClipData.
            .also { it.clipData = ClipData.newRawUri(file.name, uri) }
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return context.startViewer(Intent.createChooser(intent, file.name))
    }

    actual fun fileSize(file: PlatformFile): Long = when (val target = file.androidFile) {
        is AndroidFile.FileWrapper -> try {
            val stat = Os.stat(target.file.path)
            if (OsConstants.S_ISREG(stat.st_mode)) {
                stat.st_size
            } else {
                TAILDROP_UNKNOWN_SIZE
            }
        } catch (_: ErrnoException) {
            TAILDROP_UNKNOWN_SIZE
        }

        is AndroidFile.UriWrapper -> {
            // Query the file descriptor rather than OpenableColumns.SIZE,
            // which on buggy OEM can leave stale or at 0.
            val resolver = resolveAndroidRepository().context.contentResolver
            try {
                resolver.openAssetFileDescriptor(target.uri, "r")?.use { descriptor ->
                    descriptor.length.takeIf { it >= 0 }
                } ?: TAILDROP_UNKNOWN_SIZE
            } catch (e: Exception) {
                Logs.w("stat taildrop file ${target.uri}", e)
                TAILDROP_UNKNOWN_SIZE
            }
        }
    }
}

private fun Context.startViewer(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}

@Composable
actual fun Modifier.taildropDropTarget(
    enabled: Boolean,
    onDragStateChange: (Boolean) -> Unit,
    onDrop: (List<TaildropSource>) -> Unit,
): Modifier = this
