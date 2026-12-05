package app.kiloquest.link

import android.annotation.TargetApi
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread

/**
 * Uses the system's foreground Bluetooth picker. No raw scan, location permission, service profile,
 * or background privileges. The selected device still needs the ordinary Kilo Quest protocol.
 */
internal class CompanionBluetooth(context: Context) {
    private val app = context.applicationContext
    private val manager: CompanionDeviceManager?
        get() = if (app.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
            app.getSystemService(CompanionDeviceManager::class.java)
        } else null
    private val main = Handler(Looper.getMainLooper())
    private val attempt = CompanionAttempt()

    fun associatedAddresses(): Set<String> = currentPeers()?.mapTo(linkedSetOf()) { it.address }.orEmpty()

    fun isAssociated(address: String): Boolean = companionMac(address)?.let {
        it in associatedAddresses()
    } ?: false

    @MainThread
    fun begin(onChooser: (Long, IntentSender) -> Unit, onFailure: () -> Unit) {
        val service = manager ?: return onFailure()
        val token = attempt.begin() ?: return
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().build())
            .setSingleDevice(false)
            .build()

        fun fail() {
            if (attempt.cancel(token)) onFailure()
        }

        fun chooser(sender: IntentSender) {
            if (!attempt.issueChooser(token)) return
            try {
                onChooser(token, sender)
            } catch (_: RuntimeException) {
                fail()
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                beginModern(service, request, token, ::chooser, ::fail)
            } else {
                @Suppress("DEPRECATION")
                service.associate(request, object : CompanionDeviceManager.Callback() {
                    @Deprecated("Compatibility callback for Android 8–12")
                    override fun onDeviceFound(chooserLauncher: IntentSender) = chooser(chooserLauncher)
                    override fun onFailure(error: CharSequence?) = fail()
                }, main)
            }
        } catch (_: RuntimeException) {
            fail()
        }
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private fun beginModern(
        service: CompanionDeviceManager,
        request: AssociationRequest,
        token: Long,
        chooser: (IntentSender) -> Unit,
        fail: () -> Unit,
    ) {
        service.associate(request, app.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = chooser(intentSender)
            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                associationInfo.peer()?.let { attempt.recordCreated(token, it) }
            }
            override fun onFailure(error: CharSequence?) = fail()
        })
    }

    /** Reject canceled, reused, revoked, missing, or invalid results; never infer a device. */
    @MainThread
    fun finish(attemptId: Long, resultCode: Int, data: Intent?): String? {
        if (!attempt.canFinish(attemptId)) return null
        val approved = resultCode == Activity.RESULT_OK
        val offered = if (approved && data != null) try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (data.hasExtra(CompanionDeviceManager.EXTRA_ASSOCIATION)) {
                    data.getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)?.peer()
                } else {
                    data.getParcelableExtra(CompanionDeviceManager.EXTRA_DEVICE, BluetoothDevice::class.java)?.address
                        .let(::companionMac)?.let { CompanionPeer(it) }
                }
            } else {
                @Suppress("DEPRECATION")
                data.getParcelableExtra<BluetoothDevice>(CompanionDeviceManager.EXTRA_DEVICE)?.address
                    .let(::companionMac)?.let { CompanionPeer(it) }
            }
        } catch (_: RuntimeException) {
            null
        } else null
        return attempt.finish(attemptId, approved, offered) { currentPeers().orEmpty() }
    }

    /** Local cancellation only: a late Android chooser result will be discarded, not connected. */
    @MainThread
    fun cancel() { attempt.cancel() }

    /** Remove the app's association without unbonding other apps' Bluetooth use. */
    @MainThread
    fun remove(address: String): Boolean {
        val key = companionMac(address) ?: return false
        val service = manager ?: return false
        val matching = currentPeers()?.filter { it.address == key } ?: return false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                matching.forEach { service.disassociate(it.associationId ?: return false) }
            } else {
                @Suppress("DEPRECATION")
                if (matching.isNotEmpty()) service.disassociate(key)
            }
        } catch (_: RuntimeException) {
            return false
        }
        // Failure to query Android is not proof of removal.
        return currentPeers()?.none { it.address == key } == true
    }

    private fun currentPeers(): List<CompanionPeer>? {
        val service = manager ?: return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                service.myAssociations.mapNotNull { it.peer() }
            } else {
                @Suppress("DEPRECATION")
                service.associations.mapNotNull { companionMac(it)?.let { key -> CompanionPeer(key) } }
            }
        } catch (_: RuntimeException) {
            null
        }
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private fun AssociationInfo.peer(): CompanionPeer? =
        if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && isSelfManaged) || deviceProfile != null || id <= 0) null
        else companionMac(deviceMacAddress?.toString())?.let { CompanionPeer(it, id) }
}
