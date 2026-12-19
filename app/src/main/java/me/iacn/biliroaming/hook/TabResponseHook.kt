package me.iacn.biliroaming.hook

import android.app.Application
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import android.content.Context
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.HookCompat
import me.iacn.biliroaming.utils.findClassOrNull
import me.iacn.biliroaming.utils.getObjectField
import me.iacn.biliroaming.utils.getObjectFieldAs
import me.iacn.biliroaming.utils.hookAfterAllConstructors
import me.iacn.biliroaming.utils.hookAfterMethod
import me.iacn.biliroaming.utils.hookBeforeMethod
import me.iacn.biliroaming.utils.currentContext
import me.iacn.biliroaming.utils.runCatchingOrNull
import me.iacn.biliroaming.utils.sPrefs

/**
 * 底栏 tab 过滤（B 站 9.x 通用入口）。
 *
 * 9.1.0 的底栏配置不经过 fastjson 的 parseObject(String, Type, int, Feature[])，
 * 但无论走哪条解析链，最终都会从 CachedResourceResolver 取出
 * MainResourceManager$TabResponse 对象。这里按「返回类型 == TabResponse」扫方法并 hook，
 * 拿到对象后直接过滤 tabData.bottom，不依赖具体解析库。
 *
 * 9.23 在启动预热阶段就会取配置，所以额外提供 attachBaseContext 阶段的「早装」入口。
 */
class TabResponseHook(classLoader: ClassLoader) : BaseHook(classLoader) {

    override fun startHook() {
        val count = installHooks(mClassLoader) {
            sPrefs.getStringSet("hided_bottom_items", null)
        }
        Log.d("startHook: TabResponse ($count hooks)")
    }

