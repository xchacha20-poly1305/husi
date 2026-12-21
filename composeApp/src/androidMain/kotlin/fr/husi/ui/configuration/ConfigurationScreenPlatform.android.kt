package fr.husi.ui.configuration

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import fr.husi.resources.Res
import fr.husi.resources.add_profile_methods_scan_qr_code
import fr.husi.resources.qr_code
import org.jetbrains.compose.resources.stringResource

@Composable
internal actual fun scannerImportAction(): AddProfileImportAction? {
    val context = LocalContext.current
    return AddProfileImportAction(
        text = stringResource(Res.string.add_profile_methods_scan_qr_code),
        icon = Res.drawable.qr_code,
    ) {
        context.startActivity(Intent(context, ScannerActivity::class.java))
    }
}
