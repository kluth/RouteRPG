package app.kiloquest

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun DiagnosticDialog(app: KiloQuestApp, parked: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val phase by app.diagnostics.phase.collectAsState()
    var captureTravel by remember { mutableStateOf(false) }
    var attachTravel by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var recipient by remember { mutableStateOf("") } // never stored between Activity instances
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { app.diagnostics.expire() }
    if (!app.canRecordDiagnostics() || !parked) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val version = BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"
    val draft = if (phase == DiagnosticPhase.READY && preview) remember(phase,attachTravel) {
        app.diagnostics.report(version, Build.VERSION.SDK_INT, attachTravel)
    } else null
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.diag_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    DiagnosticPhase.IDLE -> {
                        Text(stringResource(R.string.diag_idle))
                        if (BuildConfig.PRIVATE_DIAGNOSTICS)
                            DiagnosticCheck(captureTravel, stringResource(R.string.diag_capture_travel)) {
                                captureTravel = it
                            }
                    }
                    DiagnosticPhase.RUNNING -> Text(stringResource(R.string.diag_recording))
                    DiagnosticPhase.READY -> {
                        Text(stringResource(R.string.diag_done))
                        if (app.diagnostics.hasTravel())
                            DiagnosticCheck(attachTravel, stringResource(R.string.diag_attach_travel)) {
                                attachTravel = it
                                error = false
                            }
                        if (!preview) TextButton(onClick = { preview = true }) { Text(stringResource(R.string.diag_preview)) }
                        if (draft != null) {
                            val lines = remember(draft) { draft.lines() }
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max=200.dp)) {
                                items(lines) { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                            OutlinedTextField(recipient,{ recipient = it; error = false },
                                label = { Text(stringResource(R.string.diag_recipient)) },singleLine=true)
                        }
                        if (error) Text(stringResource(R.string.diag_mail_error), color=MaterialTheme.colorScheme.error)
                        TextButton(onClick = {
                            app.diagnostics.publicSummary(version,Build.VERSION.SDK_INT)?.let {
                                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                                    ClipData.newPlainText(context.getString(R.string.diag_title),it))
                            }
                        }) { Text(stringResource(R.string.diag_public_copy)) }
                        TextButton(onClick = {
                            app.diagnostics.clear()
                            DiagnosticMail.clearAttachments(context)
                            onClose()
                        }) { Text(stringResource(R.string.diag_delete)) }
                    }
                }
            }
        },
        confirmButton = {
            when(phase) {
                DiagnosticPhase.IDLE -> TextButton(onClick={ app.diagnostics.begin(captureTravel) }) { Text(stringResource(R.string.diag_start)) }
                DiagnosticPhase.RUNNING -> TextButton(onClick={ app.diagnostics.end(); attachTravel = false }) { Text(stringResource(R.string.diag_stop)) }
                DiagnosticPhase.READY -> if (draft != null && DiagnosticMail.validRecipient(recipient)) TextButton(onClick={
                    val exact = app.diagnostics.report(version, Build.VERSION.SDK_INT, attachTravel)
                    val expiry = app.diagnostics.attachmentExpiryWall()
                    if(exact != null && exact == draft && expiry != null && DiagnosticMail.open(context,recipient,exact,expiry))
                        onClose()
                    else error=true
                }) { Text(stringResource(R.string.diag_send_draft)) }
            }
        },
        dismissButton={ TextButton(onClick=onClose) { Text(stringResource(R.string.dlg_close)) } },
    )
}



@Composable
private fun DiagnosticCheck(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Spacer(Modifier.width(10.dp))
        Text(label)
    }
}
