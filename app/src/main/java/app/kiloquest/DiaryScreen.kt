package app.kiloquest

import android.content.Context
import kotlinx.coroutines.launch
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.DiaryEntry
import app.kiloquest.nav.DiaryKind
import app.kiloquest.nav.TravelDiary
import app.kiloquest.ui.ConfirmDialog
import app.kiloquest.ui.screenColumn
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal enum class DiaryDateRange(@StringRes val label: Int, private val dayCount: Int?) {
    ALL(R.string.diary_date_all, null),
    LAST_7(R.string.diary_date_last_7, 7),
    LAST_30(R.string.diary_date_last_30, 30);

    fun includes(day: Int, today: Int): Boolean =
        dayCount == null || today.toLong() - day.toLong() in 0L until dayCount.toLong()
}

internal enum class DiaryFilter(@StringRes val label: Int, private vararg val kinds: DiaryKind) {
    ALL(R.string.diary_filter_all),
    PHOTO(R.string.diary_filter_photo, DiaryKind.PHOTO),
    STORY(R.string.diary_filter_story, DiaryKind.STORY),
    QUEST(R.string.diary_filter_quest, DiaryKind.QUEST),
    STICKER(R.string.diary_filter_sticker, DiaryKind.STICKER),
    TRAVEL(R.string.diary_filter_travel, DiaryKind.TRIP_START, DiaryKind.ARRIVAL, DiaryKind.COUNTRY);

    fun groupedDays(
        entries: List<DiaryEntry>,
        query: String = "",
        newestFirst: Boolean = true,
        favoritesOnly: Boolean = false,
        dateRange: DiaryDateRange = DiaryDateRange.ALL,
        today: Int = LocalDate.now().toEpochDay().toInt(),
    ): List<Pair<Int, List<DiaryEntry>>> {
        val terms = query.searchKey().split(DiarySearchSpaces).filter(String::isNotBlank)
        val matching = entries.filter { entry ->
            dateRange.includes(entry.day, today) && (!favoritesOnly || entry.favorite) &&
                (this == ALL || entry.kindOrNull in kinds) && (terms.isEmpty() || entry.matchesSearch(terms))
        }
        val days = TravelDiary.byDay(matching)
        return if (newestFirst) days.asReversed() else days
    }
}

private val DiarySearchMarks = Regex("\\p{M}+")
private val DiarySearchSpaces = Regex("\\s+")

private fun String.searchKey(): String =
    Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(DiarySearchMarks, "").replace("ß", "ss")

private fun DiaryEntry.matchesSearch(terms: List<String>): Boolean {
    val titleKey = title.searchKey()
    // DiaryEntry.text contains private file names for photos, not a caption.
    val bodyKey = if (kindOrNull == DiaryKind.PHOTO) "" else text.searchKey()
    return terms.all { term -> term in titleKey || term in bodyKey }
}

private fun dayText(day: Int): String =
    LocalDate.ofEpochDay(day.toLong()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))

/** Eine Zeile des Tagebuchs als Text (fuer Anzeige und Teilen). */
internal fun diaryLine(ctx: Context, e: DiaryEntry): String = when (e.kindOrNull) {
    DiaryKind.TRIP_START -> ctx.getString(R.string.diary_line_trip, e.title)
    DiaryKind.ARRIVAL -> ctx.getString(R.string.diary_line_arrival, e.title, ctx.getString(R.string.unit_km, e.meters / 1000.0))
    DiaryKind.COUNTRY -> ctx.getString(R.string.diary_line_country, TravelDiary.flag(e.country), e.title)
    DiaryKind.STORY -> ctx.getString(R.string.diary_line_story, e.title)
    DiaryKind.QUEST -> ctx.getString(R.string.diary_line_quest, e.title, e.points)
    DiaryKind.STICKER -> ctx.getString(R.string.diary_line_sticker, e.title)
    DiaryKind.PHOTO -> if (e.title.isBlank()) ctx.getString(R.string.diary_line_photo) else ctx.getString(R.string.diary_line_photo_place, e.title)
    null -> e.title
}

