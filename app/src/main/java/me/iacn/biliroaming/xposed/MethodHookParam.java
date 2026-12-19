package me.iacn.biliroaming.xposed;

import java.lang.reflect.Member;

/**
 * 与旧版 Xposed {@code XC_MethodHook.MethodHookParam} 行为一致的参数对象。
 *
 * <p>刻意用 Java 实现：字段在 Kotlin 侧是平台类型（{@code Any!}），
 * 这样几十个 hook 文件里 {@code param.thisObject.xxx()} 之类的写法不需要再加 {@code !!}。
 */
public class MethodHookParam {
    public final Member method;
    public Object thisObject;
    public Object[] args;

    private Object result;
    public boolean hasResult;
    public Throwable throwable;

    public MethodHookParam(Member method, Object thisObject, Object[] args) {
        this.method = method;
        this.thisObject = thisObject;
        this.args = args;
    }

    public Object getResult() {
        return result;
    }

    public void setResult(Object result) {
        this.result = result;
        this.hasResult = true;
    }

    public Throwable getThrowable() {
        return throwable;
    }

    public void setThrowable(Throwable throwable) {
        this.throwable = throwable;
    }

    public boolean hasThrowable() {
        return throwable != null;
    }

    public Object getResultOrThrowable() throws Throwable {
        if (throwable != null) {
            throw throwable;
        }
        return result;
    }

    public Object invokeOriginalMethod() {
        return Bridge.INSTANCE.getBackend().invokeOriginal(method, thisObject, args);
    }

    /** 只写入“原方法返回值”，不算作 hook 修改。 */
    void seedResult(Object value) {
        this.result = value;
        this.hasResult = false;
    }

    /** 只写入“原方法抛出的异常”，不算作 hook 修改。 */
    void seedThrowable(Throwable t) {
        this.throwable = t;
    }
}
