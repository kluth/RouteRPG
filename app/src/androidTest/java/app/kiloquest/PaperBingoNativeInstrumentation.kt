package app.kiloquest

import android.app.Activity
import android.app.Instrumentation
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import app.kiloquest.game.PlateBingoCard
import java.io.File
import java.util.Locale

/** Isolated offline Android API fixture; no print service, share target, or external storage. */
class PaperBingoNativeInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        val failure = runCatching { exercise() }.exceptionOrNull()
        if (failure == null) {
            result.putString("stream", "KQ_PAPER_BINGO_NATIVE_PDF_PASS\n")
            finish(Activity.RESULT_OK, result)
        } else {
            result.putString("stream", failure.stackTraceToString())
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun exercise() {
        val ctx = targetContext.createConfigurationContext(Configuration(targetContext.resources.configuration)
            .apply { setLocale(Locale.GERMANY) })
        val card = PlateBingoCard.generate(42L)
        val sheet = paperBingoSheet(ctx, Locale.GERMANY, card)
        check(sheet.cells.size == 9 && sheet.cells.map { it.code } == card.cells.map { it.code })
        check(sheet.cells.map { it.country }.all { it.isNotBlank() })
        for (size in listOf(PrintAttributes.MediaSize.ISO_A4, PrintAttributes.MediaSize.NA_LETTER.asLandscape())) {
            val attrs = PrintAttributes.Builder().setMediaSize(size)
                .setMinMargins(PrintAttributes.Margins(250, 250, 250, 250))
                .setResolution(PrintAttributes.Resolution("qa300", "qa", 300, 300))
                .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME).build()
            val file = File.createTempFile("kq-native-bingo", ".pdf", ctx.cacheDir)
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY)).use {
                    check(!writePaperBingo(ctx, attrs, sheet, it, CancellationSignal().apply { cancel() }))
                }
                check(file.length() == 0L)
                ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY)).use {
                    check(writePaperBingo(ctx, attrs, sheet, it, CancellationSignal()))
                }
                check(file.length() > 1_000L)
                check(file.inputStream().use { it.readNBytes(5).decodeToString() } == "%PDF-")
                val renderer = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
                try {
                    check(renderer.pageCount == 1)
                    val page = renderer.openPage(0)
                    try {
                        check(page.width in 590..800 && page.height in 600..850 || page.width > page.height)
                        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val pix = IntArray(bitmap.width * bitmap.height)
                        bitmap.getPixels(pix, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                        check(pix.count { it and 255 < 40 } > 900) { "Rendered page unexpectedly blank/scant" }
                        check(pix.all { Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it) })
                        bitmap.recycle()
                    } finally { page.close() }
                } finally { renderer.close() }
            } finally { check(file.delete()) }
        }
    }
}
