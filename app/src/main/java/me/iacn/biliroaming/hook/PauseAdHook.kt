package me.iacn.biliroaming.hook

import android.content.Context
import android.view.View
import me.iacn.biliroaming.utils.HookCompat
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.callMethodOrNull
import me.iacn.biliroaming.utils.findClassOrNull
import me.iacn.biliroaming.utils.hookAfterAllMethods
import me.iacn.biliroaming.utils.hookBeforeAllMethods
import me.iacn.biliroaming.utils.replaceMethod
import me.iacn.biliroaming.utils.runCatchingOrNull
import me.iacn.biliroaming.utils.sPrefs
import java.lang.reflect.Proxy

/**
 * 净化暂停广告（暂停视频时弹出的广告页/倒计时条）。
 *
 * - 数据层：`VDPausedPage.decodeViewEndPagePausedPage` 返回 null；`requestPausedPage` 返回空结果代理对象；
 *   `getCountDownView` 返回隐藏的占位 View；
 * - 面板层：`AdPausedPagePanel` 与 `AbstractBrandPausedPagePanel` 拦截全部 `onShow` 重载，
 *   阻止弹窗显示（并兜底调用 `requestDismiss(false)` / `requestDismiss()`）。
 */
class PauseAdHook(classLoader: ClassLoader) : BaseHook(classLoader) {

    override fun startHook() {
        val vdPausedPage = "com.bilibili.ad.adview.videodetail.pausedpage.VDPausedPage"
            .findClassOrNull(mClassLoader)
        val panel = "com.bilibili.ad.adview.videodetail.pausedpage.AdPausedPagePanel"
            .findClassOrNull(mClassLoader)
        val brandPanel = "com.bilibili.ad.adview.videodetail.pausedpage.brand.base.AbstractBrandPausedPagePanel"
            .findClassOrNull(mClassLoader)

        val vdMethods = vdPausedPage?.declaredMethods?.filter {
            it.name == "decodeViewEndPagePausedPage" ||
                it.name == "requestPausedPage" ||
                it.name == "getCountDownView"
        }.orEmpty()
        val panels = listOfNotNull(panel, brandPanel).filter { cls ->
            cls.declaredMethods.any { it.name == "onShow" }
        }

        HookCompat.mark(
            "purify_pause_ad",
            vdMethods.isNotEmpty() || panels.isNotEmpty(),
            when {
                vdMethods.isNotEmpty() -> "VDPausedPage(${vdMethods.joinToString(",") { it.name }})"
                panels.isNotEmpty() -> panels.joinToString(",") { it.simpleName + ".onShow" }
                else -> "找不到暂停广告入口"
            }
        )

        if (!sPrefs.getBoolean("hidden", false)) return
        if (!sPrefs.getBoolean("purify_pause_ad", false)) return

        val resultIface = "kntr.app.ad.base.protocol.biz.vd.pausedpage.IAdPausedPageRequestResult"
            .findClassOrNull(mClassLoader)

        if (vdMethods.isNotEmpty()) {
            Log.d("startHook: PauseAd (${vdMethods.size} VDPausedPage methods)")
            vdMethods.forEach { m ->
                when (m.name) {
                    "decodeViewEndPagePausedPage" -> m.replaceMethod { null }
                    "requestPausedPage" -> if (resultIface != null) {
                        val emptyResult = createEmptyPausedPageResult(resultIface)
                        m.replaceMethod { emptyResult }
                    }
                    "getCountDownView" -> if (m.parameterTypes.firstOrNull() == Context::class.java) {
                        m.replaceMethod { param ->
                            runCatching {
                                View(param.args[0] as Context).apply {
                                    visibility = View.GONE
                                }
                            }.getOrNull()
                        }
                    }
                }
            }
        }
        panels.forEach { cls ->
            Log.d("startHook: PauseAd (${cls.simpleName}.onShow)")
            cls.hookBeforeAllMethods("onShow") { param ->
                param.result = null
            }
            cls.hookAfterAllMethods("onShow") { param ->
                runCatchingOrNull {
                    param.thisObject.callMethodOrNull("requestDismiss", false)
                        ?: param.thisObject.callMethodOrNull("requestDismiss")
                }
            }
        }
    }

    private fun createEmptyPausedPageResult(iface: Class<*>): Any =
        Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { proxy, method, args ->
            when (method.name) {
                "equals" -> args != null && args.isNotEmpty() && proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "BiliRoamingEmptyPausedPageResult"
                else -> when (val ret = method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    Double::class.javaPrimitiveType -> 0.0
                    Short::class.javaPrimitiveType -> 0.toShort()
                    Byte::class.javaPrimitiveType -> 0.toByte()
                    Char::class.javaPrimitiveType -> '\u0000'
                    Void.TYPE -> null
                    String::class.java -> ""
                    else -> when {
                        List::class.java.isAssignableFrom(ret) ||
                            Collection::class.java.isAssignableFrom(ret) -> emptyList<Any?>()
                        Map::class.java.isAssignableFrom(ret) -> emptyMap<Any?, Any?>()
                        ret.isEnum -> {
                            val constants = ret.enumConstants
                            constants?.firstOrNull {
                                val n = (it as? Enum<*>)?.name?.uppercase().orEmpty()
                                n.contains("EMPTY") || n.contains("NO_") || n.contains("NONE") ||
                                    n.contains("FAIL") || n.contains("ERROR") || n.contains("CANCEL")
                            } ?: constants?.firstOrNull {
                                val n = (it as? Enum<*>)?.name?.uppercase().orEmpty()
                                !n.contains("SUCCESS") && !n.contains("OK")
                            } ?: constants?.lastOrNull()
                        }
                        else -> null
                    }
                }
            }
        }
}
