package me.iacn.biliroaming.xposed

import android.content.res.Resources
import java.lang.reflect.Constructor
import java.lang.reflect.Member
import java.lang.reflect.Method

/**
 * hook 框架后端。旧版 Xposed / LSPosed 走 [LegacyBackend]，
 * 新版 libxposed API（101/102）走 [ModernBackend]。
 */
interface HookBackend {
    val name: String

    fun log(msg: String, throwable: Throwable? = null)

    fun hook(member: Member, callback: HookCallback): Unhook?

    fun invokeOriginal(member: Member, thisObject: Any?, args: Array<Any?>): Any?
}

/**
 * 全局后端注册表。
 *
 * 注意：这里只持有接口，绝不直接引用 `de.robv.android.xposed.*` 或
 * `io.github.libxposed.api.*`，否则在另一套框架里会因为类不存在而崩溃。
 */
object Bridge {
    @Volatile
    private var backendRef: HookBackend? = null

    val installed: Boolean
        get() = backendRef != null

    val backend: HookBackend
        get() = backendRef ?: throw IllegalStateException("hook backend is not installed yet")

    fun install(backend: HookBackend): HookBackend {
        backendRef = backend
        return backend
    }

    fun installIfAbsent(provider: () -> HookBackend): HookBackend =
        backendRef ?: synchronized(this) { backendRef ?: provider().also { backendRef = it } }

    val modulePath: String
        get() = me.iacn.biliroaming.ModuleRuntime.path

    val moduleRes: Resources
        get() = me.iacn.biliroaming.ModuleRuntime.res

    fun log(msg: String, throwable: Throwable? = null) {
        backendRef?.log(msg, throwable)
    }
}

internal fun Member.asExecutableOrNull(): java.lang.reflect.Executable? = when (this) {
    is Method -> this
    is Constructor<*> -> this
    else -> null
}
