package app.kiloquest

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.Observer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kiloquest.game.PlateBingoCard
import java.io.OutputStream
import java.util.Locale

internal data class PaperBingoCell(val code: String, val country: String)
internal data class PaperBingoSheet(val title: String, val instructions: String, val cells: List<PaperBingoCell>)

internal fun paperBingoSheet(context: Context, locale: Locale, card: PlateBingoCard) = PaperBingoSheet(
    context.getString(R.string.paper_bingo_title), context.getString(R.string.paper_bingo_instructions),
    card.cells.map { cell ->
        val country = Locale.Builder().setRegion(cell.iso2).build().getDisplayCountry(locale)
        PaperBingoCell(cell.code, country.ifBlank { cell.code })
    },
)

internal fun mayPreparePaperBingo(audience: DeviceAudience?, state: UiState, carConnection: Int?): Boolean =
    audience == DeviceAudience.ADULT && !state.navigating && state.speedKmh?.let { it > 0 } != true &&
        carConnection == CarConnection.CONNECTION_TYPE_NOT_CONNECTED

/** Used only from adult pre-trip screens; absence of a speed reading is not park verification. */
@Composable
internal fun PhonePaperBingoEntry(
    audience: DeviceAudience?,
    state: UiState,
    currentAudience: () -> DeviceAudience?,
    currentState: () -> UiState,
) {
    val context = LocalContext.current.applicationContext
    val connection = remember(context) { CarConnection(context).type }
    var lastConnection by remember(connection) { mutableStateOf(connection.value) }
    DisposableEffect(connection) {
        val observer = Observer<Int> { lastConnection = it }
        connection.observeForever(observer)
        onDispose { connection.removeObserver(observer) }
    }
    PaperBingoEntry(
        enabled = mayPreparePaperBingo(audience, state, lastConnection),
        allowedNow = { mayPreparePaperBingo(currentAudience(), currentState(), connection.value) },
    )
}

private fun Context.activityForPrint(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activityForPrint()
    else -> null
}

private fun launchPaperBingoPrint(context: Context, sheet: PaperBingoSheet): Boolean = runCatching {
    val activity = context.activityForPrint() ?: return false
    val manager = activity.getSystemService(PrintManager::class.java) ?: return false
    manager.print(sheet.title, PaperBingoPrintAdapter(activity, sheet), PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME).build())
    true
}.getOrDefault(false)

/** No document bytes are written until the Android print framework requests them. */
internal class PaperBingoPrintAdapter(private val context: Context, private val sheet: PaperBingoSheet) : PrintDocumentAdapter() {
    private var attributes: PrintAttributes? = null
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal,
        callback: LayoutResultCallback, extras: Bundle?) {
        if (cancel.isCanceled) { callback.onLayoutCancelled(); return }
        if (new?.mediaSize == null || new.minMargins == null) { callback.onLayoutFailed(null); return }
        val changed = attributes != new
        attributes = new
        callback.onLayoutFinished(PrintDocumentInfo.Builder("Kilo-Quest-Bingo.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build(), changed)
    }

    override fun onWrite(requested: Array<PageRange>, output: ParcelFileDescriptor, cancel: CancellationSignal,
        callback: WriteResultCallback) {
        val current = attributes
        val result = runCatching {
            ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                current != null && requested.any { it.start == 0 } &&
                    writePaperBingo(context, current, sheet, stream, cancel)
            }
        }.getOrDefault(false)
        when {
            cancel.isCanceled -> callback.onWriteCancelled()
            result -> callback.onWriteFinished(arrayOf(PageRange(0, 0)))
            else -> callback.onWriteFailed(null)
        }
    }
}

