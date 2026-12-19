package me.iacn.biliroaming.utils

import java.util.concurrent.atomic.AtomicInteger

/**
 * 净化统计：记录本次进程内各净化规则拦截的数量，方便排查是否生效。
 */
object PurifyStats {
    private val home = AtomicInteger()
    private val story = AtomicInteger()
    private val dynamic = AtomicInteger()

    /** 首页推荐/热门被过滤的条目数 */
    var homeFeed: Int
        get() = home.get()
        set(value) = home.set(value)

    /** 竖屏模式广告被过滤的条目数 */
    var storyAd: Int
        get() = story.get()
        set(value) = story.set(value)

    /** 动态被过滤的条目数 */
    var dynamicFeed: Int
        get() = dynamic.get()
        set(value) = dynamic.set(value)

    fun incHomeFeed() {
        home.incrementAndGet()
    }

    fun incStoryAd() {
        story.incrementAndGet()
    }

    fun incDynamic() {
        dynamic.incrementAndGet()
    }

    fun summary(): String = "首页 $homeFeed / 动态 $dynamicFeed / 竖屏广告 $storyAd"
}
