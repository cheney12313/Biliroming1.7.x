package me.iacn.biliroaming.hook

import android.graphics.Color
import android.util.SparseArray
import android.view.View
import androidx.annotation.ColorInt
import java.lang.reflect.Modifier
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.ColorChooseDialog
import me.iacn.biliroaming.Constant.CURRENT_COLOR_KEY
import me.iacn.biliroaming.Constant.CUSTOM_COLOR_KEY
import me.iacn.biliroaming.Constant.DEFAULT_CUSTOM_COLOR
import me.iacn.biliroaming.utils.*

/**
 * Created by iAcn on 2019/7/14
 * Email i@iacn.me
 */
class CustomThemeHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    override fun startHook() {
        HookCompat.mark(
            "custom_theme",
            instance.themeNameClass != null && instance.themeHelperClass != null,
            "主题类"
        )
        if (!sPrefs.getBoolean("custom_theme", false)) return
        Log.d("startHook: CustomTheme")

        injectCustomThemeNames()

        val colorArray =
            instance.themeHelperClass?.getStaticObjectFieldAs<SparseArray<IntArray>>(instance.colorArray())
        val primaryColor = customColor
        colorArray?.put(CUSTOM_THEME_ID1, generateColorArray(primaryColor))
        colorArray?.put(CUSTOM_THEME_ID2, generateColorArray(primaryColor))

        val allThemes = runCatchingOrNull {
            instance.builtInThemesClass?.getStaticObjectFieldAs<MutableMap<Long, Any>>(instance.allThemesField())
        }

        val themeStoreClass =
            "tv.danmaku.bili.ui.theme.ThemeStoreActivity".findClassOrNull(mClassLoader)
        val biliSkinListClass =
            "tv.danmaku.bili.ui.theme.api.BiliSkinList".findClassOrNull(mClassLoader)
        val skinHooker: Hooker = { param ->
            val biliSkinList = param.args[0]
            val mList = biliSkinList?.getObjectFieldAs<MutableList<Any>>("mList")
            val biliSkin =
                "tv.danmaku.bili.ui.theme.api.BiliSkin".findClassOrNull(mClassLoader)?.new()
            if (mList != null && biliSkin != null && mList.none {
                    val id = runCatchingOrNull { it.getIntField("mId") }
                    id == CUSTOM_THEME_ID1 || id == CUSTOM_THEME_ID2
                }) {
                biliSkin.setIntField(
                    "mId",
                    if (currentKey == CUSTOM_THEME_ID2) CUSTOM_THEME_ID2 else CUSTOM_THEME_ID1
                )
                    .setObjectField("mName", "自选颜色")
                    .setBooleanField("mIsFree", true)
                // Under the night mode item
                mList.add(minOf(3, mList.size), biliSkin)
                Log.d("Add a theme item: size = " + mList.size)
            }
        }
        instance.skinList()?.let { methodName ->
            if (themeStoreClass != null && biliSkinListClass != null) {
                val hasTwoArgs = themeStoreClass.declaredMethods.any {
                    it.name == methodName && it.parameterTypes.size == 2 &&
                        it.parameterTypes[0] == biliSkinListClass &&
                        it.parameterTypes[1] == Boolean::class.javaPrimitiveType
                }
                if (hasTwoArgs) {
                    themeStoreClass.hookBeforeMethod(
                        methodName,
                        biliSkinListClass,
                        Boolean::class.javaPrimitiveType,
                        hooker = skinHooker
                    )
                } else {
                    themeStoreClass.hookBeforeMethod(
                        methodName,
                        biliSkinListClass,
                        hooker = skinHooker
                    )
                }
            }
        }
        instance.themeListClickClass?.hookBeforeMethod("onClick", View::class.java) { param ->
            val view = param.args[0] as? View ?: return@hookBeforeMethod
            val idName = runCatchingOrNull { view.resources.getResourceEntryName(view.id) }
            val biliSkin = view.tag ?: return@hookBeforeMethod
            if ("list_item" != idName && biliSkin.javaClass.name != "tv.danmaku.bili.ui.theme.api.BiliSkin") {
                return@hookBeforeMethod
            }
            val mId = runCatchingOrNull { biliSkin.getIntField("mId") } ?: return@hookBeforeMethod
            // Make colors updated immediately
            if (mId == CUSTOM_THEME_ID1 || mId == CUSTOM_THEME_ID2) {
                view.context.addModuleAssets()
                val colorDialog = ColorChooseDialog(view.context, customColor)
                colorDialog.setPositiveButton("确定") { _, _ ->
                    val color = colorDialog.color
                    val colors = generateColorArray(color)
                    colorArray?.put(CUSTOM_THEME_ID1, colors)
                    colorArray?.put(CUSTOM_THEME_ID2, colors)
                    runCatching {
                        color.toTheme()?.let {
                            allThemes?.put(CUSTOM_THEME_ID1.toLong(), it)
                            allThemes?.put(CUSTOM_THEME_ID2.toLong(), it)
                        }
                    }
                    val newId = if (mId == CUSTOM_THEME_ID1) CUSTOM_THEME_ID2 else CUSTOM_THEME_ID1
                    biliSkin.setIntField("mId", newId)
                    customColor = color
                    try {
                        param.invokeOriginalMethod()
                    } catch (e: Exception) {
                        Log.w(e)
                    }
                }
                colorDialog.show()

                // Stop executing the original method
                param.result = null
            }
        }

