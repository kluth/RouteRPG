package app.kiloquest

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.CancellationSignal
import android.print.PrintAttributes
import androidx.activity.ComponentActivity
import androidx.car.app.connection.CarConnection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.kiloquest.game.PlateBingoCard
import app.kiloquest.game.PlateCountries
import java.io.ByteArrayOutputStream
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "de-rDE-w390dp-h844dp-port-notnight-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperBingoTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun localPreviewMakesNoWriteAndConfirmedSystemActionReceivesSameNineCountries() {
        var printed: PaperBingoSheet? = null
        val enabled = mutableStateOf(true)
        val ctx = rule.activity
        val titles = rule.activity.getString(R.string.paper_bingo_title)
        val prefs = ctx.getSharedPreferences("kq", 0)
        prefs.edit().putLong("plate_seed", 27L).putInt("plate_points", 79)
            .putString("plate_collection", "D,N").putString("plate_marked", "1,2").commit()
        val original = prefs.all
        rule.setContent { PaperBingoEntry(enabled.value, { enabled.value }) { printed = it; true } }
        fun text(id: Int) = rule.onNodeWithText(ctx.getString(id))
        text(R.string.paper_bingo_open).performClick()
        rule.onNodeWithText(titles).assertExists()
        assertNull(printed)
        assertEquals(original, prefs.all)
        text(R.string.paper_bingo_print).performClick()
        val sent = requireNotNull(printed)
        assertEquals(9, sent.cells.size)
        assertEquals(9, sent.cells.map { it.code }.toSet().size)
        val names = PlateCountries.COMMON.associate { it.code to Locale.Builder().setRegion(it.iso2)
            .build().getDisplayCountry(Locale.GERMANY) }
        for (cell in sent.cells) {
            assertEquals(names[cell.code], cell.country)
            rule.onNodeWithText(cell.code).assertExists()
        }
        assertEquals(original, prefs.all)
        rule.runOnIdle { enabled.value = false }
        rule.onNodeWithText(titles).assertDoesNotExist()
        text(R.string.paper_bingo_open).assertDoesNotExist()
        rule.runOnIdle { enabled.value = true }
        rule.onNodeWithText(titles).assertDoesNotExist()
    }

    @Test fun adultPreTripGateRejectsRestrictionActiveGuidanceMotionAndCarConnection() {
        val disconnected = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        assertTrue(mayPreparePaperBingo(DeviceAudience.ADULT, UiState(), disconnected))
        assertFalse(mayPreparePaperBingo(DeviceAudience.CHILD, UiState(), disconnected))
        assertFalse(mayPreparePaperBingo(DeviceAudience.UNKNOWN, UiState(), disconnected))
        assertFalse(mayPreparePaperBingo(DeviceAudience.ADULT, UiState(navigating = true), disconnected))
        assertFalse(mayPreparePaperBingo(DeviceAudience.ADULT, UiState(speedKmh = 1), disconnected))
        assertFalse(mayPreparePaperBingo(DeviceAudience.ADULT, UiState(), null))
        assertFalse(mayPreparePaperBingo(DeviceAudience.ADULT, UiState(), CarConnection.CONNECTION_TYPE_PROJECTION))
        assertFalse(mayPreparePaperBingo(DeviceAudience.ADULT, UiState(), CarConnection.CONNECTION_TYPE_NATIVE))
    }

    @Test fun nativeGrayscalePageUsesBlankWhiteSquaresTwoAspectRatios() {
        val sheet = paperBingoSheet(rule.activity, Locale.GERMANY, PlateBingoCard.generate(42))
        for ((w,h) in listOf(432 to 425, 842 to 595)) {
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            drawPaperBingo(Canvas(bitmap),w,h,sheet)
            val pixels = IntArray(w*h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
            assertTrue(pixels.all { it ushr 24 == 255 && (it shr 16 and 255) == (it shr 8 and 255) &&
                (it shr 8 and 255) == (it and 255) })
            assertTrue(pixels.any { it and 255 < 30 })
            val scale = minOf(w/432f,h/425f)
            val dx = (w - 432f*scale)/2
            val dy = (h - 425f*scale)/2
            fun blackNear(x: Float,y: Float) = (0..2).any { off ->
                (bitmap.getPixel((dx+x*scale).toInt() + off - 1,(dy+y*scale).toInt()) and 255) < 150
            }
            for (row in 0..2) for (col in 0..2) {
                val x = 69f+136f*col
                val y = 176f+106f*row
                assertTrue(blackNear(x,y))
                assertEquals(255,bitmap.getPixel((dx+(x+11f)*scale).toInt(),(dy+y*scale).toInt()) and 255)
            }
        }
    }

    @Test fun cancelledPrintWriterWritesNoBytes() {
        val sheet = paperBingoSheet(rule.activity, Locale.GERMANY, PlateBingoCard.generate(42))
        val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setResolution(PrintAttributes.Resolution("qa","QA",300,300))
            .setMinMargins(PrintAttributes.Margins(250,250,250,250)).build()
        val cancelled = CancellationSignal().apply { cancel() }
        val sink = ByteArrayOutputStream()
        assertFalse(writePaperBingo(rule.activity,attrs,sheet,sink,cancelled))
        assertEquals(0, sink.size())
    }
}
