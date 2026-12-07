package app.kiloquest

import android.content.ComponentName
import android.security.NetworkSecurityPolicy
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Map04FixturePolicyTest {
    @Test fun permitsOnlyFixtureLoopbackCleartextAndKeepsActivityPrivate() {
        val policy = NetworkSecurityPolicy.getInstance()
        assertTrue(policy.isCleartextTrafficPermitted("127.0.0.1"))
        assertFalse(policy.isCleartextTrafficPermitted("192.0.2.1"))
        assertFalse(policy.isCleartextTrafficPermitted("example.invalid"))

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, Map04FixtureActivity::class.java)
        @Suppress("DEPRECATION")
        assertFalse(context.packageManager.getActivityInfo(component, 0).exported)
    }

    @Test fun debugStyleRejectsNonFixtureUrisBeforeMapInitialization() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val rejected = listOf(
            "https://example.invalid/style.json",
            "http://127.0.0.1:18404/not-style.json",
            "http://127.0.0.1:18404/style.json?unexpected=1",
        )
        for (uri in rejected) {
            assertTrue(runCatching { OfflinePackage.forDebugFixture(context, uri) }
                .exceptionOrNull() is IllegalArgumentException)
        }
    }
}