    companion object {
        @Volatile
        private var earlyInstalled = false

        @Volatile
        private var installedNow = false

        private val ctorLogged = java.util.concurrent.atomic.AtomicBoolean(false)
        private val ctorSeen = java.util.concurrent.CopyOnWriteArraySet<String>()
        private var hitCount = 0
        private var gcLogged = false

        private fun fieldsOf(c: Class<*>): List<java.lang.reflect.Field> {
            val out = mutableListOf<java.lang.reflect.Field>()
            var k: Class<*>? = c
            var guard = 0
            while (k != null && k != Any::class.java && guard < 4) {
                runCatching { out.addAll(k.declaredFields) }
                k = k.superclass
                guard++
            }
            return out
        }

        private fun containsGameCenter(o: Any?, depth: Int): Boolean {
            if (o == null || depth > 3) return false
            if (o is String) return o.contains("game_center")
            if (o is Number || o is Boolean) return false
            return fieldsOf(o.javaClass).any { f ->
                runCatching {
                    f.isAccessible = true
                    containsGameCenter(f.get(o), depth + 1)
                }.getOrDefault(false)
            }
        }

        private fun blankStrings(o: Any?, depth: Int) {
            if (o == null || depth > 2) return
            for (f in fieldsOf(o.javaClass)) {
                runCatching {
                    f.isAccessible = true
                    if (f.type == String::class.java) {
                        f.set(o, "")
                    } else {
                        val v = f.get(o)
                        if (v != null && v !is String && v !is Number && v !is Boolean) {
                            blankStrings(v, depth + 1)
                        }
                    }
                }
            }
        }

        private const val GAME_CENTER_ICON =
            "http://i0.hdslb.com/bfs/archive/b5abaed1166adbbcd9b61e774891c565f2d6df87.png"

        private fun isGameCenterTabData(o: Any): Boolean {
            val uri = runCatchingOrNull { o.getObjectFieldAs<Any?>("c")?.toString() } ?: return false
            if (!uri.contains("game_center")) return false
            val name = runCatchingOrNull { o.getObjectFieldAs<Any?>("b") }
            if (name !is String) return false
            val str = runCatchingOrNull { o.toString() }.orEmpty()
            return str.startsWith("HomeTabItemData(") ||
                fieldsOf(o.javaClass).any {
                    !java.lang.reflect.Modifier.isStatic(it.modifiers) &&
                        it.name == "h" && it.type == String::class.java
                }
        }

        private fun clearAnimateIcon(v: Any) {
            for (af in fieldsOf(v.javaClass)) {
                if (java.lang.reflect.Modifier.isStatic(af.modifiers)) continue
                runCatching {
                    af.isAccessible = true
                    when (af.type) {
                        String::class.java -> af.set(v, "")
                        Long::class.javaPrimitiveType -> af.setLong(v, 0L)
                    }
                }
            }
        }

        private fun freezeGameCenter(o: Any?, depth: Int) {
            if (o == null || depth > 3) return
            if (isGameCenterTabData(o)) {
                for (f in fieldsOf(o.javaClass)) {
                    if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
                    runCatching {
                        f.isAccessible = true
                        val v = f.get(o)
                        when {
                            f.name == "d" && f.type == String::class.java -> {
                                if (v != GAME_CENTER_ICON) {
                                    f.set(o, GAME_CENTER_ICON)
                                    probe("GC icon fixed")
                                }
                            }
                            f.name == "e" && f.type == String::class.java -> {
                                if (v != null) f.set(o, null)
                            }
                            v != null && (f.name == "j" ||
                                v.toString().startsWith("HomeAnimateIconData(")) -> {
                                clearAnimateIcon(v)
                                f.set(o, null)
                                probe("GC animateIcon cleared")
                            }
                            v != null && f.type != String::class.java &&
                                (f.name == "i" || v.toString().startsWith("HomeRedDotData(")) -> {
                                for (rf in fieldsOf(v.javaClass)) {
                                    if (!java.lang.reflect.Modifier.isStatic(rf.modifiers) &&
                                        rf.type == Int::class.javaPrimitiveType
                                    ) {
                                        runCatching {
                                            rf.isAccessible = true
                                            rf.setInt(v, 0)
                                        }
                                    }
                                }
                            }
                            v != null && (f.name == "n" || f.name == "o") -> {
                                f.set(o, null)
                            }
                        }
                    }
                }
                return
            }

            val topInfo = tabInfo(o)
            val topUri = runCatchingOrNull { topInfo?.getObjectFieldAs<Any?>("c")?.toString() }
            if (topUri != null && topUri.contains("game_center")) {
                val isState = runCatchingOrNull { o.toString() }
                    ?.startsWith("HomeTopRightState(") == true ||
                    fieldsOf(o.javaClass).any {
                        !java.lang.reflect.Modifier.isStatic(it.modifiers) &&
                            it.name == "g" && it.type == Boolean::class.javaPrimitiveType
                    }
                if (isState) {
                    for (f in fieldsOf(o.javaClass)) {
                        if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
                        runCatching {
                            f.isAccessible = true
                            if (f.name == "g" && f.type == Boolean::class.javaPrimitiveType) {
                                f.setBoolean(o, true)
                            } else if (f.name == "h" && f.type == Int::class.javaPrimitiveType) {
                                f.setInt(o, 0)
                            }
                        }
                    }
                }
                freezeGameCenter(topInfo, depth + 1)
                return
            }

            for (f in fieldsOf(o.javaClass)) {
                if (java.lang.reflect.Modifier.isStatic(f.modifiers)) continue
                runCatching {
                    f.isAccessible = true
                    val v = f.get(o)
                    when {
                        v is Iterable<*> -> v.take(20).forEach { freezeGameCenter(it, depth + 1) }
                        v != null && v !is String && v !is Number && v !is Boolean &&
                                v !is Class<*> -> freezeGameCenter(v, depth + 1)
                    }
                }
            }
        }

        private fun purgeGameCenter(o: Any?, depth: Int) {
            if (o == null || depth > 3) return
            val fields = fieldsOf(o.javaClass)
            val lists = mutableListOf<MutableList<Any?>>()
            for (f in fields) {
                runCatching {
                    f.isAccessible = true
                    val v = f.get(o)
                    if (v is MutableList<*>) {
                        @Suppress("UNCHECKED_CAST")
                        lists.add(v as MutableList<Any?>)
                    } else if (v != null && v !is String && v !is Number && v !is Boolean) {
                        purgeGameCenter(v, depth + 1)
                    }
                }
            }
            if (lists.isEmpty()) return
            var hit = false
            for (l in lists) {
                val before = l.size
                l.removeAll { containsGameCenter(it, 0) }
                if (l.size != before) {
                    hit = true
                    probe("GC removed ${before - l.size} in ${o.javaClass.simpleName} $before->${l.size}")
                }
            }
            if (!hit) return
        }

        private fun walkForGame(o: Any?, path: String, depth: Int) {
            if (o == null || gcLogged || depth > 3) return
            if (o is String) {
                if (o.contains("game_center")) {
                    gcLogged = true
                    probe("GC path=$path value=$o")
                }
                return
            }
            if (o is Number || o is Boolean) return
            if (o is Iterable<*>) {
                o.take(10).forEachIndexed { i, e -> walkForGame(e, "$path[$i]", depth + 1) }
                return
            }
            runCatching {
                o.javaClass.declaredFields.take(20).forEach { f ->
                    runCatching {
                        f.isAccessible = true
                        walkForGame(f.get(o), "$path.${o.javaClass.simpleName}.${f.name}", depth + 1)
                    }
                }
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
                for (dir in dirs) {
                    runCatching {
                        java.io.File(dir, "tabprobe.log").appendText(msg + "\n")
                        return
                    }
                }
            }
        }

        private fun dumpObj(o: Any?, depth: Int): String {
            if (o == null) return "null"
            val c = o.javaClass
            if (o is String || o is Number || o is Boolean || c.isPrimitive) {
                return o.toString().take(80)
            }
            if (o is Iterable<*>) {
                if (depth >= 2) return c.name + "(iter)"
                val sb = StringBuilder(c.simpleName).append("(size=").append(o.count()).append(")[")
                runCatching {
                    o.take(8).forEach { e -> sb.append(dumpObj(e, 0)).append(" | ") }
                }
                return sb.append("]").toString().take(1200)
            }
            if (depth >= 2) return c.name
            val sb = StringBuilder(c.name).append("{")
            runCatching {
                c.declaredFields.take(20).forEach { f ->
                    runCatching {
                        f.isAccessible = true
                        sb.append(f.name).append('=').append(dumpObj(f.get(o), depth + 1)).append("; ")
                    }
                }
            }
            return sb.append("}").toString().take(600)
        }

        private fun isBottomTabList(list: List<*>): Boolean {
            return runCatchingOrNull {
                list.take(8).any { e ->
                    val info = tabInfo(e) ?: return@any false
                    val id = info.getObjectFieldAs<Any?>("a")?.toString()
                    val tabId = info.getObjectFieldAs<Any?>("h")?.toString()
                    id == "200" || tabId == "home"
                }
            } ?: false
        }

        private fun collectTabs(list: MutableList<*>) {
            if (!isBottomTabList(list)) return
            runCatchingOrNull {
                val hides = currentHides() ?: emptySet()
                val items = mutableListOf<JsonHook.BottomItem>()
                list.forEach { e ->
                    runCatchingOrNull {
                        val info = tabInfo(e) ?: return@runCatchingOrNull
                        val name = info.getObjectFieldAs<Any?>("b")?.toString()
                        val uri = info.getObjectFieldAs<Any?>("c")?.toString()
                        val id = info.getObjectFieldAs<Any?>("a")?.toString()
                        val tabId = info.getObjectFieldAs<Any?>("h")?.toString()
                        val hidden = (id != null && id in hides) || (tabId != null && tabId in hides) ||
                            (name != null && name in hides)
                        items.add(JsonHook.BottomItem(name, uri, id ?: tabId, !hidden))
                    }
                }
                if (items.isNotEmpty()) {
                    for (item in items) {
                        val idx = JsonHook.bottomItems.indexOfFirst { old ->
                            old.id != null && old.id == item.id
                        }
                        if (idx >= 0) {
                            JsonHook.bottomItems[idx] = item
                        } else {
                            JsonHook.bottomItems.add(item)
                        }
                    }
                    probe("HF-collect total=" + JsonHook.bottomItems.joinToString { it.name + "/" + it.id + "/" + it.showing })
                }
            }
        }

        private fun tabInfo(item: Any?): Any? {
            if (item == null) return null
            return runCatchingOrNull {
                val info = item.getObjectField("a") ?: return@runCatchingOrNull null
                info.getObjectFieldAs<Any?>("a") ?: return@runCatchingOrNull null
                info.getObjectFieldAs<Any?>("b") ?: return@runCatchingOrNull null
                val uri = info.getObjectFieldAs<Any?>("c")?.toString()
                    ?: return@runCatchingOrNull null
                if (!uri.startsWith("bilibili://")) return@runCatchingOrNull null
                info
            }
        }

        private fun isHiddenTab(item: Any?, hides: Set<String>): Boolean {
            val info = tabInfo(item) ?: return false
            return runCatchingOrNull {
                val id = info.getObjectFieldAs<Any?>("a")?.toString()
                val name = info.getObjectFieldAs<Any?>("b")?.toString()
                val tabId = info.getObjectFieldAs<Any?>("h")?.toString()
                (id != null && id in hides) ||
                        (name != null && name in hides) ||
                        (tabId != null && tabId in hides)
            } ?: false
        }

        /** onPackageLoaded 阶段直接装，早于 ContentProvider 预热 */
        fun installNow(classLoader: ClassLoader): Int {
            if (installedNow) return 0
            installedNow = true
            probe("installNow enter")
            val count = installHooks(classLoader) { currentHides() }
            me.iacn.biliroaming.utils.Log.d("TABPROBE installNow=$count")
            android.util.Log.e("BRDEBUG", "installNow hooks=$count")
            return count
        }

        private fun topTabInfo(item: Any?): Any? {
            if (item == null) return null
            return runCatchingOrNull {
                val info = item.getObjectField("a") ?: return@runCatchingOrNull null
                info.getObjectFieldAs<Any?>("a") ?: return@runCatchingOrNull null
                info.getObjectFieldAs<Any?>("b") ?: return@runCatchingOrNull null
                val uri = info.getObjectFieldAs<Any?>("c")?.toString()
                    ?: return@runCatchingOrNull null
                if (uri.isEmpty()) return@runCatchingOrNull null
                info
            }
        }

        private fun isTopTabList(list: List<*>): Boolean {
            if (list.isEmpty()) return false
            var hasHomeTopUri = false
            for (item in list) {
                val info = topTabInfo(item) ?: return false
                val uri = info.getObjectFieldAs<Any?>("c")?.toString() ?: return false
                if (uri.contains("bottom_tab") ||
                    uri.contains("game_center") ||
                    uri.contains("top_category")
                ) {
                    return false
                }
                if (uri.startsWith("bilibili://pegasus/promo") ||
                    uri.startsWith("bilibili://live/home") ||
                    uri.startsWith("bilibili://pegasus/hottopic")
                ) {
                    hasHomeTopUri = true
                }
            }
            return hasHomeTopUri
        }

        private fun isHiddenTopTab(item: Any?, hides: Set<String>): Boolean {
            if (hides.isEmpty()) return false
            val info = topTabInfo(item) ?: return false
            val name = info.getObjectFieldAs<Any?>("b")?.toString()?.trim().orEmpty()
            val uri = info.getObjectFieldAs<Any?>("c")?.toString()?.trim().orEmpty()
            val tabId = runCatchingOrNull {
                info.getObjectFieldAs<Any?>("h")?.toString()?.trim()
            }.orEmpty()

            val isLive = uri.startsWith("bilibili://live/home") || name == "直播"
            val isRecommend = uri.startsWith("bilibili://pegasus/promo") || name == "推荐"
            val isHottopic = uri.startsWith("bilibili://pegasus/hottopic") || name == "热门"
            val isMovie = uri.contains("cinema") || uri.contains("movie") || name == "影视"
            val isKorea = uri.contains("korea") || name == "韩综"
            val isBangumi = !isMovie && (
                uri.startsWith("bilibili://pgc/home") ||
                    uri.contains("bangumi") ||
                    name == "动画" ||
                    name == "番剧"
                )
            val isKnown = isLive || isRecommend || isHottopic || isBangumi || isMovie || isKorea

            return when {
                isLive -> "live" in hides
                isRecommend -> "recommend" in hides
                isHottopic -> "hottopic" in hides
                isBangumi -> "bangumi" in hides
                isMovie -> "movie" in hides
                isKorea -> "korea" in hides
                !isKnown -> "other_tabs" in hides ||
                    ("activity" in hides && (
                        uri.contains("activity") ||
                            tabId.contains("activity", ignoreCase = true) ||
                            name == "新征程"
                        ))
                else -> false
            }
        }

        private fun currentHomeTabHides(): Set<String> {
            val app = runCatchingOrNull {
                val cls = Class.forName("android.app.ActivityThread")
                cls.getMethod("currentApplication").invoke(null) as? Application
            } ?: return emptySet()
            val prefs = app.getSharedPreferences("biliroaming", Context.MODE_MULTI_PROCESS)
            if (!prefs.getBoolean("hidden", false)) return emptySet()
            return prefs.getStringSet("customize_home_tab", null) ?: emptySet()
        }

        private fun currentHides(): Set<String>? {
            val app = runCatchingOrNull {
                val cls = Class.forName("android.app.ActivityThread")
                cls.getMethod("currentApplication").invoke(null) as? Application
            } ?: return null
            return app.getSharedPreferences("biliroaming", Context.MODE_MULTI_PROCESS)
                .getStringSet("hided_bottom_items", null)
        }

        fun installEarly(application: Application, classLoader: ClassLoader) {
            if (earlyInstalled) return
            earlyInstalled = true
            val count = installHooks(classLoader) {
                runCatching {
                    application.getSharedPreferences("biliroaming", Context.MODE_MULTI_PROCESS)
                        .getStringSet("hided_bottom_items", null)
                }.getOrNull()
            }
            probe("installEarly=$count")
            Log.d("TABPROBE early=$count")
        }

        private fun installHooks(
            classLoader: ClassLoader,
            hidesProvider: () -> Set<String>?
        ): Int {
            val tabResponse = "tv.danmaku.bili.ui.main2.resource.MainResourceManager\$TabResponse"
                .findClassOrNull(classLoader) ?: return 0

            var installed = 0
            var hfInstalled = 0
            me.iacn.biliroaming.utils.Log.d("TABPROBE enter tabResponse=$tabResponse")
            // 抓 MainResourceManager 所有嵌套类的构造栈，定位底栏数据来源
            runCatching {
                val manager = "tv.danmaku.bili.ui.main2.resource.MainResourceManager"
                    .findClassOrNull(classLoader)
                manager?.declaredClasses?.forEach { nested ->
                    runCatching {
                        nested.hookAfterAllConstructors { _ ->
                            if (ctorSeen.add(nested.simpleName)) {
                                android.util.Log.e("BRDEBUG", "ctor ${nested.simpleName}", Throwable())
                            }
                        }
                        installed++
                    }
                }
            }
            // 先抓构造栈，定位真正的产生点
            runCatching {
                tabResponse.hookAfterAllConstructors { param ->
                    if (ctorLogged.compareAndSet(false, true)) {
                        android.util.Log.e("BRDEBUG", "TabResponse ctor", Throwable())
                    }
                    runCatchingOrNull {
                        filter(param.thisObject, tabResponse, hidesProvider())
                    }
                }
                installed++
            }
            val classes = listOfNotNull(
                "tv.danmaku.bili.ui.main2.resource.CachedResourceResolver"
                    .findClassOrNull(classLoader),
                "tv.danmaku.bili.ui.main2.resource.CachedResourceResolver\$Companion"
                    .findClassOrNull(classLoader),
                "tv.danmaku.bili.ui.main2.resource.MainResourceManager"
                    .findClassOrNull(classLoader),
                "tv.danmaku.bili.ui.main2.resource.MainResourceManager\$b"
                    .findClassOrNull(classLoader),
                "tv.danmaku.bili.ui.main2.resource.g"
                    .findClassOrNull(classLoader),
                "tv.danmaku.bili.ui.main2.resource.m"
                    .findClassOrNull(classLoader)
            )
            // 9.1.0 可能走 fastjson 的其他 parseObject 重载
            runCatching {
                val jsonClass = "com.alibaba.fastjson.JSON".findClassOrNull(classLoader)
                jsonClass?.declaredMethods
                    ?.filter { it.name == "parseObject" }
                    ?.forEach { m ->
                        m.hookAfterMethod { param ->
                            runCatchingOrNull {
                                var res = param.result ?: return@hookAfterMethod
                                if (res.javaClass == instance.generalResponseClass) {
                                    res = res.getObjectField("data") ?: return@hookAfterMethod
                                }
                                if (tabResponse.isInstance(res)) {
                                    android.util.Log.e("BRDEBUG", "parseObject overload hit")
                                    filter(res, tabResponse, hidesProvider())
                                }
                            }
                        }
                        installed++
                    }
            }
            val seen = mutableSetOf<String>()
            // 探针：9.1.0 的 HomeFrameViewModel 很可能持有底栏数据
            runCatching {
                val homeFrame = "tv.danmaku.bili.khome.vm.HomeFrameViewModel".findClassOrNull(classLoader)
                me.iacn.biliroaming.utils.Log.d("TABPROBE hf=$homeFrame")
                homeFrame?.declaredMethods?.take(80)?.forEach { m ->
                    android.util.Log.e("BRDEBUG", "HF-m ${m.name}:${m.returnType.simpleName}/${m.parameterTypes.size}")
                    me.iacn.biliroaming.utils.Log.d("TABPROBE HF-m ${m.name}:${m.returnType.simpleName}/${m.parameterTypes.size}")
                }
                homeFrame?.declaredMethods?.filter { it.parameterCount <= 6 }?.forEach { m ->
                    probe("HF-install ${m.name}(${m.parameterTypes.joinToString { it.simpleName }}):${m.returnType.simpleName}")
                    m.hookBeforeMethod { param ->
                        runCatchingOrNull {
                            if (hitCount < 40) {
                                hitCount++
                                probe("HF-call ${m.name} args=" + (param.args?.joinToString(" ||| ") { dumpObj(it, 0) } ?: "null"))
                            }
                            if (sPrefs.getBoolean("purify_game", false)) {
                                val keepIcon = sPrefs.getBoolean("purify_game_keep_icon", true)
                                param.args?.forEach { a ->
                                    if (keepIcon) freezeGameCenter(a, 0) else purgeGameCenter(a, 0)
                                }
                            }
                            val hides = hidesProvider().orEmpty()
                            val tabHides = currentHomeTabHides()
                            if (hides.isEmpty() && tabHides.isEmpty()) return@hookBeforeMethod
                            param.args?.forEach { arg ->
                                if (arg == null) return@forEach
                                runCatching {
                                    arg.javaClass.declaredFields.forEach { f ->
                                        runCatching {
                                            f.isAccessible = true
                                            val v = f.get(arg)
                                            if (v is MutableList<*>) {
                                                if (hides.isNotEmpty() && isBottomTabList(v)) {
                                                    val before = v.size
                                                    collectTabs(v)
                                                    v.removeAll { item -> isHiddenTab(item, hides) }
                                                    if (v.size != before) {
                                                        probe("HF-filter ${arg.javaClass.simpleName}.${f.name} $before->${v.size}")
                                                    }
                                                } else if (tabHides.isNotEmpty() && isTopTabList(v)) {
                                                    val before = v.size
                                                    var remain = v.size
                                                    v.removeAll { item ->
                                                        if (remain > 1 && isHiddenTopTab(item, tabHides)) {
                                                            remain--
                                                            true
                                                        } else {
                                                            false
                                                        }
                                                    }
                                                    if (v.size != before) {
                                                        probe("HF-topfilter ${arg.javaClass.simpleName}.${f.name} $before->${v.size}")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    installed++
                    hfInstalled++
                }
                runCatching {
                    homeFrame?.hookAfterAllConstructors { param ->
                        probe("HF-ctor this=" + dumpObj(param.thisObject, 0))
                    }
                }
            }
            // 9.x 兼容性登记：HomeFrameViewModel 事件是我们底栏/游戏中心新实现的唯一入口
            HookCompat.mark("customize_bottom_bar", hfInstalled > 0, "HomeFrameViewModel 底栏事件")
            HookCompat.mark("purify_game", hfInstalled > 0, "HomeFrameViewModel 事件")
            HookCompat.mark("customize_home_tab", hfInstalled > 0, "HomeFrameViewModel 顶部标签")
            for (clazz in classes) {
                for (method in clazz.declaredMethods) {
                    val relevant = method.returnType == tabResponse ||
                            method.parameterTypes.any { it == tabResponse }
                    if (!relevant) continue
                    if (java.lang.reflect.Modifier.isAbstract(method.modifiers)) continue
                    method.hookAfterMethod { param ->
                        runCatchingOrNull {
                            val key = clazz.simpleName + "." + method.name
                            if (seen.add(key)) android.util.Log.e("BRDEBUG", "called $key")
                            val result = param.result
                            if (result != null && tabResponse.isInstance(result)) {
                                filter(result, tabResponse, hidesProvider())
                            }
                            param.args?.forEach { arg ->
                                if (arg != null && tabResponse.isInstance(arg)) {
                                    filter(arg, tabResponse, hidesProvider())
                                }
                            }
                        }
                    }
                    installed++
                }
            }
            return installed
        }

        private fun filter(result: Any, tabResponse: Class<*>, hides: Set<String>?) {
            if (!tabResponse.isInstance(result)) return
            // 未开启（hided_bottom_items 为空）时不做任何修改/采集
            if (hides.isNullOrEmpty()) return
            val data = result.getObjectField("tabData") ?: return
            val bottom = data.getObjectFieldAs<MutableList<Any?>>("bottom") ?: return
            val hideSet = hides ?: emptySet()

            val collected = mutableListOf<JsonHook.BottomItem>()
            bottom.removeAll { item ->
                val name = item?.getObjectFieldAs<String?>("name")
                val uri = item?.getObjectFieldAs<String?>("uri")
                val tabId = item?.getObjectFieldAs<String?>("tabId")
                val numId = item?.getObjectFieldAs<Any?>("id")?.toString()
                val matched = (tabId != null && tabId in hideSet) ||
                        (numId != null && numId in hideSet)
                collected.add(JsonHook.BottomItem(name, uri, tabId ?: numId, !matched))
                matched
            }

            if (collected.isNotEmpty()) {
                JsonHook.bottomItems.clear()
                JsonHook.bottomItems.addAll(collected)
            }
            android.util.Log.e("BRDEBUG", "filter bottom=${bottom.size}, hides=${hideSet.size}")
        }
    }
}
