package com.aggapp.app.ui

/** Main-thread gate. A new entry never becomes a throttled or cached sync. */
internal class OrdersOnOpen {
    var pending = false
        private set
    private var running = false
    private var retries = 0

    fun open() {
        // Reopening while our forced refresh is running shares that request.
        if (running || pending) return
        pending = true
        retries = 0
    }

    fun take(state: ParcelState): String? {
        // Background sync is not forced; wait until it finishes before dispatch.
        if (!pending || running || !state.ready || state.syncing) return null
        pending = false
        if (state.bindings.values.none { it == Binding.OK || it == Binding.FAILED }) return null
        running = true
        return "force"
    }

    /** Retry only a rejected, busy bridge call, never a failed network request. */
    fun finish(busy: Boolean): Boolean {
        if (!running) return false
        running = false
        pending = busy && ++retries <= 4
        return pending
    }
}
