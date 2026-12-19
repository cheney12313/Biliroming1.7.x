package me.iacn.biliroaming.utils

import android.app.Application

/**
 * 9.x 兼容性登记。
 *
 * 各 hook 在 startHook 的最前面（早于任何 pref 早退）调用 [mark]，登记该功能依赖的
 * hook 点是否真的存在。结果写入 sPrefs（support_<key> / support_reason_<key>），
 * 设置页据此把在 9.x 上确实无法工作的开关置灰，而不是让用户开了也没效果。
 */
object HookCompat {

    private const val VERSION_KEY = "support_ver"
    private const val PREFIX = "support_"
    private const val REASON_PREFIX = "support_reason_"

    private val marked = HashSet<String>()
    private val expected = HashSet<String>()
    private val fired = HashSet<String>()

    /** 参数解析类功能：先登记「期望触发」，[settle] 时仍没触发就判定 9.x 不支持。 */
    fun expect(key: String, reason: String = "") {
        expected.add(key)
        probe("EXPECT $key $reason")
    }

    /** 分支首次触发时调用（例如 fastjson 命中 TabResponse）。 */
    fun markFired(key: String) {
        fired.add(key)
        expected.remove(key)
        mark(key, true, "fired")
    }

    /** 应用启动一段时间后调用：expected 但从未 fired 的 key 判定为不支持。 */
    @Synchronized
    fun settle() {
        val pending = expected.toList()
        pending.forEach { key ->
            if (key !in fired) {
                marked.add(key)
                write(key, false, "hook 点未触发（9.x 结构变化）")
            }
        }
    }

    /** key 支持状态已知返回 true/false，未知（首次运行、模块独立进程）返回 null。 */
    fun isUnsupported(key: String): Boolean? = runCatchingOrNull {
        if (sPrefs.getInt(VERSION_KEY, -1) != getVersionCode(packageName)) return null
        if (!sPrefs.contains(PREFIX + key)) return null
        !sPrefs.getBoolean(PREFIX + key, true)
    }

    fun supportReason(key: String): String =
        runCatchingOrNull { sPrefs.getString(REASON_PREFIX + key, "") }.orEmpty()

    @Synchronized
    fun mark(key: String, supported: Boolean, reason: String = "") {
        if (!marked.add(key)) return
        write(key, supported, reason)
    }

    private fun write(key: String, supported: Boolean, reason: String) {
        // 只在主进程登记，避免 B 站子进程覆盖主进程的结果
        val proc = runCatchingOrNull { Application.getProcessName() }
        val pkg = runCatchingOrNull { currentContext.packageName }
        if (proc != null && pkg != null && proc != pkg) return
        probe("SUPPORT $key=${if (supported) "Y" else "N"} $reason")
        runCatching {
            val ver = getVersionCode(packageName)
            val ed = sPrefs.edit()
            if (sPrefs.getInt(VERSION_KEY, -1) != ver) {
                sPrefs.all.keys
                    .filter { it.startsWith(PREFIX) || it.startsWith(REASON_PREFIX) }
                    .forEach { ed.remove(it) }
                ed.putInt(VERSION_KEY, ver)
            }
            ed.putBoolean(PREFIX + key, supported)
            ed.putString(REASON_PREFIX + key, reason)
            ed.apply()
        }
    }

    private fun probe(msg: String) {
        runCatching {
            val app = Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication").invoke(null) as? Application
            val dirs = listOfNotNull(
                app?.externalCacheDir,
                app?.cacheDir,
                java.io.File("/sdcard/Android/data/tv.danmaku.bili/cache")
            )
            dirs.forEach { dir ->
                runCatching {
                    java.io.File(dir, "hookprobe.log").appendText(
                        "${android.os.Process.myPid()} $msg\n"
                    )
                    return
                }
            }
        }
    }
}
