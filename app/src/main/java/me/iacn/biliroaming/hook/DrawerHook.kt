package me.iacn.biliroaming.hook

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*

/**
 * 免责声明：本 hook 依赖 Activity 的 View 层级，把首页整体包进 DrawerLayout。
 * 只在手机形态（smallestScreenWidthDp < 600）启用；平板/大屏现在都是响应式布局，
 * 强开侧边栏会导致首页容器错位甚至崩溃，因此在平板上自动跳过（见 startHook）。
 */
class DrawerHook(classLoader: ClassLoader) : BaseHook(classLoader) {

    private var drawerLayout: Any? = null
    private var navView: View? = null

    override fun startHook() {
        val config = currentContext.resources.configuration
        val isPhone = config.smallestScreenWidthDp < 600
        val mineClass = instance.homeUserCenterClass
            ?: "tv.danmaku.bili.ui.main2.mine.HomeUserCenterFragment".findClassOrNull(mClassLoader)
        val drawerClass = instance.drawerLayoutClass
        HookCompat.mark(
            "drawer",
            isPhone && mineClass != null && drawerClass != null,
            when {
                !isPhone -> "平板/大屏不适用"
                mineClass == null -> "找不到 HomeUserCenterFragment"
                drawerClass == null -> "找不到 DrawerLayout"
                else -> ""
            }
        )
        if (!sPrefs.getBoolean("drawer", false)) return

        // 平板/大屏走响应式布局，强开侧边栏会出问题，这里按设备形态自动跳过
        if (!isPhone) {
            Log.d("startHook: DrawerHook skipped (tablet/large screen)")
            Log.toast("平板/大屏为响应式布局，已跳过侧边栏")
            return
        }

        // B 站 9.x 的首页结构（Fragment 容器 + 底栏）已变，旧实现会把首页容器拆掉，
        // 导致启动时 HomeFrameFragment 找不到 content_layout 而崩溃，这里直接跳过。
        val versionCode = getVersionCode(packageName)

        if (mineClass == null) {
            Log.d("startHook: DrawerHook skipped (HomeUserCenter class missing)")
            return
        }

        Log.d("startHook: DrawerHook")

        runCatching {
            instance.kanbanCallbackClass?.new(null)?.callMethod(instance.kanbanCallback(), null)
        }

        instance.mainActivityClass?.hookAfterMethod("onCreate", Bundle::class.java) { param ->
            val self = param.thisObject as Activity
            val content = self.findViewById<ViewGroup>(android.R.id.content)
            val view = content.getChildAt(0)
            (view.parent as ViewGroup).removeViewInLayout(view)

            // 把原首页内容包进 FrameLayout，并在左上角头像位置盖一个透明热区，用于打开抽屉
            val container = android.widget.FrameLayout(self)
            container.addView(
                view,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            val hot = View(self)
            hot.setOnClickListener {
                try {
                    drawerLayout?.callMethod(instance.openDrawer(), navView, true)
                } catch (e: Throwable) {
                    Log.e(e)
                }
            }
            val density = self.resources.displayMetrics.density
            container.addView(
                hot,
                android.widget.FrameLayout.LayoutParams(
                    (72 * density).toInt(),
                    (64 * density).toInt(),
                    Gravity.TOP or Gravity.START
                ).apply { topMargin = (44 * density).toInt() }
            )

            drawerLayout = instance.drawerLayoutClass?.new(self)
            drawerLayout?.callMethod(
                "addView", container, 0,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            val homeFragment = mineClass?.new()
            val fragmentManager = self.callMethod("getSupportFragmentManager")
            fragmentManager?.callMethod("beginTransaction")?.callMethod("add", homeFragment, "home")
                ?.callMethod("commit")
            fragmentManager?.callMethod("executePendingTransactions")

            self.setContentView(drawerLayout as View)
        }

        val createHooker: Hooker = { param ->
            val self = param.thisObject as Activity
            val fragmentManager = self.callMethod("getSupportFragmentManager")
            navView = fragmentManager?.callMethod("findFragmentByTag", "home")
                ?.callMethodAs<View>("getView")

            // 手机端：抽屉占屏幕宽度 86%，右侧仍露出首页
            val drawerWidth = (self.resources.displayMetrics.widthPixels * 0.86f).toInt()
            val layoutParams = instance.drawerLayoutParamsClass?.new(
                ViewGroup.MarginLayoutParams(
                    drawerWidth,
                    ViewGroup.MarginLayoutParams.MATCH_PARENT
                )
            )
            layoutParams?.javaClass?.fields?.forEach { f ->
                when (f.name) {
                    "width" -> { f.isAccessible = true; f.set(layoutParams, drawerWidth) }
                    "gravity" -> { f.isAccessible = true; f.set(layoutParams, Gravity.START) }
                }
            }
            navView?.let { v ->
                (v.parent as? ViewGroup)?.removeView(v)
                drawerLayout?.callMethod("addView", v, 1, layoutParams)
            }
        }

        instance.mainActivityClass?.runCatching {
            getDeclaredMethod(
                "onPostCreate",
                Bundle::class.java
            )
        }?.onSuccess { it.hookAfterMethod(createHooker) }

        instance.mainActivityClass?.runCatching { getDeclaredMethod("onStart") }
            ?.onSuccess { it.hookAfterMethod(createHooker) }

        instance.mainActivityClass?.replaceMethod("onBackPressed") { param ->
            try {
                if (drawerLayout?.callMethodAs<Boolean>(instance.isDrawerOpen(), navView) == true) {
                    drawerLayout?.callMethod(instance.closeDrawer(), navView, true)
                } else {
                    param.invokeOriginalMethod()
                }
            } catch (e: Throwable) {
                param.invokeOriginalMethod()
            }
        }

        "tv.danmaku.bili.ui.main2.basic.BaseMainFrameFragment".hookAfterMethod(
            mClassLoader,
            "onViewCreated",
            View::class.java,
            Bundle::class.java
        ) { param ->
            val id = getId("avatar_layout")
            (param.args[0] as View).findViewById<View>(id)?.setOnClickListener {
                try {
                    drawerLayout?.callMethod(instance.openDrawer(), navView, true)
                } catch (e: Throwable) {
                    Log.e(e)
                }
            }
        }

    }
}
