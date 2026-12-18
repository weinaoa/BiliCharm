package com.weinaoa.bilicharm

object NativeActionSelectionTest {
    @JvmStatic fun main(args: Array<String>) {
        val count = ToolbarActionCount()
        check(count.accept(0, 4, 0))
        check(count.accept(4, 5, 50))
        repeat(8) { cycle ->
            val time = 1000L * cycle
            check(!count.accept(5, 4, time))
            check(!count.accept(5, 4, time + 350))
            check(count.accept(5, 5, time + 400))
        }
        check(!count.accept(5, 4, 8000))
        check(!count.accept(5, 0, 8500))
        check(!count.accept(5, 4, 8800))
        check(count.accept(5, 4, 9500))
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
