package me.iacn.biliroaming.hook

import android.view.MotionEvent
import me.iacn.biliroaming.utils.*

class PlayerLongPressHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    override fun startHook() {
        val enabled = sPrefs.getBoolean("forbid_player_long_click_accelerate", false)
        val hitReasons = mutableListOf<String>()

        val trueHooker: Hooker = { param -> param.result = true }
        val voidHooker: Hooker = { param -> param.result = null }
        val hostUnit: Any? = runCatching {
            "kotlin.Unit".from(mClassLoader)?.getStaticObjectField("INSTANCE")
        }.getOrNull() ?: Unit

        // pre 6.59.0
        "tv.danmaku.biliplayerimpl.gesture.GestureService\$mTouchListener\$1".findClassOrNull(
            mClassLoader
        )?.let { cls ->
            hitReasons.add("legacy.mTouchListener")
            if (enabled) {
                cls.hookBeforeMethod("onLongPress", MotionEvent::class.java, hooker = trueHooker)
            }
        }
        // post 6.59.0 / post 7.32.0
        arrayOf(
            "tv.danmaku.biliplayerimpl.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPress\$1",
            "tv.danmaku.biliplayerimpl.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPressEnd\$1",
            "com.bilibili.playerbizcommon.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPress\$1",
            "com.bilibili.playerbizcommon.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPressEnd\$1"
        ).forEach { className ->
            className.findClassOrNull(mClassLoader)?.let { cls ->
                if ("GestureService" !in hitReasons) hitReasons.add("GestureService")
                if (enabled) {
                    cls.hookBeforeMethod("invoke", Object::class.java, hooker = trueHooker)
                }
            }
        }
        // theseus (8.x / 9.x)
        "com.bilibili.ship.theseus.united.player.TripleSpeedService\$runOldTripleSpeed\$1\$listener\$1"
            .findClassOrNull(mClassLoader)?.let { cls ->
                hitReasons.add("theseus.TripleSpeedService")
                if (enabled) {
                    cls.hookBeforeMethod("onLongPress", MotionEvent::class.java, hooker = trueHooker)
                    cls.hookBeforeMethod("onLongPressEnd", MotionEvent::class.java, hooker = voidHooker)
                }
            }
        // theseus2 (9.x)
        "com.bilibili.ship.theseus2.united.player.TripleSpeedService\$beginTemporarySpeed\$1"
            .findClassOrNull(mClassLoader)?.let { cls ->
                hitReasons.add("theseus2.TripleSpeedService")
                if (enabled) {
                    cls.hookBeforeMethod("invokeSuspend", Any::class.java) { param ->
                        param.result = hostUnit
                    }
                }
            }
        // story (9.x)
        "com.bilibili.story.player.StoryLongPressSpeedService\$begin\$1"
            .findClassOrNull(mClassLoader)?.let { cls ->
                hitReasons.add("story.StoryLongPressSpeedService")
                if (enabled) {
                    cls.hookBeforeMethod("invokeSuspend", Any::class.java) { param ->
                        param.result = hostUnit
                    }
                }
            }

        HookCompat.mark(
            "forbid_player_long_click_accelerate",
            hitReasons.isNotEmpty(),
            hitReasons.joinToString("+").ifEmpty { "TripleSpeedService" }
        )
        if (!enabled) return
        Log.d("startHook: PlayerLongPress (${hitReasons.joinToString("+")})")
    }
}
