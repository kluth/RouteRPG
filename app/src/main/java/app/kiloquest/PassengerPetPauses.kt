package app.kiloquest

import android.content.Context
import android.util.AtomicFile
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.ui.KiloCard
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Personal notebook entries, not geo-linked destinations or provider evidence. */
internal data class PetPause(val id: String, val label: String, val note: String)

internal class PetPauseStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "passenger-pet-pauses.json"))

    fun load(): List<PetPause>? = try {
        val array = JSONArray(file.readFully().toString(Charsets.UTF_8))
        check(array.length() <= MAX_ENTRIES)
        List(array.length()) { i ->
            array.getJSONObject(i).let { PetPause(it.getString("id"), it.getString("label"), it.getString("note")) }
        }.also { list ->
            check(list.map { it.id }.distinct().size == list.size && list.all {
                valid(it.label, it.note) && runCatching { UUID.fromString(it.id).toString() == it.id }.getOrDefault(false)
            })
        }
    } catch (_: FileNotFoundException) {
        emptyList()
    } catch (_: Exception) {
        null
    }

    /** Refuse writes over a replaced view snapshot or unreadable local storage. */
    @Synchronized fun replace(expected: List<PetPause>, revised: List<PetPause>): Boolean {
        if (load() != expected || revised.size > MAX_ENTRIES || revised.any { !valid(it.label, it.note) } ||
            revised.map { it.id }.distinct().size != revised.size) return false
        if (expected == revised) return true
        val out = try { file.startWrite() } catch (_: Exception) { return false }
        return try {
            val encoded = JSONArray(revised.map {
                JSONObject().put("id", it.id).put("label", it.label).put("note", it.note)
            }).toString()
            out.write(encoded.toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
            true
        } catch (_: Exception) {
            file.failWrite(out)
            false
        }
    }

    companion object {
        const val MAX_ENTRIES = 12
        const val LABEL_LIMIT = 60
        const val NOTE_LIMIT = 160
        fun valid(label: String, note: String) = label.isNotBlank() && label.length <= LABEL_LIMIT && note.length <= NOTE_LIMIT
    }
}

internal fun canOpenPetPauses(state: UiState, audience: DeviceAudience): Boolean =
    audience == DeviceAudience.ADULT && state.parentScreen && !state.navigating && !state.kidsScreen && !state.remote &&
        (state.speedKmh?.let { it == 0 } != false)

@Composable
internal fun PassengerPetPauseEntry(state: UiState, nav: NavController) {
    val app = LocalContext.current.applicationContext as? KiloQuestApp ?: return
    val access by app.audience.state.collectAsState()
    if (!canOpenPetPauses(state, access.audience)) return
    PassengerPetPauseCard(
        allowedNow = { canOpenPetPauses(nav.state.value, app.audience.state.value.audience) },
    )
}

private data class PetPauseDraft(val id: String?, val label: String = "", val note: String = "")

@Composable
internal fun PassengerPetPauseCard(allowedNow: () -> Boolean) {
    val app = LocalContext.current.applicationContext
    val store = remember(app) { PetPauseStore(app) }
    var opened by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<PetPause>?>(null) }
    var draft by remember { mutableStateOf<PetPauseDraft?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var writeFailed by remember { mutableStateOf(false) }

    fun commit(expected: List<PetPause>, next: List<PetPause>): Boolean {
        if (!allowedNow()) return false
        if (!store.replace(expected, next)) {
            entries = store.load()
            draft = null
            confirmingDelete = false
            writeFailed = true
            return false
        }
        entries = next
        writeFailed = false
        return true
    }

    KiloCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.pet_pause_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (!opened) {
            Text(stringResource(R.string.pet_pause_stationary_note), style = MaterialTheme.typography.bodySmall)
            PetPauseButton(R.string.pet_pause_confirm_parked) {
                if (allowedNow()) {
                    entries = store.load()
                    opened = true
                }
            }
        } else {
            PetPauseButton(R.string.pet_pause_close) {
                opened = false; entries = null; selected = null; draft = null; confirmingDelete = false; writeFailed = false
            }
            Text(stringResource(R.string.pet_pause_privacy), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.pet_pause_unknown), style = MaterialTheme.typography.bodySmall)
            if (writeFailed) Text(stringResource(R.string.pet_pause_store_failed), color = MaterialTheme.colorScheme.error)
            val snapshot = entries
            if (snapshot == null) {
                Text(stringResource(R.string.pet_pause_unavailable))
            } else {
                val current = snapshot.firstOrNull { it.id == selected }
                if (draft == null && current == null) {
                    if (snapshot.isEmpty()) Text(stringResource(R.string.pet_pause_empty))
                    snapshot.forEach { pause ->
                        OutlinedButton(
                            onClick = {
                                if (allowedNow()) {
                                    selected = pause.id
                                    confirmingDelete = false
                                    writeFailed = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text(pause.label) }
                    }
                    if (snapshot.size < PetPauseStore.MAX_ENTRIES) PetPauseButton(R.string.pet_pause_add) {
                        if (allowedNow()) draft = PetPauseDraft(null)
                    } else Text(stringResource(R.string.pet_pause_capacity))
                } else if (draft == null && current != null) {
                    Text(current.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (current.note.isBlank()) stringResource(R.string.pet_pause_no_note)
                        else stringResource(R.string.pet_pause_own_note, current.note),
                    )
                    PetPauseButton(R.string.pet_pause_back_to_list) {
                        selected = null; confirmingDelete = false; writeFailed = false
                    }
                    if (confirmingDelete) {
                        Text(stringResource(R.string.pet_pause_delete_question, current.label))
                        PetPauseButton(R.string.pet_pause_delete_confirm) {
                            if (commit(snapshot, snapshot.filterNot { it.id == current.id })) {
                                selected = null; confirmingDelete = false
                            }
                        }
                        PetPauseButton(R.string.dlg_cancel) { confirmingDelete = false }
                    } else {
                        PetPauseButton(R.string.pet_pause_edit) {
                            if (allowedNow()) draft = PetPauseDraft(current.id, current.label, current.note)
                        }
                        PetPauseButton(R.string.pet_pause_delete) {
                            if (allowedNow()) confirmingDelete = true
                        }
                    }
                }
                draft?.let { revision ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = revision.label,
                            onValueChange = { if (it.length <= PetPauseStore.LABEL_LIMIT) draft = revision.copy(label = it) },
                            label = { Text(stringResource(R.string.pet_pause_label)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = revision.note,
                            onValueChange = { if (it.length <= PetPauseStore.NOTE_LIMIT) draft = revision.copy(note = it) },
                            label = { Text(stringResource(R.string.pet_pause_note)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PetPauseButton(R.string.pet_pause_save, PetPauseStore.valid(revision.label, revision.note)) {
                            val latest = draft ?: return@PetPauseButton
                            if (!PetPauseStore.valid(latest.label, latest.note)) return@PetPauseButton
                            val item = PetPause(latest.id ?: UUID.randomUUID().toString(), latest.label.trim(), latest.note.trim())
                            val next = if (latest.id == null) snapshot + item
                                else snapshot.map { if (it.id == latest.id) item else it }
                            if (commit(snapshot, next)) {
                                selected = item.id
                                draft = null
                            }
                        }
                        PetPauseButton(R.string.dlg_cancel) { draft = null }
                    }
                }
            }
        }
    }
}

@Composable
private fun PetPauseButton(label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(label))
    }
}
