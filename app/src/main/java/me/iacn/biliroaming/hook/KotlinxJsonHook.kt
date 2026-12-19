package me.iacn.biliroaming.hook

import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.hook.kotlinx.KotlinxProcessor
import me.iacn.biliroaming.hook.kotlinx.KotlinxSplashListProcessor
import me.iacn.biliroaming.hook.kotlinx.KotlinxSplashShowProcessor
import me.iacn.biliroaming.utils.Log
import me.iacn.biliroaming.utils.callMethodOrNull
import me.iacn.biliroaming.utils.callMethodOrNullAs
import me.iacn.biliroaming.utils.hookAfterAllMethods
import me.iacn.biliroaming.utils.runCatchingOrNull

class KotlinxJsonHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    private val allProcessors = listOf(
        KotlinxSplashListProcessor(),
        KotlinxSplashShowProcessor(),
    )

    private val enabledProcessors: Map<String, List<KotlinxProcessor>> by lazy {
        allProcessors
            .filter { it.shouldEnable() }
            .groupBy { it.targetSerialName }
    }

    override fun startHook() {
        if (enabledProcessors.isEmpty()) return
        Log.d("startHook: KotlinxJson")

        val jsonClass = instance.kotlinJsonClass ?: return

        jsonClass.hookAfterAllMethods("decodeFromString") { param ->
            dispatchResult(param.args.getOrNull(0), param.result)
        }
    }

    /**
     * 反序列化策略可能是 `List<SplashListResponse>` 这种集合描述符，
     * 旧实现直接取 `serialName` 字段会抛 NoSuchFieldError（B 站 9.x）。
     * 这里改成：先调 `getSerialName()`，再递归取元素描述符，逐个匹配。
     */
    private fun dispatchResult(deserializer: Any?, result: Any?) {
        if (deserializer == null || result == null) return

        val descriptor = deserializer.callMethodOrNull("getDescriptor") ?: return
        val names = LinkedHashSet<String>()
        collectSerialNames(descriptor, names, 0)
        if (names.isEmpty()) return

        if (names.any { it.contains("splash", ignoreCase = true) }) {
            Log.d("kotlinx splash: ${names.joinToString()}")
        }

        for (name in names) {
            enabledProcessors[name]?.forEach { processor ->
                try {
                    processor.process(result)
                    Log.d("kotlinx purify: ${processor.targetSerialName} processed")
                } catch (e: Throwable) {
                    Log.e("KotlinxJsonHook processor ${processor.targetSerialName} error: $e")
                }
            }
        }
    }

    private fun collectSerialNames(descriptor: Any?, out: MutableSet<String>, depth: Int) {
        if (descriptor == null || depth > 3) return

        runCatchingOrNull { descriptor.callMethodOrNullAs<String>("getSerialName") }
            ?.takeIf { it.isNotEmpty() }
            ?.let { out.add(it) }

        val count = runCatchingOrNull {
            descriptor.callMethodOrNull("getElementsCount") as? Int
        } ?: 0
        if (count in 1..16) {
            for (i in 0 until count) {
                runCatchingOrNull { descriptor.callMethodOrNull("getElementDescriptor", i) }
                    ?.let { collectSerialNames(it, out, depth + 1) }
            }
        }
    }
}
