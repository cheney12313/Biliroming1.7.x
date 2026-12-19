package me.iacn.biliroaming

import android.os.Build
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.xposed.Bridge
import me.iacn.biliroaming.xposed.ModernBackend

/**
 * 新版 libxposed 模块入口（`META-INF/xposed/java_init.list`）。
 *
 * 只有在支持 libxposed API 的新框架（LSPosed 2.x 等）里才会被实例化，
 * 旧框架走 [XposedInit] + [me.iacn.biliroaming.xposed.LegacyBackend]。
 */
class BiliRoamingModule : XposedModule() {

    @Volatile
    private var processName: String = ""

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        processName = param.processName
        try {
            val info = moduleApplicationInfo
            ModuleRuntime.path = info.sourceDir
            ModuleRuntime.res = ModuleRuntime.loadResources(info.sourceDir)
        } catch (t: Throwable) {
            Log.e(t)
        }
        Bridge.install(ModernBackend(this))
        runCatching {
            log(
                android.util.Log.INFO,
                TAG,
                "BiliRoaming ${BuildConfig.VERSION_NAME} loaded in $processName, " +
                        "framework ${frameworkName} ${frameworkVersion}, api ${apiVersion}"
            )
        }
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        ModuleBootstrap.onPackageLoaded(param.packageName, processName, param.defaultClassLoader)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        ModuleBootstrap.onPackageLoaded(param.packageName, processName, param.classLoader)
    }

    companion object {
        private const val TAG = "BiliRoaming"
    }
}
