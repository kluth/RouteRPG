package app.kiloquest.link

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.R

internal val ClientState.canSendPauseWish get() =
    status == ClientStatus.CONNECTED && role == Role.COPILOT && pauseReceipt &&
        snapshot?.navigating == true && snapshot.toilet == null

/** Existing paired passenger screen only; no driver action, sound or vibration. */
@Composable
internal fun PassengerPauseWish(connection: ClientState, onRequest: () -> Unit) {
    if (connection.role != Role.COPILOT) return
    if (connection.canSendPauseWish) {
        OutlinedButton(onClick = onRequest, enabled = connection.pauseDelivery != PauseDelivery.WAITING,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.pause_wish))
        }
    } else if (connection.status == ClientStatus.CONNECTED &&
        connection.snapshot?.navigating == true && connection.snapshot.toilet == null && !connection.pauseReceipt) {
        Text(stringResource(R.string.pause_wish_update), style = MaterialTheme.typography.bodyMedium)
    }
    PauseDeliveryText(connection.pauseDelivery)
}

@Composable
internal fun PauseDeliveryText(delivery: PauseDelivery) {
    val label = when (delivery) {
        PauseDelivery.IDLE -> return
        PauseDelivery.WAITING -> R.string.pause_wish_waiting
        PauseDelivery.RECEIVED -> R.string.pause_wish_received
        PauseDelivery.UNCONFIRMED -> R.string.pause_wish_unconfirmed
        PauseDelivery.UNAVAILABLE -> R.string.pause_wish_unavailable
    }
    Text(stringResource(label), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium)
}

/** Passive main-device inbox, on the Link hosting/settings surface only. */
@Composable
internal fun PassengerPauseInboxNotice() {
    Text(stringResource(R.string.pause_wish_inbox), style = MaterialTheme.typography.bodyMedium)
}
