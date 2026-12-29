package com.schedule.rachelding.ui.laundry

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

internal fun android.content.SharedPreferences.appliance(): Appliance {
    val saved = getString("type", null)
    return Appliance.entries.firstOrNull { it.code == saved } ?: Appliance.WASH
}

/** Small, transport-independent projection; no machine identifiers or account data. */
internal data class LaundryCapsuleData(
    val text: String = "洗烘状态",
    val typeCode: String? = null,
    val building: String? = null,
    val tone: String = "default",
    val description: String = text,
)

internal data class CapsuleSource(
    val watches: List<LaundryWatch>,
    val stock: Map<Appliance, Stock>,
    val selected: String?,
    val preferred: Appliance,
    val confirmed: Pair<LaundryWatch, Long>? = null,
    val blocked: Set<Appliance> = emptySet(),
) {
    private fun active(now: Long): LaundryWatch? = watches.asSequence()
        .filter { now in it.savedAt..(it.due + MAX_LATENESS) }
        .minWithOrNull(compareBy<LaundryWatch> { it.estimateChanged || it.due <= now }.thenBy { it.due })

    private fun finished(now: Long) = confirmed?.takeIf { now - it.second in 0L until REFRESH_MS }?.first

    fun needsQuery(now: Long): Appliance? {
        val kind = active(now)?.type ?: selected?.takeIf { it.isNotBlank() }?.let { preferred } ?: return null
        if (kind in blocked) return null
        val at = stock[kind]?.requestedAt
        return kind.takeUnless { at != null && now - at in 0L until REFRESH_MS }
    }

    fun project(now: Long): LaundryCapsuleData {
        val current = active(now)
        val watch = current ?: finished(now)
        val kind = watch?.type ?: preferred
        val floor = watch?.building ?: selected?.takeIf { it.isNotBlank() } ?: return LaundryCapsuleData()
        val fallback = LaundryCapsuleData(typeCode = kind.code, building = floor)
        val batch = stock[kind]?.takeIf { it.fresh(now) } ?: return fallback
        val rows = batch.at(floor)
        fun label(text: String, tone: String) = LaundryCapsuleData(
            text, kind.code, floor, tone, "${watch?.name ?: floor}，${kind.label}，$text",
        )
        if (watch != null) {
            val row = rows.firstOrNull { watch.sameDevice(kind, it) } ?: return fallback
            if (row.status == Condition.IDLE && batch.requestedAt!! > watch.savedAt) {
                return label("已空闲", "idle")
            }
            if (current == null || row.status != Condition.RUNNING) return fallback
            // The clock is an estimate, never a completion signal.
            if (!watch.sameRun(kind, row)) return label("待确认", "default")
            val minutes = row.minutesLeft(now) ?: return label("待确认", "default")
            return label("剩 $minutes 分钟", if (minutes <= 5) "urgent" else "running")
        }
        if (rows.isEmpty() || rows.all { it.status == Condition.OTHER }) return fallback
        val idle = rows.count { it.status == Condition.IDLE && it.reserve != 0 }
        return if (idle == 0) label("暂无空闲", "default") else label("空闲 $idle 台", "idle")
    }
}

// Read and refresh in the main process only. Lifecycle cancellation also cancels OkHttp.
// A simultaneous provider read returns the in-memory result instead of starting a second query.
private val capsuleLoad = Mutex()

internal suspend fun laundryCapsuleSnapshot(
    context: Context, refresh: Boolean = true,
): LaundryCapsuleData = withContext(Dispatchers.IO) {
    val app = context.applicationContext
    var source = LaundryReminders.capsuleSource(app)
    val kind = source.needsQuery(System.currentTimeMillis())
    if (refresh && kind != null && capsuleLoad.tryLock()) {
        try {
            source = LaundryReminders.capsuleSource(app)
            if (source.needsQuery(System.currentTimeMillis()) == kind) {
                val data = LaundryApi().update(kind, source.stock[kind] ?: Stock())
                LaundryReminders.reconcile(app, mapOf(kind to data))
                source = LaundryReminders.capsuleSource(app)
            }
        } finally {
            capsuleLoad.unlock()
        }
    }
    source.project(System.currentTimeMillis())
}

internal fun laundryCapsuleFlow(context: Context): Flow<LaundryCapsuleData> = flow {
    emit(laundryCapsuleSnapshot(context, refresh = false))
    while (true) {
        emit(laundryCapsuleSnapshot(context))
        delay(10_000L)
    }
}.distinctUntilChanged()

internal fun openLaundryCapsule(context: Context, typeCode: String?, building: String?) {
    val intent = Intent(context, LaundryActivity::class.java)
    if (!building.isNullOrBlank() && Appliance.entries.any { it.code == typeCode }) {
        intent.putExtra("building", building).putExtra("type", typeCode)
    }
    if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

@Composable
internal fun LaundryCapsule(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val source = remember(context) { laundryCapsuleFlow(context.applicationContext) }
    val state by source.collectAsStateWithLifecycle(
        initialValue = LaundryCapsuleData(), minActiveState = Lifecycle.State.RESUMED,
    )
    val color = when (state.tone) {
        "idle" -> LifeLook.positive
        "running", "urgent" -> LifeLook.actionInk
        else -> InkDark
    }
    val fill = when (state.tone) {
        "urgent" -> color.copy(alpha = .20f)
        "default" -> SageBg
        else -> color.copy(alpha = .10f)
    }
    LifeButton(
        onClick = { openLaundryCapsule(context, state.typeCode, state.building) },
        variant = CdsButtonVariant.Secondary, height = 36.dp, fill = fill, ink = color,
        padding = PaddingValues(horizontal = 11.dp),
        modifier = modifier.semantics { contentDescription = state.description },
    ) {
        Icon(if (state.typeCode == Appliance.DRY.code) CdsIcons.Air else CdsIcons.LocalLaundryService,
            contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(5.dp))
        Text(state.text, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
    }
}
