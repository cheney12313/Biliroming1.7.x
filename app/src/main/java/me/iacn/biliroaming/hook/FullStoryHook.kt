package me.iacn.biliroaming.hook

import android.view.View
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*
import java.lang.reflect.Modifier

class FullStoryHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    override fun startHook() {
        val legacyWidgets = instance.playerFullStoryWidgets().filter { (c, m) -> c != null && m != null }
        val geminiWidget = "com.bilibili.app.gemini.player.widget.story.GeminiPlayerFullStoryWidget".from(mClassLoader)
        val theseusStory = "com.bilibili.ship.theseus2.united.page.story.StoryEntranceService".from(mClassLoader)
        val reason = buildList {
            if (theseusStory != null) add("theseus2.StoryEntranceService")
            if (geminiWidget != null) add("GeminiPlayerFullStoryWidget")
            if (legacyWidgets.isNotEmpty()) add("legacy")
        }.joinToString("+").ifEmpty { "missing" }
        HookCompat.mark(
            "disable_story_full",
            legacyWidgets.isNotEmpty() || geminiWidget != null || theseusStory != null,
            reason
        )

        if (!sPrefs.getBoolean("disable_story_full", false)) return

        legacyWidgets.forEach { (clazz, method) ->
            clazz?.replaceMethod(method, clazz) {
                HookCompat.markFired("disable_story_full")
                false
            }
        }

        geminiWidget?.run {
            hookBeforeMethod("setVisibility", Int::class.javaPrimitiveType) { param ->
                param.args[0] = View.GONE
                HookCompat.markFired("disable_story_full")
            }
            declaredMethods.filter { m ->
                !Modifier.isStatic(m.modifiers) &&
                    m.parameterCount == 0 &&
                    m.returnType == Boolean::class.javaPrimitiveType &&
                    m.name != "getMembersInjector"
            }.forEach { m ->
                m.replaceMethod {
                    HookCompat.markFired("disable_story_full")
                    false
                }
            }
        }

        theseusStory?.run {
            declaredMethods.filter { m ->
                !Modifier.isStatic(m.modifiers) &&
                    m.returnType == Void.TYPE &&
                    m.parameterTypes.any { it.name == "androidx.compose.runtime.Composer" } &&
                    m.parameterTypes.any { it.name.endsWith("StoryControlSource") }
            }.forEach { m ->
                m.replaceMethod {
                    HookCompat.markFired("disable_story_full")
                    null
                }
            }
        }
    }
}
