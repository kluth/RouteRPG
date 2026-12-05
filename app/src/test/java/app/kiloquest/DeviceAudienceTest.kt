package app.kiloquest

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DeviceAudienceTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("audience-test", Context.MODE_PRIVATE)

    @Before fun clear() { prefs.edit().clear().commit() }

    @Test fun unknownAndLegacyPrefsDoNotGrantAccess() {
        prefs.edit().putBoolean("real_map", true).putBoolean("online_opt_in", true).putString("audience", "invalid").commit()
        val store = DeviceAudienceStore(prefs)
        assertEquals(DeviceAudience.UNKNOWN, store.state.value.audience)
        store.enableOnline()
        assertFalse(store.allowsNetwork)
    }

    @Test fun adultChoiceDoesNotEnableNetworkUntilExplicitOptIn() {
        val store = DeviceAudienceStore(prefs)
        store.choose(DeviceAudience.ADULT)
        assertFalse(store.allowsNetwork)
        store.enableOnline()
        assertTrue(DeviceAudienceStore(prefs).allowsNetwork)
    }

    @Test fun childLinkClearsAdultOptInAndTheRoleSurvivesProcessRestart() {
        val store = DeviceAudienceStore(prefs)
        store.choose(DeviceAudience.ADULT)
        store.enableOnline()
        store.onChildLink()
        assertFalse(store.allowsNetwork)
        val reopened = DeviceAudienceStore(prefs)
        reopened.choose(DeviceAudience.ADULT)
        reopened.enableOnline()
        assertEquals(DeviceAccess(DeviceAudience.CHILD), reopened.state.value)
    }

    @Test fun directChildChoiceDoesNotAllowNavigation() {
        val store = DeviceAudienceStore(prefs)
        store.choose(DeviceAudience.CHILD)
        store.enableOnline()
        assertFalse(store.allowsNetwork)
        assertEquals(DeviceAudience.CHILD, DeviceAudienceStore(prefs).state.value.audience)
    }
    @Test fun failedChildWriteRestrictsLiveSessionButCannotAcknowledgePairing() {
        prefs.edit().putString("audience", DeviceAudience.ADULT.name).putBoolean("online_opt_in", true).commit()
        var attempts = 0
        val store = DeviceAudienceStore(prefs) { access ->
            if (++attempts == 1) false else prefs.edit().putString("audience", access.audience.name)
                .putBoolean("online_opt_in", access.onlineOptIn).commit()
        }
        assertTrue(store.allowsNetwork)
        assertFalse(store.onChildLink())
        assertFalse(store.allowsNetwork)
        assertTrue(store.onChildLink())
        assertEquals(2, attempts)
        assertEquals(DeviceAccess(DeviceAudience.CHILD), DeviceAudienceStore(prefs).state.value)
    }

}