/** Das ganze Tagebuch als Text zum Teilen, Tag fuer Tag. */
internal fun diaryShareText(ctx: Context, entries: List<DiaryEntry>): String {
    val st = TravelDiary.stats(entries)
    return buildString {
        appendLine(ctx.getString(R.string.diary_title))
        appendLine(ctx.getString(R.string.diary_stats_trip, st.days, ctx.getString(R.string.unit_km, st.meters / 1000.0), st.countries.size))
        for ((day, list) in TravelDiary.byDay(entries)) {
            appendLine()
            appendLine(dayText(day))
            list.forEach { appendLine("• " + diaryLine(ctx, it)) }
        }
    }.trim()
}

/** Reisetagebuch: Zahlen der Reise und alle Erlebnisse Tag fuer Tag; Geschichten lassen sich noch einmal anhoeren. */
@Composable
fun DiaryScreen(state: UiState, nav: NavController) {
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var deleteEntry by remember { mutableStateOf<DiaryEntry?>(null) }
    var building by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(DiaryFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var dateRange by rememberSaveable { mutableStateOf(DiaryDateRange.ALL) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BackHandler { nav.showDiary(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.screenColumn().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DiaryHeader(state.diary)
            if (state.diary.isNotEmpty()) {
                val isSearching = query.isNotBlank()
                val today = LocalDate.now().toEpochDay().toInt()
                val isDateFiltered = dateRange != DiaryDateRange.ALL
                val isFiltered = isSearching || filter != DiaryFilter.ALL || favoritesOnly || isDateFiltered
                val entriesByDay = remember(state.diary, filter, query, newestFirst, favoritesOnly, dateRange, today) {
                    filter.groupedDays(state.diary, query, newestFirst, favoritesOnly, dateRange, today)
                }
                val hasSeveralDays = remember(state.diary) {
                    val firstDay = state.diary.firstOrNull()?.day
                    firstDay != null && state.diary.any { it.day != firstDay }
                }
                DiaryFilterPanel(
                    query = query,
                    filter = filter,
                    dateRange = dateRange,
                    favoritesOnly = favoritesOnly,
                    newestFirst = newestFirst,
                    showDayOrder = hasSeveralDays,
                    onQueryChange = { query = it },
                    onFilterChange = { filter = it },
                    onDateRangeChange = { dateRange = it },
                    onFavoritesOnlyChange = { favoritesOnly = it },
                    onNewestFirstChange = { newestFirst = it },
                )
                if (entriesByDay.isEmpty()) {
                    DiaryEmptyResults(
                        isSearching = isSearching,
                        favoritesOnly = favoritesOnly,
                        isDateFiltered = isDateFiltered,
                        onShowAll = {
                            query = ""
                            filter = DiaryFilter.ALL
                            favoritesOnly = false
                            dateRange = DiaryDateRange.ALL
                        },
                    )
                } else if (isSearching) {
                    val count = entriesByDay.sumOf { it.second.size }
                    Text(
                        pluralStringResource(R.plurals.diary_search_count, count, count),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                entriesByDay.forEach { (day, list) ->
                    Text(
                        dayText(day), style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                    )
                    // Search and favorites may hide some of a day's photos. Don't offer a partial collage.
                    if (!isSearching && !favoritesOnly && list.any { it.kindOrNull == DiaryKind.PHOTO }) {
                        TextButton(onClick = { shareCollage(ctx, day, list) }) { Text(stringResource(R.string.photo_collage_share)) }
                    }
                    list.forEach { e ->
                        if (e.kindOrNull == DiaryKind.PHOTO) {
                            val photos = e.photoFiles().mapNotNull { name ->
                                remember(ctx, name) { PhotoStore.thumbnail(ctx, name, 360)?.asImageBitmap() }
                            }
                            DiaryPhotoCard(
                                diaryLine(ctx, e), photos,
                                favorite = e.favorite, onFavoriteChange = { nav.setDiaryFavorite(e.id, it) },
                                onDelete = { deleteEntry = e },
                            )
                            return@forEach
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val title = diaryLine(ctx, e)
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.bodyLarge)
                                if (e.kindOrNull == DiaryKind.STORY && e.text.isNotBlank()) {
                                    TextButton(onClick = { nav.speakDiaryEntry(e) }) { Text(stringResource(R.string.diary_listen)) }
                                }
                            }
                            DiaryFavoriteButton(title, e.favorite) { nav.setDiaryFavorite(e.id, it) }
                        }
                    }
                }
                Text(stringResource(R.string.story_source), style = MaterialTheme.typography.labelMedium)
                Button(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, diaryShareText(ctx, state.diary))
                        ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.diary_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(if (isFiltered) R.string.diary_favorite_share_all else R.string.diary_share)) }
                Button(
                    enabled = !building,
                    onClick = {
                        building = true
                        scope.launch {
                            val pdf = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { MemoryBookBuilder.build(ctx, state.diary) }.getOrNull() }
                            building = false
                            if (pdf == null) { android.widget.Toast.makeText(ctx, R.string.memory_failed, android.widget.Toast.LENGTH_LONG).show(); return@launch }
                            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", pdf)
                            val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.memory_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(when {
                        building -> R.string.memory_building
                        isFiltered -> R.string.diary_favorite_pdf_all
                        else -> R.string.memory_open
                    })) }
                OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.diary_clear)) }
            }
            OutlinedButton(onClick = { nav.showDiary(false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.kids_back)) }
        }
    }
    deleteEntry?.let { entry ->
        app.kiloquest.ui.ConfirmDialog(
            stringResource(R.string.diary_delete_one), stringResource(R.string.diary_delete_one_msg), stringResource(R.string.dlg_delete), stringResource(R.string.dlg_cancel),
            onConfirm = { nav.deleteDiaryEntry(entry) }, onDismiss = { deleteEntry = null },
        )
    }
    if (confirmClear) {
        ConfirmDialog(
            stringResource(R.string.diary_clear), stringResource(R.string.diary_clear_msg), stringResource(R.string.dlg_delete), stringResource(R.string.dlg_cancel),
            onConfirm = nav::clearDiary, onDismiss = { confirmClear = false },
        )
    }
}

