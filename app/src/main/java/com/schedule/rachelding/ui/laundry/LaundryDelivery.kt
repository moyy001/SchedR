package com.schedule.rachelding.ui.laundry

/** State transitions are shared by the UI, vacancy polls, alarm receiver and backup worker. */
internal enum class LaundryStep {
    WAIT, CHANGED, SKIP_PREVIEW, PREVIEW, IDLE, BUSY, CHECK, EXPIRE,
}

internal fun LaundryWatch.nextStep(
    now: Long, latest: Machine?, timerStarted: Long?,
): LaundryStep {
    if (now > due + MAX_LATENESS) return LaundryStep.EXPIRE
    if (now < savedAt) return LaundryStep.WAIT
    val row = latest?.takeIf { sameDevice(type, it) }
    if (row?.status == Condition.IDLE) return LaundryStep.IDLE
    // Neither a pre-finish poll nor a preview crossing the deadline replaces the due check.
    if (now >= due && timerStarted != null && timerStarted >= due) {
        return if (row?.status == Condition.RUNNING) LaundryStep.BUSY else LaundryStep.CHECK
    }
    if (!estimateChanged && row != null && !sameRun(type, row)) return LaundryStep.CHANGED
    val at = previewAt ?: return LaundryStep.WAIT
    if (now >= due - 30_000L) return LaundryStep.SKIP_PREVIEW
    if (timerStarted != null && timerStarted >= at && previewReady(now)) return LaundryStep.PREVIEW
    return LaundryStep.WAIT
}

/** null means consume. A blocked post never consumes a still-useful reminder. */
internal fun LaundryWatch.after(step: LaundryStep, sent: Boolean): LaundryWatch? = when (step) {
    LaundryStep.EXPIRE -> null
    LaundryStep.WAIT -> this
    LaundryStep.CHANGED -> copy(estimateChanged = true, previewAt = null)
    LaundryStep.SKIP_PREVIEW -> copy(previewAt = null)
    LaundryStep.PREVIEW -> if (sent) copy(previewAt = null) else this
    LaundryStep.IDLE -> if (sent) null else copy(estimateChanged = true, previewAt = null)
    LaundryStep.BUSY, LaundryStep.CHECK -> if (sent) null else copy(previewAt = null)
}

internal fun LaundryWatch.restoreTimes(now: Long): List<Pair<Boolean, Long>> = buildList {
    if (now > due + MAX_LATENESS) return@buildList
    // Past deadlines are handed to the alarm/worker, never fetched by a boot receiver.
    add(false to maxOf(now, due))
    if (previewAt != null && !estimateChanged && now < due - 30_000L) {
        add(true to maxOf(now, previewAt))
    }
}

internal fun LaundryWatch.previewCopy(confirmed: Boolean): Pair<String, String> {
    val title = when {
        !confirmed -> "结束时间预告"
        type == Appliance.WASH -> "快洗完了"
        else -> "快烘干了"
    }
    val eta = CampusLaundry.clock(due, false)
    val text = if (confirmed) "预计 $eta 结束，到点会再查一次。"
        else "原预计 $eta 结束，暂未确认当前状态。到点会再查一次。"
    return title to text
}
