@file:Suppress("unused")

package me.iacn.biliroaming.utils

import dalvik.system.BaseDexClassLoader
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.*
import me.iacn.biliroaming.xposed.HookCallback
import me.iacn.biliroaming.xposed.MethodHookParam
import me.iacn.biliroaming.xposed.MethodReplacement
import me.iacn.biliroaming.xposed.Unhook
import me.iacn.biliroaming.xposed.callMethod as xpCallMethod
import me.iacn.biliroaming.xposed.callStaticMethod as xpCallStaticMethod
import me.iacn.biliroaming.xposed.findAndHookConstructor as xpFindAndHookConstructor
import me.iacn.biliroaming.xposed.findAndHookMethod as xpFindAndHookMethod
import me.iacn.biliroaming.xposed.findClass as xpFindClass
import me.iacn.biliroaming.xposed.findClassIfExists as xpFindClassIfExists
import me.iacn.biliroaming.xposed.findField as xpFindField
import me.iacn.biliroaming.xposed.findFieldIfExists as xpFindFieldIfExists
import me.iacn.biliroaming.xposed.findFirstFieldByExactType as xpFindFirstFieldByExactType
import me.iacn.biliroaming.xposed.findFirstFieldByExactTypeOrNull as xpFindFirstFieldByExactTypeOrNull
import me.iacn.biliroaming.xposed.getBooleanField as xpGetBooleanField
import me.iacn.biliroaming.xposed.getIntField as xpGetIntField
import me.iacn.biliroaming.xposed.getLongField as xpGetLongField
import me.iacn.biliroaming.xposed.getObjectField as xpGetObjectField
import me.iacn.biliroaming.xposed.getStaticObjectField as xpGetStaticObjectField
import me.iacn.biliroaming.xposed.hookAllConstructors as xpHookAllConstructors
import me.iacn.biliroaming.xposed.hookAllMethods as xpHookAllMethods
import me.iacn.biliroaming.xposed.hookMethod as xpHookMethod
import me.iacn.biliroaming.xposed.newInstance as xpNewInstance
import me.iacn.biliroaming.xposed.setBooleanField as xpSetBooleanField
import me.iacn.biliroaming.xposed.setFloatField as xpSetFloatField
import me.iacn.biliroaming.xposed.setIntField as xpSetIntField
import me.iacn.biliroaming.xposed.setLongField as xpSetLongField
import me.iacn.biliroaming.xposed.setObjectField as xpSetObjectField
import me.iacn.biliroaming.xposed.setStaticObjectField as xpSetStaticObjectField

typealias Replacer = (MethodHookParam) -> Any?
typealias Hooker = (MethodHookParam) -> Unit

fun Class<*>.hookMethod(method: String?, vararg args: Any?): Unhook? = try {
    xpFindAndHookMethod(this, method, *args)
} catch (e: NoSuchMethodError) {
    Log.e(e)
    null
} catch (e: ClassNotFoundException) {
    Log.e(e)
    null
}

fun Member.hookMethod(callback: HookCallback): Unhook? = try {
    xpHookMethod(this, callback)
} catch (e: Throwable) {
    Log.e(e)
    null
}

inline fun MethodHookParam.callHooker(crossinline hooker: Hooker) = try {
    hooker(this)
} catch (e: Throwable) {
    Log.e("Error occurred calling hooker on ${this.method}")
    Log.e(e)
}

inline fun MethodHookParam.callReplacer(crossinline replacer: Replacer) = try {
    replacer(this)
} catch (e: Throwable) {
    Log.e("Error occurred calling replacer on ${this.method}")
    Log.e(e)
    null
}

inline fun Member.replaceMethod(crossinline replacer: Replacer): Unhook? =
    hookMethod(object : MethodReplacement() {
        override fun replaceHookedMethod(param: MethodHookParam) = param.callReplacer(replacer)
    })

