package me.iacn.biliroaming.hook

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*

class VipSectionHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    companion object {
        private val LEGACY_VIP_CONTAINER_IDS = arrayOf(
            "rl_vip_container",
            "vip_section",
            "vip_layout",
            "mine_vip_container"
        )
        private const val GRADIENT_HEIGHT_DP = 28f
    }

    override fun startHook() {
        val enabled = sPrefs.getBoolean("hidden", false) &&
            sPrefs.getBoolean("remove_vip_section", false)
        val hitReasons = mutableListOf<String>()

        val homeUserCenterClass = instance.homeUserCenterClass
            ?: "tv.danmaku.bili.ui.main2.mine.HomeUserCenterFragment".findClassOrNull(mClassLoader)
        val vipModuleManagerClass =
            "tv.danmaku.bili.ui.main2.mine.modularvip.MineVipModuleManager".findClassOrNull(mClassLoader)
        val vipComposeKtClass =
            "tv.danmaku.bili.ui.main2.mineV2.ui.MineVipModuleComposeKt".findClassOrNull(mClassLoader)

        if (vipComposeKtClass != null) hitReasons.add("MineVipModuleComposeKt")
        if (vipModuleManagerClass != null) hitReasons.add("MineVipModuleManager")
        if (homeUserCenterClass != null) hitReasons.add("HomeUserCenterFragment")

        HookCompat.mark(
            "remove_vip_section",
            hitReasons.isNotEmpty(),
            hitReasons.joinToString("+").ifEmpty { "MineVipModuleManager" }
        )

        if (!enabled) return
        Log.d("startHook: VipSectionHook (${hitReasons.joinToString("+")})")

        /**
         * 保留 mine_vip_layout_refactoring 内部的底部渐变遮罩（id/shadow，即 ic_mine_vip_entrance_shadow）
         * 并压缩高度至 28dp，只隐藏大会员卡片本身（id/container），让头图自然过渡到底部列表。
         */
        fun collapseModularVipToGradient(modularRoot: View?) {
            val group = modularRoot as? ViewGroup ?: run {
                modularRoot?.visibility = View.GONE
                return
            }
            val shadowId = getId("shadow")
            var shadowView: View? = if (shadowId != 0) group.findViewById(shadowId) else null
            if (shadowView == null && group.childCount > 0) {
                val first = group.getChildAt(0)
                if (first !is ViewGroup) shadowView = first
            }
            if (shadowView == null) {
                group.visibility = View.GONE
                return
            }

            group.visibility = View.VISIBLE
            group.setOnClickListener(null)
            group.isClickable = false
            group.isFocusable = false

            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child === shadowView) {
                    child.visibility = View.VISIBLE
                    val targetH = (GRADIENT_HEIGHT_DP * child.resources.displayMetrics.density).toInt()
                    val lp = child.layoutParams
                    if (lp != null && lp.height != targetH) {
                        lp.height = targetH
                        child.layoutParams = lp
                    }
                } else {
                    child.visibility = View.GONE
                }
            }
        }

        fun hideVipViews(root: View?) {
            root ?: return
            val modularId = getId("mine_vip_layout_refactoring")
            if (modularId != 0) {
                root.findViewById<View>(modularId)?.let { collapseModularVipToGradient(it) }
            }
            LEGACY_VIP_CONTAINER_IDS.forEach { name ->
                val id = getId(name)
                if (id != 0) {
                    root.findViewById<View>(id)?.visibility = View.GONE
                }
            }
        }

        fun hideManagerBinding(manager: Any?) {
            manager ?: return
            val binding = runCatchingOrNull {
                manager.javaClass.declaredFields.firstOrNull { f ->
                    val n = f.type.name
                    !n.startsWith("java.") && !n.startsWith("kotlin.") &&
                        !n.startsWith("kotlinx.") && !n.startsWith("androidx.")
                }?.apply { isAccessible = true }?.get(manager)
            } ?: return
            val rootView = runCatchingOrNull {
                binding.callMethodOrNull("getRoot") as? View
            } ?: runCatchingOrNull {
                binding.javaClass.declaredFields.firstOrNull {
                    ViewGroup::class.java.isAssignableFrom(it.type)
                }?.apply { isAccessible = true }?.get(binding) as? View
            }
            collapseModularVipToGradient(rootView)
        }

        // 1. B站 9.x Compose 版「我的」页大会员横幅（MineVipModuleComposeKt.MineVipModule）
        vipComposeKtClass?.declaredMethods
            ?.filter { m ->
                val p = m.parameterTypes
                p.size == 4 &&
                    p[0].name == "androidx.compose.ui.Modifier" &&
                    p[1].name.startsWith("tv.danmaku.bili.ui.main2.mineV2.") &&
                    p[2].name == "androidx.compose.runtime.Composer" &&
                    p[3] == Int::class.javaPrimitiveType
            }
            ?.forEach { method ->
                method.hookBeforeMethod { param ->
                    HookCompat.markFired("remove_vip_section")
                    param.result = null
                }
            }

        // 2. B站 9.x View 版模块化大会员横幅（MineVipModuleManager）
        vipModuleManagerClass?.let { cls ->
            cls.hookAfterAllConstructors { param ->
                hideManagerBinding(param.thisObject)
            }
            // update(AccountMine, Boolean)
            cls.declaredMethods
                .filter { m ->
                    val p = m.parameterTypes
                    p.size == 2 &&
                        p[0].name.endsWith("AccountMine") &&
                        p[1] == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    method.hookBeforeMethod { param ->
                        HookCompat.markFired("remove_vip_section")
                        hideManagerBinding(param.thisObject)
                        param.result = null
                    }
                }
        }

        // 3. HomeUserCenterFragment：创建视图与数据刷新后保留渐变过渡并隐藏卡片
        homeUserCenterClass?.let { clazz ->
            clazz.hookAfterMethod(
                "onViewCreated",
                View::class.java,
                Bundle::class.java
            ) { param ->
                val obj = param.thisObject ?: return@hookAfterMethod
                val view = param.args[0] as? View
                hideVipViews(view)

                // 兼容旧版 MineVipModuleManager(isTeenager: Boolean)
                val manager = runCatchingOrNull {
                    clazz.declaredFields.singleOrNull {
                        it.type.name.contains("MineVipModuleManager")
                    }?.apply { isAccessible = true }?.get(obj)
                }
                if (manager != null) {
                    hideManagerBinding(manager)
                    runCatchingOrNull {
                        manager.javaClass.declaredMethods.firstOrNull {
                            it.parameterCount == 1 && it.parameterTypes[0] == Boolean::class.javaPrimitiveType
                        }?.apply { isAccessible = true }?.invoke(manager, true)
                    }
                }
            }

            // 每次 AccountMine 刷新 UI 后再整理一次容器
            clazz.declaredMethods
                .filter { m ->
                    m.parameterTypes.any { it.name.endsWith("AccountMine") }
                }
                .forEach { method ->
                    method.hookAfterMethod { param ->
                        val root = runCatchingOrNull {
                            param.thisObject?.callMethodOrNull("getView") as? View
                        }
                        hideVipViews(root)
                    }
                }
        }
    }
}
