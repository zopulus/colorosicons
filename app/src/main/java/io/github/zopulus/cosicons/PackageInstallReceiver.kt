package io.github.zopulus.cosicons

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.WorkMode
import java.io.File

class PackageInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = context.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE)
        File(context.cacheDir, "shared_apks/CosIcons_SelfIconPack.apk").delete()
        if (prefs.getBoolean("pending_self_pack_toast", false)) {
            prefs.edit().putBoolean("pending_self_pack_toast", false).apply()
            Toast.makeText(context, "本应用图标包资源已更新", Toast.LENGTH_SHORT).show()
        }
        if (prefs.getString("work_mode", WorkMode.NORMAL.name) == WorkMode.ROOT.name) {
            val appCtx = context.applicationContext
            val pending = goAsync()
            Thread {
                try {
                    if (RootDeployer.checkRootAccess()) {
                        RootDeployer.ensureSelfUxIcons(appCtx)
                    }
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }
}
