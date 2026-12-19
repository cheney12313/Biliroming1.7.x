package me.iacn.biliroaming.hook

import me.iacn.biliroaming.utils.HookCompat
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.hookBeforeMethod
import me.iacn.biliroaming.utils.sPrefs
import me.iacn.biliroaming.utils.findClassOrNull

/**
 * 开屏广告屏蔽（B 站 9.x）。
 *
 * 9.x 把开屏数据换成了 `tv.danmaku.bili.splash.ad.model.SplashListResponse` /
 * `SplashShowResponse`，而且很可能在进程启动早期（ContentProvider 阶段）就完成解析，
 * 等到普通 JSON hook 安装时数据已经进内存了。
 *
 * 这里不再依赖“解析时拦截”，而是直接 hook 这两个模型的 List 类型 getter，
 * 无论数据从网络、缓存还是预加载来，展示时拿到的都是空列表。
 */
class SplashAdBlockHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    override fun startHook() {
        HookCompat.mark(
            "splash_ad_block",
            targetClassNames.any { it.findClassOrNull(mClassLoader) != null },
            "开屏广告模型类"
        )
        if (!sPrefs.getBoolean("hidden", false)) return
        if (!sPrefs.getBoolean("purify_splash", false)) return

        var hooked = 0
        targetClassNames.forEach { className ->
            val clazz = className.findClassOrNull(mClassLoader) ?: return@forEach
            clazz.declaredMethods
                .filter { method ->
                    method.name.startsWith("get") &&
                            method.parameterCount == 0 &&
                            java.util.List::class.java.isAssignableFrom(method.returnType)
                }
                .forEach { method ->
                    val getterName = method.name
                    method.hookBeforeMethod { param ->
                        param.result = ArrayList<Any>()
                        Log.d("splash blocked: ${clazz.simpleName}.$getterName")
                    }
                    hooked++
                }
        }
        if (hooked > 0) {
            Log.d("startHook: SplashAdBlock ($hooked getters)")
        }
    }

    companion object {
        private val targetClassNames = listOf(
            "tv.danmaku.bili.splash.ad.model.SplashListResponse",
            "tv.danmaku.bili.splash.ad.model.SplashShowResponse",
        )
    }
}
