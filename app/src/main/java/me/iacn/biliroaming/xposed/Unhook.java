package me.iacn.biliroaming.xposed;

/**
 * 与旧版 Xposed {@code XC_MethodHook.Unhook} 等价的取消句柄。
 */
public interface Unhook {
    void unhook();
}
