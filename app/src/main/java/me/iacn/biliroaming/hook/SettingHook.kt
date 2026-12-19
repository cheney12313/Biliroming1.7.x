package me.iacn.biliroaming.hook

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import me.iacn.biliroaming.BiliBiliPackage.Companion.instance
import me.iacn.biliroaming.SettingDialog
import me.iacn.biliroaming.utils.*
import java.lang.reflect.Constructor
import java.lang.reflect.Proxy


class SettingHook(classLoader: ClassLoader) : BaseHook(classLoader) {
    private var startSetting = false

    override fun startHook() {
        Log.d("startHook: Setting")

        instance.splashActivityClass?.hookBeforeMethod("onCreate", Bundle::class.java) { param ->
            val self = param.thisObject as Activity
            startSetting = self.intent.hasExtra(START_SETTING_KEY)
        }

        instance.mainActivityClass?.hookAfterMethod("onResume") { param ->
            if (startSetting) {
                startSetting = false
                SettingDialog.show(param.thisObject as Activity)
            }
        }

        instance.mainActivityClass?.hookBeforeMethod(
            "onCreate",
            Bundle::class.java
        ) { param ->
            val bundle = param.args[0] as? Bundle
            bundle?.remove("android:fragments")
        }

        instance.drawerClass?.hookAfterMethod(
            "onCreateView",
            LayoutInflater::class.java,
            ViewGroup::class.java,
            Bundle::class.java
        ) { param ->
            val navSettingId = getId("nav_settings")
            // 涓嶅悓鐗堟湰鍙兘鏄?support / AndroidX 鐨?NavigationView锛屾寜绫诲悕鍖呭惈鍖归厤骞跺閿?
            val navField = param.thisObject.javaClass.declaredFields.firstOrNull {
                it.type.name.contains("NavigationView")
            } ?: return@hookAfterMethod
            (param.thisObject.getObjectField(navField.name)
                ?: param.result)?.callMethodOrNullAs<View>("findViewById", navSettingId)
                ?.setOnLongClickListener {
                    SettingDialog.show(param.thisObject.callMethodAs<Activity>("getActivity"))
                    true
                }
        }

        instance.homeCenters().forEach { (c, m) ->
            c?.hookBeforeAllMethods(m) { param ->
                @Suppress("UNCHECKED_CAST")
                val list = param.args[1] as? MutableList<Any>
                    ?: param.args[1]?.getObjectFieldOrNullAs<MutableList<Any>>("moreSectionList")
                    ?: return@hookBeforeAllMethods

                val itemList = list.lastOrNull()?.let {
                    if (it.javaClass != instance.menuGroupItemClass) it.getObjectFieldOrNullAs<MutableList<Any>>(
                        "itemList"
                    ) else list
                } ?: list

                val item = makeSettingItem() ?: return@hookBeforeAllMethods
                itemList.forEach {
                    if (try {
                            it.getIntField("id") == SETTING_ID
                        } catch (t: Throwable) {
                            it.getLongField("id") == SETTING_ID.toLong()
                        }
                    ) return@hookBeforeAllMethods
                }
                itemList.add(item)
            }
        }

        instance.settingRouterClass?.hookBeforeAllConstructors { param ->
            if (param.args[1] != SETTING_URI) return@hookBeforeAllConstructors
            val routerType = (param.method as Constructor<*>).parameterTypes[3]
            param.args[3] = Proxy.newProxyInstance(
                routerType.classLoader,
                arrayOf(routerType)
            ) { _, method, _ ->
                val returnType = method.returnType
                Proxy.newProxyInstance(
                    returnType.classLoader,
                    arrayOf(returnType)
                ) { _, method2, args ->
                    when (method2.returnType) {
                        Boolean::class.javaPrimitiveType -> false
                        else -> {
                            if (method2.parameterTypes.isNotEmpty() &&
                                method2.parameterTypes[0].name == "android.app.Activity"
                            ) {
                                val currentActivity = args[0] as Activity
                                SettingDialog.show(currentActivity)
                            }
                            null
                        }
                    }
                }
            }
        }

        // 8.97.0+: hook 鑿滃崟閫傞厤鍣?notify* 鏂规硶娉ㄥ叆璁剧疆椤?
        instance.mineAdapterClass?.let { hookAdapterFallback(it) }
    }

