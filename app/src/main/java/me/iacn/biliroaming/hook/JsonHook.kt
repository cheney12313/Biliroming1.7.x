package me.iacn.biliroaming.hook

import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.lang.reflect.Type

class JsonHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    companion object {
        val bottomItems = mutableListOf<BottomItem>()
        val drawerItems = mutableListOf<BottomItem>()
    }

    override fun startHook() {
        Log.d("startHook: Json")

        val hidden = sPrefs.getBoolean("hidden", false)
        val purifyLivePopups = sPrefs.getStringSet("purify_live_popups", null) ?: setOf()
        val unlockPlayLimit = sPrefs.getBoolean("play_arc_conf", false)

        val tabResponseClass =
            "tv.danmaku.bili.ui.main2.resource.MainResourceManager\$TabResponse".findClassOrNull(
                mClassLoader
            )
        val accountMineClass =
            "tv.danmaku.bili.ui.main2.api.AccountMine".findClassOrNull(mClassLoader)
        val garbEntranceClass =
            "tv.danmaku.bili.ui.main2.api.AccountMine\$GarbEntrance".from(mClassLoader)
        val splashClass = "tv.danmaku.bili.ui.splash.SplashData".findClassOrNull(mClassLoader)
            ?: "tv.danmaku.bili.ui.splash.ad.model.SplashData".findClassOrNull(mClassLoader)
            // B 站 9.x：开屏广告列表换成 tv.danmaku.bili.splash.ad.model.SplashListResponse
            ?: "tv.danmaku.bili.splash.ad.model.SplashListResponse".findClassOrNull(mClassLoader)
        val splashShowClass = "tv.danmaku.bili.ui.splash.ad.model.SplashShowData".findClassOrNull(mClassLoader)
            // B 站 9.x：开屏展示数据换成 tv.danmaku.bili.splash.ad.model.SplashShowResponse
            ?: "tv.danmaku.bili.splash.ad.model.SplashShowResponse".findClassOrNull(mClassLoader)
        val tabClass =
            "tv.danmaku.bili.ui.main2.resource.MainResourceManager\$Tab".findClassOrNull(
                mClassLoader
            )
        val defaultWordClass =
            "tv.danmaku.bili.ui.main2.api.SearchDefaultWord".findClassOrNull(mClassLoader)
        val defaultKeywordClass =
            "com.bilibili.search.api.DefaultKeyword".findClassOrNull(mClassLoader)
                ?: "com.bilibili.search2.api.DefaultKeyword".findClassOrNull(mClassLoader)
        val defaultWordsReplyClass =
            "com.bapis.bilibili.app.interfaces.v1.DefaultWordsReply".findClassOrNull(mClassLoader)
        val searchRankingMetaClass =
            "com.bilibili.search2.api.SearchRankingMeta".findClassOrNull(mClassLoader)
        val brandSplashDataClass =
            "tv.danmaku.bili.ui.splash.brand.BrandSplashData".findClassOrNull(mClassLoader)
                ?: "tv.danmaku.bili.ui.splash.brand.model.BrandSplashData".findClassOrNull(mClassLoader)
        val eventEntranceClass =
            "tv.danmaku.bili.ui.main.event.model.EventEntranceModel".findClassOrNull(mClassLoader)
        val searchRanksClass = "com.bilibili.search.api.SearchRanks".findClassOrNull(mClassLoader)
        val searchReferralClass =
            "com.bilibili.search.api.SearchReferral".findClassOrNull(mClassLoader)
        val searchReferralV2Class =
            "com.bilibili.search2.api.SearchReferral".findClassOrNull(mClassLoader)
        val followingcardSearchRanksClass =
            "com.bilibili.bplus.followingcard.net.entity.b".findClassOrNull(mClassLoader)
        val spaceClass =
            "com.bilibili.app.authorspace.api.BiliSpace".findClassOrNull(mClassLoader)
        val spaceResponseOkClass = runCatchingOrNull {
            val obtainCls =
                "com.bilibili.app.authorspace.local.utils.SpaceMainRequest\$obtainResponse\$1"
                    .findClassOrNull(mClassLoader) ?: return@runCatchingOrNull null
            val mainReqCls = obtainCls.declaredFields
                .firstOrNull { it.name == "this\$0" }?.type ?: return@runCatchingOrNull null
            val httpRespBaseCls = mainReqCls.declaredFields
                .firstOrNull { it.type.name.startsWith("com.bilibili.common.hilowebview.http.") }
                ?.type ?: return@runCatchingOrNull null
            httpRespBaseCls.declaredClasses.firstOrNull { sub ->
                sub.declaredConstructors.any { c ->
                    val p = c.parameterTypes
                    p.size == 4 &&
                        p[0] == Int::class.javaPrimitiveType &&
                        p[1] == String::class.java &&
                        Map::class.java.isAssignableFrom(p[2]) &&
                        InputStream::class.java.isAssignableFrom(p[3])
                }
            } ?: "${httpRespBaseCls.name}\$b".findClassOrNull(mClassLoader)
        }
        val ogvApiResponseClass =
            "tv.danmaku.bili.ui.offline.api.OgvApiResponse".findClassOrNull(mClassLoader)
        val ogvApiResponseV2Class =
            "tv.danmaku.bili.ui.offline.api.OgvApiResponseV2".findClassOrNull(mClassLoader)
        val dmAdvertClass =
            "com.bilibili.adcommon.data.model.DmAdvert".findClassOrNull(mClassLoader)
                ?: "com.bilibili.ad.adview.videodetail.danmakuv2.model.DmAdvert".findClassOrNull(
                    mClassLoader
                )
        val liveShoppingInfoClass =
            "com.bilibili.bililive.room.biz.shopping.beans.LiveShoppingInfo".from(mClassLoader)
        val liveGoodsCardInfoClass =
            "com.bilibili.bililive.room.biz.shopping.beans.LiveGoodsCardInfo".from(mClassLoader)
        val liveRecommendCardGoodsClass =
            "com.bilibili.bililive.room.biz.shopping.beans.LiveShoppingRecommendCardGoodsDetail"
                .from(mClassLoader)
        val biliLiveRoomInfoClass =
            "com.bilibili.bililive.videoliveplayer.net.beans.gateway.roominfo.BiliLiveRoomInfo"
                .from(mClassLoader)
        val liveRoomReserveInfoClass =
            "com.bilibili.bililive.room.biz.reverse.bean.LiveRoomReserveInfo".from(mClassLoader)
        val biliLiveRoomUserInfoClass =
            "com.bilibili.bililive.videoliveplayer.net.beans.gateway.userinfo.BiliLiveRoomUserInfo"
                .from(mClassLoader)
        val liveRoomRecommendCardClass =
            "com.bilibili.bililive.videoliveplayer.net.beans.attentioncard.LiveRoomRecommendCard"
                .from(mClassLoader)
        val liveShoppingGotoBuyInfoClass =
            "com.bilibili.bililive.room.biz.shopping.beans.LiveShoppingGotoBuyInfo"
                .from(mClassLoader)
        val shareChannelsClass = "com.bilibili.lib.sharewrapper.online.api.ShareChannels"
            .from(mClassLoader)
        val channelItemClass = "com.bilibili.lib.sharewrapper.online.api.ShareChannels\$ChannelItem"
            .from(mClassLoader)

        // 9.x 兼容性登记：这些功能依赖 fastjson 解析到对应类，类缺失直接判不支持；
        // TabResponse / Splash 是冷启动必经数据，登记 expect，settle 时仍未触发就判不支持。
        HookCompat.mark("json_fastjson", instance.fastJsonClass != null, "fastjson 解析类")
        if (tabResponseClass != null) {
            HookCompat.expect("json_tabresponse", "TabResponse(fastjson) 冷启动必经")
        } else {
            HookCompat.mark("json_tabresponse", false, "找不到 TabResponse 类")
        }
        HookCompat.mark(
            "json_splash",
            splashClass != null || splashShowClass != null,
            "SplashData(fastjson)"
        )
        HookCompat.mark("json_accountmine", accountMineClass != null, "AccountMine(fastjson)")
        HookCompat.mark("json_brand_splash", brandSplashDataClass != null, "BrandSplashData(fastjson)")
        HookCompat.mark(
            "json_search",
            defaultWordClass != null || defaultKeywordClass != null || defaultWordsReplyClass != null ||
                searchRanksClass != null || searchReferralV2Class != null || searchRankingMetaClass != null,
            "搜索默认词(fastjson/gRPC)"
        )
        HookCompat.mark(
            "json_space",
            spaceClass != null || spaceResponseOkClass != null,
            if (spaceResponseOkClass != null) "LocalAuthorSpace(HiloWebView)" else "BiliSpace(fastjson)"
        )
        HookCompat.mark(
            "json_live_room",
            biliLiveRoomInfoClass != null,
            "BiliLiveRoomInfo(fastjson)"
        )
        HookCompat.mark("json_dmadvert", dmAdvertClass != null, "DmAdvert")
        HookCompat.mark("json_event_entrance", eventEntranceClass != null, "EventEntranceModel(fastjson)")

        if (hidden && sPrefs.getBoolean("block_up_rcmd_ads", false)) {
            dmAdvertClass?.let { cls ->
                listOf(
                    "getAds",
                    "getActivities",
                    "getPermanents",
                    "getDms",
                    "getFloatLayers",
                    "getPermanentLayers",
                    "getActivitiesLayers",
                    "getAllFloatViewList",
                    "getChronosFloatView",
                    "getValidPanelData",
                ).forEach { name ->
                    runCatching {
                        cls.hookAfterMethod(name) { param ->
                            param.result = ArrayList<Any>()
                        }
                    }
                }
                listOf("getAnchor", "getIcon").forEach { name ->
                    runCatching {
                        cls.hookAfterMethod(name) { param ->
                            param.result = null
                        }
                    }
                }
                runCatching {
                    cls.hookAfterAllMethods("getDmByAdDanmakuBean") { param ->
                        param.result = null
                    }
                }
            }
        }

        if (hidden && sPrefs.getBoolean("purify_search", false)) {
            defaultWordsReplyClass?.let { cls ->
                listOf("getShow", "getWord", "getValue", "getUri", "getGoto", "getParam").forEach { name ->
                    runCatching {
                        cls.hookAfterMethod(name) { param ->
                            param.result = ""
                        }
                    }
                }
                runCatching {
                    cls.hookAfterMethod("getShowFront") { param ->
                        param.result = 0L
                    }
                }
            }
            defaultKeywordClass?.let { cls ->
                runCatching {
                    cls.hookAfterAllConstructors { param ->
                        val obj = param.thisObject ?: return@hookAfterAllConstructors
                        listOf("show", "word", "value", "uri", "defaultWordGoto", "goto", "param").forEach { field ->
                            runCatching { obj.setObjectField(field, "") }
                        }
                        runCatching { obj.setIntField("showFront", 0) }
                    }
                }
                listOf(
                    "getShow",
                    "getWord",
                    "getValue",
                    "getUri",
                    "getDefaultWordGoto",
                    "getGoto",
                    "getParam",
                ).forEach { name ->
                    runCatching {
                        cls.hookAfterMethod(name) { param ->
                            param.result = ""
                        }
                    }
                }
                runCatching {
                    cls.hookAfterMethod("isShowFront") { param ->
                        param.result = false
                    }
                }
                runCatching {
                    cls.hookAfterMethod("getShowFront") { param ->
                        param.result = 0
                    }
                }
            }
            searchReferralV2Class?.let { cls ->
                runCatching {
                    cls.hookAfterMethod("getList") { param ->
                        param.result = ArrayList<Any>()
                    }
                }
                runCatching {
                    cls.hookAfterMethod("getTitle") { param ->
                        param.result = ""
                    }
                }
            }
            searchRankingMetaClass?.let { cls ->
                listOf("canShowEntrance", "getOpenSearchRanking").forEach { name ->
                    runCatching {
                        cls.hookAfterMethod(name) { param ->
                            param.result = false
                        }
                    }
                }
            }
        }

        spaceResponseOkClass?.hookBeforeAllConstructors { param ->
            if (!hidden) return@hookBeforeAllConstructors
            val purifySpaceSet = sPrefs.getStringSet("customize_space", emptySet()).orEmpty()
            if (purifySpaceSet.isEmpty()) return@hookBeforeAllConstructors
            if (param.args.size != 4 || param.args[0] != 200) return@hookBeforeAllConstructors
            val input = param.args[3] as? InputStream ?: return@hookBeforeAllConstructors
            val headers = param.args[2] as? Map<*, *>
            val contentType = headers?.entries?.firstOrNull {
                it.key?.toString().equals("content-type", ignoreCase = true)
            }?.value?.toString()
            if (contentType != null && !contentType.contains("json", ignoreCase = true)) {
                return@hookBeforeAllConstructors
            }
            val rawBytes = try {
                input.readBytes()
            } catch (t: Throwable) {
                Log.w(t)
                return@hookBeforeAllConstructors
            }
            if (rawBytes.isEmpty() || rawBytes[0] != '{'.code.toByte()) {
                param.args[3] = ByteArrayInputStream(rawBytes)
                return@hookBeforeAllConstructors
            }
            try {
                val rawStr = rawBytes.toString(Charsets.UTF_8)
                if (!(rawStr.contains("\"card\"") &&
                        (rawStr.contains("\"tab2\"") || rawStr.contains("\"tab\"")))
                ) {
                    param.args[3] = ByteArrayInputStream(rawBytes)
                    return@hookBeforeAllConstructors
                }
                val root = JSONObject(rawStr)
                val data = if (root.optInt("code", -1) == 0) root.optJSONObject("data") else null
                if (data == null) {
                    param.args[3] = ByteArrayInputStream(rawBytes)
                    return@hookBeforeAllConstructors
                }
                HookCompat.markFired("json_space")
                filterSpaceJsonResponse(data, purifySpaceSet)
                val outBytes = root.toString().toByteArray(Charsets.UTF_8)
                param.args[3] = ByteArrayInputStream(outBytes)
                if (headers is MutableMap<*, *>) {
                    val lenKey = headers.keys.firstOrNull {
                        it?.toString().equals("content-length", ignoreCase = true)
                    }
                    if (lenKey != null) {
                        @Suppress("UNCHECKED_CAST")
                        (headers as MutableMap<Any?, Any?>)[lenKey] = outBytes.size.toString()
                    }
                }
            } catch (t: Throwable) {
                Log.w(t)
                param.args[3] = ByteArrayInputStream(rawBytes)
            }
        }

        instance.fastJsonClass?.hookAfterMethod(
            instance.fastJsonParse(),
            String::class.java,
            Type::class.java,
            Int::class.javaPrimitiveType,
            "com.alibaba.fastjson.parser.Feature[]"
        ) { param ->
            var result = param.result ?: return@hookAfterMethod
            if (result.javaClass == instance.generalResponseClass) {
                result = result.getObjectField("data") ?: return@hookAfterMethod
            }

            when (result.javaClass) {
                tabResponseClass -> {
                    HookCompat.markFired("json_tabresponse")
                    Log.d("json target: TabResponse (fastjson)")
                    val data = result.getObjectField("tabData")

                    bottomItems.clear()
                    val hides = sPrefs.getStringSet("hided_bottom_items", mutableSetOf())!!
                    data?.getObjectFieldAs<MutableList<*>?>("bottom")?.removeAll {
                        val uri = it?.getObjectFieldAs<String>("uri")
                        val id = it?.getObjectFieldAs<String>("tabId")
                        val showing = id !in hides
                        bottomItems.add(
                            BottomItem(
                                it?.getObjectFieldAs("name"),
                                uri, id, showing
                            )
                        )
                        showing.not()
                    }

                    if (sPrefs.getBoolean("drawer", false) && !sPrefs.getBoolean("hidden", false)) {
                        data?.getObjectFieldAs<MutableList<*>?>("bottom")?.removeAll {
                            it?.getObjectFieldAs<String?>("uri")
                                ?.startsWith("bilibili://user_center/mine")
                                ?: false
                        }
                    }

                    configTab(data, tabClass)

                    if (sPrefs.getBoolean("purify_game", false) &&
                        sPrefs.getBoolean("hidden", false)
                    ) {
                        val top = data?.getObjectFieldAs<MutableList<*>?>("top")
                        top?.removeAll {
                            val uri = it?.getObjectFieldAs<String?>("uri")
                            uri?.let { it.startsWith("bilibili://game_center/home") || it.startsWith("action://game_center/home") } ?: false
                        }
                    }

                }
                accountMineClass -> {
                    HookCompat.markFired("json_accountmine")
                    drawerItems.clear()
                    val hides = sPrefs.getStringSet("hided_drawer_items", mutableSetOf())!!
                    if (platform == "android_hd") {
                        listOf(
                            "常用" to result.getObjectFieldOrNullAs<MutableList<*>?>("padSectionList"),
                            "推荐服务" to result.getObjectFieldOrNullAs<MutableList<*>?>("recommendSectionList"),
                            "更多服务" to result.getObjectFieldOrNullAs<MutableList<*>?>("moreSectionList")
                        ).forEach { (secCategory, secList) ->
                            secList?.removeAll { items ->
                                // 分析内容
                                val title = items?.getObjectFieldAs<String>("title")
                                val uri = items?.getObjectFieldAs<String>("uri")
                                val id = items?.getObjectField("id").toString()

                                // 修改成自定义按钮
                                if (sPrefs.getBoolean("add_custom_button", false) && id == sPrefs.getString("custom_button_id", "")){
                                    val icon = items?.getObjectFieldAs<String>("icon").toString()
                                    items?.setObjectField("title", sPrefs.getString("custom_button_title", title))
                                        ?.setObjectField("uri", sPrefs.getString("custom_button_uri", uri))
                                        ?.setObjectField("icon", sPrefs.getString("custom_button_icon", icon))
                                    return@removeAll false
                                }

                                val showing = id !in hides && title !in hides && secCategory !in hides
                                // 将结果写入 drawerItems
                                drawerItems.add(BottomItem(title, uri, id, showing, secCategory))
                                // 去除红点
                                if (sPrefs.getBoolean("purify_drawer_reddot", false)) items?.setIntField("redDot",0)
                                showing.not()
                            }
                        }
                    } else {
                        result.getObjectFieldOrNullAs<MutableList<*>?>("sectionListV2")?.forEach { sections ->
                            try {
                                val rawTitle = sections?.getObjectFieldOrNull("title")?.toString().orEmpty()
                                val sectionCategory = rawTitle.takeIf { it.isNotEmpty() && it != "null" } ?: "常用"
                                val groupHidden = sectionCategory != "常用" && sectionCategory in hides
                                // 去除项目
                                sections?.getObjectFieldOrNullAs<MutableList<*>?>("itemList")
                                    ?.removeAll { items ->
                                        // 分析内容
                                        val title = try {
                                            items?.getObjectFieldAs<String>("title")
                                        } catch (thr: Throwable) {
                                            return@removeAll false
                                        }
                                        if (title == "null") return@removeAll false
                                        val uri = items?.getObjectFieldAs<String>("uri")
                                        val id = items?.getObjectField("id").toString()

                                        // 修改成自定义按钮
                                        if (sPrefs.getBoolean("add_custom_button", false) && id == sPrefs.getString("custom_button_id", "")){
                                            val icon = items?.getObjectFieldAs<String>("icon").toString()
                                            items?.setObjectField("title", sPrefs.getString("custom_button_title", title))
                                                ?.setObjectField("uri", sPrefs.getString("custom_button_uri", uri))
                                                ?.setObjectField("icon", sPrefs.getString("custom_button_icon", icon))
                                            return@removeAll false
                                        }

                                        val showing = !groupHidden && id !in hides && title !in hides
                                        // 将结果写入 drawerItems
                                        drawerItems.add(BottomItem(title, uri, id, showing, sectionCategory))
                                        // 去除红点
                                        if (sPrefs.getBoolean("purify_drawer_reddot", false)) items?.setIntField("redDot", 0)
                                        showing.not()
                                    }
                                // 去除按钮
                                val button = sections?.getObjectFieldOrNull("button")
                                if (button != null) {
                                    val buttonText = button.getObjectField("text").toString()
                                    val showing = !groupHidden && buttonText !in hides
                                    if (buttonText != "null" && buttonText.isNotEmpty()) {
                                        val uri = button.getObjectFieldAs<String>("jumpUrl")
                                        drawerItems.add(BottomItem("按钮：$buttonText", uri, buttonText, showing, sectionCategory))
                                        if (!showing) sections.setObjectField("button", null)
                                    }
                                }
                                // 改变样式
                                if (sPrefs.getBoolean("drawer_style_switch", false)) {
                                    sections?.setIntField(
                                        "style",
                                        when {
                                            sPrefs.getBoolean("drawer_style", false) -> 2
                                            else -> 1
                                        }
                                    )
                                }
                            } catch (e: Exception) {
                                Log.d(e)
                            }
                        }
                        // 删除标题组
                        var deleteTitle = true
                        result.getObjectFieldOrNullAs<MutableList<*>?>("sectionListV2")?.removeAll { sections ->
                            val title = sections?.getObjectFieldOrNull("title").toString()
                            if (title !in hides) {
                                if (title == "创作中心" || title == "游戏中心" || title == "創作中心" || title == "遊戲中心")
                                    deleteTitle = false // 标记
                                else if (title == "推荐服务" || title == "推薦服務")
                                    deleteTitle = true // 取消标记
                            } else {
                                if ((title == "更多服务" || title == "更多服務") && !deleteTitle) {
                                    Log.toast("自定义我的页面，【标题项目】不能只保留【创作中心】或【游戏中心】，因此不删除【更多服务】，请修改你的漫游设置", true)
                                    return@removeAll false
                                }
                            }
                            title in hides
                        }

                        // liveTip
                        // 就是通常在 我的 -> 创做中心 下 但不属于创作中心的提示
                        result.getObjectFieldOrNull("liveTip")?.let { liveTip ->
                            val text = liveTip.getObjectFieldAs<String>("text")
                            val id = liveTip.getObjectField("id").toString()
                            val url = liveTip.getObjectFieldAs<String>("url")
                            val showing = id !in hides && text !in hides
                            drawerItems.add(BottomItem(
                                name = text, id = id, uri = url, showing = showing, category = "创作中心"
                            ))
                            if (!showing) {
                                result.setObjectField("liveTip", null)
                            }
                        }

                    }
                    accountMineClass.findFieldOrNull("vipSectionRight")?.set(result, null)
                    if (sPrefs.getBoolean("hidden", false) && sPrefs.getBoolean("remove_vip_section", false)) {
                        accountMineClass.findFieldOrNull("modularVipSection")?.set(result, null)
                        accountMineClass.findFieldOrNull("vipSectionV2")?.set(result, null)
                        accountMineClass.findFieldOrNull("vipSection")?.set(result, null)
                        accountMineClass.findFieldOrNull("useModularVipSection")?.setBoolean(result, false)
                    }
                    if (sPrefs.getBoolean("custom_theme", false)) {
                        if (instance.clientVersionCode >= 7480200) {
                            garbEntranceClass?.new()?.apply {
                                setObjectField("uri", "activity://navigation/theme/")
                            }?.let { result.setObjectField("garbEntrance", it) }
                        } else {
                            result.setObjectField("garbEntrance", null)
                        }
                    }
                }
                splashClass, splashShowClass -> if (sPrefs.getBoolean("purify_splash", false) &&
                    sPrefs.getBoolean("hidden", false)
                ) {
                    result.getObjectFieldOrNullAs<MutableList<*>>("splashList")?.clear()
                    result.getObjectFieldOrNullAs<MutableList<*>>("strategyList")?.clear()
                    Log.d("purify splash: cleared ${result.javaClass.simpleName}")
                }
                defaultWordClass, defaultKeywordClass, searchRanksClass, searchReferralClass, followingcardSearchRanksClass -> if (sPrefs.getBoolean(
                        "purify_search",
                        false
                    ) &&
                    sPrefs.getBoolean("hidden", false)
                ) {
                    result.javaClass.fields.forEach {
                        if (!it.type.isPrimitive)
                            result.setObjectField(it.name, null)
                    }
                }
                searchReferralV2Class -> if (sPrefs.getBoolean(
                        "purify_search",
                        false
                    ) &&
                    sPrefs.getBoolean("hidden", false)
                ) {
                    result.javaClass.declaredFields.forEach {
                        it.isAccessible = true
                        it.set(result, it.type.let { type ->
                            when (type) {
                                Int::class.javaPrimitiveType -> 0
                                else -> null
                            }
                        })
                    }
                }
                brandSplashDataClass -> if (sPrefs.getBoolean("custom_splash", false) ||
                    sPrefs.getBoolean("custom_splash_logo", false)
                ) {
                    result.getObjectFieldOrNullAs<MutableList<Any>>("brandList")?.clear()
                    result.getObjectFieldOrNullAs<MutableList<Any>>("showList")?.clear()
                }
                eventEntranceClass -> if (sPrefs.getBoolean("purify_game", false) &&
                    sPrefs.getBoolean("hidden", false)
                ) {
                    result.setObjectField("online", null)
                    result.setObjectField("hash", "")
                }
                spaceClass -> {
                    HookCompat.markFired("json_space")
                    val purifySpaceSet =
                        sPrefs.getStringSet("customize_space", emptySet()).orEmpty()
                    if (purifySpaceSet.isNotEmpty()) {
                        purifySpaceSet.forEach {
                            if (!it.contains(".")) result.setObjectField(
                                it,
                                null
                            )
                        }
                        // Exceptions (adV2 -> ad + adV2)
                        if (purifySpaceSet.contains("adV2")) result.setObjectField("ad", null)

                        result.getObjectFieldAs<MutableList<*>?>("tab")?.removeAll {
                            when (it?.getObjectFieldAs<String?>("param")) {
                                "home" -> purifySpaceSet.contains("tab.home")
                                "dynamic" -> purifySpaceSet.contains("tab.dynamic")
                                "contribute" -> purifySpaceSet.contains("tab.contribute")
                                "shop" -> purifySpaceSet.contains("tab.shop")
                                "bangumi" -> purifySpaceSet.contains("tab.bangumi")
                                "cheese" -> purifySpaceSet.contains("tab.cheese")
                                else -> false
                            }
                        }
                    }
                }

                ogvApiResponseClass -> if (sPrefs.getBoolean("allow_download", false)) {
                    result.getObjectFieldOrNullAs<ArrayList<*>>("result")?.forEach {
                        it?.setIntField("isPlayable", 1)
                    }
                }

                ogvApiResponseV2Class -> if (sPrefs.getBoolean("allow_download", false)) {
                    result.getObjectFieldOrNull("data")
                        ?.getObjectFieldOrNullAs<MutableList<*>>("epPlayableParams")
                        ?.forEach { it?.setIntField("playableType", 0) }
                }

                dmAdvertClass -> if (hidden && sPrefs.getBoolean("block_up_rcmd_ads", false))
                    result.setObjectField("ads", null)

                shareChannelsClass -> if (unlockPlayLimit) runCatchingOrNull {
                    val belowChannels = result.getObjectFieldAs<ArrayList<Any>?>("belowChannels")
                        .takeUnless { it.isNullOrEmpty() } ?: return@hookAfterMethod
                    var alreadyHas = false
                    var toInsertIdx = -1
                    belowChannels.forEachIndexed { idx, item ->
                        val shareChannel = item.getObjectFieldAs<String?>("shareChannel")
                        if (shareChannel == "PLAY_BACKGROUND_OFF")
                            toInsertIdx = idx
                        if (shareChannel == "LISTEN")
                            alreadyHas = true
                    }
                    if (alreadyHas || toInsertIdx == -1)
                        return@hookAfterMethod
                    val listenChannel = channelItemClass?.new()
                        ?.setObjectField("name", "听视频")
                        ?.setObjectField("shareChannel", "LISTEN")
                        ?.setObjectField(
                            "picture",
                            "https://i0.hdslb.com/bfs/share/f88d8c420a59ff1ca5975b38722408056e7337b7.png"
                        ) ?: return@hookAfterMethod
                    belowChannels.add(toInsertIdx, listenChannel)
                }
            }
        }

        val searchRankClass = "com.bilibili.search.api.SearchRank".findClassOrNull(mClassLoader)
        val searchGuessClass =
            "com.bilibili.search.api.SearchReferral\$Guess".findClassOrNull(mClassLoader)
        val searchRankV2Class = "com.bilibili.search2.api.SearchRank".findClassOrNull(mClassLoader)
        val searchGuessV2Class = "com.bilibili.search2.api.SearchReferral\$Guess".findClassOrNull(mClassLoader)

        instance.fastJsonClass?.hookAfterMethod(
            "parseArray",
            String::class.java,
            Class::class.java
        ) { param ->
            @Suppress("UNCHECKED_CAST")
            val result = param.result as? MutableList<Any>
            when (param.args[1] as Class<*>) {
                searchRankClass, searchGuessClass, searchRankV2Class, searchGuessV2Class ->
                    if (sPrefs.getBoolean("purify_search", false) && sPrefs.getBoolean(
                            "hidden",
                            false
                        )
                    ) {
                        result?.clear()
                    }
            }
        }

        instance.fastJsonClass?.hookAfterMethod(
            instance.fastJsonParse(),
            String::class.java,
            Type::class.java,
            "com.alibaba.fastjson.parser.Feature[]"
        ) { param ->
            var result = param.result ?: return@hookAfterMethod
            if (result.javaClass == instance.generalResponseClass)
                result = result.getObjectField("data") ?: return@hookAfterMethod

            when (result.javaClass) {
                liveShoppingInfoClass -> {
                    if (hidden && purifyLivePopups.contains("shoppingCard")) {
                        result.setObjectField("shoppingCardDetail", null)
                        result.runCatchingOrNull {
                            setObjectField("recommendCardDetail", null)
                        }
                    }
                    if (hidden && purifyLivePopups.contains("shoppingSelected"))
                        result.runCatchingOrNull {
                            setObjectField("selectedGoods", null)
                        }
                }

                liveGoodsCardInfoClass, liveRecommendCardGoodsClass -> {
                    if (hidden && purifyLivePopups.contains("shoppingCard"))
                        param.result = null
                }

                biliLiveRoomInfoClass -> {
                    HookCompat.markFired("json_live_room")
                    if (hidden && purifyLivePopups.contains("follow"))
                        result.getObjectFieldOrNull("functionCard")
                            ?.setObjectField("followCard", null)
                    if (hidden && purifyLivePopups.contains("banner"))
                        result.setObjectField("bannerInfo", null)
                    if (hidden && sPrefs.getBoolean("no_live_mask", false))
                        result.setObjectField("areaMaskInfo", null)
                }

                liveRoomRecommendCardClass -> {
                    if (hidden && purifyLivePopups.contains("follow"))
                        param.result = null
                }

                liveRoomReserveInfoClass -> {
                    if (hidden && purifyLivePopups.contains("reserve"))
                        result.setBooleanField("showReserveDetail", false)
                }

                biliLiveRoomUserInfoClass -> {
                    if (hidden && purifyLivePopups.contains("gift"))
                        result.getObjectFieldOrNull("functionCard")
                            ?.setObjectField("sengGiftCard", null)
                    if (hidden && purifyLivePopups.contains("task"))
                        result.runCatchingOrNull {
                            setObjectField("taskInfo", null)
                        }
                }

                liveShoppingGotoBuyInfoClass -> {
                    if (hidden && purifyLivePopups.contains("gotoBuy"))
                        param.result = null
                }
            }
        }
    }

    private fun configTab(data: Any?, tabClass: Class<*>?) {
        val tab = data?.getObjectFieldAs<MutableList<Any>>("tab") ?: return
        if (tabClass == null) return

        var hasBangumiCN = false
        var hasBangumiTW = false
        var hasMovieCN = false
        var hasMovieTW = false
        var hasKoreaHK = false
        var hasKoreaTW = false
        tab.forEach {
            when (it.getObjectFieldAs<String>("uri")) {
                "bilibili://pgc/bangumi_v2",
                "bilibili://pgc/home" -> hasBangumiCN = true

                "bilibili://following/home_activity_tab/6544" -> hasBangumiTW = true

                "bilibili://pgc/cinema_v2",
                "bilibili://pgc/home?home_flow_type=2" -> hasMovieCN = true

                "bilibili://following/home_activity_tab/168644" -> hasMovieTW = true
                "bilibili://following/home_activity_tab/163541" -> hasKoreaHK = true
                "bilibili://following/home_activity_tab/95636" -> hasKoreaTW = true
            }
        }

        if (sPrefs.getBoolean("add_bangumi", false)) {
            if (!hasBangumiCN) {
                val bangumiCN = tabClass.new()
                    .setObjectField("tabId", "50")
                    .setObjectField("name", "追番（大陸）")
                    .setObjectField("uri", "bilibili://pgc/home")
                    .setObjectField("reportId", "bangumi")
                    .setIntField("pos", 50)
                tab.add(bangumiCN)
            }
            if (!hasBangumiTW) {
                val bangumiTW = tabClass.new()
                    .setObjectField("tabId", "60")
                    .setObjectField("name", "追番（港澳台）")
                    .setObjectField("uri", "bilibili://following/home_activity_tab/6544")
                    .setObjectField("reportId", "bangumi")
                    .setIntField("pos", 60)
                tab.add(bangumiTW)
            }
        }

        if (sPrefs.getBoolean("add_movie", false)) {
            if (!hasMovieCN) {
                val movieCN = tabClass.new()
                    .setObjectField("tabId", "70")
                    .setObjectField("name", "影視（大陸）")
                    .setObjectField("uri", "bilibili://pgc/home?home_flow_type=2")
                    .setObjectField("reportId", "film")
                    .setIntField("pos", 70)
                tab.add(movieCN)
            }
            if (!hasMovieTW) {
                val movieTW = tabClass.new()
                    .setObjectField("tabId", "80")
                    .setObjectField("name", "戏剧（港澳台）")
                    .setObjectField("uri", "bilibili://following/home_activity_tab/168644")
                    .setObjectField("reportId", "jptv")
                    .setIntField("pos", 80)
                tab.add(movieTW)
            }
        }

        if (sPrefs.getBoolean("add_korea", false)) {
            if (!hasKoreaHK) {
                val koreaHK = tabClass.new()
                    .setObjectField("tabId", "803")
                    .setObjectField("name", "韩综（港澳）")
                    .setObjectField("uri", "bilibili://following/home_activity_tab/163541")
                    .setObjectField("reportId", "koreavhk")
                    .setIntField("pos", 803)
                tab.add(koreaHK)
            }
            if (!hasKoreaTW) {
                val koreaTW = tabClass.new()
                    .setObjectField("tabId", "804")
                    .setObjectField("name", "韩综（台湾）")
                    .setObjectField("uri", "bilibili://following/home_activity_tab/95636")
                    .setObjectField("reportId", "koreavtw")
                    .setIntField("pos", 804)
                tab.add(koreaTW)
            }
        }

        val purifytabset = sPrefs.getStringSet("customize_home_tab", emptySet())!!
        if (purifytabset.isEmpty()) return
        tab.removeAll {
            when (it.getObjectFieldAs<String>("uri")) {
                "bilibili://live/home"
                -> purifytabset.contains("live")

                "bilibili://pegasus/promo"
                -> purifytabset.contains("promo")

                "bilibili://pegasus/hottopic"
                -> purifytabset.contains("hottopic")

                "bilibili://pgc/bangumi_v2",
                "bilibili://pgc/home",
                "bilibili://following/home_activity_tab/6544"
                -> purifytabset.contains("bangumi")

                "bilibili://pgc/cinema_v2",
                "bilibili://pgc/home?home_flow_type=2",
                "bilibili://following/home_activity_tab/168644"
                -> purifytabset.contains("movie")

                "bilibili://following/home_activity_tab/95636",
                "bilibili://following/home_activity_tab/163541"
                -> purifytabset.contains("korea")

                else -> purifytabset.contains("other_tabs")
            }
        }
    }

    private fun filterSpaceJsonResponse(data: JSONObject, purifySpaceSet: Set<String>) {
        val tabParamMap = mapOf(
            "home" to "tab.home",
            "dynamic" to "tab.dynamic",
            "contribute" to "tab.contribute",
            "shop" to "tab.shop",
            "bangumi" to "tab.bangumi",
            "cheese" to "tab.cheese",
        )
        val tab2 = data.optJSONArray("tab2")
        if (tab2 != null && tab2.length() > 1) {
            val filtered = JSONArray()
            var remain = tab2.length()
            val removedParams = HashSet<String>()
            for (i in 0 until tab2.length()) {
                val item = tab2.opt(i)
                val p = (item as? JSONObject)?.optString("param")
                val key = if (p != null) tabParamMap[p] else null
                if (remain > 1 && key != null && key in purifySpaceSet) {
                    remain--
                    removedParams.add(p!!)
                } else if (item != null) {
                    filtered.put(item)
                }
            }
            if (filtered.length() != tab2.length()) {
                data.put("tab2", filtered)
                val defTab = data.optString("default_tab")
                if (defTab.isNotEmpty() && defTab in removedParams) {
                    val firstParam = (filtered.opt(0) as? JSONObject)?.optString("param")
                    if (!firstParam.isNullOrEmpty()) {
                        data.put("default_tab", firstParam)
                    }
                }
            }
        }
        if ("tab.shop" in purifySpaceSet) {
            data.remove("ad_shop_type")
        }

        val directRemovals = mapOf(
            "liveEntry" to listOf("live"),
            "archiveVideo" to listOf("archive"),
            "article" to listOf("article"),
            "audio" to listOf("audios", "audio"),
            "season" to listOf("season"),
            "coinVideo" to listOf("coin_archive"),
            "recommendVideo" to listOf("like_archive"),
            "followComicList" to listOf("sub_comic", "follow_comic_list"),
            "spaceGame" to listOf("my_game", "play_game", "space_game"),
            "cheeseVideo" to listOf("cheese"),
            "fansDress" to listOf("fans_dress"),
            "favoriteBox" to listOf("favourite2", "favourite"),
            "comicList" to listOf("comic"),
            "ugcSeasonList" to listOf("ugc_season", "home_season_fusion"),
            "contractResource" to listOf("contract_resource", "contract_card"),
            "adV2" to listOf("ad_v2", "ad", "ad_source_content_v2", "ad_source_content"),
        )
        directRemovals.forEach { (prefKey, jsonKeys) ->
            if (prefKey in purifySpaceSet) {
                jsonKeys.forEach { data.remove(it) }
            }
        }
        if ("chargeResult" in purifySpaceSet) {
            data.remove("elec")
            data.optJSONObject("card")?.remove("elec")
        }
        if ("guard" in purifySpaceSet) {
            data.remove("guard")
            data.optJSONObject("card")?.remove("guard")
        }
        if ("nftShowModule" in purifySpaceSet) {
            data.remove("nft_show_module")
            data.optJSONObject("card")?.let { c ->
                c.remove("nft_id")
                c.remove("nft_face_icon")
                c.remove("nft_certificate")
            }
        }
    }

    data class BottomItem(
        val name: String?,
        val uri: String?,
        val id: String?,
        var showing: Boolean,
        val category: String? = null
    )
}
