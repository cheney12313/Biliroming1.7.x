package me.iacn.biliroaming.hook

import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*
import java.lang.reflect.Modifier

class ProtoBufHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    companion object {
        fun Any.removeCmdDms() {
            callMethod("clearActivityMeta")
            runCatchingOrNull {
                callMethod("clearCommand")
            }
            setObjectField("unknownFields", instance.unknownFieldSetLiteInstance)
        }
    }

    private val mainListReplyClass by Weak { "com.bapis.bilibili.main.community.reply.v1.MainListReply" from mClassLoader }
    private val emptyPageV1Class by Weak { "com.bapis.bilibili.main.community.reply.v1.EmptyPage" from mClassLoader }
    private val textV1Class by Weak { "com.bapis.bilibili.main.community.reply.v1.EmptyPage\$Text" from mClassLoader }
    private val textStyleV1Class by Weak { "com.bapis.bilibili.main.community.reply.v1.TextStyle" from mClassLoader }
    private val textV2Class by Weak { "com.bapis.bilibili.main.community.reply.v2.EmptyPage\$Text" from mClassLoader }
    private val textStyleV2Class by Weak { "com.bapis.bilibili.main.community.reply.v2.TextStyle" from mClassLoader }
    private val videoGuideClass by Weak { "com.bapis.bilibili.app.view.v1.VideoGuide" from mClassLoader }


    private val unlockPlayLimit = sPrefs.getBoolean("play_arc_conf", false)
    private val blockCommentGuide = sPrefs.getBoolean("block_comment_guide", false)
    private val blockCommentHotspot = sPrefs.getBoolean("block_comment_hotspot", false)
    private val disableMainPageStory = sPrefs.getBoolean("disable_main_page_story", false)

    // 以下为隐藏功能配置
    private val hidden = sPrefs.getBoolean("hidden", false)

    private val removeHonor = hidden && sPrefs.getBoolean("remove_video_honor", false)
    private val removeUgcSeason = hidden && sPrefs.getBoolean("remove_video_UgcSeason", false)
    private val removeCmdDms = hidden && sPrefs.getBoolean("remove_video_cmd_dms", false)
    private val removeUpVipLabel = hidden && sPrefs.getBoolean("remove_up_vip_label", false)

    // 搜索过滤
    private val searchFilterUid = run {
        sPrefs.getStringSet("search_filter_keyword_uid", null)
            ?.mapNotNull { it.toLongOrNull() }.orEmpty()
    }
    private val searchFilterContents = run {
        sPrefs.getStringSet("search_filter_keyword_content", null).orEmpty()
    }
    private val searchFilterContentRegexes by lazy { searchFilterContents.map { it.toRegex() } }
    private val searchFilterContentRegexMode = sPrefs.getBoolean("search_filter_content_regex_mode", false)
    private val searchFilterUpNames = run {
        sPrefs.getStringSet("search_filter_keyword_upname", null).orEmpty()
    }
    private val searchRemoveRelatePromote = sPrefs.getBoolean("search_filter_remove_relate_promote", false)

    // 评论过滤
    private val commentFilterBlockAtComment = sPrefs.getBoolean("comment_filter_block_at_comment", false)
    private val commentFilterAtUid = run {
        sPrefs.getStringSet("comment_filter_keyword_at_uid", null)
            ?.mapNotNull { it.toLongOrNull() }.orEmpty()
    }
    private val commentFilterContents = run {
        sPrefs.getStringSet("comment_filter_keyword_content", null).orEmpty()
    }
    private val commentFilterContentRegexes by lazy { commentFilterContents.map { it.toRegex() } }
    private val commentFilterContentRegexMode = sPrefs.getBoolean("comment_filter_content_regex_mode", false)
    private val commentFilterAtUpNames = run {
        sPrefs.getStringSet("comment_filter_keyword_at_upname", null).orEmpty()
    }
    private val targetCommentAuthorLevel = sPrefs.getLong("target_comment_author_level", 0L)

    private val purifySearch = hidden && sPrefs.getBoolean("purify_search", false)
    private val purifyCity = hidden && sPrefs.getBoolean("purify_city", false)
    private val purifyCampus = hidden && sPrefs.getBoolean("purify_campus", false)

    private val blockLiveOrder = hidden && sPrefs.getBoolean("block_live_order", false)
    private val blockWordSearch = hidden && sPrefs.getBoolean("block_word_search", false)
    private val blockModules = hidden && sPrefs.getBoolean("block_modules", false)
    private val blockVideoComment = hidden && sPrefs.getBoolean("block_video_comment", false)
    private val blockViewPageAds = hidden && sPrefs.getBoolean("block_view_page_ads", false)


    override fun startHook() {

        hookMossView()
        if (blockViewPageAds) {
            hookViewPageAds9x()
        }

        if (hidden && (purifyCity || purifyCampus)) {
            listOf(
                "com.bapis.bilibili.app.dynamic.v1.DynTabReply",
                "com.bapis.bilibili.app.dynamic.v2.DynTabReply"
            ).forEach { clazz ->
                clazz.hookAfterMethod(
                    mClassLoader,
                    "getDynTabList"
                ) { param ->
                    param.result = (param.result as List<*>).filterNot {
                        purifyCity && it?.callMethodAs<Long>("getCityId") != 0L
                                || purifyCampus && it?.callMethodAs<String>("getAnchor") == "campus"
                    }
                }
            }
        }

        if (hidden && removeCmdDms) {
            instance.viewMossClass?.hookAfterMethod(
                if (instance.useNewMossFunc) "executeViewProgress" else "viewProgress",
                "com.bapis.bilibili.app.view.v1.ViewProgressReq"
            ) { param ->
                param.result?.callMethod("setVideoGuide", videoGuideClass?.new())
            }
            instance.viewUniteMossClass?.hookAfterMethod(
                if (instance.useNewMossFunc) "executeViewProgress" else "viewProgress",
                "com.bapis.bilibili.app.viewunite.v1.ViewProgressReq"
            ) { param ->
                param.result?.run {
                    callMethod("clearDm")
                    callMethod("getVideoGuide")?.callMethod("clearContractCard")
                }
            }
            instance.viewMossClass?.replaceMethod(
                if (instance.useNewMossFunc) "executeTFInfo" else "tFInfo",
                "com.bapis.bilibili.app.view.v1.TFInfoReq"
            ) { null }
            instance.dmMossClass?.hookAfterMethod(
                if (instance.useNewMossFunc) "executeDmView" else "dmView",
                instance.dmViewReqClass,
            ) { it.result?.removeCmdDms() }
        }
        if (hidden && purifySearch) {
            "com.bapis.bilibili.app.interfaces.v1.SearchMoss".hookAfterMethod(
                mClassLoader,
                if (instance.useNewMossFunc) "executeDefaultWords" else "defaultWords",
                "com.bapis.bilibili.app.interfaces.v1.DefaultWordsReq"
            ) { param ->
                param.result = null
            }
        }
        val kContentClass = "com.bapis.bilibili.main.community.reply.v1.KContent".from(mClassLoader)
        val contentClass = "com.bapis.bilibili.main.community.reply.v1.Content".from(mClassLoader)
        val kMainListReplyClass =
            "com.bapis.bilibili.main.community.reply.v1.KMainListReply".from(mClassLoader)
        val kDetailListReplyClass =
            "com.bapis.bilibili.main.community.reply.v1.KDetailListReply".from(mClassLoader)
        val detailListReplyClass =
            "com.bapis.bilibili.main.community.reply.v1.DetailListReply".from(mClassLoader)
        HookCompat.mark(
            "block_comment_hotspot",
            kMainListReplyClass != null || mainListReplyClass != null,
            if (kMainListReplyClass != null) "KMainListReply.getMixedCards" else "MainListReply.getMixedCardsList"
        )
        if (blockCommentHotspot) {
            fun isHotspotMixedCard(card: Any?): Boolean {
                if (card == null) return false
                val typeObj = card.callMethodOrNull("getType")
                val typeStr = buildString {
                    typeObj?.let {
                        append(it.javaClass.name)
                        append(' ')
                        append(it.callMethodOrNullAs<String>("getName").orEmpty())
                        append(' ')
                        append(it.toString())
                    }
                }
                if (typeStr.contains("HOTSPOT", ignoreCase = true)) return true
                val itemStr = card.callMethodOrNull("getItem")?.toString().orEmpty()
                if (itemStr.contains("Hotspot", ignoreCase = true) || itemStr.contains("大家在讨论")) return true
                return card.callMethodOrNull("getHotspot") != null &&
                    card.callMethodOrNullAs<Boolean>("hasHotspot") == true
            }

            fun isDiscussionTopCard(card: Any?): Boolean {
                if (card == null) return false
                val typeObj = card.callMethodOrNull("getType")
                val typeStr = buildString {
                    typeObj?.let {
                        append(it.javaClass.name)
                        append(' ')
                        append(it.callMethodOrNullAs<String>("getName").orEmpty())
                        append(' ')
                        append(it.toString())
                    }
                }
                if (typeStr.contains("HOTSPOT", ignoreCase = true)) return true
                if (typeStr.contains("OPERATION", ignoreCase = true)) {
                    val str = card.callMethodOrNull("getItem")?.toString()
                        ?: card.callMethodOrNull("getOperation")?.toString()
                        ?: card.toString()
                    if (str.contains("大家在讨论") || str.contains("TOPIC")) return true
                }
                return false
            }

            fun isDiscussionOp(op: Any?): Boolean {
                if (op == null) return false
                val prefix = op.callMethodOrNullAs<String>("getPrefixText").orEmpty()
                if (prefix.contains("大家在讨论")) return true
                val typeObj = op.callMethodOrNull("getType")
                val typeStr = buildString {
                    typeObj?.let {
                        append(it.javaClass.name)
                        append(' ')
                        append(it.callMethodOrNullAs<String>("getName").orEmpty())
                        append(' ')
                        append(it.toString())
                    }
                }
                if (typeStr.contains("TOPIC", ignoreCase = true)) return true
                return op.toString().contains("大家在讨论")
            }

            arrayOf(kMainListReplyClass, kDetailListReplyClass).forEach { cls ->
                cls?.hookAfterMethod("getMixedCards") { param ->
                    val list = param.result as? List<*> ?: return@hookAfterMethod
                    if (list.isEmpty() || list.none { isHotspotMixedCard(it) }) return@hookAfterMethod
                    HookCompat.markFired("block_comment_hotspot")
                    param.result = list.filterNot { isHotspotMixedCard(it) }
                }
            }
            arrayOf(mainListReplyClass, detailListReplyClass).forEach { cls ->
                cls?.hookAfterMethod("getMixedCardsList") { param ->
                    val list = param.result as? List<*> ?: return@hookAfterMethod
                    if (list.isEmpty() || list.none { isHotspotMixedCard(it) }) return@hookAfterMethod
                    HookCompat.markFired("block_comment_hotspot")
                    param.result = list.filterNot { isHotspotMixedCard(it) }
                }
            }
            kMainListReplyClass?.hookAfterMethod("getSubjectTopCards") { param ->
                val list = param.result as? List<*> ?: return@hookAfterMethod
                if (list.isEmpty() || list.none { isDiscussionTopCard(it) }) return@hookAfterMethod
                HookCompat.markFired("block_comment_hotspot")
                param.result = list.filterNot { isDiscussionTopCard(it) }
            }
            mainListReplyClass?.hookAfterMethod("getSubjectTopCardsList") { param ->
                val list = param.result as? List<*> ?: return@hookAfterMethod
                if (list.isEmpty() || list.none { isDiscussionTopCard(it) }) return@hookAfterMethod
                HookCompat.markFired("block_comment_hotspot")
                param.result = list.filterNot { isDiscussionTopCard(it) }
            }
            arrayOf(kMainListReplyClass, mainListReplyClass).forEach { cls ->
                arrayOf("getOperationV2", "getOperation").forEach { m ->
                    runCatching {
                        cls?.hookAfterMethod(m) { param ->
                            if (isDiscussionOp(param.result)) {
                                HookCompat.markFired("block_comment_hotspot")
                                param.result = null
                            }
                        }
                    }
                }
            }
        }
        HookCompat.mark(
            "block_word_search",
            kContentClass != null || contentClass != null,
            if (kContentClass != null) "KContent.getUrls" else "Content.internalGetUrls"
        )
        if (hidden && blockWordSearch) {
            kContentClass?.hookAfterMethod("getUrls") { param ->
                val urls = param.result as? Map<*, *> ?: return@hookAfterMethod
                if (urls.isEmpty() || urls.values.none { isWordSearchUrl(it) }) return@hookAfterMethod
                HookCompat.markFired("block_word_search")
                val filtered = LinkedHashMap<Any?, Any?>(urls.size)
                for ((k, v) in urls) {
                    if (!isWordSearchUrl(v)) filtered[k] = v
                }
                param.result = filtered
            }
            contentClass?.hookAfterMethod("internalGetUrls") { param ->
                (param.result as? LinkedHashMap<*, *>)?.let { m ->
                    val iterator = m.iterator()
                    while (iterator.hasNext()) {
                        if (isWordSearchUrl(iterator.next().value)) {
                            HookCompat.markFired("block_word_search")
                            iterator.remove()
                        }
                    }
                }
            }
        }
        val kListReplyClass =
            "com.bapis.bilibili.app.resource.v1.KListReply".from(mClassLoader)
        val listReplyClass =
            "com.bapis.bilibili.app.resource.v1.ListReply".from(mClassLoader)
        val moduleMossClass =
            "com.bapis.bilibili.app.resource.v1.ModuleMoss".from(mClassLoader)
        HookCompat.mark(
            "block_modules",
            kListReplyClass != null || listReplyClass != null || moduleMossClass != null,
            buildList {
                if (kListReplyClass != null) add("KListReply.getPools")
                if (listReplyClass != null) add("ListReply.getPoolsList")
                if (moduleMossClass != null) add("ModuleMoss")
            }.joinToString("+").ifEmpty { "ModuleMoss" }
        )
        if (hidden && blockModules) {
            kListReplyClass?.hookAfterMethod("getPools") { param ->
                val list = param.result as? List<*>
                if (!list.isNullOrEmpty()) {
                    HookCompat.markFired("block_modules")
                    param.result = emptyList<Any>()
                }
            }
            listReplyClass?.hookAfterMethod("getPoolsList") { param ->
                val list = param.result as? List<*>
                if (!list.isNullOrEmpty()) {
                    HookCompat.markFired("block_modules")
                    param.result = emptyList<Any>()
                }
            }
            listReplyClass?.hookAfterMethod("getPoolsCount") { param ->
                if ((param.result as? Int ?: 0) > 0) {
                    HookCompat.markFired("block_modules")
                    param.result = 0
                }
            }
            runCatching {
                moduleMossClass?.hookAfterMethod(
                    if (instance.useNewMossFunc) "executeList" else "list",
                    "com.bapis.bilibili.app.resource.v1.ListReq"
                ) {
                    HookCompat.markFired("block_modules")
                    it.result?.callMethod("clearPools")
                }
            }
        }
        if (blockViewPageAds) {
            "com.bapis.bilibili.ad.v1.SourceContentDto".from(mClassLoader)
                ?.replaceMethod("getAdContent") { null }
        }
        if (disableMainPageStory) {
            "com.bapis.bilibili.app.distribution.setting.experimental.MultipleTusConfig"
                .from(mClassLoader)?.hookAfterMethod("getTopLeft") { param ->
                    param.result?.runCatchingOrNull {
                        callMethod("clearBadge")
                        callMethod("clearListenBackgroundImage")
                        callMethod("clearListenForegroundImage")
                        callMethod("clearStoryBackgroundImage")
                        callMethod("clearStoryForegroundImage")
                        val tabUrl = "bilibili://root?tab_name=我的"
                        callMethod("getUrl")?.callMethod("setValue", tabUrl)
                        callMethod("getUrlV2")?.callMethod("setValue", tabUrl)
                        callMethod("getGoto")?.callMethod("setValue", "1")
                        callMethod("getGotoV2")?.callMethod("setValue", 1)
                    }
                }
        }
        if (blockCommentGuide || (hidden && blockVideoComment)) {
            "com.bapis.bilibili.main.community.reply.v1.ReplyMoss".hookBeforeMethod(
                mClassLoader,
                if (instance.useNewMossFunc) "executeMainList" else "mainList",
                "com.bapis.bilibili.main.community.reply.v1.MainListReq",
            ) { param ->
                val type = param.args[0].callMethodAs<Long>("getType")
                if (hidden && blockVideoComment && type == 1L) {
                    val reply = mainListReplyClass?.new()?.apply {
                        val subjectControl = callMethod("getSubjectControl")
                        val emptyPage = emptyPageV1Class?.new()?.also {
                            subjectControl?.callMethod("setEmptyPage", it)
                        }
                        emptyPage?.callMethod(
                            "setImageUrl",
                            "https://i0.hdslb.com/bfs/app-res/android/img_holder_forbid_style1.webp"
                        )
                        textV1Class?.new()?.apply {
                            callMethod("setRaw", "评论区已由漫游屏蔽")
                            textStyleV1Class?.new()?.apply {
                                callMethod("setFontSize", 14)
                                callMethod("setTextDayColor", "#FF61666D")
                                callMethod("setTextNightColor", "#FFA2A7AE")
                            }?.let {
                                callMethod("setStyle", it)
                            }
                        }?.let {
                            emptyPage?.callMethod("addTexts", it)
                        }
                    }
                    param.result = reply
                    return@hookBeforeMethod
                }
                if (!blockCommentGuide) return@hookBeforeMethod
                param.result.runCatchingOrNull {
                    callMethod("getSubjectControl")?.run {
                        callMethod("clearEmptyBackgroundTextPlain")
                        callMethod("clearEmptyBackgroundTextHighlight")
                        callMethod("clearEmptyBackgroundUri")
                        callMethod("getEmptyPage")?.let { page ->
                            page.callMethod("clearLeftButton")
                            page.callMethod("clearRightButton")
                            page.callMethodAs<List<Any>>("getTextsList").takeIf { it.size > 1 }
                                ?.let {
                                    page.callMethod("clearTexts")
                                    page.callMethod("addTexts", it.first().apply {
                                        callMethod("setRaw", "还没有评论哦")
                                    })
                                }
                        }
                    }
                }
            }
            "com.bapis.bilibili.main.community.reply.v2.ReplyMoss".from(mClassLoader)
                ?.hookBeforeMethod(
                    if (instance.useNewMossFunc) "executeSubjectDescription" else "subjectDescription",
                    "com.bapis.bilibili.main.community.reply.v2.SubjectDescriptionReq"
                ) { param ->
                    val defaultText = textV2Class?.new()?.apply {
                        val tipStr = if (hidden && blockVideoComment) {
                            "评论区已由漫游屏蔽"
                        } else {
                            "还没有评论哦"
                        }
                        callMethod("setRaw", tipStr)
                        textStyleV2Class?.new()?.apply {
                            callMethod("setFontSize", 14)
                            callMethod("setTextDayColor", "#FF61666D")
                            callMethod("setTextNightColor", "#FFA2A7AE")
                        }?.let {
                            callMethod("setStyle", it)
                        }
                    } ?: return@hookBeforeMethod
                    param.result.runCatchingOrNull {
                        callMethod("getEmptyPage")?.run {
                            callMethod("clearLeftButton")
                            callMethod("clearRightButton")
                            callMethod("ensureTextsIsMutable")
                            callMethodAs<MutableList<Any>>("getTextsList").run {
                                clear()
                                add(defaultText)
                            }
                            if (!(hidden && blockVideoComment)) return@run
                            callMethod(
                                "setImageUrl",
                                "https://i0.hdslb.com/bfs/app-res/android/img_holder_forbid_style1.webp"
                            )
                        }
                    }
                }
        }
        val needSearchFilter = hidden and (searchFilterContents.isNotEmpty() or searchFilterUid.isNotEmpty() or searchFilterUpNames.isNotEmpty()) or searchRemoveRelatePromote
        if (needSearchFilter) {
            instance.searchAllResponseClass?.hookAfterMethod("getItemList") { p ->
                val items = p.result as? List<Any?> ?: return@hookAfterMethod
                p.result = items.filter { item ->
                    val videoCard = item?.getObjectField("cardItem_") ?: return@filter true
                    if (instance.searchVideoCardClass?.isInstance(videoCard) == false) {
                        if (searchRemoveRelatePromote) {
                            if (item.callMethodAs<Boolean>("hasCm")) return@filter false
                            if (item.callMethodAs<Boolean>("hasSpecial")) return@filter false
                        }
                        return@filter true
                    }
                    if (videoCard.getLongField("mid_") in searchFilterUid) return@filter false
                    if (videoCard.getObjectFieldAs<String>("author_") in searchFilterUpNames) return@filter false
                    if (searchFilterContentRegexMode) {
                        if (searchFilterContentRegexes.any { it.containsMatchIn(videoCard.getObjectFieldAs<String>("title_")) })
                            return@filter false
                    } else {
                        if (searchFilterContents.any { videoCard.getObjectFieldAs<String>("title_").contains(it) }) return@filter false
                    }
                    true
                }
            }
        }

        val needCommentFilter =
            hidden && (commentFilterBlockAtComment || commentFilterContents.isNotEmpty() || commentFilterAtUid.isNotEmpty() || commentFilterAtUpNames.isNotEmpty() || targetCommentAuthorLevel != 0L)
        if (needCommentFilter) {
            val blockAtCommentSplitRegex = Regex("\\s+")

            fun Any.validCommentAuthorLevel(): Boolean {
                if (targetCommentAuthorLevel == 0L) return true
                val authorLevel = getObjectField("member_")?.getObjectFieldAs<Long>("level_") ?: 6L
                return authorLevel >= targetCommentAuthorLevel
            }

            fun Any.validCommentContent(): Boolean {
                val content = getObjectField("content_") ?: return true
                val commentMessage = content.getObjectFieldAs<String>("message_")

                val contentIsToBlock = commentFilterContents.isNotEmpty() && if (commentFilterContentRegexMode) {
                    commentFilterContentRegexes.any { commentMessage.contains(it) }
                } else {
                    commentFilterContents.any { commentMessage.contains(it) }
                }
                if (contentIsToBlock) return false

                if (commentFilterBlockAtComment && commentMessage.trim()
                        .split(blockAtCommentSplitRegex).all { it.startsWith("@") }
                ) return false

                if (commentFilterAtUpNames.isEmpty() && commentFilterAtUid.isEmpty()) return true
                val atNameToMid = content.getObjectFieldAs<Map<String, Long>>("atNameToMid_")
                return !(atNameToMid.keys.any { it in commentFilterAtUpNames } || atNameToMid.values.any { it in commentFilterAtUid })
            }

            fun Any.filterComment() = validCommentAuthorLevel() && validCommentContent()
            Log.d("comment filter: install (contents=${commentFilterContents.size})")

            // B 站 9.x：评论区换成了 Kotlin 版 protobuf 模型（KMainListReply / KReplyInfo），
            // 字段被混淆成单字母，只能走 getter；旧的 v1 Java 模型虽然还在，但评论页不再使用。
            fun Any.kCommentMessage(): String? = runCatchingOrNull {
                callMethod("getContent")?.callMethodAs<String>("getMessage")
            }

            fun Any.filterKComment(): Boolean {
                val message = kCommentMessage() ?: return true
                val blocked = commentFilterContents.isNotEmpty() && if (commentFilterContentRegexMode) {
                    commentFilterContentRegexes.any { message.contains(it) }
                } else {
                    commentFilterContents.any { message.contains(it) }
                }
                if (blocked) return false
                if (targetCommentAuthorLevel != 0L) {
                    val level = runCatchingOrNull {
                        callMethod("getMember")?.callMethodAs<Int>("getLevel")
                    } ?: 6
                    if (level < targetCommentAuthorLevel) return false
                }
                return true
            }

            runCatchingOrNull {
                "com.bapis.bilibili.main.community.reply.v1.KMainListReply".from(mClassLoader)
                    ?.hookAfterMethod("getReplies") { p ->
                        val l = p.result as? List<*> ?: return@hookAfterMethod
                        val filtered = l.filter { it == null || it.filterKComment() }
                        android.util.Log.d("BiliRoaming", "comment filter(K): ${l.size} -> ${filtered.size}")
                        p.result = filtered
                    }
            }
            runCatchingOrNull {
                "com.bapis.bilibili.main.community.reply.v1.KReplyInfo".from(mClassLoader)
                    ?.hookAfterMethod("getReplies") { p ->
                        val l = p.result as? List<*> ?: return@hookAfterMethod
                        p.result = l.filter { it == null || it.filterKComment() }
                    }
            }

            "com.bapis.bilibili.main.community.reply.v1.MainListReply".from(mClassLoader)
                ?.hookAfterMethod("getRepliesList") { p ->
                    val l = p.result as? List<*> ?: return@hookAfterMethod
                    val filtered = l.filter { it?.filterComment() ?: true }
                    android.util.Log.d("BiliRoaming", "comment filter hit: ${l.size} -> ${filtered.size}")
                    p.result = filtered
                }
            "com.bapis.bilibili.main.community.reply.v1.ReplyInfo".from(mClassLoader)
                ?.hookAfterMethod("getRepliesList") { p ->
                    val l = p.result as? List<*> ?: return@hookAfterMethod
                    p.result = l.filter { it?.filterComment() ?: true }
                }
        }

        if (!sPrefs.getBoolean("replace_story_video", false)) return
        val disableBooleanValue = "com.bapis.bilibili.app.distribution.BoolValue".from(mClassLoader)?.callStaticMethod("getDefaultInstance") ?: return
        "com.bapis.bilibili.app.distribution.setting.play.PlayConfig".from(mClassLoader)?.run {
            replaceAllMethods("getLandscapeAutoStory") { disableBooleanValue }
            replaceAllMethods("getShouldAutoStory") { disableBooleanValue }
        }
    }

    private fun hookMossView() {
        instance.viewUniteMossClass?.hookAfterMethod(
            "executeView",
            instance.viewUniteReqClass
        ) { param ->
            param.result?.let {
                handleViewReply(it, true)
            }
        }

        instance.viewMossClass?.hookAfterMethod(
            if (instance.useNewMossFunc) "executeView" else "view",
            instance.viewReqClass
        ) { param ->
            param.result?.let {
                handleViewReply(it, false)
            }
        }
    }

    private fun handleViewReply(viewReply: Any, isUnite: Boolean) {
        val aid = viewReply.callMethod("getArc")
            ?.callMethodAs("getAid") ?: -1L
        val like = viewReply.callMethod("getReqUser")
            ?.callMethodAs("getLike") ?: -1

        if (aid > 0 && like != -1) {
            AutoLikeHook.detail = aid to like
        }

        BangumiPlayUrlHook.qnApplied.set(false)

        // 视频详情页荣誉卡片
        fun Any.isHonor() = removeHonor && callMethodAs("hasHonor")

        // 视频详情页活动卡片(含会员购等), 区分于视频下方推荐处的广告卡片
        fun Any.isActivityEntranceModule() = blockViewPageAds && callMethodAs("hasActivityEntranceModule")

        // 视频提及（含游戏/商品下载卡）
        fun Any.isVideoMentions() = blockViewPageAds && callMethodOrNull("hasVideoMentions") == true

        // 商品卡片
        fun Any.isMerchandise() = blockViewPageAds && callMethodOrNull("hasMerchandise") == true

        // 视频详情页直播预约卡片
        fun Any.isLiveOrder() = blockLiveOrder && callMethodAs("hasLiveOrder")

        // 视频下方分集列表
        fun Any.isUgcSeason() = removeUgcSeason && callMethodAs("hasUgcSeason")

        fun Any.isLikeComment() = blockCommentGuide && callMethodAs("hasLikeComment")

        fun MutableList<Any>.filter() = removeAll {
            it.isActivityEntranceModule() || it.isVideoMentions() || it.isMerchandise() ||
                it.isHonor() || it.isLiveOrder() || it.isUgcSeason() || it.isLikeComment()
        }

        if (isUnite) {
            if (blockViewPageAds) {
                viewReply.callMethod("clearCm")
            }

            if (hidden && removeUpVipLabel) {
                viewReply.callMethod("getOwner")?.callMethod("getVip")?.callMethod("clearLabel")
            }

            viewReply.callMethod("getTab")?.run {
                callMethod("ensureTabModuleIsMutable")
                val tabModuleList = callMethodAs<MutableList<Any>>("getTabModuleList")
                if (blockVideoComment) {
                    tabModuleList.removeAll {
                        it.callMethodAs("hasReply")
                    }
                }
                if (!(blockCommentGuide || blockViewPageAds || removeHonor || removeUgcSeason)) return@run
                tabModuleList.firstOrNull { it.callMethod("hasIntroduction") == true }?.let {
                    it.callMethodAs<Any>("getIntroduction").run {
                        callMethod("ensureModulesIsMutable")
                        callMethodAs<MutableList<Any>>("getModulesList").filter()
                    }
                }
                if (blockCommentGuide) {
                    tabModuleList.firstOrNull { it.callMethod("hasReply") == true }?.let { tabModule ->
                        tabModule.callMethod("getReply")?.callMethod("getReplyStyle")
                            ?.callMethod("clearBadgeType")
                    }
                }
            }

            return
        }

        if (unlockPlayLimit)
            viewReply.callMethod("getConfig")?.callMethod("setShowListenButton", true)
        if (blockCommentGuide) {
            viewReply.runCatchingOrNull {
                callMethod("getLikeCustom")
                    ?.callMethod("clearLikeComment")
                callMethod("getReplyPreface")
                    ?.callMethod("clearBadgeType")
            }
        }

        if (hidden && removeHonor) {
            viewReply.callMethod("clearHonor")
        }
        if (hidden && removeUgcSeason) {
            viewReply.callMethod("clearUgcSeason")
        }
        if (hidden && blockLiveOrder) {
            viewReply.callMethod("clearLiveOrderInfo")
        }
        if (hidden && removeUpVipLabel) {
            viewReply.callMethod("getOwnerExt")?.callMethod("getVip")?.callMethod("clearLabel")
        }
    }

    private fun hookViewPageAds9x() {
        val blockedModuleClasses = setOf(
            "com.bapis.bilibili.app.viewunite.common.KVideoMentions",
            "com.bapis.bilibili.app.viewunite.common.VideoMentions",
            "com.bapis.bilibili.app.viewunite.common.KMerchandise",
            "com.bapis.bilibili.app.viewunite.common.Merchandise",
            "com.bapis.bilibili.app.viewunite.common.KActivityEntranceModule",
            "com.bapis.bilibili.app.viewunite.common.ActivityEntranceModule"
        )

        fun isBlockedKModule(obj: Any?, depth: Int = 0): Boolean {
            obj ?: return false
            if (obj.javaClass.name in blockedModuleClasses) return true
            if (depth >= 2) return false
            for (field in obj.javaClass.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                val ft = field.type
                if (ft.isPrimitive || ft == String::class.java) continue
                val value = runCatchingOrNull {
                    field.isAccessible = true
                    field.get(obj)
                } ?: continue
                if (isBlockedKModule(value, depth + 1)) return true
            }
            return false
        }

        "com.bapis.bilibili.app.viewunite.v1.KIntroductionTab".from(mClassLoader)
            ?.hookAfterMethod("getModules") { param ->
                val list = param.result as? List<*> ?: return@hookAfterMethod
                if (list.isEmpty()) return@hookAfterMethod
                val filtered = list.filterNot { isBlockedKModule(it) }
                if (filtered.size != list.size) {
                    param.result = filtered
                }
            }

        "com.bapis.bilibili.app.viewunite.common.KVideoMentions".from(mClassLoader)
            ?.replaceAllMethods("getMentions") { emptyList<Any>() }
        "com.bapis.bilibili.app.viewunite.v1.KVideoMentionsReply".from(mClassLoader)
            ?.replaceAllMethods("getMentions") { emptyList<Any>() }
        "com.bapis.bilibili.app.viewunite.common.VideoMentions".from(mClassLoader)?.run {
            replaceAllMethods("getMentionsList") { emptyList<Any>() }
            replaceAllMethods("getMentionsCount") { 0 }
        }
        "com.bapis.bilibili.app.viewunite.v1.VideoMentionsReply".from(mClassLoader)?.run {
            replaceAllMethods("getMentionsList") { emptyList<Any>() }
            replaceAllMethods("getMentionsCount") { 0 }
        }

        "com.bapis.bilibili.app.viewunite.v1.KCM".from(mClassLoader)?.run {
            declaredMethods.filter { it.parameterCount == 0 }.forEach { m ->
                when (m.name) {
                    "getSourceContent", "getPadRelateCm" -> m.replaceMethod { emptyList<Any>() }
                    "getCmUnderPlayer" -> m.replaceMethod { null }
                }
            }
        }
    }

    private fun isWordSearchUrl(url: Any?): Boolean {
        if (url == null) return false
        val schema = runCatchingOrNull { url.callMethodAs<String?>("getAppUrlSchema") }
        if (schema?.startsWith("bilibili://search") == true) return true
        val extra = runCatchingOrNull { url.callMethod("getExtra") } ?: return false
        runCatchingOrNull { extra.callMethodAs<Boolean>("isWordSearch") }?.let { return it }
        val boolFields = extra.javaClass.declaredFields.filter {
            !Modifier.isStatic(it.modifiers) && it.type == Boolean::class.javaPrimitiveType
        }
        if (boolFields.size == 1) {
            val f = boolFields[0]
            f.isAccessible = true
            return runCatchingOrNull { f.getBoolean(extra) } == true
        }
        return false
    }
}
