@file:Suppress("unused", "UNCHECKED_CAST")

package me.iacn.biliroaming.xposed

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * 与旧版 `de.robv.android.xposed.XposedBridge` / `XposedHelpers` 兼容的顶层函数集合。
 *
 * 之所以自己实现而不是继续依赖 Xposed 框架：
 *  - libxposed API 102 明确禁止模块调用 `de.robv.android.xposed.*`；
 *  - 这些能力本质上只是反射与 hook 转发，与框架无关。
 */

// ------------------------------------------------------------------ logging

fun xposedLog(msg: String) = Bridge.log(msg)

fun xposedLog(msg: String, t: Throwable) = Bridge.log(msg, t)

// -------------------------------------------------------------------- hooks

fun hookMethod(member: Member, callback: HookCallback): Unhook? = try {
    Bridge.backend.hook(member, callback)
} catch (e: Throwable) {
    me.iacn.biliroaming.utils.Log.e(e)
    null
}

fun hookAllMethods(clazz: Class<*>, methodName: String?, callback: HookCallback): Set<Unhook> {
    val hooks = LinkedHashSet<Unhook>()
    try {
        clazz.declaredMethods.filter { it.name == methodName }.forEach { m ->
            hookMethod(m, callback)?.let { hooks.add(it) }
        }
    } catch (e: Throwable) {
        me.iacn.biliroaming.utils.Log.e(e)
    }
    return hooks
}

fun hookAllConstructors(clazz: Class<*>, callback: HookCallback): Set<Unhook> {
    val hooks = LinkedHashSet<Unhook>()
    try {
        clazz.declaredConstructors.forEach { c ->
            hookMethod(c, callback)?.let { hooks.add(it) }
        }
    } catch (e: Throwable) {
        me.iacn.biliroaming.utils.Log.e(e)
    }
    return hooks
}

fun invokeOriginalMethod(member: Member, thisObject: Any?, args: Array<Any?>): Any? =
    Bridge.backend.invokeOriginal(member, thisObject, args)

// ------------------------------------------------------------------ classes

fun findClass(className: String, classLoader: ClassLoader?): Class<*> =
    Class.forName(className, false, classLoader ?: fallbackClassLoader())

private fun fallbackClassLoader(): ClassLoader? =
    me.iacn.biliroaming.utils.AppHelper.currentApplicationOrNull()?.classLoader
        ?: Thread.currentThread().contextClassLoader
        ?: XposedCompatAnchor::class.java.classLoader

fun findClassIfExists(className: String, classLoader: ClassLoader?): Class<*>? = try {
    findClass(className, classLoader)
} catch (t: Throwable) {
    null
}

private object XposedCompatAnchor

// ------------------------------------------------------------------ members

private fun Class<*>.plusSuperclasses(): Sequence<Class<*>> =
    generateSequence(this) { it.superclass }

private fun boxType(type: Class<*>): Class<*> = when (type) {
    java.lang.Boolean.TYPE -> java.lang.Boolean::class.java
    java.lang.Byte.TYPE -> java.lang.Byte::class.java
    java.lang.Character.TYPE -> java.lang.Character::class.java
    java.lang.Short.TYPE -> java.lang.Short::class.java
    java.lang.Integer.TYPE -> java.lang.Integer::class.java
    java.lang.Long.TYPE -> java.lang.Long::class.java
    java.lang.Float.TYPE -> java.lang.Float::class.java
    java.lang.Double.TYPE -> java.lang.Double::class.java
    java.lang.Void.TYPE -> java.lang.Void::class.java
    else -> type
}

private fun matchScore(paramTypes: Array<Class<*>>, given: Array<out Class<*>?>): Int? {
    if (paramTypes.size != given.size) return null
    var score = 0
    for (i in paramTypes.indices) {
        val want = paramTypes[i]
        val actual = given[i] ?: continue
        val boxed = boxType(actual)
        when {
            want == actual -> score += 100
            boxType(want) == boxed -> score += 90
            want.isAssignableFrom(boxed) -> score += 10
            else -> return null
        }
    }
    return score
}

private fun toClassOrNull(arg: Any?, classLoader: ClassLoader?): Class<*>? = when (arg) {
    null -> null
    is Class<*> -> arg
    is String -> findClassIfExists(arg, classLoader)
    else -> arg.javaClass
}

private fun resolveParams(types: Array<out Any?>, classLoader: ClassLoader?): Array<Class<*>?> =
    types.map { toClassOrNull(it, classLoader) }.toTypedArray()

