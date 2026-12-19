package me.iacn.biliroaming.xposed;

/**
 * 与旧版 Xposed {@code XC_MethodReplacement} 等价的整体替换回调。
 */
public class MethodReplacement extends HookCallback {

    public MethodReplacement() {
        super();
    }

    public MethodReplacement(int priority) {
        super(priority);
    }

    public Object replaceHookedMethod(MethodHookParam param) {
        return param.getResult();
    }
}