/** Groups the diary controls without changing which entries or exports they affect. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiaryFilterPanel(
    query: String,
    filter: DiaryFilter,
    dateRange: DiaryDateRange,
    favoritesOnly: Boolean,
    newestFirst: Boolean,
    showDayOrder: Boolean,
    onQueryChange: (String) -> Unit,
    onFilterChange: (DiaryFilter) -> Unit,
    onDateRangeChange: (DiaryDateRange) -> Unit,
    onFavoritesOnlyChange: (Boolean) -> Unit,
    onNewestFirstChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.diary_filter_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text(stringResource(R.string.diary_search_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Keep the search field's width at large font sizes; clearing stays a separate action.
                if (query.isNotEmpty()) {
                    TextButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.align(Alignment.End),
                    ) { Text(stringResource(R.string.diary_search_clear)) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiaryFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { onFilterChange(option) },
                            label = { Text(stringResource(option.label)) },
                        )
                    }
                }
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { onFavoritesOnlyChange(!favoritesOnly) },
                    label = { Text(stringResource(R.string.diary_favorites_only)) },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DiaryFilterGroupTitle(R.string.diary_date_title)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiaryDateRange.entries.forEach { option ->
                        FilterChip(
                            selected = dateRange == option,
                            onClick = { onDateRangeChange(option) },
                            label = { Text(stringResource(option.label)) },
                        )
                    }
                }
            }
            if (showDayOrder) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DiaryFilterGroupTitle(R.string.diary_sort_title)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = newestFirst,
                            onClick = { onNewestFirstChange(true) },
                            label = { Text(stringResource(R.string.diary_sort_newest)) },
                        )
                        FilterChip(
                            selected = !newestFirst,
                            onClick = { onNewestFirstChange(false) },
                            label = { Text(stringResource(R.string.diary_sort_oldest)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiaryFilterGroupTitle(@StringRes title: Int) {
    Text(
        stringResource(title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
    )
}

/** Groups the title, locally loaded pictures and existing confirmation entry point. */
@Composable
internal fun DiaryPhotoCard(
    title: String,
    photos: List<ImageBitmap>,
    favorite: Boolean = false,
    onFavoriteChange: ((Boolean) -> Unit)? = null,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            if (photos.isNotEmpty()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth < 280.dp || photos.size == 1) 1 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        photos.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { photo ->
                                    Image(
                                        bitmap = photo,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.weight(1f).height(144.dp)
                                            .clip(MaterialTheme.shapes.medium)
                                            .background(colors.surfaceContainerHighest),
                                    )
                                }
                                if (row.size < columns) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onFavoriteChange != null) {
                    DiaryFavoriteButton(title, favorite, onFavoriteChange)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.diary_delete_one), color = colors.error)
                }
            }
        }
    }
}

