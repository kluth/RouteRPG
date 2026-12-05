package app.kiloquest

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@StringRes
internal fun voiceProviderLabel(provider: VoiceProvider) = when (provider) {
    VoiceProvider.ELEVENLABS -> R.string.voice_provider_eleven
    VoiceProvider.CUSTOM -> R.string.voice_provider_custom
}

@Composable
internal fun VoiceProviderDialog(
    initial: VoiceProfiles,
    save: (VoiceProvider, String, String, String) -> VoiceSave,
    dismiss: () -> Unit,
) {
    var provider by remember { mutableStateOf(initial.selected) }
    var elevenId by remember { mutableStateOf(initial.elevenId) }
    var customUrl by remember { mutableStateOf(initial.customUrl) }
    var elevenDesc by remember { mutableStateOf(initial.elevenDescription) }
    var customDesc by remember { mutableStateOf(initial.customDescription) }
    // Never use rememberSaveable for typed secrets.
    var elevenSecret by remember { mutableStateOf("") }
    var customSecret by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<VoiceSave?>(null) }
    var catalogOpen by remember { mutableStateOf(false) }
    var manualId by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<CatalogVoice?>(null) }
    if (catalogOpen) {
        VoiceCatalogDialog(
            key = elevenSecret.trim().ifBlank { initial.elevenKey },
            onSelect = { voice ->
                elevenId = voice.id
                chosen = voice
                error = null
                catalogOpen = false
            },
            onBack = { catalogOpen = false },
        )
        return
    }
    val eleven = provider == VoiceProvider.ELEVENLABS
    val currentDescription = if (eleven) elevenDesc else customDesc
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.set_voice_server)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.selectableGroup()) {
                    VoiceProvider.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(provider == option, role = Role.RadioButton, onClick = {
                                provider = option
                                error = null
                            }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RadioButton(selected = provider == option, onClick = null)
                            Text(stringResource(voiceProviderLabel(option)))
                        }
                    }
                }
                Text(stringResource(if (eleven) R.string.voice_eleven_info else R.string.set_voice_server_info),
                    style = MaterialTheme.typography.bodySmall)
                if (eleven) {
                    TextButton(onClick = { catalogOpen = true }) { Text(stringResource(R.string.voice_choose)) }
                    if (elevenId.isNotBlank()) {
                        Text(stringResource(R.string.voice_catalog_picked, chosen?.name ?: elevenId),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { manualId = !manualId }) {
                        Text(stringResource(if (manualId) R.string.voice_catalog_hide_id else R.string.voice_catalog_manual))
                    }
                }
                if (!eleven || manualId) OutlinedTextField(
                    value = if (eleven) elevenId else customUrl,
                    onValueChange = { if (eleven) { elevenId = it.take(120); chosen = null } else customUrl = it.take(512); error = null },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(if (eleven) R.string.voice_id else R.string.set_server_url)) },
                )
                OutlinedTextField(
                    value = if (eleven) elevenSecret else customSecret,
                    onValueChange = { if (eleven) elevenSecret = it.take(2048) else customSecret = it.take(2048); error = null },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(if (eleven) R.string.voice_api_key else R.string.set_server_token)) },
                    supportingText = {
                        if (if (eleven) initial.elevenKey.isNotEmpty() else initial.customToken.isNotEmpty() &&
                            initial.customUrl.trimEnd('/') == customUrl.trim().trimEnd('/')) {
                            Text(stringResource(R.string.voice_secret_saved))
                        }
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                OutlinedTextField(
                    value = currentDescription,
                    onValueChange = { if (eleven) elevenDesc = it.take(240) else customDesc = it.take(240) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    label = { Text(stringResource(R.string.voice_description)) },
                    supportingText = { Text(stringResource(R.string.voice_description_hint)) },
                )
                error?.let {
                    Text(stringResource(if (it == VoiceSave.KEY_UNAVAILABLE) R.string.voice_key_storage_error
                        else if (eleven) R.string.voice_eleven_invalid else R.string.set_server_https),
                        color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val status = save(provider, if (eleven) elevenId else customUrl,
                    if (eleven) elevenSecret else customSecret, currentDescription)
                if (status == VoiceSave.SAVED || status == VoiceSave.RECONSENT) dismiss() else error = status
            }) { Text(stringResource(R.string.dlg_save)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.dlg_cancel)) } },
    )
}
