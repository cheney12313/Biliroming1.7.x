package me.iacn.biliroaming.xposed

import android.content.res.XModuleResources
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import java.lang.reflect.Member
import de.robv.android.xposed.XposedBridge as LegacyBridge

/**
 * 旧版 Xposed / LSPosed（API 82）后端。
 *
 * 只有在旧框架里才会被加载，因此可以安全地引用 `de.robv.android.xposed.*`。
 */
class LegacyBackend : HookBackend {
    override val name: String = "legacy"

    override fun log(msg: String, throwable: Throwable?) {
        LegacyBridge.log(msg)
        throwable?.let { LegacyBridge.log(it) }
    }

    override fun hook(member: Member, callback: HookCallback): Unhook? {
        val hook = if (callback is MethodReplacement) {
            object : XC_MethodReplacement() {
                override fun replaceHookedMethod(param: XC_MethodHook.MethodHookParam): Any? {
                    val p = MethodHookParam(member, param.thisObject, param.args.copyOf())
                    val returned = callback.replaceHookedMethod(p)
                    p.throwable?.let { param.throwable = it }
                    if (p.hasResult) param.result = p.result
                    return if (p.hasResult) p.result else returned
                }
            }
        } else {
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: XC_MethodHook.MethodHookParam) {
                    val p = MethodHookParam(member, param.thisObject, param.args.copyOf())
                    callback.beforeHookedMethod(p)
                    p.args.copyInto(param.args)
                    if (p.hasResult) {
                        param.result = p.result
                    } else {
                        p.throwable?.let { param.throwable = it }
                    }
                }

                override fun afterHookedMethod(param: XC_MethodHook.MethodHookParam) {
                    val p = MethodHookParam(member, param.thisObject, param.args.copyOf())
                    if (param.hasThrowable()) p.seedThrowable(param.throwable) else p.seedResult(param.result)
                    callback.afterHookedMethod(p)
                    if (p.hasResult) {
                        param.throwable = null
                        param.result = p.result
                    } else if (p.throwable !== param.throwable) {
                        param.throwable = p.throwable
                    }
                }
            }
        }
        val unhook = LegacyBridge.hookMethod(member, hook) ?: return null
        return Unhook { unhook.unhook() }
    }

    override fun invokeOriginal(member: Member, thisObject: Any?, args: Array<Any?>): Any? =
        LegacyBridge.invokeOriginalMethod(member, thisObject, args)

    companion object {
        /** 附带初始化模块资源（旧框架有 XModuleResources 可用）。 */
        fun install(modulePath: String): LegacyBackend {
            me.iacn.biliroaming.ModuleRuntime.path = modulePath
            me.iacn.biliroaming.ModuleRuntime.res = XModuleResources.createInstance(modulePath, null)
            return Bridge.install(LegacyBackend()) as LegacyBackend
        }
    }
}
