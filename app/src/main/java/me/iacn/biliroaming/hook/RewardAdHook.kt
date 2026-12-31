package me.iacn.biliroaming.hook

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.utils.*

class RewardAdHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    override fun startHook() {
        val enabled = sPrefs.getBoolean("skip_reward_ad", false)
        val rewardAdDisplayClass =
            "com.bilibili.ad.reward.RewardAdDisplay".findClassOrNull(mClassLoader)
        val transitionEnumClass =
            "com.bilibili.ad.reward.RewardAdDisplay\$RendererRewardTransition"
                .findClassOrNull(mClassLoader)
        val legacyRewardAdClass = instance.rewardAdClass
        val legacyRewardFlag = instance.rewardFlag()

        val hitReasons = buildList {
            if (rewardAdDisplayClass != null) add("RewardAdDisplay")
            if (legacyRewardAdClass != null && !legacyRewardFlag.isNullOrEmpty()) {
                add("legacy.RewardAdActivity")
            }
        }
        HookCompat.mark(
            "skip_reward_ad",
            hitReasons.isNotEmpty(),
            hitReasons.joinToString("+").ifEmpty { "RewardAdDisplay" }
        )

        if (!enabled || hitReasons.isEmpty()) return
        Log.d("startHook: RewardAd (${hitReasons.joinToString("+")})")

        // B站 9.x 激励广告：com.bilibili.ad.reward.RewardAdDisplay
        rewardAdDisplayClass?.let { cls ->
            val rewardMethod = cls.declaredMethods.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 2 &&
                    p[0] == String::class.java &&
                    transitionEnumClass != null && p[1] == transitionEnumClass
            }
            val naturalCompletion = runCatchingOrNull {
                transitionEnumClass?.enumConstants?.firstOrNull {
                    it.toString() == "NATURAL_COMPLETION"
                } ?: transitionEnumClass?.enumConstants?.firstOrNull()
            }

            cls.hookAfterMethod("attach", Bundle::class.java) { param ->
                val display = param.thisObject ?: return@hookAfterMethod
                val handler = Handler(Looper.getMainLooper())
                handler.postDelayed({
                    runCatching {
                        HookCompat.markFired("skip_reward_ad")
                        if (rewardMethod != null && naturalCompletion != null) {
                            rewardMethod.isAccessible = true
                            rewardMethod.invoke(display, "countdown", naturalCompletion)
                        } else {
                            display.callMethodOrNull("restoreRewardedState")
                        }
                        Log.d("RewardAdHook: triggered reward on RewardAdDisplay")
                    }.onFailure { Log.e(it) }

                    handler.postDelayed({
                        runCatching {
                            display.callMethodOrNull("close")
                        }.onFailure { Log.e(it) }
                    }, 150L)
                }, 300L)
            }
        }

        // 旧版 RewardAdActivity 兜底
        if (legacyRewardAdClass != null && !legacyRewardFlag.isNullOrEmpty()) {
            runCatching {
                legacyRewardAdClass.hookAfterMethod("onCreate", Bundle::class.java) { params ->
                    params.thisObject.setBooleanField(legacyRewardFlag, true)
                    (params.thisObject.javaClass.declaredFields.firstOrNull {
                        it.type == TextView::class.java
                    }?.apply { isAccessible = true }?.get(params.thisObject) as? TextView)?.performClick()
                }
            }
        }
    }
}
