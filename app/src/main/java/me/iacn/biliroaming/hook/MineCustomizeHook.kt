package me.iacn.biliroaming.hook

import android.app.Activity
import android.os.Bundle
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.SettingDialog
import me.iacn.biliroaming.utils.HookCompat
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.findClassOrNull
import me.iacn.biliroaming.utils.getObjectField
import me.iacn.biliroaming.utils.getObjectFieldOrNull
import me.iacn.biliroaming.utils.getVersionCode
import me.iacn.biliroaming.utils.packageName
import me.iacn.biliroaming.utils.hookAfterMethod
import me.iacn.biliroaming.utils.hookBeforeAllMethods
import me.iacn.biliroaming.utils.new
import me.iacn.biliroaming.utils.runCatchingOrNull
import me.iacn.biliroaming.utils.setObjectField
import me.iacn.biliroaming.utils.sPrefs

/**
 * 自定义「我的」界面 + 在「更多服务」里注入「哔哩漫游设置」（B 站 9.x）。
 */
class MineCustomizeHook(classLoader: ClassLoader) : BaseHook(classLoader) {

    override fun startHook() {
        // 9.x 兼容性登记：我的页面条目来自 MenuGroup/MenuGroupV2.getItemList
        val mineGroupHooked = runCatchingOrNull {
            listOf(
                "com.bilibili.lib.homepage.mine.MenuGroup",
                "com.bilibili.lib.homepage.mine.MenuGroupV2"
            ).any { name ->
                name.findClassOrNull(mClassLoader)?.declaredMethods
                    ?.any { it.name == "getItemList" && it.parameterCount == 0 } == true
            }
        } ?: false
        HookCompat.mark("customize_drawer", mineGroupHooked, "MenuGroup.getItemList")

        val hiddenEnabled = sPrefs.getBoolean("hidden", false)
        val hides = if (hiddenEnabled) {
            sPrefs.getStringSet("hided_drawer_items", null) ?: emptySet()
        } else {
            emptySet()
        }

        val groupNames = listOf(
            "com.bilibili.lib.homepage.mine.MenuGroup",
            "com.bilibili.lib.homepage.mine.MenuGroupV2",
        )

        var hooked = 0
        for (name in groupNames) {
            val clazz = name.findClassOrNull(mClassLoader) ?: continue
            val getter = clazz.declaredMethods.firstOrNull {
                it.name == "getItemList" && it.parameterCount == 0
            } ?: continue

            getter.hookAfterMethod { param ->
                val self = param.thisObject
                val groupTitle = runCatchingOrNull { self.getObjectField("title") as? String }
                val isV2 = self.javaClass.name.contains("MenuGroupV2")
                val groupHidden = groupTitle != null && groupTitle in hides
                // 9.23 没有 adapter 注入路径，仍由本 hook 往「更多服务」组末尾注入；
                // 9.1.0 有 adapter 路径时交给 SettingHook 注入到列表最下面，避免重复。
                val useFallbackInject =
                    instance.mineAdapterClass == null || getVersionCode(packageName) >= 9230000

                // 先记录原始条目（包括被整组隐藏的创作中心/游戏中心），
                // 再决定是否把整组清空
                (param.result as? List<*>)?.let { raw ->
                    recordDrawerItems(raw, hides, groupTitle, groupHidden)
                }

                val list = param.result as? List<*> ?: return@hookAfterMethod

                fun applyRules(target: MutableList<Any?>) {
                    if (groupHidden) {
                        if (useFallbackInject && isV2 && groupTitle in MORE_SERVICE_TITLES) {
                            target.removeAll { !isSettingEntry(it) && !isAppPreferenceEntry(it) }
                            runCatchingOrNull { injectSettingItem(target) }
                        } else {
                            // 若 SettingHook 等路径已向该组注入设置入口，整组隐藏时保留设置入口
                            target.removeAll { !isSettingEntry(it) && !isAppPreferenceEntry(it) }
                        }
                    } else {
                        if (hides.isNotEmpty()) {
                            target.removeAll { item -> shouldHide(item, hides) }
                        }
                        if (useFallbackInject && isV2 && groupTitle in MORE_SERVICE_TITLES) {
                            injectSettingItem(target)
                        }
                    }
                }

                // B 站 9.23 会在调用 getItemList() 后原地 .add(设置)，若返回新拷贝会导致「设置」丢失。
                // 优先原地修改原始 MutableList，仅在不可变列表时回退到新建 ArrayList。
                @Suppress("UNCHECKED_CAST")
                val inPlace = (list as? MutableList<Any?>)?.takeIf {
                    !it.javaClass.name.contains("Unmodifiable") &&
                        !it.javaClass.name.contains("EmptyList") &&
                        !it.javaClass.name.contains("SingletonList") &&
                        !it.javaClass.name.contains("Arrays\$ArrayList")
                }
                val mutatedInPlace = inPlace != null && runCatching { applyRules(inPlace) }.isSuccess
                if (!mutatedInPlace) {
                    val fallback = java.util.ArrayList<Any?>(list)
                    applyRules(fallback)
                    param.result = fallback
                }
            }
            hooked++
        }

        // 点击「哔哩漫游设置」会走 bilibili://browser 路由打开内置浏览器；
        // 这里在 startActivity 层拦截，直接弹设置，避免空白网页/分屏。
        Activity::class.java.hookBeforeAllMethods("startActivity") { param ->
            val intent = param.args.firstOrNull { it is android.content.Intent } as? android.content.Intent
            val data = intent?.dataString ?: return@hookBeforeAllMethods
            if (!data.contains(SETTING_MARKER)) return@hookBeforeAllMethods
            param.result = null
            val activity = param.thisObject as? Activity ?: return@hookBeforeAllMethods
            activity.runOnUiThread {
                SettingDialog.show(activity)
            }
        }

        instance.mainActivityClass?.hookAfterMethod("onResume") { param ->
            val activity = param.thisObject as? Activity ?: return@hookAfterMethod
            mainActivity = java.lang.ref.WeakReference(activity)
            activity.window?.decorView?.postDelayed({
                applyBottomBarHides(activity)
            }, 1200L)
            // 游戏中心保留，不再做 UI 隐藏（改为固定图标样式）
        }

        if (hooked > 0) {
            Log.d("startHook: MineCustomize ($hooked groups)")
        }
    }

