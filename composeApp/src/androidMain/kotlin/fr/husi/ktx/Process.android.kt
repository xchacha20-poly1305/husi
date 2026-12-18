package fr.husi.ktx

import android.content.Intent
import android.os.Process
import com.jakewharton.processphoenix.ProcessPhoenix
import fr.husi.repository.resolveAndroidRepository

actual fun restartApplication() {
    ProcessPhoenix.triggerRebirth(
        resolveAndroidRepository().context,
        Intent(resolveAndroidRepository().context, Class.forName("fr.husi.ui.MainActivity")),
    )
}

actual fun exitApplication() {
    Process.killProcess(Process.myPid())
}