fun findMethodExact(clazz: Class<*>, methodName: String, vararg parameterTypes: Any?): Method {
    val types = parameterTypes.map { toClassOrNull(it, clazz.classLoader) }.toTypedArray()
    return findMethodInternal(clazz, methodName, types)
        ?: throw NoSuchMethodError("$clazz#$methodName(${types.joinToString()})")
}

fun findMethodExactIfExists(
    clazz: Class<*>,
    methodName: String,
    vararg parameterTypes: Any?
): Method? = try {
    findMethodExact(clazz, methodName, *parameterTypes)
} catch (t: Throwable) {
    null
}

private fun findMethodInternal(
    clazz: Class<*>,
    methodName: String,
    given: Array<out Class<*>?>
): Method? {
    for (c in clazz.plusSuperclasses()) {
        val candidates = c.declaredMethods.filter {
            it.name == methodName && it.parameterCount == given.size
        }
        val best = candidates
            .mapNotNull { m -> matchScore(m.parameterTypes, given)?.let { m to it } }
            .maxByOrNull { it.second }
            ?.first
        if (best != null) return best.apply { isAccessible = true }
    }
    return null
}

fun findConstructorExact(clazz: Class<*>, vararg parameterTypes: Any?): Constructor<*> {
    val types = parameterTypes.map { toClassOrNull(it, clazz.classLoader) }.toTypedArray()
    return findConstructorInternal(clazz, types)
        ?: throw NoSuchMethodError("$clazz<init>(${types.joinToString()})")
}

private fun findConstructorInternal(
    clazz: Class<*>,
    given: Array<out Class<*>?>
): Constructor<*>? = clazz.declaredConstructors
    .filter { it.parameterCount == given.size }
    .mapNotNull { c -> matchScore(c.parameterTypes, given)?.let { c to it } }
    .maxByOrNull { it.second }
    ?.first
    ?.apply { isAccessible = true }

fun findField(clazz: Class<*>, fieldName: String): Field = findFieldIfExists(clazz, fieldName)
    ?: throw NoSuchFieldError("$clazz#$fieldName")

fun findFieldIfExists(clazz: Class<*>, fieldName: String): Field? {
    for (c in clazz.plusSuperclasses()) {
        c.declaredFields.firstOrNull { it.name == fieldName }?.let {
            return it.apply { isAccessible = true }
        }
    }
    return null
}

fun findFirstFieldByExactType(clazz: Class<*>, type: Class<*>): Field {
    for (c in clazz.plusSuperclasses()) {
        c.declaredFields.firstOrNull { it.type == type }?.let {
            return it.apply { isAccessible = true }
        }
    }
    throw NoSuchFieldError("$clazz of type $type")
}

fun findFirstFieldByExactTypeOrNull(clazz: Class<*>, type: Class<*>?): Field? = try {
    if (type == null) null else findFirstFieldByExactType(clazz, type)
} catch (t: Throwable) {
    null
}

fun findFieldByExactType(clazz: Class<*>, type: Class<*>?): Field? =
    findFirstFieldByExactTypeOrNull(clazz, type)

// --------------------------------------------------------------- invocation

private fun unwrap(t: Throwable): Throwable =
    if (t is InvocationTargetException) t.targetException ?: t else t

fun callMethod(obj: Any, methodName: String, vararg args: Any?): Any? =
    callMethodByTypes(
        obj.javaClass,
        obj,
        methodName,
        resolveParams(args, obj.javaClass.classLoader),
        args
    )

fun callMethod(
    obj: Any,
    methodName: String,
    parameterTypes: Array<Class<*>>,
    vararg args: Any?
): Any? = callMethodByTypes(obj.javaClass, obj, methodName, parameterTypes, args)

fun callStaticMethod(clazz: Class<*>, methodName: String, vararg args: Any?): Any? =
    callMethodByTypes(clazz, null, methodName, resolveParams(args, clazz.classLoader), args)

fun callStaticMethod(
    clazz: Class<*>,
    methodName: String,
    parameterTypes: Array<Class<*>>,
    vararg args: Any?
): Any? = callMethodByTypes(clazz, null, methodName, parameterTypes, args)

private fun callMethodByTypes(
    clazz: Class<*>,
    obj: Any?,
    methodName: String,
    parameterTypes: Array<out Class<*>?>,
    args: Array<out Any?>
): Any? {
    val method = findMethodInternal(clazz, methodName, parameterTypes)
        ?: throw NoSuchMethodError("$clazz#$methodName")
    return try {
        method.invoke(if (Modifier.isStatic(method.modifiers)) null else obj, *args)
    } catch (t: Throwable) {
        throw unwrap(t)
    }
}