    private fun recordDrawerItems(
        list: List<Any?>,
        hides: Set<String>,
        category: String?,
        groupHidden: Boolean = false
    ) {
        list.forEach { item ->
            item ?: return@forEach
            if (isSettingEntry(item)) return@forEach
            val title = runCatchingOrNull { item.getObjectField("title") as? String } ?: return@forEach
            if (title.isEmpty()) return@forEach
            if (JsonHook.drawerItems.any { it.name == title }) return@forEach
            val uri = runCatchingOrNull { item.getObjectField("uri") as? String }
            JsonHook.drawerItems.add(
                JsonHook.BottomItem(
                    title,
                    uri,
                    title,
                    !groupHidden && title !in hides,
                    category ?: "常用"
                )
            )
        }
    }

    /**
     * 9.23 的底栏是自绘/Compose，拿不到数据层的 tab 列表，
     * 这里在界面层按文字找到底栏 tab（屏幕底部区域）并隐藏它。
     */
    private fun applyBottomBarHides(activity: Activity) {
        val hides = sPrefs.getStringSet("hided_bottom_items", null) ?: return
        Log.d("MineCustomize: applyBottomBarHides hides=${hides.size}")
        if (hides.isEmpty()) return
        val decor = activity.window?.decorView as? android.view.ViewGroup ?: return
        val screenHeight = activity.resources.displayMetrics.heightPixels
        val threshold = (screenHeight * 0.88).toInt()
        val loc = IntArray(2)

        fun walk(view: android.view.View) {
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
            if (view !is android.widget.TextView) return
            val text = view.text?.toString() ?: return
            if (text !in hides) return
            view.getLocationOnScreen(loc)
            if (loc[1] < threshold) return
            var target: android.view.View = view
            var parent = target.parent
            while (parent is android.view.ViewGroup && parent !== decor) {
                target = parent as android.view.View
                parent = target.parent
                if (target.height in 1 until screenHeight / 8) break
            }
            target.visibility = android.view.View.GONE
            Log.d("MineCustomize: 隐藏底栏 tab $text")
        }

        runCatching { walk(decor) }
    }