@Composable
internal fun DiaryFavoriteButton(title: String, favorite: Boolean, onFavoriteChange: (Boolean) -> Unit) {
    IconToggleButton(checked = favorite, onCheckedChange = onFavoriteChange) {
        Icon(
            painterResource(if (favorite) R.drawable.ic_diary_favorite else R.drawable.ic_diary_favorite_outline),
            contentDescription = stringResource(R.string.diary_favorite_entry, title),
        )
    }
}

/** Empty results share the same reset action. */
@Composable
internal fun DiaryEmptyResults(
    isSearching: Boolean,
    favoritesOnly: Boolean = false,
    isDateFiltered: Boolean = false,
    onShowAll: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(when {
                    isSearching -> R.string.diary_search_empty_title
                    isDateFiltered -> R.string.diary_date_empty_title
                    favoritesOnly -> R.string.diary_favorite_empty_title
                    else -> R.string.diary_filter_empty_title
                }),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(when {
                    isSearching -> R.string.diary_search_empty
                    isDateFiltered -> R.string.diary_date_empty_body
                    favoritesOnly -> R.string.diary_favorite_empty_body
                    else -> R.string.diary_filter_empty
                }),
                style = MaterialTheme.typography.bodyMedium,
            )
            FilledTonalButton(onClick = onShowAll, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.diary_filter_reset))
            }
        }
    }
}

@Composable
private fun DiaryHeader(entries: List<DiaryEntry>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.diary_header_eyebrow), style = MaterialTheme.typography.labelMedium)
            Text(
                stringResource(R.string.diary_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (entries.isEmpty()) {
                Text(stringResource(R.string.diary_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                val st = remember(entries) { TravelDiary.stats(entries) }
                Text(
                    stringResource(R.string.diary_stats_trip, st.days, stringResource(R.string.unit_km, st.meters / 1000.0), st.countries.size),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (st.countries.isNotEmpty()) {
                    Text(st.countries.joinToString(" ") { TravelDiary.flag(it) }, style = MaterialTheme.typography.headlineSmall)
                }
                Text(stringResource(R.string.diary_stats_play, st.quests, st.points, st.stickers, st.stories), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Karte mit der Hoergeschichte (Kinderansicht): Suche, Text mit Lizenzhinweis oder "nichts gefunden". */
@Composable
fun StoryCardView(card: StoryCard?, nav: KidsActions) {
    if (card == null) return
    Surface(tonalElevation = 3.dp, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                card.loading -> Text(stringResource(R.string.story_loading), style = MaterialTheme.typography.bodyLarge)
                card.failed -> Text(stringResource(R.string.story_none), style = MaterialTheme.typography.bodyLarge)
                else -> {
                    Text(card.title, style = MaterialTheme.typography.titleMedium)
                    Text(card.text, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.story_source), style = MaterialTheme.typography.labelMedium)
                }
            }
            OutlinedButton(onClick = nav::dismissStory, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.story_close)) }
        }
    }
}

/** Collage(n) des Tages bauen und ueber das Teilen-Menue anbieten (bei mehreren Seiten alle zusammen). */
private fun shareCollage(ctx: Context, day: Int, entries: List<DiaryEntry>) {
    val files = CollageBuilder.build(ctx, day, entries)
    if (files.isEmpty()) return
    val uris = ArrayList(files.map { androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", it) })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.photo_collage_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
