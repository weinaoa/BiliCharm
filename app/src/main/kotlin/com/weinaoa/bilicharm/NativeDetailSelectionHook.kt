/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.view.View
import java.lang.reflect.Method
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Read the very model used by the native bottom composables, without drawing or pixels. */
internal object NativeDetailSelectionHook {
    val states=NativeActionSelectionStore()
    private const val OPUS="com.bilibili.bplus.followinglist.page.opus.bottom."
    private const val DYNAMIC="com.bilibili.bplus.followinglist.detail.bottom."
    private data class Callback(val target: WeakReference<Any>, val invoke: Method, val argument: Any? = null) {
        fun perform(): Boolean {
            val value=target.get() ?: return false
            try {
                if(invoke.parameterCount==0) invoke.invoke(value) else invoke.invoke(value,argument)
            } catch (_: Exception) { HookRuntime.log("DYNAMIC_NATIVE_ACTION_FAILED") }
            return true // A called native action must never be retried as a second toggle.
        }
    }
    private val callbacks=WeakHashMap<View,Map<String,Callback>>()
    fun perform(owner: View, kind: String): Boolean = callbacks[owner]?.get(kind)?.perform() == true

    fun accentReader(dex: HostDex, lookup: (Any, Any) -> Any?): ((Any) -> Int?)? = runCatching {
        val loader = dex.loader
        val local = checkNotNull(Class.forName("com.bilibili.compose.theme.BiliThemeKt", false, loader)
            .getDeclaredMethod("getLocalColors").invoke(null))
        val colors = dex.method("native theme color lookup") {
            matcher {
                declaredClass("com.bilibili.compose.theme.BiliColors")
                paramTypes("java.lang.String")
                returnType("long")
            }
        }
        require(colors.usingFields.any { it.field.typeName == "java.util.Map" })
        val namedColor = colors.getMethodInstance(loader)
        val argb = Class.forName("androidx.compose.ui.graphics.ColorKt", false, loader).declaredMethods.single {
            it.name.startsWith("toArgb-") && it.parameterTypes.toList() == listOf(Long::class.javaPrimitiveType) &&
                it.returnType == Int::class.javaPrimitiveType
        }
        val read: (Any) -> Int? = { current ->
            runCatching {
                val palette = lookup(current, local)
                argb.invoke(null, namedColor.invoke(palette, "Brand_pink")) as Int
            }.getOrNull()
        }
        read
    }.getOrNull()