    private fun hookAdapterFallback(adapterClass: Class<*>) {
        val menuGroupItemClass = instance.menuGroupItemClass
        if (menuGroupItemClass == null) {
            Log.d("Setting: menuGroupItemClass 涓虹┖")
            return
        }
        val dataField = adapterClass.declaredFields.firstOrNull {
            List::class.java.isAssignableFrom(it.type)
        }
        if (dataField == null) {
            Log.d("Setting: adapter ${adapterClass.name} 鏃?List 瀛楁")
            return
        }
        Log.d("Setting: adapter ${adapterClass.name} dataField=${dataField.name}")
        dataField.isAccessible = true

        fun injectSettingItem(data: MutableList<*>) {
            if (data.isEmpty()) {
                Log.d("Setting: inject 璺宠繃(data 绌?")
                return
            }
            // 鍘婚噸锛氭鏌?data 涓墍鏈?MenuGroup 鐨?itemList 鏄惁宸插惈璁剧疆椤?
            for (group in data) {
                group?.getObjectFieldOrNullAs<MutableList<Any>>("itemList")?.forEach { item ->
                    if (item.javaClass == menuGroupItemClass &&
                        (try {
                            item.getIntField("id") == SETTING_ID
                        } catch (_: Throwable) {
                            item.getLongField("id") == SETTING_ID.toLong()
                        })
                    ) return
                }
            }

            // 宸叉湁娉ㄥ叆椤癸紙MineCustomizeHook 绛夎矾寰勶級鏃朵笉瑕佸啀鍔狅紝閬垮厤 Compose 閲嶅 key
            for (group in data) {
                group?.getObjectFieldOrNullAs<MutableList<Any>>("itemList")?.forEach { item ->
                    if (item.getObjectFieldOrNull("uri") == SETTING_URI) return
                }
            }
            val hiddenEnabled = sPrefs.getBoolean("hidden", false)
            val hides = if (hiddenEnabled) sPrefs.getStringSet("hided_drawer_items", null).orEmpty() else emptySet()
            val groups = data.filterNotNull()
            fun groupItems(g: Any) =
                runCatchingOrNull { g.getObjectFieldOrNullAs<MutableList<Any>>("itemList") }
            fun groupTitle(g: Any) = runCatchingOrNull { g.getObjectField("title") as? String }
            fun itemVisible(item: Any): Boolean {
                val t = runCatchingOrNull { item.getObjectFieldOrNull("title") as? String }
                val u = runCatchingOrNull { item.getObjectFieldOrNull("uri") as? String }
                return (t == null || t !in hides) && (u == null || u !in hides)
            }
            // 放到列表最下面：优先选未被整组隐藏且仍有可见条目的最后一个组，避免被 MineCustomizeHook 清空
            val targetGroup = groups.lastOrNull { g ->
                val t = groupTitle(g)
                (t == null || t !in hides) && groupItems(g)?.any { itemVisible(it) } == true
            } ?: groups.lastOrNull { g ->
                val t = groupTitle(g)
                (t == null || t !in hides) && !groupItems(g).isNullOrEmpty()
            } ?: groups.lastOrNull { !groupItems(it).isNullOrEmpty() }
                ?: groups.lastOrNull { groupItems(it) != null }
            val targetList = targetGroup?.let { groupItems(it) } ?: run {
                Log.d("Setting: no available group")
                return
            }
            val item = makeSettingItem() ?: run {
                Log.d("Setting: makeSettingItem null")
                return
            }
            targetList.add(item)
            Log.d("Setting: inject ok groups=${data.size} items=${targetList.size} title=${targetGroup?.let { groupTitle(it) }}")
        }

        // hook RecyclerView.Adapter 澶氫釜閫氱煡鏂规硶浠ｆ浛鍗曚竴 notifyDataSetChanged
        // 8.97.0 鐨勯€傞厤鍣ㄤ娇鐢?notifyItemRangeChanged 鍒锋柊鏁版嵁
        listOf(
            "notifyDataSetChanged", "notifyItemRangeChanged",
            "notifyItemRangeInserted", "notifyItemRangeRemoved", "notifyItemChanged"
        ).forEach { methodName ->
            runCatching {
                adapterClass.getMethod(methodName).hookBeforeMethod { param ->
                    if (!adapterClass.isInstance(param.thisObject)) return@hookBeforeMethod
                    val data = dataField.get(param.thisObject) as? MutableList<*>
                        ?: return@hookBeforeMethod
                    Log.d("Setting: notify $methodName data=${data.size}")
                    injectSettingItem(data)
                }
            }
        }

        // 涓烘敞鍏ョ殑璁剧疆椤圭粦瀹氱偣鍑荤洃鍚?
        // 8.97.0+ 涓哄弻灞?RecyclerView锛氬灞傚垎缁勯€傞厤鍣?鈫?鍐呭眰鏉＄洰閫傞厤鍣?
        // 浠庡灞?data 瀹氫綅鍖呭惈娉ㄥ叆椤圭殑 MenuGroup锛宲ost 鍚庨亶鍘?View 鏍戞壘鍒板唴灞?RecyclerView
        fun bindSettingClick(holder: Any, position: Int, adapter: Any) {
            val data = dataField.get(adapter) as? List<*> ?: return
            val group = data.getOrNull(position) ?: return
            val itemList = group.getObjectFieldOrNullAs<List<*>>("itemList") ?: return
            itemList.find {
                it?.javaClass == menuGroupItemClass && it.getObjectField("uri") == SETTING_URI
            } ?: return
            val itemView = holder.getObjectFieldOrNullAs<View>("itemView") ?: return
            itemView.post {
                val rv = findFirstRecyclerView(itemView) ?: return@post
                val innerAdapter = rv.callMethodAs<Any?>("getAdapter") ?: return@post

                @Suppress("UNCHECKED_CAST")
                val innerData = innerAdapter.javaClass.declaredFields
                    .firstOrNull { List::class.java.isAssignableFrom(it.type) }
                    ?.also { it.isAccessible = true }
                    ?.get(innerAdapter) as? List<Any> ?: return@post
                val idx = innerData.indexOfFirst {
                    it.javaClass == menuGroupItemClass &&
                            it.getObjectField("uri") == SETTING_URI
                }
                if (idx < 0) return@post
                val lm = rv.callMethodAs<Any?>("getLayoutManager") ?: return@post
                val child = lm.callMethodAs<View?>("findViewByPosition", idx) ?: return@post
                child.setOnClickListener {
                    val ctx = it.context
                    if (ctx is Activity) SettingDialog.show(ctx)
                }
            }
        }

        // 2-param onBindViewHolder (棣栨 bind銆佸叏閲忓埛鏂?
        adapterClass.methods.firstOrNull { m ->
            m.name == "onBindViewHolder" && m.parameterTypes.size == 2
        }?.hookAfterMethod { param ->
            bindSettingClick(param.args[0], param.args[1] as Int, param.thisObject)
        }
    }

