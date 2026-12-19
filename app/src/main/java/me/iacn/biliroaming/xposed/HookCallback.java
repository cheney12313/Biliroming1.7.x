package me.iacn.biliroaming.xposed;

/**
 * 与旧版 Xposed {@code XC_MethodHook} 等价的回调基类。
 */
public class HookCallback {
    public final int priority;

    public HookCallback() {
        this(50);
    }

    public HookCallback(int priority) {
        this.priority = priority;
    }

    public void beforeHookedMethod(MethodHookParam param) {
    }

    public void afterHookedMethod(MethodHookParam param) {
    }
}
