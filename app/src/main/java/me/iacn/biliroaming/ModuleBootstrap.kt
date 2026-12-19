package me.iacn.biliroaming

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.future.future
import me.iacn.biliroaming.hook.*
import me.iacn.biliroaming.utils.*
import me.iacn.biliroaming.xposed.Bridge
import me.iacn.biliroaming.xposed.Unhook
import java.util.Collections
import java.util.concurrent.CompletableFuture

/**
 * 模块主体逻辑，与具体 hook 框架无关。
 *
 * 旧框架（[XposedInit]）与新版 libxposed 框架（[BiliRoamingModule]）都从这里进入。
 */
object ModuleBootstrap {

    private val startedPackages: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val hookers = ArrayList<BaseHook>()
    private var lateInitHook: Unhook? = null

    @JvmStatic
    fun onPackageLoaded(packageName: String, processName: String, classLoader: ClassLoader) {
        if (!startedPackages.add(packageName)) return
        try {
            if (BuildConfig.APPLICATION_ID == packageName) {
                MainActivity.Companion::class.java.name.replaceMethod(classLoader, "isModuleActive") { true }
                return
            }
            if (!Constant.BILIBILI_PACKAGE_NAME.containsValue(packageName) &&
                "tv.danmaku.bili.MainActivityV2".findClassOrNull(classLoader) == null
            ) return
            android.util.Log.e("BROPEN", "onPackageLoaded pkg=$packageName proc=$processName")
            Log.d("TABPROBE boot pkg=$packageName proc=$processName")
            Log.d("Bootstrap: onPackageLoaded $processName")
            if (!processName.contains(":")) {
                try {
                    TabResponseHook.installNow(classLoader)
                } catch (e: Throwable) {
                    android.util.Log.e("BRDEBUG", "installNow failed", e)
                }
            }
            Application::class.java.hookBeforeMethod(
                "attachBaseContext",
                android.content.Context::class.java
            ) { param ->
                android.util.Log.e("BROPEN", "attachBaseContext proc=$processName")
                Log.d("Bootstrap: attachBaseContext")
                if (!processName.contains(":")) {
                    runCatching {
                        val app = param.thisObject as Application
                        BottomBarHook.installEarly(app, classLoader)
                        TabResponseHook.installEarly(app, classLoader)
                    }
                }
            }
            Instrumentation::class.java.hookBeforeMethod(
                "callApplicationOnCreate",
                Application::class.java
            ) { param ->
                Log.d("Bootstrap: callApplicationOnCreate")
                android.util.Log.e("BROPEN", "onCreate proc=$processName")
                val application = param.args[0] as Application
                AppHelper.setApplication(application)
                val context = application
                when {
                    !processName.contains(":") -> startMain(processName, classLoader, context)
                    processName.endsWith(":web") -> startWeb(classLoader, context)
                    processName.endsWith(":download") -> startDownload(classLoader, context)
                }
            }
            lateInitHook = Activity::class.java.hookBeforeMethod("onResume") {
                lateInitHook?.unhook()
                lateInitHook = null
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    startLateHook()
                }
            }
        } catch (t: Throwable) {
            Log.e(t)
            Log.toast("初始化失败：${t.message}")
        }
    }

    private fun startMain(processName: String, classLoader: ClassLoader, context: Context) {
        if (shouldSaveLog) {
            startLog()
        }
        Log.d("BiliBili process launched ...")
        Log.d(
            "BiliRoaming version: ${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) " +
                    "from ${ModuleRuntime.path}${if (isBuiltIn) "(BuiltIn)" else ""} backend ${Bridge.backend.name}"
        )
        Log.d("Bilibili version: ${getPackageVersion(packageName)} (${if (is64) "64" else "32"}bit)")
        Log.d("SDK: ${android.os.Build.VERSION.RELEASE}(${android.os.Build.VERSION.SDK_INT}); Phone: ${android.os.Build.BRAND} ${android.os.Build.MODEL}")
        Log.d("Config: ${sPrefs.all}")
        Log.toast(
            "哔哩漫游已激活${
                if (sPrefs.getBoolean("main_func", false) &&
                    (!sPrefs.getString("hk_server", null).isNullOrEmpty() ||
                            !sPrefs.getString("th_server", null).isNullOrEmpty() ||
                            !sPrefs.getString("tw_server", null).isNullOrEmpty() ||
                            !sPrefs.getString("cn_server", null).isNullOrEmpty())
                ) ""
                else "。\n但未启用番剧解锁功能，请检查解析服务器设置。"
            }\n请勿在B站任何地方宣传漫游。\n漫游插件开源免费，谨防被骗。"
        )

        ModuleRuntime.country = MainScope().future(Dispatchers.IO) {
            when (fetchJson(Constant.zoneUrl)?.optJSONObject("data")
                ?.optInt("country_code", 0)?.or(0)) {
                86 -> "cn"
                852, 853 -> "hk"
                886 -> "tw"
                else -> "global"
            }.also { Log.d("当前地区: $it") }
        }

        BiliBiliPackage(classLoader, context)
        if (BuildConfig.DEBUG) {
            startHook { SSLHook(classLoader) }
        }
        listOf(
            { KillDelayBootHook(classLoader) },
            { HintHook(classLoader) },
            { PegasusHook(classLoader) },
            { CustomThemeHook(classLoader) },
            { TeenagersModeHook(classLoader) },
            { JsonHook(classLoader) },
            { TabResponseHook(classLoader) },
            { MineCustomizeHook(classLoader) },
            { BottomBarHook(classLoader) },
            { GsonHook(classLoader) },
            { KotlinxJsonHook(classLoader) },
            { SettingHook(classLoader) },
            { SplashHook(classLoader) },
            { SplashAdBlockHook(classLoader) },
            { EnvHook(classLoader) },
            { DrawerHook(classLoader) },
            { ProtoBufHook(classLoader) },
            { PlayArcConfHook(classLoader) },
            { StartActivityHook(classLoader) },
            { DialogBlurBackgroundHook(classLoader) },
            { BlockUpdateHook(classLoader) },
            { MultiWindowHook(classLoader) },
        ).forEach { startHook(it) }

        deferredHookCreators = listOf(
            { BangumiSeasonHook(classLoader) },
            { BangumiPlayUrlHook(classLoader) },
            { ShareHook(classLoader) },
            { AutoLikeHook(classLoader) },
            { PauseAdHook(classLoader) },
            { DownloadThreadHook(classLoader) },
            { MusicNotificationHook(classLoader) },
            { CoverHook(classLoader) },
            { SubtitleHook(classLoader) },
            { CopyHook(classLoader) },
            { CopyCommentHook(classLoader) },
            { LiveRoomHook(classLoader) },
            { QualityHook(classLoader) },
            { DynamicHook(classLoader) },
            { TryWatchVipQualityHook(classLoader) },
            { AllowMiniPlayHook(classLoader) },
            { FullStoryHook(classLoader) },
            { PlayerLongPressHook(classLoader) },
            { VipSectionHook(classLoader) },
            { CommentImageHook(classLoader) },
            { WebViewHook(classLoader) },
            { P2pHook(classLoader) },
            { DanmakuHook(classLoader) },
            { BangumiPageAdHook(classLoader) },
            { VideoQualityHook(classLoader) },
            { UposReplaceHook(classLoader) },
            { SpeedHook(classLoader) },
            { LiveQualityHook(classLoader) },
            { StoryPlayerAdHook(classLoader) },
            { LongPressSpeed(classLoader) },
            { SkipVideoAd(classLoader) },
        )

        // 启动 20s 后结算兼容性：登记过但从未触发的 hook 点判定为 9.x 不支持
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching { HookCompat.settle() }
        }, 20_000L)
    }

    private fun startWeb(classLoader: ClassLoader, context: Context) {
        BiliBiliPackage(classLoader, context)
        CustomThemeHook(classLoader).insertColorForWebProcess()
        startHook { WebViewHook(classLoader) }
        startHook { ShareHook(classLoader) }
        startHook { DialogBlurBackgroundHook(classLoader) }
        startHook { RewardAdHook(classLoader) }
    }

    private fun startDownload(classLoader: ClassLoader, context: Context) {
        BiliBiliPackage(classLoader, context)
        startHook { BangumiPlayUrlHook(classLoader) }
    }

    private fun startHook(hookerCreater: () -> BaseHook) {
        try {
            val hooker = hookerCreater()
            hookers.add(hooker)
            hooker.startHook()
        } catch (e: Throwable) {
            Log.e(e)
            Log.toast("出现错误\n${e.message}\n部分功能可能失效。${e.stackTrace.joinToString("\n")}")
        }
    }

    private fun startHook(hooker: BaseHook) = startHook { hooker }

    private var deferredHookCreators: List<() -> BaseHook> = emptyList()

    private fun startLateHook() {
        val pending = deferredHookCreators
        deferredHookCreators = emptyList()
        pending.forEach { startHook(it) }
        hookers.forEach {
            try {
                it.lateInitHook()
            } catch (e: Throwable) {
                Log.e(e)
                Log.toast("出现错误\n${e.message}\n部分功能可能失效。${e.stackTrace.joinToString("\n")}")
            }
        }
    }

    private fun startLog() = try {
        if (logFile.exists()) {
            if (oldLogFile.exists()) {
                oldLogFile.delete()
            }
            logFile.renameTo(oldLogFile)
        }
        logFile.delete()
        logFile.createNewFile()
        Runtime.getRuntime().exec(
            arrayOf(
                "logcat",
                "-T",
                "100",
                "-f",
                logFile.absolutePath
            )
        )
    } catch (e: Throwable) {
        Log.e(e)
        null
    }
}
