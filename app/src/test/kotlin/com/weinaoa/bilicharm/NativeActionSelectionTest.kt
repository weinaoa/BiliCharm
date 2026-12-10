package com.weinaoa.bilicharm

object NativeActionSelectionTest {
    @JvmStatic fun main(args: Array<String>) {
        val store=NativeActionSelectionStore()
        val first=Any();val second=Any()
        check(store.get(first)==null)
        store.put(first,NativeActionSelection(true,false))
        store.put(second,NativeActionSelection(false,true))
        check(store.get(first)!!.resolve(4,5,false))
        check(!store.get(first)!!.resolve(3,5,true)) // Native false overrides stale selected semantics.
        check(!store.get(second)!!.resolve(4,5,true))
        check(store.get(second)!!.resolve(3,5,false))
        check(store.get(first)!!.resolve(3,4,false)) // Four-control layout has no favorite slot.
        check(store.get(first)!!.resolve(1,5,true)) // Repost/comment do not inherit like state.
        check(!store.get(first)!!.resolve(2,5,false))
        check(!store.get(first)!!.resolve(2,3,false)) // Unknown layouts keep semantics.
        store.put(first,NativeActionSelection(false,false))
        check(!store.get(first)!!.resolve(4,5,true))
        check(store.get(second)!!.favorited) // Another page remains unchanged.
        println("Native action selection: missing state, four/five controls, authoritative false, toggles and owner isolation passed")
    }
}
