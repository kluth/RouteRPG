package app.kiloquest.link

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothManager
import android.companion.CompanionDeviceManager
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBluetoothSocket
import org.robolectric.shadows.ShadowCompanionDeviceManager
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BtClientAgeTransportTest {
    @Test fun matchingSnapshotWritesExactlyOneAgeAfterUnknownHello() {
        val result = runClient(revokeOnAgeRead = false)
        assertEquals(listOf(2L), result.ageReadSequences)
        assertEquals(listOf(ClientMsg.Hello(NAME, "UNKNOWN"), ClientMsg.Age("PRO")), result.outbound)
    }

    @Test fun associationRevokedDuringAgeReadSuppressesTheWrite() {
        val result = runClient(revokeOnAgeRead = true)
        assertEquals(listOf(2L), result.ageReadSequences)
        assertEquals(listOf(ClientMsg.Hello(NAME, "UNKNOWN")), result.outbound)
    }

    private fun runClient(revokeOnAgeRead: Boolean): Result {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        val cdm = requireNotNull(app.getSystemService(CompanionDeviceManager::class.java))
        Shadow.extract<ShadowCompanionDeviceManager>(cdm).addAssociation(ADDRESS)
        val associationId = cdm.myAssociations.single().id
        val adapter = requireNotNull(app.getSystemService(BluetoothManager::class.java).adapter)
        // The Robolectric device shadow reuses the socket returned for createRfcommSocketToServiceRecord.
        val socket = adapter.getRemoteDevice(ADDRESS).createRfcommSocketToServiceRecord(LINK_UUID)
        val transport = Shadow.extract<ShadowBluetoothSocket>(socket)
        val frames = listOf(
            HostMsg.Welcome(Role.KID, 1),
            HostMsg.SnapshotMsg(Snapshot(seq = 1, yourPlayer = 0)),
            HostMsg.SnapshotMsg(Snapshot(seq = 2, yourPlayer = 1)),
            HostMsg.SnapshotMsg(Snapshot(seq = 3, yourPlayer = 1)),
            HostMsg.Bye,
        ).joinToString("") { Wire.encode(it) }.toByteArray(Charsets.UTF_8)
        check(frames.size <= 1024) { "Fixture must fit in the shadow's pipe buffer" }
        val sequences = mutableListOf<Long>()
        val scope = CoroutineScope(SupervisorJob())
        lateinit var client: BtClient
        client = BtClient(app, scope, { true }, { true }) {
            sequences += requireNotNull(client.state.value.snapshot).seq
            if (revokeOnAgeRead) cdm.disassociate(associationId)
            "PRO"
        }
        try {
            // Queue the complete packet before connect; no inter-frame timing sleeps.
            transport.inputStreamFeeder.write(frames)
            transport.inputStreamFeeder.close()
            client.connect(ADDRESS, NAME)
            val terminal = if (revokeOnAgeRead) ClientStatus.REFUSED else ClientStatus.IDLE
            runBlocking { withTimeout(5_000) { client.state.first { it.status == terminal } } }
            val captured = transport.outputStreamSink.let { it.readNBytes(it.available()) }
                .toString(Charsets.UTF_8).lineSequence().filter { it.isNotEmpty() }
                .map { requireNotNull(Wire.decodeClient(it)) { "Invalid outbound frame" } }.toList()
            return Result(sequences.toList(), captured)
        } finally {
            client.disconnect()
            scope.cancel()
            transport.outputStreamSink.close()
        }
    }

    private data class Result(val ageReadSequences: List<Long>, val outbound: List<ClientMsg>)

    private companion object {
        const val ADDRESS = "02:00:00:00:00:01"
        const val NAME = "Fixture"
    }
}
