package me.iacn.biliroaming.hook

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class SkipVideoAd(classLoader: ClassLoader) : BaseHook(classLoader) {

    @Volatile
    private var currentKey: String = ""

    @Volatile
    private var currentDurationMs: Long = 0L

    @Volatile
    private var lastCheckTime: Long = 0L

    @Volatile
    private var lastSeekTime: Long = 0L

    private val segmentCache = ConcurrentHashMap<String, List<BilibiliSponsorBlock.Segment>>()
    private val inFlightKeys = Collections.synchronizedSet(mutableSetOf<String>())
    private val skippedUuids = Collections.synchronizedSet(mutableSetOf<String>())
    private val ioScope = CoroutineScope(Dispatchers.IO)

    override fun startHook() {
        val enabled = sPrefs.getBoolean("skip_video_ad", false)
        val ijkClass = "tv.danmaku.ijk.media.player.IjkMediaPlayer".findClassOrNull(mClassLoader)
        val kPlayViewReplyClass =
            "com.bapis.bilibili.app.playerunite.v1.KPlayViewUniteReply".findClassOrNull(mClassLoader)
        val kPlayerMossClass =
            "com.bapis.bilibili.app.playerunite.v1.KPlayerMoss".findClassOrNull(mClassLoader)
        val legacyPlayerMoss = instance.playerMossClass

        val hitReasons = buildList {
            if (ijkClass != null) add("IjkMediaPlayer")
            if (kPlayViewReplyClass != null) add("KPlayViewUniteReply")
            if (kPlayerMossClass != null) add("KPlayerMoss")
            if (legacyPlayerMoss != null && kPlayerMossClass == null) add("PlayerMoss")
        }
        val supported = ijkClass != null &&
            (kPlayViewReplyClass != null || kPlayerMossClass != null || legacyPlayerMoss != null)

        HookCompat.mark(
            "skip_video_ad",
            supported,
            hitReasons.joinToString("+").ifEmpty { "IjkMediaPlayer" }
        )

        if (!enabled || !supported) return
        Log.d("startHook: SkipVideoAd (${hitReasons.joinToString("+")})")

        fun onVideoSelected(bvidRaw: String?, aidRaw: Long, cidRaw: Long, durationMs: Long = 0L) {
            val bvid = when {
                !bvidRaw.isNullOrBlank() -> bvidRaw.trim()
                aidRaw > 0L -> av2bv(aidRaw)
                else -> ""
            }
            if (bvid.isEmpty()) return
            val cid = if (cidRaw > 0L) cidRaw.toString() else ""
            val key = "$bvid:$cid"
            if (key != currentKey) {
                currentKey = key
                currentDurationMs = durationMs
                skippedUuids.clear()
                Log.d("SkipVideoAd: active video=$key durMs=$durationMs")
            } else if (durationMs > 0L && currentDurationMs <= 0L) {
                currentDurationMs = durationMs
            }

            if (segmentCache.containsKey(key) || !inFlightKeys.add(key)) return
            ioScope.launch {
                try {
                    val segs = BilibiliSponsorBlock(bvid, cid).getSegments()
                    if (segs != null) {
                        segmentCache[key] = segs
                        if (segs.isNotEmpty()) {
                            Log.d("SkipVideoAd: loaded ${segs.size} sponsor segments for $key")
                        }
                    }
                } finally {
                    inFlightKeys.remove(key)
                }
            }
        }

        // 1. B站 9.x Kotlin protobuf: KPlayViewUniteReply.getPlayArc()
        kPlayViewReplyClass?.hookAfterMethod("getPlayArc") { param ->
            val playArc = param.result ?: return@hookAfterMethod
            val aid = runCatchingOrNull { playArc.callMethodAs<Long>("getAid") } ?: 0L
            val cid = runCatchingOrNull { playArc.callMethodAs<Long>("getCid") } ?: 0L
            val durMs = runCatchingOrNull { playArc.callMethodAs<Long>("getDurationMs") }
                ?.takeIf { it > 0L }
                ?: ((runCatchingOrNull { playArc.callMethodAs<Long>("getDuration") } ?: 0L) * 1000L)
            if (aid > 0L) {
                onVideoSelected(null, aid, cid, durMs)
            }
        }

        // 2. B站 9.x KPlayerMoss.playViewUnite(KPlayViewUniteReq, ...)
        kPlayerMossClass?.declaredMethods
            ?.filter { it.name == "playViewUnite" && it.parameterTypes.isNotEmpty() &&
                it.parameterTypes[0].name.endsWith("KPlayViewUniteReq") }
            ?.forEach { method ->
                method.hookBeforeMethod { param ->
                    val req = param.args.getOrNull(0) ?: return@hookBeforeMethod
                    val bvid = runCatchingOrNull { req.callMethodAs<String>("getBvid") }
                    val vod = runCatchingOrNull { req.callMethod("getVod") }
                    val aid = runCatchingOrNull { vod?.callMethodAs<Long>("getAid") } ?: 0L
                    val cid = runCatchingOrNull { vod?.callMethodAs<Long>("getCid") } ?: 0L
                    onVideoSelected(bvid, aid, cid)
                }
            }

        // 3. 兼容旧版 PlayerMoss
        legacyPlayerMoss?.apply {
            runCatching {
                hookBeforeMethod("executePlayViewUnite", instance.playViewUniteReqClass) { param ->
                    val req = param.args[0] ?: return@hookBeforeMethod
                    val bvid = runCatchingOrNull { req.callMethodAs<String>("getBvid") }
                    val vod = runCatchingOrNull { req.callMethod("getVod") }
                    val aid = runCatchingOrNull { vod?.callMethodAs<Long>("getAid") } ?: 0L
                    val cid = runCatchingOrNull { vod?.callMethodAs<Long>("getCid") } ?: 0L
                    onVideoSelected(bvid, aid, cid)
                }
            }
            runCatching {
                hookBeforeMethod(
                    "playViewUnite",
                    instance.playViewUniteReqClass,
                    instance.mossResponseHandlerClass
                ) { param ->
                    param.args[1] = param.args[1].mossResponseHandlerReplaceProxy { reply ->
                        reply ?: return@mossResponseHandlerReplaceProxy null
                        val playArc = runCatchingOrNull { reply.callMethod("getPlayArc") }
                            ?: return@mossResponseHandlerReplaceProxy null
                        val cid = runCatchingOrNull { playArc.callMethodAs<Long>("getCid") } ?: 0L
                        val aid = runCatchingOrNull { playArc.callMethodAs<Long>("getAid") } ?: 0L
                        val durMs = (runCatchingOrNull { playArc.callMethodAs<Long>("getDuration") } ?: 0L) * 1000L
                        if (aid > 0L) onVideoSelected(null, aid, cid, durMs)
                        null
                    }
                }
            }
        }

        // 4. 播放进度监听与自动跳过（IjkMediaPlayer 通用，兼容 theseus2 / theseus / 番剧）
        ijkClass?.hookAfterMethod("getCurrentPosition") { param ->
            val posMs = param.result as? Long ?: return@hookAfterMethod
            if (posMs <= 0L) return@hookAfterMethod
            val now = System.currentTimeMillis()
            if (now - lastCheckTime < 350L || now - lastSeekTime < 2500L) return@hookAfterMethod
            lastCheckTime = now

            val key = currentKey
            if (key.isEmpty()) return@hookAfterMethod
            val segs = segmentCache[key]
            if (segs.isNullOrEmpty()) return@hookAfterMethod

            val player = param.thisObject ?: return@hookAfterMethod
            val isPlaying = runCatchingOrNull { player.callMethodAs<Boolean>("isPlaying") } ?: true
            if (!isPlaying) return@hookAfterMethod

            val durMs = runCatchingOrNull { player.callMethodAs<Long>("getDuration") } ?: 0L
            if (durMs <= 0L) return@hookAfterMethod
            val expectedDur = currentDurationMs
            if (expectedDur > 0L && abs(durMs - expectedDur) > 15_000L) return@hookAfterMethod

            for (seg in segs) {
                val startMs = (seg.segment[0] * 1000f).toLong()
                val endMs = (seg.segment[1] * 1000f).toLong()
                if (endMs <= startMs) continue
                if (posMs in startMs until endMs && skippedUuids.add(seg.UUID)) {
                    lastSeekTime = now
                    val targetMs = endMs.coerceAtMost((durMs - 500L).coerceAtLeast(startMs))
                    HookCompat.markFired("skip_video_ad")
                    runCatching {
                        player.callMethod("seekTo", targetMs)
                        Log.d("SkipVideoAd: seek $posMs -> $targetMs ($key)")
                        Log.toast("已跳过恰饭片段", true)
                    }
                    break
                }
            }
        }
    }
}
