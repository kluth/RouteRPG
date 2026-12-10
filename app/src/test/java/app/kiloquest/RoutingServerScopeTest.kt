package app.kiloquest

import android.app.Application
import android.content.Context
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoutingServerScopeTest {
    private val a = "https://alpha.invalid/nav"
    private val tokenA = "test-alpha"
    private val b = "https://beta.invalid/nav"
    private val tokenB = "test-beta"
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("private_route_scope_fixture", Context.MODE_PRIVATE)

    @Before fun arrange() {
        prefs.edit().clear().commit()
        ServerConfig.load(prefs)
        assertTrue(ServerConfig.save(prefs, a, tokenA))
    }

    @After fun reset() {
        prefs.edit().clear().commit()
        ServerConfig.load(prefs)
    }

    @Test fun changingHostWithBlankFieldNeverSendsOldTokenAndReloadStaysUncredentialed() {
        assertTrue(ServerConfig.save(prefs, b, ""))
        assertRoute(b, null)
        ServerConfig.load(prefs)
        assertRoute(b, null)
    }

    @Test fun changingBasePathOrNonDefaultPortDoesNotRetainToken() {
        assertTrue(ServerConfig.save(prefs, "$a/v2", ""))
        assertRoute("$a/v2", null)
        assertTrue(ServerConfig.save(prefs, a, tokenA))
        assertTrue(ServerConfig.save(prefs, "https://alpha.invalid:444/nav", ""))
        assertRoute("https://alpha.invalid:444/nav", null)
    }

    @Test fun sameNormalizedEndpointRetainsIntentionally() {
        assertTrue(ServerConfig.save(prefs, " HTTPS://ALPHA.invalid:443/nav/ ", ""))
        ServerConfig.load(prefs)
        assertRoute(a, tokenA)
    }

    @Test fun explicitNewTokenAndExistingRequestSnapshotAreIsolated() {
        val prior = ServerConfig.snapshot()
        assertTrue(ServerConfig.save(prefs, b, " $tokenB "))
        assertRoute(b, tokenB)
        val old = routingRequestTarget(prior, "trace_attributes")
        assertEquals("$a/trace_attributes", old.url)
        assertEquals(tokenA, old.headers["X-Api-Token"])
        ServerConfig.load(prefs)
        assertRoute(b, tokenB)
    }

    @Test fun staleEditorReturningToOriginalEndpointDoesNotRetainOtherEndpointToken() {
        val olderEditorUrl = ServerConfig.url
        assertTrue(ServerConfig.save(prefs, b, tokenB))
        assertTrue(ServerConfig.save(prefs, olderEditorUrl, ""))
        assertRoute(a, null)
        ServerConfig.load(prefs)
        assertRoute(a, null)
    }

    @Test fun unsupportedUrlFormsNeverOverwriteSettings() {
        for (invalid in listOf("http://alpha.invalid/nav", "https://user@alpha.invalid/nav",
            "$a?x=1", "$a#fragment", "https://alpha.invalid:99999/nav")) {
            assertFalse(ServerConfig.save(prefs, invalid, tokenB))
        }
        assertRoute(a, tokenA)
    }

    @Test fun legacyExplicitUrlMigratesButLegacyBlankUrlDoesNotCarryAnUnscopedToken() {
        prefs.edit().clear().putString("server_url", a).putString("server_token", tokenA).commit()
        ServerConfig.load(prefs)
        assertRoute(a, tokenA)
        prefs.edit().clear().putString("server_url", "").putString("server_token", tokenA).commit()
        ServerConfig.load(prefs)
        assertNotEquals(tokenA, ServerConfig.snapshot().token)
    }

    private fun assertRoute(base: String, token: String?) {
        val target = routingRequestTarget(ServerConfig.snapshot(), "route")
        assertEquals("$base/route", target.url)
        assertEquals(token, target.headers["X-Api-Token"])
    }
}
