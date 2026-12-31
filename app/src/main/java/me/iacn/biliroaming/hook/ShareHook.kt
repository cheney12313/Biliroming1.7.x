package me.iacn.biliroaming.hook

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Looper
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ShareHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    private val shortUrlPattern = Regex("""https?://(?:bili2233\.cn|b23\.tv)/[A-Za-z0-9/?=&_%.-]+""")
    private val biliLongUrlPattern = Regex("""https?://(?:www\.|m\.)?bilibili\.com/[^\s]+""")
    private val resolvedCache = ConcurrentHashMap<String, String>()
    private val resolverExecutor = Executors.newCachedThreadPool()

    private fun isShortUrl(url: String): Boolean =
        url.startsWith("https://bili2233.cn") ||
            url.startsWith("http://bili2233.cn") ||
            url.startsWith("https://b23.tv") ||
            url.startsWith("http://b23.tv")

    private fun resolveB23Direct(rawUrl: String): String {
        val cleanUrl = runCatchingOrNull {
            Uri.parse(rawUrl).buildUpon().query(null).fragment(null).build().toString()
        } ?: rawUrl
        resolvedCache[cleanUrl]?.let { return it }
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(cleanUrl).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 2500
            conn.readTimeout = 2500
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            conn.connect()
            val code = conn.responseCode
            val location = conn.getHeaderField("Location")
            if (code in listOf(301, 302, 303, 307, 308) && !location.isNullOrBlank()) {
                val resolved = if (location.startsWith("http")) location else URL(URL(cleanUrl), location).toString()
                resolvedCache[cleanUrl] = resolved
                resolved
            } else {
                rawUrl
            }
        } catch (t: Throwable) {
            Log.w("ShareHook resolve failed ($cleanUrl): ${t.message}")
            rawUrl
        } finally {
            conn?.disconnect()
        }
    }

    private fun String.resolveB23URL(): String {
        val cleanUrl = runCatchingOrNull {
            Uri.parse(this).buildUpon().query(null).fragment(null).build().toString()
        } ?: this
        resolvedCache[cleanUrl]?.let { return it }
        return if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatchingOrNull {
                resolverExecutor.submit<String> { resolveB23Direct(this) }.get(3000L, TimeUnit.MILLISECONDS)
            } ?: this
        } else {
            resolveB23Direct(this)
        }
    }

    private fun transformUrl(url: String, transformAv: Boolean): String {
        val target = Uri.parse(url)
        val bv = if (transformAv) {
            target.path?.split("/")?.firstOrNull { it.startsWith("BV") && it.length == 12 }
        } else {
            null
        }
        val av = bv?.let { "av${bv2av(bv)}" }
        val newUrl = target.buildUpon()
        if (av != null) {
            newUrl.path(target.path!!.replace(bv, av))
        }
        val encodedQuery = target.encodedQuery
        if (encodedQuery != null) {
            val kept = encodedQuery.split("&").map {
                it.split("=", limit = 2)
            }.filter {
                it.size == 2
            }.mapNotNull {
                when (it[0]) {
                    "p", "t" -> "${it[0]}=${it[1]}"
                    "start_progress" -> {
                        val sec = it[1].toLongOrNull()?.div(1000)
                        if (sec != null) "start_progress=${it[1]}&t=$sec" else null
                    }
                    else -> null
                }
            }
            newUrl.encodedQuery(if (kept.isNotEmpty()) kept.joinToString("&") else null)
        }
        return newUrl.build().toString()
    }

    private fun purifyText(text: String, transformAv: Boolean): String {
        var result = text
        shortUrlPattern.findAll(result).map { it.value }.distinct().forEach { shortUrl ->
            val resolved = shortUrl.resolveB23URL()
            if (resolved != shortUrl) {
                result = result.replace(shortUrl, transformUrl(resolved, transformAv))
                HookCompat.markFired("purify_share")
            }
        }
        biliLongUrlPattern.findAll(result).map { it.value }.distinct().forEach { longUrl ->
            if (longUrl.contains("?") && !longUrl.contains("unique_k=")) {
                val cleaned = transformUrl(longUrl, transformAv)
                if (cleaned != longUrl) {
                    result = result.replace(longUrl, cleaned)
                    HookCompat.markFired("purify_share")
                }
            }
        }
        return result
    }

    override fun startHook() {
        val miniProgramEnabled = sPrefs.getBoolean("mini_program", false)
        val purifyShareEnabled = sPrefs.getBoolean("purify_share", false)
        HookCompat.mark(
            "purify_share",
            true,
            if (instance.shareClickResultClass != null) "ShareClickResult+Clipboard" else "Clipboard"
        )
        if (!miniProgramEnabled && !purifyShareEnabled) return
        Log.d("startHook: ShareHook")

        if (purifyShareEnabled) {
            ClipboardManager::class.java.hookBeforeMethod(
                "setPrimaryClip",
                ClipData::class.java
            ) { param ->
                val clip = param.args[0] as? ClipData ?: return@hookBeforeMethod
                if (clip.itemCount <= 0) return@hookBeforeMethod
                val text = clip.getItemAt(0)?.text?.toString() ?: return@hookBeforeMethod
                if (!shortUrlPattern.containsMatchIn(text) && !biliLongUrlPattern.containsMatchIn(text)) {
                    return@hookBeforeMethod
                }
                val purified = purifyText(text, miniProgramEnabled)
                if (purified != text) {
                    Log.d("ShareHook clip purified: $text -> $purified")
                    param.args[0] = ClipData.newPlainText(clip.description?.label, purified)
                }
            }
        }

        instance.shareClickResultClass?.apply {
            if (purifyShareEnabled) {
                hookAfterMethod("getLink") { param ->
                    val raw = param.result as? String ?: return@hookAfterMethod
                    if (isShortUrl(raw)) {
                        val resolved = raw.resolveB23URL()
                        if (resolved != raw) {
                            val purified = transformUrl(resolved, miniProgramEnabled)
                            Log.d("ShareHook getLink: $raw -> $purified")
                            param.result = purified
                            runCatchingOrNull { param.thisObject.setObjectField("link", purified) }
                            HookCompat.markFired("purify_share")
                        }
                    }
                }
                hookAfterMethod("getContent") { param ->
                    val content = param.result as? String ?: return@hookAfterMethod
                    val linkField = runCatchingOrNull { param.thisObject.getObjectFieldOrNullAs<String>("link") }
                    var updated = purifyText(content, miniProgramEnabled)
                    if (updated == content && linkField != null && !isShortUrl(linkField)) {
                        shortUrlPattern.find(content)?.value?.let { shortUrl ->
                            updated = content.replace(shortUrl, transformUrl(linkField, miniProgramEnabled))
                        }
                    }
                    if (updated != content) {
                        Log.d("ShareHook getContent: $content -> $updated")
                        param.result = updated
                        runCatchingOrNull { param.thisObject.setObjectField("content", updated) }
                        HookCompat.markFired("purify_share")
                    }
                }
            }
            if (!miniProgramEnabled) return@apply
            // ShareMode Definition
            // 1: PARAMS_TYPE_TEXT
            // 2: PARAMS_TYPE_AUDIO
            // 4: PARAMS_TYPE_VIDEO
            // 5: PARAMS_TYPE_IMAGE
            // 6 / 7: PARAMS_TYPE_MIN_PROGRAM
            // 21: PARAMS_TYPE_PURE_IMAGE
            // Others: PARAMS_TYPE_WEB
            hookAfterMethod("getShareMode") { param ->
                if (param.result == 6 || param.result == 7) {
                    param.result = 0
                    param.thisObject.apply {
                        getObjectField("title")?.takeIf { it == "哔哩哔哩" }?.let { _ ->
                            setObjectField("title", getObjectField("content"))
                            setObjectField("content", "由哔哩漫游分享")
                        }
                        getObjectField("content")?.let { it as String }
                            ?.takeIf { it.startsWith("已观看") }?.let { content ->
                                setObjectField("content", "$content\n由哔哩漫游分享")
                            }
                    }
                }
            }
        }
    }
}
