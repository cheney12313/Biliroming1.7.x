package me.iacn.biliroaming

import android.content.res.AssetManager
import android.content.res.Resources
import java.util.concurrent.CompletableFuture

/**
 * 模块运行时信息（模块 APK 路径与模块资源）。
 *
 * 旧版由 `IXposedHookZygoteInit.modulePath` 提供，新版由
 * `XposedInterface.getModuleApplicationInfo().sourceDir` 提供。
 */
object ModuleRuntime {
    @Volatile
    lateinit var path: String

    @Volatile
    lateinit var res: Resources

    /** 当前网络出口地区（cn/hk/tw/global），由 [ModuleBootstrap] 启动后异步获取。 */
    @Volatile
    lateinit var country: CompletableFuture<String>

    val isReady: Boolean
        get() = try {
            path.isNotEmpty() && res != null
        } catch (t: Throwable) {
            false
        }

    /**
     * 给目标进程构造模块自身的 Resources（用于读取模块里的字符串/布局/资源数组）。
     *
     * 注意不能用 CONTEXT_INCLUDE_CODE 创建 package context，那会把模块 dex 注入目标应用。
     */
    fun loadResources(apkPath: String): Resources {
        val am = AssetManager::class.java.getDeclaredConstructor().newInstance()
        // addAssetPath 是 @hide API，编译期不可见，只能反射调用
        AssetManager::class.java.getDeclaredMethod("addAssetPath", String::class.java)
            .apply { isAccessible = true }
            .invoke(am, apkPath)
        return Resources(am, null, null)
    }
}