    private fun isAppPreferenceEntry(item: Any?): Boolean {
        item ?: return false
        val uri = runCatchingOrNull { item.getObjectFieldOrNull("uri") as? String }
        if (uri != null && (uri.contains("main/preference") || uri.contains("main/setting"))) {
            return true
        }
        val title = runCatchingOrNull { item.getObjectFieldOrNull("title") as? String }
        return title == "\u8bbe\u7f6e" || title == "\u8a2d\u7f6e"
    }

    private fun isSettingEntry(item: Any?): Boolean {
        item ?: return false
        val uri = runCatchingOrNull { item.getObjectFieldOrNull("uri") as? String }
        if (uri == SETTING_URI || uri == SettingHook.SETTING_URI || uri?.contains(SETTING_MARKER) == true) {
            return true
        }
        val title = runCatchingOrNull { item.getObjectFieldOrNull("title") as? String }
        return title == SETTING_TITLE
    }

    private fun shouldHide(item: Any?, hides: Set<String>): Boolean {
        item ?: return false
        if (isSettingEntry(item)) return false
        // 旧版保存的数字 id 在 9.23 可能被复用，按 id 隐藏会误伤（例如把「设置」藏掉），
        // 因此只按标题 / URI 匹配。
        val title = runCatchingOrNull { item.getObjectField("title") as? String }
        if (title != null && title in hides) return true
        val uri = runCatchingOrNull { item.getObjectField("uri") as? String }
        if (uri != null && uri in hides) return true
        return false
    }

    private fun injectSettingItem(list: MutableList<Any?>) {
        if (list.any { it?.getObjectFieldOrNull("uri") == SETTING_URI }) return

        val itemClass = list.firstOrNull { it != null }?.javaClass
            ?: "com.bilibili.lib.homepage.mine.MenuGroupV2\$Item".findClassOrNull(mClassLoader)
            ?: return
        if (!itemClass.name.contains("MenuGroupV2")) return

        val template = list.firstOrNull { it != null && it.getObjectFieldOrNull("uri") is String }
            ?: list.firstOrNull { it != null }

        val item = runCatchingOrNull { itemClass.new() } ?: return
        if (template != null) {
            for (field in itemClass.declaredFields) {
                runCatching {
                    field.isAccessible = true
                    field.set(item, field.get(template))
                }
            }
        }
        runCatchingOrNull { item.setObjectField("id", SETTING_ID.toLong()) }
            ?: runCatchingOrNull { item.setObjectField("id", SETTING_ID) }
        item.setObjectField("title", SETTING_TITLE)
        item.setObjectField("uri", SETTING_URI)
        item.setObjectField(
            "icon",
            "https://i0.hdslb.com/bfs/album/276769577d2a5db1d9f914364abad7c5253086f6.png"
        )
        runCatching { item.setObjectField("bizKey", "biliroaming_setting") }
        runCatching { item.setObjectField("visible", true) }

        list.add(item)
        Log.d("MineCustomize: 注入设置入口成功（更多服务）")
    }

    companion object {
        val CREATION_CENTER_TITLES = setOf("\u521b\u4f5c\u4e2d\u5fc3", "\u5275\u4f5c\u4e2d\u5fc3")
        val MORE_SERVICE_TITLES = setOf("\u66f4\u591a\u670d\u52a1", "\u66f4\u591a\u670d\u52d9")
        var mainActivity: java.lang.ref.WeakReference<Activity>? = null
        private const val SETTING_TITLE = "哔哩漫游设置"
        private const val SETTING_URI = "bilibili://browser?url=https%3A%2F%2Fbiliroaming.local%2Fsetting"
        private const val SETTING_ID = 114514
        const val SETTING_MARKER = "biliroaming.local"
    }
}
