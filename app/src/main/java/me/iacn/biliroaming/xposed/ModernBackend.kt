package me.iacn.biliroaming.xposed

import android.util.Log as ALog
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Member
import java.lang.reflect.Method

/**
 * 新版 libxposed API（101/102）后端。
 *
 * 只有在识别到新版框架时才会被加载，因此可以安全地引用 `io.github.libxposed.api.*`。
 */
class ModernBackend(private val module: XposedModule) : HookBackend {
    override val name: String = "libxposed-${module.apiVersion}"

    override fun log(msg: String, throwable: Throwable?) {
        try {
            if (throwable != null) {
                module.log(ALog.ERROR, TAG, msg, throwable)
            } else {
                module.log(ALog.INFO, TAG, msg)
            }
        } catch (t: Throwable) {
            ALog.e(TAG, msg, t)
        }
    }

    override fun hook(member: Member, callback: HookCallback): Unhook? {
        val executable = member.asExecutableOrNull() ?: return null
        val hooker = XposedInterface.Hooker { chain -> dispatch(chain, callback, executable) }
        val handle = try {
            module.hook(executable)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker)
        } catch (t: Throwable) {
            me.iacn.biliroaming.utils.Log.e(t)
            return null
        }
        return Unhook { handle.unhook() }
    }

    private fun dispatch(
        chain: XposedInterface.Chain,
        callback: HookCallback,
        executable: java.lang.reflect.Executable
    ): Any? {
        val param = MethodHookParam(executable, chain.thisObject, chain.args.toTypedArray())

        if (callback is MethodReplacement) {
            val returned = callback.replaceHookedMethod(param)
            param.throwable?.let { throw it }
            return if (param.hasResult) param.result else returned
        }

        callback.beforeHookedMethod(param)
        param.throwable?.let { throw it }
        if (param.hasResult) return param.result

        val result = try {
            chain.proceed(param.args)
        } catch (t: Throwable) {
            param.seedThrowable(t)
            callback.afterHookedMethod(param)
            if (param.hasResult) return param.result
            throw param.throwable ?: t
        }

        param.seedResult(result)
        callback.afterHookedMethod(param)
        param.throwable?.let { throw it }
        return if (param.hasResult) param.result else result
    }

    override fun invokeOriginal(member: Member, thisObject: Any?, args: Array<Any?>): Any? =
        when (member) {
            is Constructor<*> -> module.getInvoker(member)
                .setType(XposedInterface.Invoker.Type.ORIGIN)
                .newInstance(*args)

            is Method -> module.getInvoker(member)
                .setType(XposedInterface.Invoker.Type.ORIGIN)
                .invoke(thisObject, *args)

            else -> null
        }

    companion object {
        private const val TAG = "BiliRoaming"
    }
}
