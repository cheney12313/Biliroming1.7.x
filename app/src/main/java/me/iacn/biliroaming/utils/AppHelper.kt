package me.iacn.biliroaming.utils

import android.app.Application

/**
 * 替代旧版 Xposed 的 `android.app.AndroidAppHelper`。
 *
 * libxposed API 102 不再提供 AndroidAppHelper，这里在
 * `Instrumentation.callApplicationOnCreate` 的 hook 中第一时间记录 Application，
 * 并在拿不到时回退到 ActivityThread 反射。
 */
object AppHelper {
    @Volatile
    private var app: Application? = null

    @Volatile
    private var processName: String? = null

    fun setApplication(application: Application) {
        app = application
        processName = application.packageName
    }

    fun currentApplicationOrNull(): Application? = app ?: reflectApplication()

    fun currentApplication(): Application =
        currentApplicationOrNull() ?: throw IllegalStateException("application is not ready")

    fun currentPackageName(): String = app?.packageName ?: processName ?: ""

    private fun activityThread(): Any? = try {
        Class.forName("android.app.ActivityThread")
            .getDeclaredMethod("currentActivityThread")
            .apply { isAccessible = true }
            .invoke(null)
    } catch (t: Throwable) {
        null
    }

    private fun reflectApplication(): Application? = try {
        val at = activityThread()
        at?.javaClass?.getDeclaredMethod("getApplication")
            ?.apply { isAccessible = true }
            ?.invoke(at) as? Application
    } catch (t: Throwable) {
        null
    }
}
