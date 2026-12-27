package com.aggapp.app.ui

/** Main thread only. Resume of B can precede stop of A (and vice versa).
 * Duplicate resume callbacks after a dialog must not leak a visibility count. */
internal class VisibleHosts<H : Any> {
    private val showing = java.util.WeakHashMap<H, Boolean>()
    val any: Boolean get() = showing.isNotEmpty()

    fun update(host: H, visible: Boolean) {
        if (visible) showing[host] = true else showing.remove(host)
    }
}
