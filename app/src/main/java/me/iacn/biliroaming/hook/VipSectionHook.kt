package me.iacn.biliroaming.hook

import android.os.Bundle
import android.view.View
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.hookAfterMethod
import me.iacn.biliroaming.utils.runCatchingOrNull
import me.iacn.biliroaming.utils.sPrefs


class VipSectionHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    override fun startHook() {
        if (!sPrefs.getBoolean("hidden", false)
            || !sPrefs.getBoolean("remove_vip_section", false)
        ) return

        instance.homeUserCenterClass?.hookAfterMethod(
            "onViewCreated",
            View::class.java,
            Bundle::class.java
        ) { param ->
            // 类结构随版本变化频繁：所有反射查找都做容错，找不到就静默跳过
            val obj = param.thisObject ?: return@hookAfterMethod
            val clazz = instance.homeUserCenterClass ?: return@hookAfterMethod
            val field = runCatchingOrNull {
                clazz.declaredFields.singleOrNull {
                    // $mineVipModuleManager
                    it.type.toString().contains("MineVipModuleManager")
                }
            } ?: return@hookAfterMethod
            val vipModuleManager = runCatchingOrNull {
                field.isAccessible = true
                field.get(obj)
            } ?: return@hookAfterMethod

            val method = vipModuleManager.javaClass.declaredMethods.firstOrNull {
                // $method(isTeenager: Boolean)
                it.parameterCount == 1 && it.parameterTypes[0] == Boolean::class.java
            } ?: return@hookAfterMethod
            runCatchingOrNull {
                method.isAccessible = true
                method.invoke(vipModuleManager, true)
            }
        }
    }
}