    fun install(dex: HostDex) {
        val loader = dex.loader
        val composer=Class.forName("androidx.compose.runtime.Composer",false,loader)
        val localType=Class.forName("androidx.compose.runtime.CompositionLocal",false,loader)
        val localView=Class.forName("androidx.compose.ui.platform.AndroidCompositionLocals_androidKt",false,loader)
            .getDeclaredMethod("getLocalView").invoke(null)
        val locals=composer.getMethod("getCurrentCompositionLocalMap")
        val getLocal=Class.forName("androidx.compose.runtime.CompositionLocalMap",false,loader).getMethod("get",localType)
        fun owner(current: Any): View? = getLocal.invoke(locals.invoke(current),localView) as? View
        val accentReader = accentReader(dex) { current, local -> getLocal.invoke(locals.invoke(current), local) }
        var installed=0
        fun hook(label: String, body: () -> Unit) {
            runCatching { body() }
                .onSuccess { installed++ }
                .onFailure { HookRuntime.log("DYNAMIC_SELECTION_ADAPTER_UNAVAILABLE adapter=$label: $it") }
        }
        fun attach(method: Method, composerIndex: Int, read: (Any)->NativeActionSelection, actions: (Array<Any?>)->Map<String,Callback>) {
            method.isAccessible=true
            HookRuntime.hookMethod(method,object : MethodHook() {
                private var reported=false
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val view=owner(param.args[composerIndex] ?: return) ?: return
                        states.put(view,read(param.args[0] ?: return).copy(accent=accentReader?.invoke(param.args[composerIndex]!!)))
                        callbacks[view]=actions(param.args)
                        if(!reported) {
                            reported=true
                            DiagnosticLogs.record("DYNAMIC_SELECTION_NATIVE","adapter=${method.declaringClass.simpleName} owner=${view.javaClass.simpleName}")
                        }
                    } catch (_: Exception) {
                        if(!reported) { reported=true;HookRuntime.log("DYNAMIC_SELECTION_READ_UNAVAILABLE") }
                    }
                }
            })
        }
        hook("opus") {
            val render = dex.method("opus bottom model renderer") {
                searchPackages(OPUS.removeSuffix("."))
                matcher {
                    paramTypes(listOf(null) + List(7) { "kotlin.jvm.functions.Function0" } + listOf(composer.name, "int"))
                    returnType("void")
                    usingStrings("${OPUS}OpusDetailBottom (")
                }
            }
            val method = render.getMethodInstance(loader)
            val calls = render.invokes.distinctBy { it.descriptor }
            val model = method.parameterTypes[0]
            // Optimized hosts inline the model accessors. Keep the native click path
            // when only the rendered fields can be verified.
            if (calls.none { it.className == model.name && it.returnTypeName == "java.util.List" }) {
                val fields = render.usingFields.filter { it.usingType.isRead() }
                    .map { it.field }.distinctBy { it.descriptor }
                val list = fields.single { it.className == model.name && it.typeName == "java.util.List" }
                    .getFieldInstance(loader).apply { isAccessible = true }
                val type = fields.single { it.typeName == OPUS + "BottomItemType" && it.className != it.typeName }
                    .getFieldInstance(loader).apply { isAccessible = true }
                val item = type.declaringClass
                val kind = type.type
                val kinds = requireNotNull(kind.enumConstants)
                val like = kinds.single { (it as Enum<*>).name == "Like" }
                require(kinds.any { (it as Enum<*>).name == "Favorite" })
                val constructor = dex.method("masked opus item constructor") {
                    matcher {
                        declaredClass(item); name("<init>")
                        paramTypes(kind.name, "boolean", "boolean", "long", "int")
                    }
                }
                require(constructor.invokes.all { it.className == "java.lang.Object" && it.name == "<init>" })
                require(constructor.usingFields.count { it.usingType.isWrite() && it.field.className == item.name } == 4)
                val create = constructor.getConstructorInstance(loader).apply { isAccessible = true }
                val selected = fields.filter { it.className == item.name && it.typeName == "boolean" }
                    .map { it.getFieldInstance(loader).apply { isAccessible = true } }
                    .single { it.getBoolean(create.newInstance(like, false, true, 0L, 0)) &&
                        !it.getBoolean(create.newInstance(like, true, false, 0L, 0)) }
                attach(method, 8, read = { value ->
                    val active = (list.get(value) as List<*>).filter { item.isInstance(it) && selected.getBoolean(it) }
                        .map { (type.get(it) as Enum<*>).name }
                    NativeActionSelection("Like" in active, "Favorite" in active)
                }, actions = { emptyMap() })
                return@hook
            }
            val list = calls.single { it.className == model.name && it.paramCount == 0 && it.returnTypeName == "java.util.List" }
                .getMethodInstance(loader)
            val kind = Class.forName(OPUS + "BottomItemType", false, loader)
            val type = calls.single { it.paramCount == 0 && it.returnTypeName == kind.name }.getMethodInstance(loader)
            val item = type.declaringClass
            require(requireNotNull(kind.enumConstants).map { (it as Enum<*>).name }.containsAll(listOf("Like","Favorite")))
            val constructor = dex.method("native opus bottom item model") {
                matcher {
                    declaredClass(item)
                    name("<init>")
                    paramTypes(kind.name, "boolean", "boolean", "long")
                }
            }
            require(constructor.invokes.all { it.className == "java.lang.Object" && it.name == "<init>" })
            require(constructor.usingFields.count { it.usingType.isWrite() && it.field.className == item.name } == 4)
            val createItem = constructor.getConstructorInstance(loader).apply { isAccessible = true }
            val like = requireNotNull(kind.enumConstants).single { (it as Enum<*>).name == "Like" }
            // The native constructor takes enabled and selected flags in that order.
            val selectedProbe = createItem.newInstance(like, false, true, 0L)
            val enabledProbe = createItem.newInstance(like, true, false, 0L)
            val selected = calls.filter { call ->
                call.className == item.name && call.paramCount == 0 && call.returnTypeName == "boolean" &&
                    call.invokes.isEmpty() && call.usingFields.singleOrNull()?.let {
                        it.usingType.isRead() && it.field.className == item.name && it.field.typeName == "boolean"
                    } == true
            }.map { it.getMethodInstance(loader) }.single {
                it.invoke(selectedProbe) == true && it.invoke(enabledProbe) == false
            }
            val click=Class.forName("kotlin.jvm.functions.Function0",false,loader).getMethod("invoke")
            attach(method,8,read={ value ->
                var liked=false;var favorited=false
                for(entry in list.invoke(value) as List<*>) {
                    if(entry==null || !item.isInstance(entry)) continue
                    when((type.invoke(entry) as Enum<*>).name) {
                        "Like" -> liked=selected.invoke(entry) as Boolean
                        "Favorite" -> favorited=selected.invoke(entry) as Boolean
                    }
                }
                NativeActionSelection(liked,favorited)
            },actions={ args -> mapOf("like" to Callback(WeakReference(args[5]!!),click),"favorite" to Callback(WeakReference(args[4]!!),click)) })
        }
        hook("dynamic") {
            val render = dex.method("dynamic bottom model renderer") {
                searchPackages(DYNAMIC.removeSuffix("."))
                matcher {
                    paramTypes(listOf(null, "kotlin.jvm.functions.Function1", composer.name, "int"))
                    returnType("void")
                    usingStrings("${DYNAMIC}DyDetailBottom (")
                }
            }
            val method = render.getMethodInstance(loader)
            val calls = render.invokes.distinctBy { it.descriptor }
            val model = method.parameterTypes[0]
            val modelPackage = model.name.substringBeforeLast('.') + "."
            if (calls.none { it.className == model.name && it.returnTypeName.startsWith(modelPackage) }) {
                val positions = Class.forName(DYNAMIC + "BottomItemPosition", false, loader)
                    .enumConstants.orEmpty().map { (it as Enum<*>).name }
                require("LIKE_ACTION" in positions && "FAVORITE_ACTION" !in positions)
                val fields = render.usingFields.filter { it.usingType.isRead() }
                    .map { it.field }.distinctBy { it.descriptor }
                fun child(owner: Class<*>) = fields.single {
                    it.className == owner.name && it.typeName.startsWith(modelPackage)
                }.getFieldInstance(loader).apply { isAccessible = true }
                val stats = child(model)
                val info = child(stats.type)
                val liked = fields.single { it.className == info.type.name && it.typeName == "boolean" }
                    .getFieldInstance(loader).apply { isAccessible = true }
                dex.method("dynamic like info construction") {
                    matcher {
                        declaredClass(stats.type); name("<init>")
                        addInvoke { name("getLikeInfo"); paramTypes() }
                        addInvoke { name("getIsLike"); paramTypes(); returnType("boolean") }
                    }
                }.also { init ->
                    require(init.usingFields.any { it.usingType.isWrite() && it.field.className == info.type.name &&
                        it.field.name == liked.name })
                }
                attach(method, 2, read = { value ->
                    val state = stats.get(value)?.let { info.get(it) }
                    NativeActionSelection(state != null && liked.getBoolean(state), false)
                }, actions = { emptyMap() })
                return@hook
            }
            val stats = calls.single { it.className == model.name && it.paramCount == 0 && it.returnTypeName.startsWith(modelPackage) }
                .getMethodInstance(loader)
            val favoriteReaders = mutableListOf<org.luckypray.dexkit.result.MethodData>()
            dex.each { reader ->
                favoriteReaders += reader.findMethod {
                    searchPackages("com.bilibili.bplus.followinglist.page.opus")
                    matcher { name("isFavorite"); paramCount(0); returnType("boolean") }
                }.flatMap { entry ->
                    entry.invokes.filter {
                        it.className == stats.returnType.name && it.paramCount == 0 && it.returnTypeName == "boolean"
                    }
                }
            }
            val favorite = favoriteReaders.distinctBy { it.descriptor }.single().getMethodInstance(loader)
            val likeInfo = calls.single { it.className == stats.returnType.name && it.paramCount == 0 && it.returnTypeName.startsWith(modelPackage) }
                .getMethodInstance(loader)
            val liked = calls.single { it.className == likeInfo.returnType.name && it.paramCount == 0 && it.returnTypeName == "boolean" }
                .getMethodInstance(loader)
            val click=Class.forName("kotlin.jvm.functions.Function1",false,loader).getMethod("invoke",Any::class.java)
            val positions=Class.forName(DYNAMIC+"BottomItemPosition",false,loader).enumConstants.orEmpty().associateBy { (it as Enum<*>).name }
            attach(method,2,read={ value ->
                val state=stats.invoke(value)
                val info=likeInfo.invoke(state)
                NativeActionSelection(info!=null && liked.invoke(info)==true,favorite.invoke(state)==true)
            },actions={ args -> listOf("like" to "LIKE_ACTION","favorite" to "FAVORITE_ACTION").mapNotNull { (key,name) ->
                positions[name]?.let { key to Callback(WeakReference(args[1]!!),click,it) }
            }.toMap() })
        }
        require(installed>0) { "No verified native dynamic selection model" }
        HookRuntime.log("DYNAMIC_SELECTION_READY adapters=$installed")
    }
}