inline fun Member.hookAfterMethod(crossinline hooker: Hooker): Unhook? =
    hookMethod(object : HookCallback() {
        override fun afterHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Member.hookBeforeMethod(crossinline hooker: Hooker): Unhook? =
    hookMethod(object : HookCallback() {
        override fun beforeHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.hookBeforeMethod(
    method: String?,
    vararg args: Any?,
    crossinline hooker: Hooker
): Unhook? = hookMethod(method, *args, object : HookCallback() {
    override fun beforeHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
})

inline fun Class<*>.hookAfterMethod(
    method: String?,
    vararg args: Any?,
    crossinline hooker: Hooker
): Unhook? = hookMethod(method, *args, object : HookCallback() {
    override fun afterHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
})

inline fun Class<*>.replaceMethod(
    method: String?,
    vararg args: Any?,
    crossinline replacer: Replacer
): Unhook? = hookMethod(method, *args, object : MethodReplacement() {
    override fun replaceHookedMethod(param: MethodHookParam) = param.callReplacer(replacer)
})

fun Class<*>.hookAllMethods(methodName: String?, hooker: HookCallback): Set<Unhook> = try {
    xpHookAllMethods(this, methodName, hooker)
} catch (e: NoSuchMethodError) {
    Log.e(e)
    emptySet()
} catch (e: ClassNotFoundException) {
    Log.e(e)
    emptySet()
}

inline fun Class<*>.hookBeforeAllMethods(methodName: String?, crossinline hooker: Hooker) =
    hookAllMethods(methodName, object : HookCallback() {
        override fun beforeHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.hookAfterAllMethods(methodName: String?, crossinline hooker: Hooker) =
    hookAllMethods(methodName, object : HookCallback() {
        override fun afterHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.replaceAllMethods(methodName: String?, crossinline replacer: Replacer) =
    hookAllMethods(methodName, object : MethodReplacement() {
        override fun replaceHookedMethod(param: MethodHookParam) = param.callReplacer(replacer)
    })

fun Class<*>.hookConstructor(vararg args: Any?): Unhook? = try {
    xpFindAndHookConstructor(this, *args)
} catch (e: NoSuchMethodError) {
    Log.e(e)
    null
} catch (e: ClassNotFoundException) {
    Log.e(e)
    null
}

inline fun Class<*>.hookBeforeConstructor(vararg args: Any?, crossinline hooker: Hooker) =
    hookConstructor(*args, object : HookCallback() {
        override fun beforeHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.hookAfterConstructor(vararg args: Any?, crossinline hooker: Hooker) =
    hookConstructor(*args, object : HookCallback() {
        override fun afterHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.replaceConstructor(vararg args: Any?, crossinline hooker: Hooker) =
    hookConstructor(*args, object : MethodReplacement() {
        override fun replaceHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

fun Class<*>.hookAllConstructors(hooker: HookCallback): Set<Unhook> = try {
    xpHookAllConstructors(this, hooker)
} catch (e: NoSuchMethodError) {
    Log.e(e)
    emptySet()
} catch (e: ClassNotFoundException) {
    Log.e(e)
    emptySet()
}

inline fun Class<*>.hookAfterAllConstructors(crossinline hooker: Hooker) =
    hookAllConstructors(object : HookCallback() {
        override fun afterHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.hookBeforeAllConstructors(crossinline hooker: Hooker) =
    hookAllConstructors(object : HookCallback() {
        override fun beforeHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

inline fun Class<*>.replaceAllConstructors(crossinline hooker: Hooker) =
    hookAllConstructors(object : MethodReplacement() {
        override fun replaceHookedMethod(param: MethodHookParam) = param.callHooker(hooker)
    })

fun String.hookMethod(classLoader: ClassLoader, method: String?, vararg args: Any?): Unhook? = try {
    xpFindClass(this, classLoader).hookMethod(method, *args)
} catch (e: ClassNotFoundException) {
    Log.e(e)
    null
}

inline fun String.hookBeforeMethod(
    classLoader: ClassLoader,
    method: String?,
    vararg args: Any?,
    crossinline hooker: Hooker
): Unhook? = try {
    xpFindClass(this, classLoader).hookBeforeMethod(method, *args, hooker = hooker)
} catch (e: ClassNotFoundException) {
    Log.e(e)
    null
}

inline fun String.hookAfterMethod(
    classLoader: ClassLoader,
    method: String?,
    vararg args: Any?,
    crossinline hooker: Hooker
): Unhook? = try {
    xpFindClass(this, classLoader).hookAfterMethod(method, *args, hooker = hooker)
} catch (e: ClassNotFoundException) {
    Log.e(e)
    null
}

inline fun String.replaceMethod(
    classLoader: ClassLoader,
    method: String?,
    vararg args: Any?,
    crossinline replacer: Replacer
): Unhook? = try {
    xpFindClass(this, classLoader).replaceMethod(method, *args, replacer = replacer)
} catch (e: ClassNotFoundException) {
    Log.e(e)
    null
}

inline fun <T, R> T.runCatchingOrNull(func: T.() -> R?): R? = try {
    func()
} catch (e: Throwable) {
    null
}

fun Any.getObjectField(field: String?): Any? = xpGetObjectField(this, field ?: "")

fun Any.getObjectFieldOrNull(field: String?): Any? = runCatchingOrNull {
    xpGetObjectField(this, field ?: "")
}

@Suppress("UNCHECKED_CAST")
fun <T> Any.getObjectFieldAs(field: String?) = xpGetObjectField(this, field ?: "") as T

@Suppress("UNCHECKED_CAST")
fun <T> Any.getObjectFieldOrNullAs(field: String?) = runCatchingOrNull {
    xpGetObjectField(this, field ?: "") as T
}

fun Any.getIntField(field: String?): Int = xpGetIntField(this, field ?: "")

fun Any.getIntFieldOrNull(field: String?): Int? = runCatchingOrNull {
    xpGetIntField(this, field ?: "")
}

fun Any.getLongField(field: String?): Long = xpGetLongField(this, field ?: "")

fun Any.getLongFieldOrNull(field: String?): Long? = runCatchingOrNull {
    xpGetLongField(this, field ?: "")
}

fun Any.getBooleanFieldOrNull(field: String?): Boolean? = runCatchingOrNull {
    xpGetBooleanField(this, field ?: "")
}

fun Any.callMethod(methodName: String?, vararg args: Any?): Any? =
    xpCallMethod(this, methodName ?: "", *args)

fun Any.callMethodOrNull(methodName: String?, vararg args: Any?): Any? = runCatchingOrNull {
    xpCallMethod(this, methodName ?: "", *args)
}

fun Class<*>.callStaticMethod(methodName: String?, vararg args: Any?): Any? =
    xpCallStaticMethod(this, methodName ?: "", *args)

fun Class<*>.callStaticMethodOrNull(methodName: String?, vararg args: Any?): Any? =
    runCatchingOrNull {
        xpCallStaticMethod(this, methodName ?: "", *args)
    }

@Suppress("UNCHECKED_CAST")
fun <T> Class<*>.callStaticMethodAs(methodName: String?, vararg args: Any?) =
    xpCallStaticMethod(this, methodName ?: "", *args) as T

@Suppress("UNCHECKED_CAST")
fun <T> Class<*>.callStaticMethodOrNullAs(methodName: String?, vararg args: Any?) =
    runCatchingOrNull {
        xpCallStaticMethod(this, methodName ?: "", *args) as T
    }

@Suppress("UNCHECKED_CAST")
fun <T> Class<*>.getStaticObjectFieldAs(field: String?) = xpGetStaticObjectField(this, field ?: "") as T

@Suppress("UNCHECKED_CAST")
fun <T> Class<*>.getStaticObjectFieldOrNullAs(field: String?) = runCatchingOrNull {
    xpGetStaticObjectField(this, field ?: "") as T
}

fun Class<*>.getStaticObjectField(field: String?): Any? =
    xpGetStaticObjectField(this, field ?: "")

fun Class<*>.getStaticObjectFieldOrNull(field: String?): Any? = runCatchingOrNull {
    xpGetStaticObjectField(this, field ?: "")
}

fun Class<*>.setStaticObjectField(field: String?, obj: Any?): Class<*> = apply {
    xpSetStaticObjectField(this, field ?: "", obj)
}

fun Class<*>.setStaticObjectFieldIfExist(field: String?, obj: Any?): Class<*> = apply {
    try {
        xpSetStaticObjectField(this, field ?: "", obj)
    } catch (ignored: Throwable) {
    }
}

inline fun <reified T> Class<*>.findFieldByExactType(): Field? =
    xpFindFirstFieldByExactTypeOrNull(this, T::class.java)

fun Class<*>.findFieldByExactType(type: Class<*>): Field? =
    xpFindFirstFieldByExactTypeOrNull(this, type)

fun Class<*>.findFirstFieldByExactType(type: Class<*>): Field =
    xpFindFirstFieldByExactType(this, type)

@Suppress("UNCHECKED_CAST")
fun <T> Any.callMethodAs(methodName: String?, vararg args: Any?) =
    xpCallMethod(this, methodName ?: "", *args) as T

@Suppress("UNCHECKED_CAST")
fun <T> Any.callMethodOrNullAs(methodName: String?, vararg args: Any?) = runCatchingOrNull {
    xpCallMethod(this, methodName ?: "", *args) as T
}

fun Any.callMethod(methodName: String?, parameterTypes: Array<Class<*>>, vararg args: Any?): Any? =
    xpCallMethod(this, methodName ?: "", parameterTypes, *args)

fun Any.callMethodOrNull(
    methodName: String?,
    parameterTypes: Array<Class<*>>,
    vararg args: Any?
): Any? = runCatchingOrNull {
    xpCallMethod(this, methodName ?: "", parameterTypes, *args)
}

fun Class<*>.callStaticMethod(
    methodName: String?,
    parameterTypes: Array<Class<*>>,
    vararg args: Any?
): Any? = xpCallStaticMethod(this, methodName ?: "", parameterTypes, *args)

fun Class<*>.callStaticMethodOrNull(
    methodName: String?,
    parameterTypes: Array<Class<*>>,
    vararg args: Any?
): Any? = runCatchingOrNull {
    xpCallStaticMethod(this, methodName ?: "", parameterTypes, *args)
}

fun String.findClass(classLoader: ClassLoader?): Class<*> = xpFindClass(this, classLoader)

infix fun String.on(classLoader: ClassLoader?): Class<*> = xpFindClass(this, classLoader)

fun String.findClassOrNull(classLoader: ClassLoader?): Class<*>? =
    xpFindClassIfExists(this, classLoader)

infix fun String.from(classLoader: ClassLoader?): Class<*>? =
    xpFindClassIfExists(this, classLoader)

fun Class<*>.new(vararg args: Any?): Any = xpNewInstance(this, *args)

fun Class<*>.new(parameterTypes: Array<Class<*>>, vararg args: Any?): Any =
    xpNewInstance(this, parameterTypes, *args)

fun Class<*>.findField(field: String?): Field = xpFindField(this, field ?: "")

fun Class<*>.findFieldOrNull(field: String?): Field? = xpFindFieldIfExists(this, field ?: "")

fun <T> T.setIntField(field: String?, value: Int): T = apply {
    xpSetIntField(this as Any, field ?: "", value)
}

fun <T> T.setLongField(field: String?, value: Long): T = apply {
    xpSetLongField(this as Any, field ?: "", value)
}

fun <T> T.setObjectField(field: String?, value: Any?): T = apply {
    xpSetObjectField(this as Any, field ?: "", value)
}

fun <T> T.setBooleanField(field: String?, value: Boolean): T = apply {
    xpSetBooleanField(this as Any, field ?: "", value)
}

fun <T> T.setFloatField(field: String?, value: Float): T = apply {
    xpSetFloatField(this as Any, field ?: "", value)
}

fun Class<*>.findFirstFieldByExactTypeOrNull(type: Class<*>?): Field? = runCatchingOrNull {
    xpFindFirstFieldByExactTypeOrNull(this, type)
}

fun Any.getFirstFieldByExactType(type: Class<*>): Any? =
    javaClass.findFirstFieldByExactType(type).get(this)

@Suppress("UNCHECKED_CAST")
fun <T> Any.getFirstFieldByExactTypeAs(type: Class<*>): T? =
    javaClass.findFirstFieldByExactType(type).get(this) as? T

inline fun <reified T : Any> Any.getFirstFieldByExactType(): T? =
    javaClass.findFirstFieldByExactType(T::class.java).get(this) as? T

fun Any.getFirstFieldByExactTypeOrNull(type: Class<*>?): Any? = runCatchingOrNull {
    javaClass.findFirstFieldByExactTypeOrNull(type)?.get(this)
}

@Suppress("UNCHECKED_CAST")
fun <T> Any.getFirstFieldByExactTypeOrNullAs(type: Class<*>?): T? =
    getFirstFieldByExactTypeOrNull(type) as? T

inline fun <reified T> Any.getFirstFieldByExactTypeOrNull(): T? =
    getFirstFieldByExactTypeOrNull(T::class.java) as? T

inline fun ClassLoader.findDexClassLoader(crossinline delegator: (BaseDexClassLoader) -> BaseDexClassLoader = { x -> x }): BaseDexClassLoader? {
    var classLoader = this
    while (classLoader !is BaseDexClassLoader) {
        if (classLoader.parent != null) classLoader = classLoader.parent
        else return null
    }
    return delegator(classLoader)
}

inline fun ClassLoader.allClassesList(crossinline delegator: (BaseDexClassLoader) -> BaseDexClassLoader = { x -> x }): List<String> {
    return findDexClassLoader(delegator)?.getObjectField("pathList")
        ?.getObjectFieldAs<Array<Any>>("dexElements")
        ?.flatMap {
            it.getObjectField("dexFile")?.callMethodAs<Enumeration<String>>("entries")?.toList()
                .orEmpty()
        }.orEmpty()
}

val Member.isStatic: Boolean
    inline get() = Modifier.isStatic(modifiers)
val Member.isFinal: Boolean
    inline get() = Modifier.isFinal(modifiers)
val Member.isPublic: Boolean
    inline get() = Modifier.isPublic(modifiers)
val Member.isNotStatic: Boolean
    inline get() = !isStatic
val Member.isAbstract: Boolean
    inline get() = Modifier.isAbstract(modifiers)
val Member.isPrivate: Boolean
    inline get() = Modifier.isPrivate(modifiers)
val Class<*>.isAbstract: Boolean
    inline get() = !isPrimitive && Modifier.isAbstract(modifiers)
val Class<*>.isFinal: Boolean
    inline get() = !isPrimitive && Modifier.isFinal(modifiers)
