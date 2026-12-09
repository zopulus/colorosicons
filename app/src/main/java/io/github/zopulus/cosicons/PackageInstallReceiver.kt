package io.github.zopulus.cosicons

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import io.github.zopulus.cosicons.core.AppDiagnosticLogger
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.WorkMode
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class PackageInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE)
        val toastAtMs = prefs.getLong("pending_self_pack_toast_at_ms", 0L)
        val legacyToast = prefs.getBoolean("pending_self_pack_toast", false)
        if (toastAtMs != 0L || legacyToast) {
            prefs.edit()
                .remove("pending_self_pack_toast_at_ms")
                .remove("pending_self_pack_toast")
                .apply()
            val ageMs = System.currentTimeMillis() - toastAtMs
            if ((toastAtMs > 0L && ageMs in 0L..600_000L) || (toastAtMs == 0L && legacyToast)) {
                Toast.makeText(appCtx, "本应用图标包资源已更新", Toast.LENGTH_SHORT).show()
            }
        }

        val isRootMode = prefs.getString("work_mode", WorkMode.NORMAL.name) == WorkMode.ROOT.name
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        fun finishOnce() {
            if (finished.compareAndSet(false, true)) {
                runCatching { pending.finish() }
            }
        }
        // Release PendingResult well within Android's 10s foreground broadcast ANR budget even if su blocks.
        val mainHandler = Handler(Looper.getMainLooper())
        val watchdog = Runnable { finishOnce() }
        mainHandler.postDelayed(watchdog, 6_000L)

        Thread({
            try {
                runCatching { File(appCtx.cacheDir, "shared_apks/CosIcons_SelfIconPack.apk").delete() }
                if (isRootMode && RootDeployer.checkRootAccess()) {
                    RootDeployer.ensureSelfUxIcons(appCtx)
                }
            } catch (t: Throwable) {
                AppDiagnosticLogger.warn("InstallReceiver", "应用覆盖安装后自同步异常", t)
            } finally {
                mainHandler.removeCallbacks(watchdog)
                finishOnce()
            }
        }, "CosIcons-pkg-replaced").start()
    }
}
