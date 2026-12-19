package me.iacn.biliroaming.hook

import android.app.Application
import android.content.Context
import me.iacn.biliroaming.utils.HookCompat
import me.iacn.biliroaming.utils.getVersionCode
import me.iacn.biliroaming.utils.packageName
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.findClassOrNull
import me.iacn.biliroaming.utils.hookAfterAllConstructors
import me.iacn.biliroaming.utils.hookAfterMethod
import me.iacn.biliroaming.utils.runCatchingOrNull
import me.iacn.biliroaming.utils.sPrefs

/**
 * 底栏自定义（B 站 9.x）。
 *
 * 9.23 的底栏配置由服务端下发 JSON（"bottom":[{"name":...,"tab_id":...}]）。
 * 常规 hook 时机（Application.onCreate）晚于启动期 ContentProvider 的预热，
 * 配置在那之前就解析好了，所以这里额外提供 attachBaseContext 阶段的「早装」入口。
 */
class BottomBarHook(classLoader: ClassLoader) : BaseHook(classLoader) {

    override fun startHook() {
        // 9.x 起底栏数据由 TabResponseHook（HomeFrameViewModel）接管，旧 okhttp JSON 过滤在 9.x 不生效
        if (runCatchingOrNull { getVersionCode(packageName) } ?.let { it >= 9000000 } == true) {
            HookCompat.mark("bottom_bar_legacy", false, "9.x 由 TabResponseHook 接管")
            return
        }
        if (!sPrefs.getBoolean("hidden", false)) return
        val count = installHooks(mClassLoader) {
            sPrefs.getStringSet("hided_bottom_items", null)
        }
        if (count > 0) Log.d("startHook: BottomBar ($count hooks)")
    }

    companion object {
        @Volatile
        private var earlyInstalled = false

        /** 在 Application.attachBaseContext（早于 ContentProvider）时调用 */
        fun installEarly(application: Application, classLoader: ClassLoader) {
            if (runCatchingOrNull { getVersionCode(me.iacn.biliroaming.utils.packageName) } ?.let { it >= 9000000 } == true) return
            if (earlyInstalled) return
            earlyInstalled = true
            val count = installHooks(classLoader) {
                runCatching {
                    application.getSharedPreferences("biliroaming", Context.MODE_MULTI_PROCESS)
                        .getStringSet("hided_bottom_items", null)
                }.getOrNull()
            }
            Log.d("BottomBar: early hooks installed=$count")
        }

        private fun installHooks(
            classLoader: ClassLoader,
            hidesProvider: () -> Set<String>?
        ): Int {
            var installed = 0
            fun hides(): Set<String>? = hidesProvider()?.ifEmpty { null }

            // 1) okhttp ResponseBody.string()
            runCatchingOrNull {
                val bodyClass = "okhttp3.ResponseBody".findClassOrNull(classLoader)
                    ?: return@runCatchingOrNull
                bodyClass.declaredMethods
                    .filter { it.name == "string" && it.parameterCount <= 1 }
                    .forEach { method ->
                        method.hookAfterMethod { param ->
                            val body = param.result as? String ?: return@hookAfterMethod
                            val hs = hides() ?: return@hookAfterMethod
                            if (!looksLikeTabConfig(body)) return@hookAfterMethod
                            val filtered = filterBottomTabs(body, hs)
                            if (filtered !== body) param.result = filtered
                        }
                        installed++
                    }
            }

            // 2) okhttp ResponseBody.bytes()
            runCatchingOrNull {
                val bodyClass = "okhttp3.ResponseBody".findClassOrNull(classLoader)
                    ?: return@runCatchingOrNull
                bodyClass.declaredMethods
                    .filter { it.name == "bytes" && it.parameterCount == 0 }
                    .forEach { method ->
                        method.hookAfterMethod { param ->
                            val bytes = param.result as? ByteArray ?: return@hookAfterMethod
                            val hs = hides() ?: return@hookAfterMethod
                            val text = String(bytes, Charsets.UTF_8)
                            if (!looksLikeTabConfig(text)) return@hookAfterMethod
                            val filtered = filterBottomTabs(text, hs)
                            if (filtered !== text) param.result = filtered.toByteArray(Charsets.UTF_8)
                        }
                        installed++
                    }
            }

            // 3) okio.Buffer 读取
            runCatchingOrNull {
                val bufferClass = "okio.Buffer".findClassOrNull(classLoader)
                    ?: return@runCatchingOrNull
                bufferClass.declaredMethods
                    .filter {
                        it.name == "readUtf8" ||
                                (it.name == "readString" &&
                                        it.parameterTypes.lastOrNull()?.name == "java.nio.charset.Charset")
                    }
                    .forEach { method ->
                        method.hookAfterMethod { param ->
                            val text = param.result as? String ?: return@hookAfterMethod
                            val hs = hides() ?: return@hookAfterMethod
                            if (!looksLikeTabConfig(text)) return@hookAfterMethod
                            val filtered = filterBottomTabs(text, hs)
                            if (filtered !== text) param.result = filtered
                        }
                        installed++
                    }
            }

            // 4) org.json.JSONObject(String)
            runCatchingOrNull {
                org.json.JSONObject::class.java.hookAfterAllConstructors { param ->
                    val text = param.args.firstOrNull { it is String } as? String
                        ?: return@hookAfterAllConstructors
                    if (!looksLikeTabConfig(text)) return@hookAfterAllConstructors
                    val hs = hides() ?: return@hookAfterAllConstructors
                    val obj = param.thisObject as? org.json.JSONObject
                        ?: return@hookAfterAllConstructors
                    val data = obj.optJSONObject("data") ?: return@hookAfterAllConstructors
                    val bottom = data.optJSONArray("bottom") ?: return@hookAfterAllConstructors
                    val kept = org.json.JSONArray()
                    for (i in 0 until bottom.length()) {
                        val item = bottom.optJSONObject(i) ?: continue
                        val name = item.optString("name")
                        val id = item.optString("tab_id").ifEmpty { item.optString("id") }
                        if (name in hs || id in hs) {
                            Log.d("BottomBar: JSONObject 移除 $name")
                            continue
                        }
                        kept.put(item)
                    }
                    if (kept.length() != bottom.length()) data.put("bottom", kept)
                }
                installed++
            }

            return installed
        }

        private fun looksLikeTabConfig(text: String): Boolean =
            text.contains("\"bottom\"") && text.contains("tab_id")

        private fun filterBottomTabs(body: String, hides: Set<String>): String {
            return runCatchingOrNull {
                val root = org.json.JSONObject(body)
                val data = root.optJSONObject("data") ?: return@runCatchingOrNull body
                val bottom = data.optJSONArray("bottom") ?: return@runCatchingOrNull body
                val kept = org.json.JSONArray()
                for (i in 0 until bottom.length()) {
                    val item = bottom.optJSONObject(i) ?: continue
                    val name = item.optString("name")
                    val id = item.optString("tab_id").ifEmpty { item.optString("id") }
                    if (name in hides || id in hides) {
                        Log.d("BottomBar: 移除底栏 $name")
                        continue
                    }
                    kept.put(item)
                }
                if (kept.length() == bottom.length()) return@runCatchingOrNull body
                data.put("bottom", kept)
                root.toString()
            } ?: body
        }
    }
}
