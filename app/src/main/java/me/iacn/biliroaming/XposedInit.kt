package me.iacn.biliroaming

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import me.iacn.biliroaming.xposed.LegacyBackend
import me.iacn.biliroaming.xposed.Bridge

/**
 * 旧版 Xposed 模块入口（`assets/xposed_init`）。
 *
 * 只负责把模块路径交给 [LegacyBackend]，真正的功能都在 [ModuleBootstrap] 里，
 * 这样同一套代码可以被新版 libxposed 入口 [BiliRoamingModule] 复用。
 */
class XposedInit : IXposedHookLoadPackage, IXposedHookZygoteInit {

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        LegacyBackend.install(startupParam.modulePath)
    }

    override fun handleLoadPackage(lpparam: LoadPackageParam) {
        if (!Bridge.installed) {
            // 个别旧框架不回调 initZygote，此时通过类名反查模块路径
            runCatching { LegacyBackend.install(moduleApkPath()) }
        }
        ModuleBootstrap.onPackageLoaded(lpparam.packageName, lpparam.processName, lpparam.classLoader)
    }

    private fun moduleApkPath(): String =
        XposedInit::class.java.protectionDomain?.codeSource?.location?.path ?: ""
}