    /**
     * 閫掑綊閬嶅巻 View 鏍戯紝鏌ユ壘绗竴涓?RecyclerView 瀹炰緥銆?
     */
    private fun findFirstRecyclerView(root: View): View? {
        if (rvClass?.isInstance(root) == true) return root
        if (root !is ViewGroup) return null
        for (i in 0 until root.childCount) {
            findFirstRecyclerView(root.getChildAt(i))?.let { return it }
        }
        return null
    }

    private val rvClass: Class<*>? by lazy {
        "androidx.recyclerview.widget.RecyclerView".findClassOrNull(mClassLoader)
            ?: "android.support.v7.widget.RecyclerView".findClassOrNull(mClassLoader)
    }

    companion object {
        const val START_SETTING_KEY = "biliroaming_start_setting"
        const val SETTING_URI = "bilibili://biliroaming"
        const val SETTING_ID = 114514

        fun makeSettingItem(): Any? {
            val item = instance.menuGroupItemClass?.new() ?: return null
            try {
                item.setIntField("id", SETTING_ID)
            } catch (_: Throwable) {
                item.setLongField("id", SETTING_ID.toLong())
            }
            item.setObjectField("title", "\u54d4\u54e9\u6f2b\u6e38\u8bbe\u7f6e")
                .setObjectField(
                    "icon",
                    "https://i0.hdslb.com/bfs/album/276769577d2a5db1d9f914364abad7c5253086f6.png"
                )
                .setObjectField("uri", SETTING_URI)
            item.setIntField("visible", 1)
            return item
        }
    }
}
