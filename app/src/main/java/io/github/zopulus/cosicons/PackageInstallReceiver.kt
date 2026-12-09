package io.github.zopulus.cosicons

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import io.github.zopulus.cosicons.core.AppDiagnosticLogger
import io.github.zopulus.cosicons.core.RootDeployer
import io.github.zopulus.cosicons.core.WorkMode
import java.util.concurrent.atomic.AtomicBoolean

class PackageInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences("monet_prefs", Context.MODE_PRIVATE)
        val isRootMode = prefs.getString("work_mode", WorkMode.NORMAL.name) == WorkMode.ROOT.name
        if (!isRootMode) return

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
                if (RootDeployer.checkRootAccess()) {
                    RootDeployer.ensureSelfUxIcons(appCtx)
                }
            } catch (t: Throwable) {
                AppDiagnosticLogger.warn("InstallReceiver", "应用更新后同步自身暗色图标异常", t)
            } finally {
                mainHandler.removeCallbacks(watchdog)
                finishOnce()
            }
        }, "CosIcons-pkg-replaced").start()
    }
}
