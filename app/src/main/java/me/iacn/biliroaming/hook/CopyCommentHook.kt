package me.iacn.biliroaming.hook

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.TextView
import me.iacn.biliroaming.utils.*
import java.lang.ref.WeakReference
import java.util.Collections

class CopyCommentHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    private var topActivityRef: WeakReference<Activity>? = null
    private val hookedCopyClasses = Collections.synchronizedSet(mutableSetOf<Class<*>>())

    override fun startHook() {
        val enabled = sPrefs.getBoolean("comment_copy_enhance", false)
        val hitReasons = mutableListOf<String>()

        val moreMenuKt = "kntr.common.comment.page.ui.CommentMoreMenuKt".findClassOrNull(mClassLoader)
        if (moreMenuKt != null) {
            hitReasons.add("kntr.CommentMoreMenuKt")
        }

        val legacyHolder =
            "com.bilibili.app.comment3.ui.widget.menu.CommentMoreMenuItemHolder".findClassOrNull(
                mClassLoader
            )
        if (legacyHolder != null) {
            hitReasons.add("comment3.CommentMoreMenuItemHolder")
        }

        HookCompat.mark(
            "comment_copy_enhance",
            hitReasons.isNotEmpty(),
            hitReasons.joinToString("+").ifEmpty { "CommentMoreMenuKt" }
        )

        if (!enabled) return
        Log.d("startHook: CopyCommentHook (${hitReasons.joinToString("+")})")

        val hostUnit: Any? = runCatching {
            "kotlin.Unit".from(mClassLoader)?.getStaticObjectField("INSTANCE")
        }.getOrNull() ?: Unit

        // 9.x Compose 评论气泡菜单（kntr.common.comment.page.ui.CommentMoreMenuKt）
        if (moreMenuKt != null) {
            Activity::class.java.hookAfterMethod("onResume") { param ->
                (param.thisObject as? Activity)?.let { topActivityRef = WeakReference(it) }
            }

            val toasterClass = "kntr.common.trio.toast.Toaster".findClassOrNull(mClassLoader)
            val pageStoreClass =
                "kntr.common.comment.page.store.PageStore".findClassOrNull(mClassLoader)

            moreMenuKt.declaredMethods
                .filter { m -> m.parameterTypes.count { it.name == "kotlin.jvm.functions.Function1" } >= 3 }
                .forEach { method ->
                    method.hookBeforeMethod { param ->
                        for (arg in param.args) {
                            if (arg == null) continue
                            val cls = arg.javaClass
                            if (cls in hookedCopyClasses) continue
                            val fields = cls.declaredFields
                            val hasToaster = toasterClass != null && fields.any { it.type == toasterClass }
                            val hasPageStore =
                                pageStoreClass != null && fields.any { it.type == pageStoreClass }
                            val hasString = fields.any { it.type == String::class.java }
                            if (hasToaster && hasPageStore && hasString) {
                                if (hookedCopyClasses.add(cls)) {
                                    Log.d("CopyCommentHook: hooked copy lambda ${cls.name}")
                                    cls.hookBeforeMethod("invoke", Any::class.java) { invokeParam ->
                                        val text = invokeParam.args.getOrNull(0) as? String
                                            ?: return@hookBeforeMethod
                                        val activity = topActivityRef?.get()
                                            ?.takeUnless { it.isFinishing || it.isDestroyed }
                                            ?: return@hookBeforeMethod
                                        showFreeCopyDialog(activity, text)
                                        invokeParam.result = hostUnit
                                    }
                                }
                            }
                        }
                    }
                }
        }

        // 旧版 comment3 菜单兜底
        legacyHolder?.let { cls ->
            runCatching {
                cls.hookAfterMethod(
                    "y3",
                    "kotlin.jvm.functions.Function1",
                    "com.bilibili.app.comment3.data.model.CommentItem\$MenuItem",
                    View::class.java
                ) { param ->
                    val menu = param.args[1]
                    val view = param.args[2] as View
                    if (!menu.toString().contains("COPY")) return@hookAfterMethod
                    val clipboard =
                        currentContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val txt = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.text ?: return@hookAfterMethod
                    showFreeCopyDialog(view.context, txt)
                }
            }
        }
    }

    private fun showFreeCopyDialog(context: Context, text: CharSequence) {
        val appDialogTheme = getResId("AppTheme.Dialog.Alert", "style")
        val builder = if (appDialogTheme != 0) {
            AlertDialog.Builder(context, appDialogTheme)
        } else {
            AlertDialog.Builder(context)
        }
        builder.run {
            setTitle("自由复制内容")
            setMessage(text)
            setPositiveButton("复制全部") { _, _ ->
                runCatching {
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Bili", text))
                    Log.toast("已复制", true)
                }
            }
            setNeutralButton("分享") { _, _ ->
                runCatching {
                    context.startActivity(
                        Intent.createChooser(
                            Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, text)
                                type = "text/plain"
                            }, "分享评论内容"
                        )
                    )
                }
            }
            setNegativeButton(android.R.string.cancel, null)
            show()
        }.apply {
            findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
        }
    }
}
