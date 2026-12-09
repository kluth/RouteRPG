package app.kiloquest.link

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.pm.PackageManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AssociationInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CompanionBluetoothTest {
    private val app = RuntimeEnvironment.getApplication()
    private val service = app.getSystemService(CompanionDeviceManager::class.java)!!
    private val address = "AA:BB:CC:12:34:56"

    private fun association(id: Int): AssociationInfo = AssociationInfoBuilder.newBuilder()
        .setId(id)
        .setPackageName(app.packageName)
        .setDeviceMacAddress(address)
        .build()

    @Test fun chooserReturnsMatchingLiveAssociationAndRemovalRevokesIt() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        val platform = shadowOf(service)
        val adapter = CompanionBluetooth(app)
        val sender = PendingIntent.getActivity(app, 11, Intent("test.cdm"), PendingIntent.FLAG_IMMUTABLE).intentSender
        var token: Long? = null
        adapter.begin({ id, actual ->
            assertEquals(sender, actual)
            token = id
        }, { fail("unexpected association failure") })
        platform.lastAssociationCallback.onAssociationPending(sender)
        val peer = association(5)
        platform.addAssociation(peer)
        platform.lastAssociationCallback.onAssociationCreated(peer)
        assertEquals(setOf(address), adapter.associatedAddresses())
        val data = Intent().putExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, peer)
        assertEquals(address, adapter.finish(token!!, Activity.RESULT_OK, data))
        assertTrue(adapter.remove(address.lowercase()))
        assertFalse(adapter.isAssociated(address))
        assertNull(adapter.finish(token!!, Activity.RESULT_OK, data))
    }

    @Test fun resultWithoutMatchingAssociationIsRejectedAndNoFeatureDoesNotStartScanner() {
        val pm = shadowOf(app.packageManager)
        val platform = shadowOf(service)
        pm.setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        val adapter = CompanionBluetooth(app)
        var token: Long? = null
        adapter.begin({ id, _ -> token = id }, { fail("unexpected association failure") })
        val sender = PendingIntent.getActivity(app, 12, Intent("test.cdm"), PendingIntent.FLAG_IMMUTABLE).intentSender
        platform.lastAssociationCallback.onAssociationPending(sender)
        val unrelated = association(19)
        platform.addAssociation(association(7))
        assertNull(adapter.finish(token!!, Activity.RESULT_OK, Intent().putExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, unrelated)))
        pm.setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, false)
        var failed = false
        adapter.begin({ _, _ -> fail("no picker should open") }, { failed = true })
        assertTrue(failed)
        assertTrue(adapter.associatedAddresses().isEmpty())
    }
}