        instance.themeColorsClass?.hookAfterAllConstructors { param ->
            if (param.args.size != 2) return@hookAfterAllConstructors
            val garb = param.args[0] ?: return@hookAfterAllConstructors
            if (garb.javaClass.name != "com.bilibili.compose.theme.GarbInfo") {
                return@hookAfterAllConstructors
            }
            val garbId = runCatchingOrNull { garb.callMethodAs<Long>("getId") }
                ?: return@hookAfterAllConstructors
            if (garbId != CUSTOM_THEME_ID1.toLong() && garbId != CUSTOM_THEME_ID2.toLong()) {
                return@hookAfterAllConstructors
            }
            if (param.args[1]?.toString() == "Night") return@hookAfterAllConstructors

            val obj = param.thisObject ?: return@hookAfterAllConstructors
            val longFields = obj.javaClass.declaredFields.filter {
                !Modifier.isStatic(it.modifiers) && it.type == Long::class.javaPrimitiveType
            }
            if (longFields.size >= 7) {
                val primaryPack = customColor.pack()
                val whitePack = Color.WHITE.pack()
                longFields[0].apply { isAccessible = true }.setLong(obj, primaryPack)
                longFields[1].apply { isAccessible = true }.setLong(obj, primaryPack)
                for (idx in 2..6) {
                    longFields[idx].apply { isAccessible = true }.setLong(obj, whitePack)
                }
            }
            obj.javaClass.declaredFields.firstOrNull {
                !Modifier.isStatic(it.modifiers) && it.type == Boolean::class.javaPrimitiveType
            }?.apply { isAccessible = true }?.setBoolean(obj, true)
        }