internal fun writePaperBingo(context: Context, attributes: PrintAttributes, sheet: PaperBingoSheet,
    output: OutputStream, cancel: CancellationSignal): Boolean {
    if (cancel.isCanceled) return false
    val pdf = PrintedPdfDocument(context, attributes)
    try {
        val page = pdf.startPage(0)
        try {
            val box = pdf.pageContentRect
            // The PDF canvas is clipped and positioned by the framework page content rect.
            drawPaperBingo(page.canvas, box.width(), box.height(), sheet)
        } finally {
            pdf.finishPage(page)
        }
        if (cancel.isCanceled) return false
        pdf.writeTo(output)
        return true
    } finally {
        pdf.close()
    }
}

internal fun drawPaperBingo(canvas: Canvas, width: Int, height: Int, sheet: PaperBingoSheet) {
    require(width > 0 && height > 0)
    val scale = minOf(width / 432f, height / 425f)
    canvas.save()
    canvas.translate((width - 432f * scale) / 2, (height - 425f * scale) / 2)
    canvas.scale(scale, scale)
    canvas.drawColor(Color.WHITE)
    val black = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    fun text(value: String, x: Float, y: Float, w: Int, size: Float, bold: Boolean = false) {
        black.textSize = size
        black.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, black, w)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
    text(sheet.title, 12f, 8f, 408, 22f, true)
    text(sheet.instructions, 12f, 43f, 408, 12f)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 1.2f }
    sheet.cells.forEachIndexed { index, cell ->
        val x = 12f + (index % 3) * 136f
        val y = 91f + (index / 3) * 106f
        canvas.drawRect(x, y, x + 136f, y + 106f, line)
        text(cell.code, x + 6f, y + 8f, 124, 23f, true)
        text(cell.country, x + 6f, y + 39f, 124, 12f)
        canvas.drawRect(x + 57f, y + 75f, x + 79f, y + 97f, line)
    }
    canvas.restore()
}

@Composable
internal fun PaperBingoEntry(
    enabled: Boolean,
    allowedNow: () -> Boolean,
    onPrint: ((PaperBingoSheet) -> Boolean)? = null,
) {
    var card by remember { mutableStateOf<PlateBingoCard?>(null) }
    var failed by remember { mutableStateOf(false) }
    // Once eligibility is lost, never show a previously constructed preview on return.
    if (!enabled) {
        LaunchedEffect(Unit) { card = null; failed = false }
        return
    }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    OutlinedButton(onClick = {
        if (allowedNow()) { failed = false; card = PlateBingoCard.generate(System.nanoTime()) }
    }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.paper_bingo_open)) }
    card?.let { snapshot ->
        val sheet = remember(snapshot, context, locale) { paperBingoSheet(context, locale, snapshot) }
        AlertDialog(
            onDismissRequest = { card = null },
            title = { Text(sheet.title, modifier = Modifier.semantics { heading() }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(sheet.instructions)
                    Surface(color = androidx.compose.ui.graphics.Color.White, contentColor = androidx.compose.ui.graphics.Color.Black) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            // This is a readable screen preview, not the fixed 3×3 page sent to print.
                            val columns = if (maxWidth / LocalDensity.current.fontScale < 225.dp) 1 else 3
                            Column {
                                for (row in sheet.cells.chunked(columns)) Row(Modifier.fillMaxWidth()) {
                                    row.forEach { cell ->
                                        Column(
                                            Modifier.weight(1f)
                                                .border(1.dp, androidx.compose.ui.graphics.Color.Black)
                                                .padding(4.dp)
                                                .semantics(mergeDescendants = true) {},
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(cell.code, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                            Text(cell.country, textAlign = TextAlign.Center)
                                            Spacer(Modifier.padding(top = 6.dp).size(18.dp)
                                                .border(1.dp, androidx.compose.ui.graphics.Color.Black))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (failed) Text(
                        stringResource(R.string.paper_bingo_unavailable),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
            confirmButton = { TextButton(onClick = {
                if (allowedNow()) failed = !(onPrint?.invoke(sheet) ?: launchPaperBingoPrint(context, sheet))
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.paper_bingo_print)) } },
            dismissButton = { TextButton(onClick = { card = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.paper_bingo_close))
            } },
        )
    }
}