fun newInstance(clazz: Class<*>, vararg args: Any?): Any =
    newInstanceTyped(clazz, resolveParams(args, clazz.classLoader), args)

fun newInstance(clazz: Class<*>, parameterTypes: Array<Class<*>>, vararg args: Any?): Any =
    newInstanceTyped(clazz, parameterTypes, args)

private fun newInstanceTyped(
    clazz: Class<*>,
    parameterTypes: Array<out Class<*>?>,
    args: Array<out Any?>
): Any {
    val ctor = findConstructorInternal(clazz, parameterTypes)
        ?: throw NoSuchMethodError("$clazz<init>")
    return try {
        ctor.isAccessible = true
        ctor.newInstance(*args)
    } catch (t: Throwable) {
        throw unwrap(t)
    }
}

// ------------------------------------------------------------------- fields

fun getObjectField(obj: Any, fieldName: String): Any? =
    findField(obj.javaClass, fieldName).get(obj)

fun getIntField(obj: Any, fieldName: String): Int =
    findField(obj.javaClass, fieldName).getInt(obj)

fun getLongField(obj: Any, fieldName: String): Long =
    findField(obj.javaClass, fieldName).getLong(obj)

fun getBooleanField(obj: Any, fieldName: String): Boolean =
    findField(obj.javaClass, fieldName).getBoolean(obj)

fun getFloatField(obj: Any, fieldName: String): Float =
    findField(obj.javaClass, fieldName).getFloat(obj)

fun setObjectField(obj: Any, fieldName: String, value: Any?) =
    findField(obj.javaClass, fieldName).set(obj, value)

fun setIntField(obj: Any, fieldName: String, value: Int) =
    findField(obj.javaClass, fieldName).setInt(obj, value)

fun setLongField(obj: Any, fieldName: String, value: Long) =
    findField(obj.javaClass, fieldName).setLong(obj, value)

fun setBooleanField(obj: Any, fieldName: String, value: Boolean) =
    findField(obj.javaClass, fieldName).setBoolean(obj, value)

fun setFloatField(obj: Any, fieldName: String, value: Float) =
    findField(obj.javaClass, fieldName).setFloat(obj, value)

fun getStaticObjectField(clazz: Class<*>, fieldName: String): Any? =
    findField(clazz, fieldName).get(null)

fun setStaticObjectField(clazz: Class<*>, fieldName: String, value: Any?) =
    findField(clazz, fieldName).set(null, value)

// --------------------------------------------------------------- hook sugar

private fun reorderArgs(
    classLoader: ClassLoader?,
    vararg args: Any?
): Pair<Array<Class<*>?>, HookCallback> {
    val callback = args.lastOrNull() as? HookCallback
        ?: throw IllegalArgumentException("last argument of findAndHookMethod must be a HookCallback")
    val types = args.dropLast(1).map { toClassOrNull(it, classLoader) }.toTypedArray()
    return types to callback
}

fun findAndHookMethod(
    clazz: Class<*>,
    methodName: String?,
    vararg parameterTypesAndCallback: Any?
): Unhook? {
    val (types, callback) = reorderArgs(clazz.classLoader, *parameterTypesAndCallback)
    val method = findMethodInternal(clazz, methodName ?: "", types) ?: return null
    return hookMethod(method, callback)
}

fun findAndHookMethod(
    className: String,
    classLoader: ClassLoader?,
    methodName: String?,
    vararg parameterTypesAndCallback: Any?
): Unhook? {
    val clazz = findClassIfExists(className, classLoader) ?: return null
    return findAndHookMethod(clazz, methodName, *parameterTypesAndCallback)
}

fun findAndHookConstructor(clazz: Class<*>, vararg parameterTypesAndCallback: Any?): Unhook? {
    val (types, callback) = reorderArgs(clazz.classLoader, *parameterTypesAndCallback)
    val ctor = findConstructorInternal(clazz, types) ?: return null
    return hookMethod(ctor, callback)
}

fun findAndHookConstructor(
    className: String,
    classLoader: ClassLoader?,
    vararg parameterTypesAndCallback: Any?
): Unhook? {
    val clazz = findClassIfExists(className, classLoader) ?: return null
    return findAndHookConstructor(clazz, *parameterTypesAndCallback)
}
