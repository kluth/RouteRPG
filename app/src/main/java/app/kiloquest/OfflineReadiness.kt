package app.kiloquest

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.game.QuestKind
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.OfflinePackMeta
import app.kiloquest.nav.Route
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class OfflineEvidence(@StringRes val label: Int) {
    AVAILABLE(R.string.pack_check_available), PARTIAL(R.string.pack_check_partial),
    MISSING(R.string.pack_check_missing), UNVERIFIED(R.string.pack_check_unverified),
}

internal data class OfflineReadiness(
    val route: OfflineEvidence,
    val map: OfflineEvidence,
    val quests: OfflineEvidence,
    val stops: OfflineEvidence,
) {
    companion object {
        val missing = OfflineReadiness(OfflineEvidence.MISSING, OfflineEvidence.UNVERIFIED,
            OfflineEvidence.MISSING, OfflineEvidence.MISSING)
    }
}

/** Size estimates and itinerary metadata are not evidence of local data. */
internal suspend fun inspectOfflinePack(
    context: Context, id: String, pack: OfflinePack?,
    readMap: suspend (Route) -> OfflineEvidence,
): OfflineReadiness {
    if (pack == null || pack.id != id) return OfflineReadiness.missing
    val route = runCatching { OfflinePackCodec.route(pack) }.getOrNull()
        ?.takeIf { it.lengthMeters.isFinite() && it.lengthMeters > 0 && it.durationSeconds.isFinite() && it.durationSeconds >= 0 }
        ?: return OfflineReadiness.missing
    // "Partial" is honest for a usable geometry without saved instructions.
    val routeStatus = if (route.maneuvers.isEmpty()) OfflineEvidence.PARTIAL else OfflineEvidence.AVAILABLE
    @Suppress("DiscouragedApi") // text keys are part of the existing OfflinePack format.
    fun knownKey(key: String) = context.resources.getIdentifier(key, "string", context.packageName) != 0
    val localQuests = pack.quests.mapNotNull(PackQuests::fromPack).count { q ->
        q.triggerMeters in 0.0..route.lengthMeters && !q.textKey.endsWith("_pending") &&
            knownKey(q.textKey) && (q.kind != QuestKind.CHOICE ||
                (q.correctIndex in q.optionKeys.indices && q.optionKeys.all(::knownKey)))
    }
    val questStatus = when {
        localQuests == 0 -> OfflineEvidence.MISSING
        localQuests < pack.quests.size -> OfflineEvidence.PARTIAL
        else -> OfflineEvidence.AVAILABLE
    }
    val stopsStatus = if (OfflinePackCodec.toilets(pack).any {
            it.position.lat in -90.0..90.0 && it.position.lon in -180.0..180.0
        }) OfflineEvidence.AVAILABLE else OfflineEvidence.MISSING
    val mapStatus = try {
        readMap(route)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        OfflineEvidence.UNVERIFIED
    }
    return OfflineReadiness(routeStatus, mapStatus, questStatus, stopsStatus)
}

@Composable
internal fun SavedPackReadiness(
    pack: OfflinePackMeta,
    mapRevision: Long,
    inspect: suspend (String) -> OfflineReadiness,
) {
    val scope = rememberCoroutineScope()
    val key = remember(pack, mapRevision) { Any() }
    var result by remember(key) { mutableStateOf<OfflineReadiness?>(null) }
    var task by remember(key) { mutableStateOf<Job?>(null) }
    val running = task != null
    DisposableEffect(key) {
        // Capture cancellation on disposal without reaching into the next composition's state.
        onDispose { task?.cancel() }
    }
    TextButton(enabled = !running, modifier = Modifier.heightIn(min = 48.dp), onClick = {
        result = null
        task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                result = inspect(pack.id)
            } finally {
                task = null
            }
        }
        // Assign before starting, even for an instant local response.
        task?.start()
    }) { Text(stringResource(R.string.pack_check_button)) }
    val status = result
    if (running || status != null) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (running) {
                Text(stringResource(R.string.pack_check_running), style = MaterialTheme.typography.bodyMedium)
            } else if (status != null) {
                listOf(
                    R.string.pack_check_route to status.route,
                    R.string.pack_check_map to status.map,
                    R.string.pack_check_quests to status.quests,
                    R.string.pack_check_stops to status.stops,
                ).forEach { (row, value) ->
                    Text(stringResource(row, stringResource(value.label)), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    if (!running && status != null) {
        Text(stringResource(R.string.pack_check_scope), style = MaterialTheme.typography.bodySmall)
        if (status.route != OfflineEvidence.AVAILABLE || status.map != OfflineEvidence.AVAILABLE ||
            status.quests != OfflineEvidence.AVAILABLE || status.stops != OfflineEvidence.AVAILABLE
        ) Text(stringResource(R.string.pack_check_prepare), style = MaterialTheme.typography.bodySmall)
    }
}