        // No reset when not logged in
        val replacer: Replacer = { param ->
            if (Thread.currentThread().stackTrace.any { s ->
                    s.className == "tv.danmaku.bili.MainActivityV2" && s.methodName == "onPostCreate"
                }) null else param.invokeOriginalMethod()
        }
        instance.themeReset().forEach {
            instance.themeProcessorClass?.replaceMethod(it, replacer = replacer)
        }
    }

    override fun lateInitHook() {
        if (!sPrefs.getBoolean("custom_theme", false)) return

        val primaryColor = customColor

        runCatching {
            val allThemes =
                instance.builtInThemesClass?.getStaticObjectFieldAs<MutableMap<Long, Any>>(instance.allThemesField())
            primaryColor.toTheme()?.let {
                allThemes?.put(CUSTOM_THEME_ID1.toLong(), it)
                allThemes?.put(CUSTOM_THEME_ID2.toLong(), it)
            }
        }
    }

    private fun injectCustomThemeNames() {
        val cls = instance.themeNameClass ?: return
        val fieldName = instance.themeName() ?: return
        runCatching {
            val current = cls.getStaticObjectFieldAs<Map<String, Int>>(fieldName) ?: return
            try {
                @Suppress("UNCHECKED_CAST")
                val mutable = current as MutableMap<String, Int>
                mutable["custom1"] = CUSTOM_THEME_ID1
                mutable["custom2"] = CUSTOM_THEME_ID2
            } catch (_: UnsupportedOperationException) {
                val copy = HashMap(current)
                copy["custom1"] = CUSTOM_THEME_ID1
                copy["custom2"] = CUSTOM_THEME_ID2
                cls.setStaticObjectField(fieldName, copy)
            }
        }.onFailure { Log.w(it) }
    }

    fun insertColorForWebProcess() {
        if (!sPrefs.getBoolean("custom_theme", false)) return

        try {
            var cacheColor = customColor
            var generatedColorArray = generateColorArray(cacheColor)
            injectCustomThemeNames()
            instance.columnHelperClass?.getStaticObjectFieldAs<SparseArray<IntArray>>(instance.columnColorArray())
                ?.run {
                    put(CUSTOM_THEME_ID1, generatedColorArray)
                    put(CUSTOM_THEME_ID2, generatedColorArray)
                }
            instance.themeHelperClass?.getStaticObjectFieldAs<SparseArray<IntArray>>(instance.colorArray())
                ?.run {
                    put(CUSTOM_THEME_ID1, generatedColorArray)
                    put(CUSTOM_THEME_ID2, generatedColorArray)
                }
            instance.themeIdHelperClass?.getStaticObjectFieldAs<SparseArray<Int>>(instance.colorId())
                ?.run {
                    put(CUSTOM_THEME_ID1, CUSTOM_THEME_ID1)
                    put(CUSTOM_THEME_ID2, CUSTOM_THEME_ID2)
                }

            SparseArray::class.java.hookAfterMethod(
                "get",
                Int::class.javaPrimitiveType,
                Object::class.java
            ) { param ->
                if (param.args[0] != CUSTOM_THEME_ID1 && param.args[0] != CUSTOM_THEME_ID2) return@hookAfterMethod
                if (param.result?.javaClass == generatedColorArray.javaClass && param.result == generatedColorArray) {
                    val newColor = customColor
                    if (newColor != cacheColor) {
                        generatedColorArray = generateColorArray(newColor)
                        cacheColor = newColor
                        @Suppress("UNCHECKED_CAST")
                        (param.thisObject as SparseArray<IntArray>).run {
                            put(CUSTOM_THEME_ID1, generatedColorArray)
                            put(CUSTOM_THEME_ID2, generatedColorArray)
                        }
                        param.result = generatedColorArray
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(e)
        }
    }

    companion object {
        private const val CUSTOM_THEME_ID1 = 114514 // ん？
        private const val CUSTOM_THEME_ID2 = 1919810 // ん？

        private var customColor: Int
            get() = biliPrefs.getInt(CUSTOM_COLOR_KEY, DEFAULT_CUSTOM_COLOR)
            set(value) = biliPrefs.edit().putInt(CUSTOM_COLOR_KEY, value).apply()

        private val currentKey: Int
            get() = blkvPrefs.getInt(CURRENT_COLOR_KEY, 0)

        /**
         * Color Array
         *
         *
         * index0: color primary        e.g. global main color.
         * index1: color primary dark   e.g. tint when button be pressed.
         * index2: color primary light  e.g. temporarily not used.
         * index3: color primary trans  e.g. mini-tv cover on drawer.
         */
        @JvmStatic
        private fun generateColorArray(primaryColor: Int): IntArray {
            val colors = IntArray(4)
            val hsv = FloatArray(3)
            val result = FloatArray(3)
            Color.colorToHSV(primaryColor, hsv)
            colors[0] = primaryColor

            // Decrease brightness
            hsv.copyInto(result)
            result[2] -= result[2] * 0.2f
            colors[1] = Color.HSVToColor(result)

            // Increase brightness
            hsv.copyInto(result)
            result[2] += result[2] * 0.1f
            colors[2] = Color.HSVToColor(result)

            // Increase transparency
            colors[3] = -0x4c000000 or 0xFFFFFF and colors[1]
            return colors
        }

        private fun @receiver:ColorInt Int.pack() = toLong() and 0xFFFFFFFF shl 32
        private fun @receiver:ColorInt Int.toTheme() = instance.themeColorsConstructor?.run {
            parameterTypes.let {
                val garb = it[0].let { cls ->
                    try {
                        cls.new()
                    } catch (err: NoSuchMethodError) {
                        // GarbInfo in play v3.20.0
                        cls.new(
                            0L,     // id
                            true,   // showDarkContent
                            true,   // isPure
                            "",     // homePrimaryBgPath
                            0L,     // primary
                            0L,     // secondary
                            0L,     // background
                            0L,     // textTitle
                            0L      // actionIcon
                        )
                    }
                }
                newInstance(
                    garb,                   // garb
                    it[1].enumConstants[0], // currentDayNight ThemeDayNight#Day
                    pack(),                 // primary !!important
                    pack(),                 // secondary !!important
                    Color.WHITE.pack(),     // background !!important
                    Color.WHITE.pack(),     // textTitle !!important
                    Color.WHITE.pack(),     // textSubtitle
                    Color.WHITE.pack(),     // textOther
                    Color.WHITE.pack(),     // actionIcon !!important
                    true,                   // isPure
                )
            }
        }
    }
}
