package app.kiloquest

import android.net.Uri
import app.kiloquest.nav.LatLon
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=android.app.Application::class)
class DiagnosticSessionTest {
    private var allowed = true
    private var elapsed = 1234L
    private var wall = 4_000L
    private val d = DiagnosticSession({allowed},{elapsed},{wall},eventLimit=2,positionLimit=2,travelAvailable={true})

    @Test fun nonPrivateOrChildCannotStartOrExport() {
        allowed=false
        assertFalse(d.begin(true))
        assertNull(d.report("debug",34,true))
        allowed=true
        assertTrue(d.begin(true))
        d.end()
        allowed=false
        assertNull(d.report("debug",34,true))
    }
    @Test fun privacyDefaultAndPublicSummaryAreSeparate() {
        val p=LatLon(1.0,2.0); val q=LatLon(3.0,4.0)
        assertTrue(d.begin(false))
        d.route(p,q,"PRIVATE_DESTINATION",listOf(p,q))
        d.gps(true, 1.0,2.0)
        d.end()
        assertFalse(d.hasTravel())
        assertFalse(JSONObject(d.report("debug",34,true)!!).has("private_travel"))
        d.clear()
        assertTrue(d.begin(true))
        d.route(p,q,"PRIVATE_DESTINATION",listOf(p,q))
        d.gps(true,1.0,2.0)
        d.end()
        val summary=d.publicSummary("debug",34)!!
        assertFalse(summary.contains("PRIVATE_DESTINATION"))
        assertFalse(JSONObject(summary).has("private_travel"))
        val doc=JSONObject(d.report("debug",34,true)!!).getJSONObject("private_travel")
        assertEquals(1,doc.getJSONArray("track").length())
        val route=doc.getJSONArray("route_previews").getJSONObject(0)
        assertEquals("PRIVATE_DESTINATION",route.getString("destination_label"))
        assertEquals(3.0,route.getJSONArray("destination").getDouble(0),0.0)
        assertEquals(2,route.getJSONArray("geometry").length())
    }
    @Test fun ringLimitsAndNeverExportsWhileRunning() {
        assertTrue(d.begin(true))
        d.record(DiagnosticEvent.ROUTE_REQUEST)
        d.gps(true,1.0,1.0)
        elapsed+=10
        d.gps(true,2.0,2.0)
        d.gps(false,Double.NaN,3.0)
        elapsed+=20
        d.gps(true,3.0,3.0)
        assertNull(d.report("debug",34,true))
        d.end()
        val report=JSONObject(d.report("debug",34,true)!!)
        assertEquals(2,report.getJSONArray("events").length())
        assertEquals(2,report.getInt("discarded_events"))
        val privatePart=report.getJSONObject("private_travel")
        assertEquals(1,privatePart.getInt("discarded_positions"))
        assertEquals(2,privatePart.getJSONArray("track").getJSONArray(0).getDouble(1).toInt())
    }
    @Test fun retentionAndFreshSession() {
        d.begin(true); d.gps(true,1.0,1.0); d.end()
        assertTrue(d.hasTravel())
        elapsed+=24L*60*60_000
        assertNull(d.report("debug",34,true))
        assertTrue(d.begin(false))
        d.end()
        assertFalse(d.hasTravel())
        d.clear()
        assertNull(d.publicSummary("debug",34))
    }
    @Test fun corePolicyDoesNotCollectTravelEvenWhenCallersTryToEnableIt() {
        val c = DiagnosticSession({true},{elapsed},{wall},travelAvailable={false})
        assertTrue(c.begin(true))
        val p=LatLon(1.0,2.0); val q=LatLon(3.0,4.0)
        c.gps(true, 1.0,2.0)
        c.route(p,q,"PRIVATE_DESTINATION",listOf(p,q),listOf(p))
        c.end()
        assertFalse(c.hasTravel())
        val raw=c.report("core",34,true)!!
        assertFalse(raw.contains("PRIVATE_DESTINATION"))
        assertFalse(JSONObject(raw).has("private_travel"))
        assertEquals("GPS_QUALIFIED_FOR_REPORT",
            JSONObject(raw).getJSONArray("events").getJSONObject(0).getString("event"))
        assertEquals(c.publicSummary("core",34),raw)
    }

    @Test fun generalLoggingRequiresActiveSessionAndDoesNotUseExceptionMessages() {
        val logcat = mutableListOf<DiagnosticEvent>()
        val c = DiagnosticSession({allowed},{elapsed},{wall},debugObserver={ logcat += it })
        c.record(DiagnosticEvent.HTTP_OK)
        assertTrue(logcat.isEmpty())
        c.begin(false)
        val hidden = "PRIVATE_PAYLOAD_OR_ADDRESS"
        c.record(DiagnosticHooks.forIo(java.net.SocketTimeoutException(hidden)))
        c.record(DiagnosticHooks.forIo(java.net.UnknownHostException(hidden)))
        c.record(DiagnosticHooks.forIo(javax.net.ssl.SSLException(hidden)))
        c.record(DiagnosticHooks.forResponse(502))
        c.end()
        c.record(DiagnosticEvent.APP_BACKGROUND)
        assertEquals(listOf(DiagnosticEvent.NETWORK_TIMEOUT, DiagnosticEvent.NETWORK_DNS,
            DiagnosticEvent.NETWORK_TLS, DiagnosticEvent.HTTP_SERVER_ERROR),logcat)
        assertFalse(c.publicSummary("core",34)!!.contains(hidden))
    }

    @Test fun emailIntentHasOnlyChosenPackageRecipientAndReadGrant() {
        val uri=Uri.parse("content://app.kiloquest.diagnosticfile/shared/example.json")
        val i=DiagnosticMail.emailIntent("tester@example.com","subject","body",uri,"test.mail.app")
        assertEquals("test.mail.app",i.getPackage())
        assertArrayEquals(arrayOf("tester@example.com"),i.getStringArrayExtra(android.content.Intent.EXTRA_EMAIL))
        assertEquals(uri,i.clipData!!.getItemAt(0).uri)
        assertEquals(0,i.flags and android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertFalse(DiagnosticMail.validRecipient("tester@example.com\nsecond@example.com"))
        assertFalse(DiagnosticMail.validFileName("123_id.json",123))
        assertTrue(DiagnosticMail.validFileName("124_id.json",123))
    }
}

