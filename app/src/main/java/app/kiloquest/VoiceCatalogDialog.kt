package app.kiloquest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch

@Composable
internal fun VoiceCatalogDialog(key: String, onSelect: (CatalogVoice) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val german = LocalConfiguration.current.locales[0].language == "de"
    val usableKey = VoiceProfiles.usableSecret(key)
    var voices by remember { mutableStateOf<List<CatalogVoice>>(emptyList()) }
    var visited by remember { mutableStateOf<Set<String>>(emptySet()) }
    var next by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<CatalogError?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    fun load(page: String?) {
        if (loading || !usableKey) return
        loading = true
        error = null
        scope.launch {
            try {
                when (val r = VoiceCatalog.fetch(key, page)) {
                    is CatalogResult.Error -> error = r.reason
                    is CatalogResult.Ok -> {
                        if (page == null) visited = emptySet() else visited = visited + page
                        voices = ((if (page == null) emptyList() else voices) + r.page.voices).distinctBy { it.id }
                        next = r.page.next?.takeIf { it !in visited }
                        if (r.page.next != null && next == null) error = CatalogError.NETWORK
                        loaded = true
                    }
                }
            } finally { loading = false }
        }
    }

    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(stringResource(R.string.voice_choose)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(R.string.voice_catalog_intro), style = MaterialTheme.typography.bodyMedium)
                    if (!usableKey) Text(stringResource(R.string.voice_catalog_key_missing),
                        style = MaterialTheme.typography.bodySmall)
                    if (loading) Text(stringResource(R.string.voice_catalog_loading))
                    error?.let {
                        Text(
                            stringResource(when (it) {
                                CatalogError.KEY -> R.string.voice_catalog_key_missing
                                CatalogError.AUTH -> R.string.voice_catalog_auth
                                CatalogError.RATE -> R.string.voice_catalog_rate
                                CatalogError.NETWORK -> R.string.voice_catalog_error
                            }),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (!loaded || error != null) {
                        TextButton(onClick = { load(null) }, enabled = usableKey && !loading) {
                            Text(stringResource(R.string.voice_catalog_load))
                        }
                    }
                    if (loaded) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it.take(100) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.voice_catalog_search)) },
                        )
                    }
                }
                val matching = voices.filter { VoiceCatalog.matches(it, query) }
                if (loaded && matching.isEmpty()) item {
                    Text(stringResource(if (voices.isEmpty()) R.string.voice_catalog_empty else R.string.voice_catalog_no_match),
                        style = MaterialTheme.typography.bodySmall)
                }
                items(matching, key = { it.id }) { v ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(v.name, style = MaterialTheme.typography.titleSmall)
                        Text(VoiceCatalog.description(v, german), style = MaterialTheme.typography.bodyMedium)
                        if (v.germanVerified) Text(stringResource(R.string.voice_catalog_german),
                            style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { onSelect(v) }, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.voice_catalog_select, v.name))
                            }
                            TextButton(onClick = { expanded = if (expanded == v.id) null else v.id }) {
                                Text(stringResource(if (expanded == v.id) R.string.voice_catalog_hide_id else R.string.voice_catalog_id))
                            }
                        }
                        if (expanded == v.id) SelectionContainer { Text(v.id) }
                        HorizontalDivider(Modifier.padding(top = 4.dp))
                    }
                }
                next?.let { token ->
                    item {
                        TextButton(onClick = { load(token) }, enabled = !loading) {
                            Text(stringResource(R.string.voice_catalog_more))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.voice_catalog_back)) } },
    )
}
