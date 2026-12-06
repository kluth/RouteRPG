package app.kiloquest.car

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.HostDispatcher
import androidx.car.app.OnDoneCallback
import androidx.car.app.ScreenManager
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.serialization.Bundleable
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import app.kiloquest.AppNetwork
import app.kiloquest.NavController
import app.kiloquest.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
@SuppressLint("RestrictedApi") // Intentionally exercise the Car App Library's host-facing Binder delegates.
class CarSearchStaleCallbacksTest {
    @Test fun previouslyBuiltSearchTemplateCannotSubmitOrSelectAfterOnlineAccessIsWithdrawn() {
        assertSame(Looper.getMainLooper(), Looper.myLooper())
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("kq", Context.MODE_PRIVATE)
        val recent = "Fixture stop"
        prefs.edit().putString("recents", """[{"n":"$recent","lat":1.0,"lon":2.0}]""").commit()
        val car = LocalCarContext(app, object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        })
        val nav = NavController(app)
        val before = nav.state.value
        var onlineAllowedOnPhone = true
        val access = CarSessionAccess { onlineAllowedOnPhone }.also { it.begin() }
        // Keep the real HTTP transport disabled even if the screen guard regresses.
        AppNetwork.configure { false }
        try {
            val screen = SearchScreen(car, nav) { access.isOnline }
            val oldTemplate = screen.onGetTemplate() as SearchTemplate
            val row = oldTemplate.singleRecent()
            assertEquals(recent, row.title?.toCharSequence()?.toString())

            // Withdraw the permission before the session's asynchronous teardown is called.
            onlineAllowedOnPhone = false
            val staleReplies = HostReplies()
            requireNotNull(oldTemplate.searchCallbackDelegate)
                .sendSearchSubmitted("Fixture blocked query", staleReplies)
            // Flush main dispatches. A stale search must leave neither a busy state nor an error.
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(before, nav.state.value)
            requireNotNull(row.onClickDelegate).sendClick(staleReplies)
            assertEquals(before, nav.state.value)
            assertEquals(0, car.pops)
            assertEquals(2, staleReplies.successes)
            val restricted = screen.onGetTemplate() as MessageTemplate
            assertEquals(car.getString(R.string.device_online_car), restricted.message.toCharSequence().toString())

            access.revoke()
            onlineAllowedOnPhone = true
            val fresh = CarSessionAccess { onlineAllowedOnPhone }.also { it.begin() }
            val freshScreen = SearchScreen(car, nav) { fresh.isOnline }
            val freshTemplate = freshScreen.onGetTemplate() as SearchTemplate
            val freshReplies = HostReplies()
            requireNotNull(freshTemplate.singleRecent().onClickDelegate).sendClick(freshReplies)
            assertEquals(1, freshReplies.successes)
            assertEquals(recent, nav.state.value.destination?.name)
            assertEquals(1, car.pops)

            // Observe the completed local denial, not the transient busy flag.
            assertNotEquals(R.string.error_search, nav.state.value.error)
            requireNotNull(freshTemplate.searchCallbackDelegate)
                .sendSearchSubmitted("Fixture allowed query", freshReplies)
            assertEquals(2, freshReplies.successes)
            awaitDeniedSearch(nav)
        } finally {
            AppNetwork.configure { false }
            prefs.edit().remove("recents").commit()
        }
    }

    private fun awaitDeniedSearch(nav: NavController) {
        val main = shadowOf(Looper.getMainLooper())
        // The real IO dispatcher runs independently of the Robolectric main looper.
        val deadline = System.nanoTime() + 5_000_000_000L
        do {
            main.idle()
            val state = nav.state.value
            if (state.error == R.string.error_search) {
                assertFalse(state.busy)
                return
            }
            Thread.sleep(10)
        } while (System.nanoTime() < deadline)
        error("Allowed callback must reach the local network guard. State: busy=${nav.state.value.busy}, error=${nav.state.value.error}")
    }

    private fun SearchTemplate.singleRecent() = requireNotNull(itemList).items.single() as Row

    private class HostReplies : OnDoneCallback {
        var successes = 0
        override fun onSuccess(response: Bundleable?) { successes++ }
        override fun onFailure(response: Bundleable) = error("Host delegate failed: $response")
    }

    private class LocalCarContext(base: Context, owner: LifecycleOwner) :
        CarContext(owner.lifecycle, HostDispatcher()) {
        init { attachBaseContext(base) }
        var pops = 0
            private set
        private val screenManager = object : ScreenManager(this, owner.lifecycle) {
            override fun pop() { pops++ }
        }

        override fun <T : Any> getCarService(serviceClass: Class<T>): T {
            if (serviceClass == ScreenManager::class.java) {
                return checkNotNull(serviceClass.cast(screenManager))
            }
            return super.getCarService(serviceClass)
        }
    }
}
