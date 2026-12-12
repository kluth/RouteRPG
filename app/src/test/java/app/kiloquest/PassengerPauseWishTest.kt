package app.kiloquest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.kiloquest.link.*
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class PassengerPauseWishTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))

    @Test fun remoteByePreservesOnlyUnconfirmedStatusForPendingPassenger() {
        val active = ClientState(status = ClientStatus.CONNECTED, role = Role.COPILOT,
            snapshot = Snapshot(seq = 7, navigating = true), hostName = "synthetic",
            pauseReceipt = true, pauseDelivery = PauseDelivery.WAITING)
        org.junit.Assert.assertEquals(
            ClientState(role = Role.COPILOT, pauseDelivery = PauseDelivery.UNCONFIRMED), active.afterRemoteBye()
        )
        org.junit.Assert.assertEquals(ClientState(), active.copy(role = Role.KID).afterRemoteBye())
        org.junit.Assert.assertEquals(ClientState(), active.copy(pauseDelivery = PauseDelivery.RECEIVED).afterRemoteBye())
    }

    @Test fun residentPassengerControlGatesLegacyRoleAndShowsCorrespondingFakeWireReceipt() {
        val passenger = ClientState(status = ClientStatus.CONNECTED, role = Role.COPILOT,
            snapshot = Snapshot(seq = 1, navigating = true))
        val state = mutableStateOf(passenger)
        val count = mutableStateOf(0)
        val id = "3b61b1a7-6ed0-4889-8687-12a4b3131cd2"
        val peer = Any()
        val attempt = PauseAttempt(peer, id, 1)
        val inbox = PauseInbox<Any>()
        var written: ClientMsg.PauseWish? = null
        rule.setContent {
            KiloQuestTheme(dark = false) {
                Column {
                    PassengerPauseWish(state.value) {
                        written = Wire.decodeClient(Wire.encode(ClientMsg.PauseWish(id))) as ClientMsg.PauseWish
                        state.value = state.value.copy(pauseDelivery = PauseDelivery.WAITING)
                    }
                    if (count.value > 0) PassengerPauseInboxNotice()
                }
            }
        }
        text(R.string.pause_wish_update).assertIsDisplayed()
        text(R.string.pause_wish).assertDoesNotExist()
        rule.runOnIdle { state.value = passenger.copy(role = Role.KID, pauseReceipt = true) }
        text(R.string.pause_wish).assertDoesNotExist()
        rule.runOnIdle { state.value = passenger.copy(pauseReceipt = true, snapshot = Snapshot(seq = 2)) }
        text(R.string.pause_wish).assertDoesNotExist()
        rule.runOnIdle { state.value = passenger.copy(pauseReceipt = true) }
        text(R.string.pause_wish).performClick()
        text(R.string.pause_wish).assertIsNotEnabled()
        text(R.string.pause_wish_waiting).assertIsDisplayed()
        text(R.string.pause_wish_received).assertDoesNotExist()
        text(R.string.pause_wish_inbox).assertDoesNotExist()
        rule.runOnIdle {
            val receipt = requireNotNull(inbox.receive(peer, peer, Role.COPILOT, true, requireNotNull(written)))
            count.value = inbox.count
            val msg = Wire.decodeHost(Wire.encode(receipt)) as HostMsg.PauseReceipt
            state.value = state.value.copy(pauseDelivery = requireNotNull(attempt.receipt(peer, msg, 2)))
        }
        text(R.string.pause_wish_received).assertIsDisplayed()
        text(R.string.pause_wish_inbox).assertIsDisplayed()
        rule.runOnIdle {
            inbox.forget(peer)
            count.value = inbox.count
            state.value = state.value.copy(pauseDelivery = PauseDelivery.WAITING)
                .withoutLiveChildData(ClientStatus.LOST)
        }
        text(R.string.pause_wish_unconfirmed).assertIsDisplayed()
        text(R.string.pause_wish).assertDoesNotExist()
        text(R.string.pause_wish_inbox).assertDoesNotExist()
    }
}
