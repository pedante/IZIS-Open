package cn.izis.izisbridge

import androidx.appcompat.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import androidx.appcompat.widget.SwitchCompat
import android.widget.TextView
import android.widget.ScrollView
import android.widget.Toast
import androidx.core.view.doOnPreDraw
import androidx.core.widget.doAfterTextChanged
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal class StudyUi(private val activity: MainActivity) {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val sources by lazy { StudySources(activity) }
    private var service: TrainingService? = null
    private var analyzer: StudyAnalysis? = null
    private var entry: LibraryGame? = null
    var review: StudyReview? = null
        private set
    private var search = ""
    private var filter = "My Games"
    private var sourceFilter: LibrarySource? = null
    private var sizeFilter: Int? = null
    private var yearFilter: String? = null
    private var playerFilter = ""
    private var eventFilter = ""
    private var cwiCollection: CwiCollection? = null
    private var indexedPage = 0
    private var pendingSearch: Runnable? = null
    private var searchSignal: android.os.CancellationSignal? = null

    fun retireSearch() {
        pendingSearch?.let(handler::removeCallbacks)
        pendingSearch = null
        searchSignal?.cancel()
        searchSignal = null
    }
    private var cwiCatalog: List<CwiCollection>? = null
    private var sort = "Newest first"
    private var flag = "Any content"
    private var importSource = LibrarySource.SGF
    private var importMine = false
    private var archiveImport = false
    private var pendingDocument: Pair<Uri, Pair<LibrarySource, Boolean>>? = null
    private var sourceStatus = ""
    private var sourceBusy = false
    private var nextOgsPage: Int? = null
    private var jobMessage = ""
    private var josekiBusy = false
    private var josekiToken = 0
    private var evals = mutableMapOf<StudyNode, StudyEvaluation>()
    private var fullReview: List<StudyNode>? = null
    private var board: GoBoardView? = null
    private var reviewControls: LinearLayout? = null
    private var reviewTitle: TextView? = null
    private var noteButton: Button? = null
    private var aiButton: Button? = null
    private var reviewMenu: Button? = null
    private var reviewPlayers = emptyList<LinearLayout>()
    private var positionLabel = ""
    private var route: TextView? = null
    private var lightPage: Button? = null
    private var guidance: TextView? = null
    private var notesPreview: TextView? = null
    private var verify: View? = null
    private var showCorrections: View? = null
    private var engine = StudyEngine.LOCAL
    private var takeover: Takeover? = null
        set(value) {
            field = value
            review?.playingAgainstAi = value != null
        }
    val screenTitle get() = if (takeover == null) activity.getString(R.string.review) else activity.getString(R.string.match)
    private data class Takeover(val side: Int, val engine: StudyEngine, val origin: StudyNode, val rank: String? = null,
                                var settingUp: Boolean = true, var failure: String? = null, var speed: OpponentSpeed? = null)

    fun render(current: TrainingService) {
        if (service !== current) {
            analyzer?.close()
            service = current
            analyzer = StudyAnalysis(handler, current, activity)
            pendingDocument?.let { (uri, kind) -> pendingDocument = null; importDocument(uri, kind.first, kind.second) }
        }
        board = null
        reviewControls = null
        guidance = null
        notesPreview = null
        verify = null
        showCorrections = null
        when (activity.page) {
            "Library", "Games" -> library(current)
            "Library sources" -> sourceSettings(current)
            "Historical Sources" -> historicalSources(current)
            "Game details" -> details(current)
            "Study" -> study(current)
            "Review" -> reviewPage(current)
        }
    }

    private fun heading(title: String, parent: LinearLayout = activity.body) = activity.text(title, parent).apply {
        textSize = 19f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(activity.palette.jade)
    }
    private fun notify(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    private fun failure(problem: Throwable) = notify(problem.message?.take(220) ?: activity.getString(R.string.request_failed))
    internal fun <T> background(work: () -> T, finish: (Result<T>) -> Unit) {
        io.execute {
            val result = runCatching(work)
            handler.post { if (!activity.isDestroyed) finish(result) }
        }
    }
    private fun choose(title: String, values: List<String>, action: (Int) -> Unit) {
        if (values.isEmpty()) return
        AlertDialog.Builder(activity).setTitle(title).setItems(values.toTypedArray()) { _, index ->
            activity.safe { action(index) }
        }.setNegativeButton(activity.getString(R.string.close), null).show()
    }

    fun collectionTitle(name: String) = activity.getString(when (name) {
        "My Games" -> R.string.my_games
        "Historical" -> R.string.historical
        "Favorites" -> R.string.favorites
        "Unfinished" -> R.string.unfinished
        else -> R.string.all_games
    })

    fun openCollection(name: String) {
        clearLibraryFilters()
        filter = name
        search = ""
        activity.go("Library")
    }

    private val layouts = listOf("Compact list", "Thumbnails", "Grid")
    private val layout get() = activity.uiPrefs.getString("libraryLayout", "Thumbnails")

    fun layoutSelector(bar: LinearLayout) {
        val labels = listOf(R.string.compact_list, R.string.thumbnails, R.string.grid).map(activity::getString)
        val label = labels.getOrElse(layouts.indexOf(layout)) { labels[1] }
        activity.toolbarButton(bar, "$label  ▾", 126) {
            choose(activity.getString(R.string.library_layout), labels) { index ->
                activity.uiPrefs.edit().putString("libraryLayout", layouts[index]).apply()
                activity.go("Library")
            }
        }.contentDescription = activity.getString(R.string.library_layout_detail, label)
    }

    private fun libraryCards(s: TrainingService, list: LinearLayout, groups: List<List<LibraryGame>>,
                             signal: android.os.CancellationSignal) {
        val grid = layout == "Grid"
        val columns = if (grid) (activity.resources.configuration.screenWidthDp / 200).coerceAtLeast(2) else 1
        val gap = activity.dp(6)
        val pending = linkedMapOf<View, LibraryGame>()
        for (line in groups.chunked(columns)) {
            val row = activity.row(list).apply {
                gravity = Gravity.TOP
                weightSum = columns.toFloat()
                setPadding(0, 0, 0, gap)
            }
            for (versions in line) {
                val record = versions.first()
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = activity.cardBackground()
                    setPadding(gap, gap, gap, gap)
                    isFocusable = true
                    setOnClickListener {
                        if (versions.size == 1) openDetails(record)
                        else choose(activity.getString(R.string.source_versions), versions.map {
                            "${it.title}\n${origin(it)} · ${recordTags(it)}" + if (it.favorite) activity.getString(R.string.favorite) else ""
                        }) { openDetails(versions[it]) }
                    }
                }
                row.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    if (row.childCount > 0) marginStart = gap
                })
                val body = if (grid) card else activity.row(card)
                if (layout != "Compact list") {
                    val side = if (grid) -1 else activity.dp(88)
                    val board = object : View(activity) {
                        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                            val width = MeasureSpec.getSize(widthMeasureSpec)
                            setMeasuredDimension(width, width)
                        }
                    }
                    board.setBackgroundColor(activity.palette.border)
                    if (record.offline) pending[board] = record
                    body.addView(board, LinearLayout.LayoutParams(side, -2).apply { if (!grid) marginEnd = gap })
                }
                val info = if (grid) card else LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    body.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
                }
                activity.text(record.title, info).apply {
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 15f
                    maxLines = if (grid) 3 else 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, if (grid) gap else 0, 0, 0)
                }
                val stats = listOfNotNull(
                    record.size.takeIf { it > 0 }?.let { "$it×$it" },
                    record.moveCount.takeIf { it >= 0 }?.let { activity.getString(R.string.moves, it) }, record.outcome(activity))
                val date = record.date.takeUnless { it.equals("none", true) || it == "?" }.orEmpty()
                val source = listOf(date, sourceName(record), if (!record.offline) activity.getString(R.string.online) else "",
                    if (versions.size > 1) activity.getString(R.string.source_versions_detail, versions.size) else "",
                    if (versions.size > 1 && versions.any { it.favorite }) "★" else "",
                    if (record.comments) activity.getString(R.string.comments) else "", when (record.analysis) {
                        "Complete AI" -> activity.getString(R.string.complete_ai)
                        "Partial AI" -> activity.getString(R.string.partial_ai)
                        else -> record.analysis
                    })
                val footer = if (grid) activity.row(info) else info
                activity.text(stats.joinToString(" · ") + "\n" + source.filter(String::isNotBlank).joinToString(" · "), footer).apply {
                    textSize = 13f
                    setTextColor(activity.palette.muted)
                    setPadding(0, activity.dp(2), 0, 0)
                    if (grid) layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                if (versions.size == 1) {
                    activity.rowButton(if (grid) footer else body, if (record.favorite) "★" else "☆",
                        size = 22f, selected = record.favorite) {
                        materialize(record) { loaded ->
                            s.library.update(loaded, "favorite", !record.favorite)
                            activity.go("Library")
                        }
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(activity.dp(48), activity.dp(48))
                        contentDescription = if (record.favorite) activity.getString(R.string.remove_from_favorites, record.title) else activity.getString(R.string.favorite_detail, record.title)
                    }
                }
                if (record.resumable) {
                    activity.rowButton(activity.row(card), activity.getString(R.string.continue_game_detail), selected = true) {
                        activity.continueGame(s, requireNotNull(record.legacy))
                    }
                }
            }
        }
        if (pending.isEmpty()) return
        // ScrollView may draw its entire page. Replay one visible record at a time, even during flings.
        val renderer = GoBoardView(activity)
        val visible = android.graphics.Rect()
        var loading = false
        fun loadVisible() {
            if (loading || signal.isCanceled) return
            val (view, record) = pending.entries.firstOrNull { it.key.getLocalVisibleRect(visible) } ?: return
            pending.remove(view)
            loading = true
            background({ if (signal.isCanceled) null else s.library.preview(record) }) { result ->
                if (signal.isCanceled) return@background
                result.getOrNull()?.let { board ->
                    val side = view.width.coerceIn(1, 320)
                    renderer.layout(0, 0, side, side)
                    renderer.size = kotlin.math.sqrt(board.size.toDouble()).toInt()
                    renderer.expected = board
                    val image = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                    renderer.draw(Canvas(image))
                    view.background = android.graphics.drawable.BitmapDrawable(activity.resources, image)
                }
                loading = false
                loadVisible()
            }
        }
        (activity.body.parent as ScrollView).setOnScrollChangeListener { _, _, _, _, _ -> loadVisible() }
        list.doOnPreDraw { loadVisible() }
    }

    private fun library(s: TrainingService) {
        activity.row().also { bar ->
            for (name in listOf("My Games", "Favorites", "Historical", "All Games"))
                activity.rowButton(bar, collectionTitle(name), selected = filter == name) {
                    filter = name
                    cwiCollection = null
                    indexedPage = 0
                    activity.go("Library")
                }
        }
        val input = activity.field(activity.getString(R.string.search_games), activity.body, value = search)
        input.isSingleLine = true
        activity.row().also { bar ->
            activity.rowButton(bar, activity.getString(R.string.unfinished), selected = filter == "Unfinished") { openCollection("Unfinished") }
            activity.rowButton(bar, activity.getString(R.string.filters)) { filters() }
            activity.rowButton(bar, activity.getString(R.string.sources)) { activity.go(if (filter == "Historical") "Historical Sources" else "Library sources") }
        }
        cwiCollection?.let { scope ->
            activity.button("CWI · ${scope.title}  ×") { cwiCollection = null; indexedPage = 0; activity.go("Library") }
        }
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        activity.body.addView(list)
        var records: List<LibraryGame>? = null
        var readErrors = 0
        fun results() {
            retireSearch()
            val signal = android.os.CancellationSignal()
            searchSignal = signal
            val editedAt = android.os.SystemClock.elapsedRealtime()
            fun current() = searchSignal === signal && list.parent === activity.body
            list.removeAllViews()
            val status = activity.text(activity.getString(R.string.searching_collection), list)
            val progress = object : Runnable {
                override fun run() {
                    if (!current()) return
                    status.text = if (s.library.historical.upgrading)
                        activity.getString(R.string.updating_library_indexes_this_only_happens_once) else activity.getString(R.string.searching_collection)
                    handler.postDelayed(this, 250)
                }
            }
            handler.postDelayed(progress, 250)
            val page = indexedPage
            val criteria = HistoricalFilter(search, sourceFilter, cwiCollection?.url, playerFilter, eventFilter,
                yearFilter.orEmpty(), sizeFilter, flag, if (filter == "Unfinished") "Last played" else sort, favorite = filter == "Favorites", mine = filter == "My Games")
            val tab = filter
            val includeIndex = tab != "Unfinished" && criteria.source?.historical != false
            fun query(): Pair<List<List<LibraryGame>>, Int> {
                signal.throwIfCanceled()
                val local = if (criteria.collection != null) emptyList() else (records ?: run {
                    var errors = 0
                    s.library.all(signal) { errors++ }.also { records = it; readErrors = errors }
                }).filter { record ->
                    signal.throwIfCanceled()
                    when (tab) {
                        "Unfinished" -> record.resumable
                        "My Games" -> record.mine
                        "Favorites" -> record.favorite
                        "Historical" -> record.source.historical
                        else -> true
                    } && (criteria.source == null || record.source == criteria.source ||
                        criteria.source == LibrarySource.ELF && record.sourceLabel == "ELF OpenGo") &&
                        (criteria.size == null || record.size == criteria.size) && record.date.startsWith(criteria.period) &&
                        listOf(record.meta("PB"), record.meta("PW")).any { it.contains(criteria.player, true) } &&
                        record.meta("EV").contains(criteria.event, true) && when (criteria.flag) {
                            "With comments" -> record.comments
                            "Any AI analysis" -> record.analysis.isNotEmpty()
                            "Complete AI", "Partial AI" -> record.analysis == criteria.flag
                            "Favorites" -> record.favorite
                            "Offline" -> record.offline
                            "Online only" -> !record.offline
                            else -> true
                        }
                }
                var errors = readErrors
                val groups = s.library.page(criteria, page, local, includeIndex, signal) { errors++ }
                return groups to errors
            }
            fun show(groups: List<List<LibraryGame>>, errors: Int) {
                if (!current()) return
                list.removeAllViews()
                if (groups.isNotEmpty()) activity.text(activity.getString(R.string.page, page + 1, collectionTitle(tab)), list).apply {
                    textSize = 14f
                    setTextColor(activity.palette.muted)
                }
                if (errors > 0) activity.text(activity.getString(R.string.some_game_records_could_not_be_read), list)
                if (groups.isEmpty()) {
                    activity.text(if (tab == "Favorites" && search.isBlank()) activity.getString(R.string.no_favorites_match_star_a_game_in) else activity.getString(R.string.no_matching_games), list)
                    if (search.isNotBlank() || criteria.source != null || criteria.size != null || flag != "Any content" ||
                        playerFilter.isNotBlank() || eventFilter.isNotBlank() || yearFilter != null || cwiCollection != null)
                        activity.button(activity.getString(R.string.clear_search_and_filters), list) { openCollection(tab) }
                }
                libraryCards(s, list, groups.take(LIBRARY_PAGE), signal)
                if (page > 0 || groups.size > LIBRARY_PAGE) activity.row(list).also { row ->
                    if (page > 0) activity.rowButton(row, activity.getString(R.string.previous_games)) { indexedPage--; activity.go("Library") }
                    if (groups.size > LIBRARY_PAGE) activity.rowButton(row, activity.getString(R.string.more_games)) { indexedPage++; activity.go("Library") }
                }
            }
            val task = Runnable {
                background(::query) { result ->
                    handler.removeCallbacks(progress)
                    if (signal.isCanceled && result.exceptionOrNull() is android.os.OperationCanceledException)
                        android.util.Log.d("SmartGoLibrary", "Retired obsolete query")
                    if (current()) {
                        result.onSuccess { (groups, errors) ->
                            show(groups, errors)
                            val observer = list.viewTreeObserver
                            observer.addOnDrawListener(object : android.view.ViewTreeObserver.OnDrawListener {
                                private var measured = false
                                override fun onDraw() {
                                    if (measured) return
                                    measured = true
                                    if (current()) android.util.Log.d("SmartGoLibrary",
                                        "firstResultDrawMs=${android.os.SystemClock.elapsedRealtime() - editedAt} groups=${groups.size}")
                                    list.post { if (observer.isAlive) observer.removeOnDrawListener(this) }
                                }
                            })
                            list.invalidate()
                        }.onFailure { status.text = activity.getString(R.string.could_not_load_this_collection_change_the); failure(it) }
                    }
                }
            }
            pendingSearch = task
            handler.postDelayed(task, 120)
        }
        input.doAfterTextChanged { search = it.toString(); indexedPage = 0; results() }
        results()
    }

    private fun origin(record: LibraryGame) = when {
        record.id.startsWith("cwi-") -> activity.getString(R.string.online_catalog)
        record.source == LibrarySource.ELF && record.metadata.optString("attribution").contains("smartgo.com") -> activity.getString(R.string.publisher_download)
        record.source in listOf(LibrarySource.GOGOD, LibrarySource.CWI) -> activity.getString(R.string.collection_import)
        record.source.historical || record.source in listOf(LibrarySource.SGF, LibrarySource.FOX) -> activity.getString(R.string.imported_file)
        else -> sourceName(record)
    }
    private fun sourceName(source: LibrarySource) = when (source) {
        LibrarySource.IZIS -> activity.getString(R.string.izis_board)
        LibrarySource.SGF -> activity.getString(R.string.sgf_import)
        LibrarySource.FOX -> activity.getString(R.string.fox_weiqi)
        LibrarySource.HISTORICAL -> activity.getString(R.string.historical)
        else -> source.label
    }

    private fun sourceName(record: LibraryGame) =
        if (record.sourceLabel == "ELF OpenGo") record.sourceLabel else sourceName(record.source)

    private fun recordTags(record: LibraryGame) = listOf(
        if (filter == "Unfinished") activity.getString(R.string.continue_game_detail) else sourceName(record),
        record.moveCount.takeIf { it >= 0 }?.let { activity.getString(R.string.moves, it) }.orEmpty(), record.outcome(activity), record.matchDetails(activity),
        record.legacy?.optLong("saved_at")?.let { java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(it)) } ?: record.date,
        record.size.takeIf { it > 0 }?.let { "$it×$it" }.orEmpty(), if (record.comments) activity.getString(R.string.comments) else "", record.analysis.replace("Complete AI", activity.getString(R.string.ai_at_every_move)).replace("Partial AI", activity.getString(R.string.ai_at_some_moves)),
        if (record.offline) activity.getString(R.string.offline) else activity.getString(R.string.online)).filter(String::isNotBlank).joinToString(" · ")

    private fun filters() {
        fun change() { indexedPage = 0; activity.go("Library") }
        fun field(label: String, initial: String, apply: (String) -> Unit) {
            val panel = activity.column()
            val input = activity.field(label, panel, value = initial)
            activity.form(label, panel) { apply(input.text.toString().trim()); change() }
        }
        choose(activity.getString(R.string.library_filters), listOf(activity.getString(R.string.source), activity.getString(R.string.board_size), activity.getString(R.string.year_or_date_prefix), activity.getString(R.string.player), activity.getString(R.string.tournament_or_event), activity.getString(R.string.game_content), activity.getString(R.string.sort), activity.getString(R.string.clear_filters))) { option ->
            when (option) {
                0 -> {
                    val sources = LibrarySource.entries.filter { it != LibrarySource.JOSEKIPEDIA }
                    choose(activity.getString(R.string.source), listOf(activity.getString(R.string.any_source)) + sources.map { sourceName(it) }) {
                        sourceFilter = sources.getOrNull(it - 1); change()
                    }
                }
                1 -> field(activity.getString(R.string.board_size_blank_for_any), sizeFilter?.toString().orEmpty()) {
                    val size = it.toIntOrNull()
                    require(it.isEmpty() || size != null && size in 2..25) { activity.getString(R.string.enter_a_board_size_from_to) }
                    sizeFilter = size
                }
                2 -> field(activity.getString(R.string.year_or_date_prefix_e_g_or), yearFilter.orEmpty()) { yearFilter = it.ifBlank { null } }
                3 -> field(activity.getString(R.string.player), playerFilter) { playerFilter = it }
                4 -> field(activity.getString(R.string.tournament_or_event), eventFilter) { eventFilter = it }
                5 -> {
                    val choices = listOf("Any content", "With comments", "Any AI analysis", "Complete AI", "Partial AI", "Favorites", "Offline", "Online only")
                    choose(activity.getString(R.string.game_content), listOf(
                        R.string.any_content, R.string.with_comments, R.string.any_ai_analysis, R.string.ai_at_every_move, R.string.ai_at_some_moves, R.string.favorites, R.string.offline, R.string.online_only).map(activity::getString)) { flag = choices[it]; change() }
                }
                6 -> {
                    val choices = listOf("Newest first", "Oldest first", "Title", "Source", "Board size", "Comments", "AI coverage", "Favorites")
                    choose(activity.getString(R.string.sort_games), listOf(
                        R.string.newest_first, R.string.oldest_first, R.string.title, R.string.source, R.string.board_size, R.string.comments, R.string.ai_coverage, R.string.favorites).map(activity::getString)) { sort = choices[it]; change() }
                }
                else -> { clearLibraryFilters(); change() }
            }
        }
    }

    private fun clearLibraryFilters() {
        sourceFilter = null; sizeFilter = null; yearFilter = null; playerFilter = ""; eventFilter = ""
        flag = "Any content"; sort = "Newest first"; cwiCollection = null; indexedPage = 0
    }

    fun openDetails(record: LibraryGame) {
        entry = record
        activity.go("Game details")
    }

    private fun details(s: TrainingService) {
        val record = entry ?: return
        heading(record.title)
        activity.text(origin(record) + " · " + recordTags(record))
        activity.button(if (savedPath(record).isNotEmpty()) activity.getString(R.string.resume_review) else activity.getString(R.string.review_game)) { openReview(s, record) }
        for ((label, key) in listOf(activity.getString(R.string.black_detail) to "PB", activity.getString(R.string.white_detail) to "PW", activity.getString(R.string.event) to "EV", activity.getString(R.string.result) to "RE",
            activity.getString(R.string.rules) to "RU", activity.getString(R.string.komi_detail_detail) to "KM", activity.getString(R.string.source) to "SO", activity.getString(R.string.copyright) to "CP")) {
            val value = record.meta(key)
            if (value.isNotBlank()) activity.text("$label · $value")
        }
        record.metadata.optString("participants").takeIf { it.isNotBlank() && record.meta("PB").isBlank() }
            ?.let { activity.text(activity.getString(R.string.players, it)) }
        record.metadata.optString("attribution").takeIf(String::isNotBlank)?.let { activity.text(it) }
        if (record.meta("GC").isNotBlank()) activity.text(record.meta("GC"))
        if (record.id.startsWith("cwi-") && !record.offline) activity.button(activity.getString(R.string.save_offline)) {
            materialize(record) { loaded -> s.library.update(loaded, "keep", true); openDetails(loaded) }
        }
        record.legacy?.takeIf { record.resumable }?.let { legacy ->
            activity.button(activity.getString(R.string.continue_match)) { activity.continueGame(s, legacy) }
        }
        activity.row().also { bar ->
            activity.rowButton(bar, if (record.favorite) activity.getString(R.string.favorite_detail_detail) else activity.getString(R.string.favorite_detail_detail_detail), selected = record.favorite) {
                materialize(record) {
                    s.library.update(it, "favorite", !it.favorite)
                    openDetails(it)
                }
            }
            activity.rowButton(bar, activity.getString(R.string.rename)) {
                materialize(record) {
                    val fields = activity.column()
                    val name = activity.field(activity.getString(R.string.display_name), fields, value = it.overlay.optString("title"))
                    activity.form(activity.getString(R.string.rename_game), fields) {
                        s.library.update(it, "title", name.text.toString().trim().take(100))
                        openDetails(it)
                    }
                }
            }
        }
        activity.button(if (record.mine) activity.getString(R.string.remove_from_my_games) else activity.getString(R.string.add_to_my_games)) {
            materialize(record) { s.library.update(it, "mine", !it.mine); openDetails(it) }
        }
        activity.button(activity.getString(R.string.export_sgf)) { materialize(record) { activity.export(reference(it).root.sgf()) } }
        record.legacy?.takeUnless(s::isOpen)?.let { legacy ->
            activity.button(activity.getString(R.string.delete_saved_game)) {
                AlertDialog.Builder(activity).setTitle(activity.getString(R.string.delete, record.title)).setNegativeButton(activity.getString(R.string.cancel), null)
                    .setPositiveButton(activity.getString(R.string.delete_detail)) { _, _ -> activity.safe {
                        s.deleteSaved(legacy) { ok -> if (ok) activity.go("Library") else activity.showNotice(s) }
                    } }.show()
            }
        }
    }

    private fun reference(record: LibraryGame) = requireNotNull(record.game) { activity.getString(R.string.this_sgf_could_not_be_opened) }

    private fun materialize(record: LibraryGame, done: (LibraryGame) -> Unit) {
        val s = service ?: return
        if (record.game != null || (!record.indexed && record.source != LibrarySource.OGS)) { done(record); return }
        val page = activity.page
        if (!record.offline) notify(activity.getString(R.string.loading_game, sourceName(record)))
        background({
            when {
                record.indexed -> s.library.materialized(record) ?: s.library.learn(record, sources.cwiGame(record))
                else -> sources.ogsGame(record)
            }
        }) { result ->
            if (activity.page == page && (page != "Game details" || entry?.id == record.id))
                result.onSuccess { activity.safe { done(it) } }.onFailure(::failure)
        }
    }

    private fun sourceSettings(s: TrainingService) {
        heading(activity.getString(R.string.izis_board))
        activity.text(activity.getString(R.string.games_saved_on_this_board_appear_automatically))
        activity.button(activity.getString(R.string.refresh_desktop_games)) { activity.withComputer(s) { s.desktopCommand("library") { ok ->
            sourceStatus = if (ok) activity.getString(R.string.desktop_games_refreshed) else s.notice.ifBlank { activity.getString(R.string.desktop_unavailable) }
            if (activity.page == "Library sources") activity.go("Library sources")
        } } }
        heading("OGS")
        activity.text(activity.getString(R.string.link_your_public_game_history_using_the))
        val player = activity.field(activity.getString(R.string.ogs_player_id), activity.body, value = s.library.ogsPlayer)
        activity.button(if (sourceBusy) activity.getString(R.string.refreshing) else activity.getString(R.string.link_refresh_ogs)) {
            syncOgs(s, player.text.toString().trim(), 1)
        }.isEnabled = !sourceBusy
        nextOgsPage?.let { page -> activity.button(activity.getString(R.string.load_older_ogs_games)) { syncOgs(s, s.library.ogsPlayer, page) }.isEnabled = !sourceBusy }
        if (sourceStatus.isNotBlank()) activity.text(sourceStatus)
        heading(activity.getString(R.string.fox_weiqi))
        activity.text(activity.getString(R.string.export_a_game_as_sgf_in_fox))
        activity.button(activity.getString(R.string.import_fox_sgf)) { pick(LibrarySource.FOX) }
        activity.button("Historical Sources") { activity.go("Historical Sources") }
        heading(activity.getString(R.string.sgf_files))
        activity.button(activity.getString(R.string.import_sgf)) { pick(LibrarySource.SGF) }
    }

    private fun historicalSources(s: TrainingService) {
        val free = android.text.format.Formatter.formatFileSize(activity, activity.filesDir.usableSpace)
        activity.text(activity.getString(R.string.available_on_this_device_the_full_cwi, free))
        heading("Andries Brouwer / CWI")
        activity.text(activity.getString(R.string.browse_public_collections_opening_a_collection_indexes))
        activity.row().also { row ->
            activity.rowButton(row, activity.getString(R.string.players_detail)) { browseCwi(s, false) }
            activity.rowButton(row, activity.getString(R.string.tournaments)) { browseCwi(s, true) }
        }
        activity.button(activity.getString(R.string.cwi_archive_website_phone_qr)) { activity.websiteOnPhone(activity.getString(R.string.cwi_archive_downloads), CWI_INDEX) }
        activity.button(activity.getString(R.string.import_cwi_zip_or_tar_gz)) { pick(LibrarySource.CWI, archive = true) }
        heading("ELF OpenGo / GoGoD")
        activity.text(activity.getString(R.string.download_one_annotated_gogod_record_by_game))
        activity.button(activity.getString(R.string.download_a_gogod_elf_game)) {
            val fields = activity.column()
            val name = activity.field(activity.getString(R.string.gogod_game_id), fields)
            activity.form(activity.getString(R.string.download_an_elf_game), fields) {
                val id = name.text.toString().trim()
                notify(activity.getString(R.string.downloading_elf_sgf))
                background({ sources.historicalGame(id) }) { result ->
                    result.onSuccess { bytes -> activity.safe { importBytes(s, bytes, LibrarySource.ELF, false,
                        "SmartGo / ELF OpenGo · https://smartgo.com/gogod/?sgf=$id") } }.onFailure(::failure)
                }
            }
        }
        heading("Kifubara")
        activity.text(activity.getString(R.string.browse_the_external_catalog_on_your_phone))
        activity.button(activity.getString(R.string.kifubara_catalog_phone_qr)) { activity.websiteOnPhone(activity.getString(R.string.kifubara_catalog), KIFUBARA_GAMES) }
        activity.button(activity.getString(R.string.import_kifubara_sgf)) { pick(LibrarySource.KIFUBARA) }
        heading(activity.getString(R.string.gogod_collection))
        activity.text(activity.getString(R.string.import_a_zip_of_sgfs_that_you))
        activity.button(activity.getString(R.string.gogod_website_phone_qr)) { activity.websiteOnPhone(activity.getString(R.string.gogod_website), GOGOD_HOME) }
        activity.button(activity.getString(R.string.import_gogod_zip)) { pick(LibrarySource.GOGOD, archive = true) }
        activity.button(activity.getString(R.string.import_other_historical_sgf)) { pick(LibrarySource.HISTORICAL) }
    }

    private fun browseCwi(s: TrainingService, tournaments: Boolean) {
        fun show(collections: List<CwiCollection>) {
            val options = collections.filter { it.tournament == tournaments }
            check(options.isNotEmpty()) { activity.getString(R.string.cwi_did_not_list_any_matching_collections) }
            choose(if (tournaments) activity.getString(R.string.cwi_tournaments) else activity.getString(R.string.cwi_players), options.map { it.title }) { index ->
                loadCwiCollection(s, options[index])
            }
        }
        val cached = cwiCatalog
        if (cached != null) show(cached) else background({ sources.cwiCollections() }) { result ->
            if (activity.page == "Historical Sources") result.onSuccess { collections ->
                cwiCatalog = collections
                activity.safe { show(collections) }
            }.onFailure(::failure)
        }
    }

    private fun loadCwiCollection(s: TrainingService, collection: CwiCollection) {
        notify(activity.getString(R.string.indexing, collection.title))
        background({
            sources.cwiPage(collection).also { page ->
                if (page.games.isNotEmpty()) s.library.historical.index(collection, page.games)
            }
        }) { result ->
            if (activity.page != "Historical Sources") return@background
            result.onSuccess { page ->
                when {
                    page.games.isNotEmpty() -> {
                        filter = "Historical"; search = ""; clearLibraryFilters(); cwiCollection = collection
                        notify(activity.getString(R.string.cwi_games_indexed, page.games.size))
                        activity.go("Library")
                    }
                    page.sections.isNotEmpty() -> choose(collection.title, page.sections.map { it.title }) {
                        loadCwiCollection(s, page.sections[it])
                    }
                    else -> cwiFallback(collection, activity.getString(R.string.this_page_does_not_list_direct_sgf))
                }
            }.onFailure { cwiFallback(collection, it.message ?: activity.getString(R.string.cwi_collection_unavailable)) }
        }
    }

    private fun cwiFallback(collection: CwiCollection, message: String) {
        AlertDialog.Builder(activity).setTitle(collection.title).setMessage(message)
            .setNegativeButton(activity.getString(R.string.close), null).setPositiveButton(activity.getString(R.string.phone_qr)) { _, _ ->
                activity.safe { activity.websiteOnPhone(collection.title, collection.url) }
            }.show()
    }

    private fun syncOgs(s: TrainingService, player: String, page: Int) {
        require(player.matches(Regex("[1-9][0-9]{0,11}"))) { activity.getString(R.string.enter_the_numeric_ogs_player_id) }
        if (sourceBusy) return
        sourceBusy = true
        activity.go("Library sources")
        background({ sources.ogsGames(player, page) }) { result ->
            sourceBusy = false
            result.onSuccess { incoming ->
                activity.safe {
                    val existing = s.library.onlineRows(player)
                    val rows = linkedMapOf<Long, org.json.JSONObject>()
                    incoming.rows.forEach { rows[it.getLong("id")] = it }
                    for (i in 0 until existing.length()) {
                        val record = existing.getJSONObject(i)
                        rows.putIfAbsent(record.getLong("id"), record)
                    }
                    s.library.online(JSONArray(rows.values.toList()), player)
                    s.library.ogsPlayer = player
                    nextOgsPage = incoming.next
                    sourceStatus = activity.getString(R.string.ogs_games_indexed, rows.size)
                }
            }.onFailure { sourceStatus = it.message ?: activity.getString(R.string.ogs_sync_failed) }
            if (activity.page == "Library sources") activity.go("Library sources")
        }
    }

    private fun pick(source: LibrarySource, archive: Boolean = false) {
        fun open(mine: Boolean) {
            importSource = source
            importMine = mine
            archiveImport = archive
            activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 60)
        }
        if (source.historical) open(false)
        else choose(activity.getString(R.string.who_played_this_game), listOf(activity.getString(R.string.i_played), activity.getString(R.string.other_players))) { open(it == 0) }
    }

    fun saveImport(state: Bundle) {
        state.putString("importSource", importSource.name)
        state.putBoolean("importMine", importMine)
        state.putBoolean("archiveImport", archiveImport)
    }
    fun restoreImport(state: Bundle?) {
        importSource = state?.getString("importSource")?.let(LibrarySource::valueOf) ?: LibrarySource.SGF
        importMine = state?.getBoolean("importMine") ?: false
        archiveImport = state?.getBoolean("archiveImport") ?: false
    }
    fun importDocument(uri: Uri) {
        if (service == null) { pendingDocument = uri to (importSource to importMine); return }
        importDocument(uri, importSource, importMine)
    }

    private fun importDocument(uri: Uri, source: LibrarySource, mine: Boolean) {
        val s = service ?: return
        if (archiveImport) {
            importArchive(s, source, uri)
            return
        }
        val attribution = if (source == LibrarySource.KIFUBARA) "Kifubara · $KIFUBARA_GAMES" else ""
        background({
            val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readStudyDocument() } ?: error(activity.getString(R.string.cannot_open_document))
            s.library.import(bytes, source, mine, attribution)
        }) { result -> result.onSuccess { imported(source, mine, activity.getString(R.string.imported_sgf_records, it)) }.onFailure(::failure) }
    }

    private fun importArchive(s: TrainingService, source: LibrarySource, uri: Uri) {
        val cancelled = AtomicBoolean()
        val dialog = AlertDialog.Builder(activity).setTitle(activity.getString(R.string.import_archive, sourceName(source)))
            .setMessage(activity.getString(R.string.checking_sgf_files)).setCancelable(false).setNegativeButton(activity.getString(R.string.cancel), null).create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            cancelled.set(true)
            dialog.setMessage(activity.getString(R.string.cancelling_import))
            it.isEnabled = false
        }
        background({
            val attribution = if (source == LibrarySource.CWI) "Andries Brouwer / CWI · $CWI_HOME" else activity.getString(R.string.user_provided_gogod, GOGOD_HOME)
            activity.contentResolver.openInputStream(uri)?.use { stream ->
                s.library.historical.importArchive(source, stream, attribution, {
                    if (cancelled.get() || activity.isDestroyed) throw CancellationException()
                }, { count ->
                    if (count == 1 || count % 250 == 0) handler.post {
                        if (!cancelled.get() && dialog.isShowing) dialog.setMessage(activity.getString(R.string.sgf_files_checked_games_appear_when_the, java.text.NumberFormat.getIntegerInstance().format(count)))
                    }
                })
            } ?: error(activity.getString(R.string.cannot_open_archive))
        }) { result ->
            dialog.dismiss()
            result.onSuccess { imported(source, false, activity.getString(R.string.imported_already_present_invalid_files_skipped, it.added, it.existing, it.skipped)) }
                .onFailure { if (it is CancellationException) notify(activity.getString(R.string.archive_import_cancelled)) else failure(it) }
        }
    }

    private fun importBytes(s: TrainingService, bytes: ByteArray, source: LibrarySource, mine: Boolean, attribution: String = "") {
        background({ s.library.import(bytes, source, mine, attribution) }) { result ->
            result.onSuccess { imported(source, mine, if (it == 0) activity.getString(R.string.already_in_the_library) else activity.getString(R.string.imported_sgf_records, it)) }.onFailure(::failure)
        }
    }

    private fun imported(source: LibrarySource, mine: Boolean, message: String) {
        filter = if (mine) "My Games" else if (source.historical) "Historical" else "All Games"
        search = ""; clearLibraryFilters()
        if (source.historical && source != LibrarySource.HISTORICAL) sourceFilter = source
        notify(message)
        activity.go("Library")
    }

    private fun study(s: TrainingService) {
        val record = s.library.study()
        heading("Josekipedia")
        val path = savedPath(record)
        activity.text(if (path.isEmpty()) activity.getString(R.string.start_at_the_empty_board_and_follow) else
            activity.getString(R.string.your_study_resumes_at_move, record.game?.let { it.position(it.node(path)).count } ?: 0))

        activity.button(if (savedPath(record).isEmpty()) activity.getString(R.string.explore_josekipedia) else activity.getString(R.string.continue_josekipedia_study)) {
            openReview(s, record)
        }
        if (savedPath(record).isNotEmpty()) activity.button(activity.getString(R.string.start_at_the_empty_board)) {
            s.library.update(record, "position", JSONArray())
            openReview(s, record)
        }
        activity.text(activity.getString(R.string.guided_reveals_the_next_moves_guess_keeps)).setTextColor(activity.palette.muted)
        val game = record.game ?: return
        val favorites = game.root.flow().filter { it[STUDY_FAVORITE] == "1" }.toList()
        if (favorites.isNotEmpty()) {
            heading(activity.getString(R.string.favorite_positions))
            favorites.forEach { node ->
                val moves = node.ancestors().mapNotNull(game::move)
                val label = if (moves.isEmpty()) activity.getString(R.string.empty_board) else moves.joinToString(" · ") { game.coordinate(it.point) }
                activity.button("★ $label") {
                    s.library.update(record, "position", JSONArray(node.path()))
                    openReview(s, record)
                }
            }
        }
    }

    private var mistakeActions: ((LinearLayout) -> Unit)? = null

    fun openReview(s: TrainingService, record: LibraryGame, report: Boolean = false) {
        materialize(record) { loaded ->
            val next = StudyReview(loaded, s.library)
            if (report) loaded.legacy?.optJSONArray("path")?.let { path ->
                next.go(next.game.node(List(path.length()) { path.getInt(it) }))
            }
            mistakeActions = null
            review = next
            if (loaded.source != LibrarySource.JOSEKIPEDIA) entry = loaded
            jobMessage = ""
            evals.clear()
            s.reviewBoard(next) { point -> physicalMove(point) }
            activity.go("Review")
            loadJoseki(next)
            if (report) performance(next)
        }
    }

    private fun redraw(r: StudyReview) {
        if (review !== r || activity.page != "Review") return
        service?.let { updateReview(it, r) }
    }

    private fun loadJoseki(r: StudyReview, refresh: Boolean = false) {
        val node = r.node
        val id = node[JOSEKI].toLongOrNull() ?: return
        if (!refresh && josekiLoaded(node)) return
        val token = ++josekiToken
        josekiBusy = true
        r.inputLocked = true
        redraw(r)
        background({ sources.joseki(id, refresh) }) { result ->
            if (review !== r || token != josekiToken) return@background
            josekiBusy = false
            r.inputLocked = takeover?.side?.let { r.position.next != it } == true
            result.onSuccess { data -> runCatching {
                if (r.josekiFailed) r.feedback = ""
                mergeJoseki(node, data)
                r.persistTree()
            }.onFailure(::failure) }.onFailure {
                r.feedback = activity.getString(R.string.josekipedia_unavailable_check_your_internet_connection)
                r.josekiFailed = true
            }
            redraw(r)
        }
    }

    fun addMenu(bar: LinearLayout, s: TrainingService) {
        val r = review ?: return
        reviewTitle = bar.getChildAt(bar.childCount - 1) as? TextView
        reviewTitle?.apply {
            maxLines = 1
            minHeight = activity.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener {
                AlertDialog.Builder(activity).setTitle(r.entry.title)
                    .setMessage(listOf(origin(r.entry), recordTags(r.entry), positionLabel).joinToString("\n"))
                    .setPositiveButton(activity.getString(R.string.close), null).show()
            }
        }
        noteButton = activity.toolbarButton(bar, activity.getString(R.string.notes), width = 66) { editNote(r) }
        aiButton = activity.toolbarButton(bar, activity.getString(R.string.show_ai_review), width = 98) {
            r.showAI = !r.showAI
            r.pickedCandidate = null
            r.ledPage = 0
            redraw(r)
        }
        reviewMenu = activity.menuButton(bar, activity.getString(R.string.review_menu)) { anchor ->
            val actions = linkedMapOf<Int, () -> Unit>(R.string.board_synchronization to { boardSettings(s, r) })
            if (takeover == null) {
                if (!r.isJoseki || r.insidePersonalLine) actions[R.string.score_position] = {
                    val estimate = availableAnalysis(r).firstNotNullOfOrNull { analysis ->
                        analysis.result.optJSONObject("rootInfo")?.optDouble("scoreLead")?.takeIf(Double::isFinite)
                            ?.let { "${activity.scoreLeadText(it)} · ${analysis.engine}" }
                    }
                    activity.scoreReview(r.game, r.position, estimate)
                }
                actions[R.string.play_vs_ai_from_here] = { takeoverSettings(s, r) }
                if (!r.isJoseki) actions[R.string.game_performance] = { performance(r) }
                actions[R.string.run_analysis] = { analysisActions(r) }
                if (fullReview != null || analyzer?.busy == true) actions[R.string.cancel_analysis] = { cancelAnalysis(r) }
                if (evals.isNotEmpty()) actions[R.string.save_generated_analysis] = { saveAnalysis(r) }
                if (r.children.size > 1 && (r.mode != ReviewMode.GUESS || r.hint)) {
                    actions[R.string.continuations] = { branches(r) }
                }
                actions[R.string.previous_comment] = { comment(r, false) }
                actions[R.string.next_comment] = { comment(r, true) }
                if (r.entry.source == LibrarySource.JOSEKIPEDIA) {
                    actions[R.string.pass] = { play(r, null) }
                    actions[if (r.node[STUDY_FAVORITE] == "1") R.string.remove_favorite else R.string.favorite_position] = {
                        r.favorite(); redraw(r)
                    }
                    if (r.node[JOSEKI].isNotEmpty()) {
                        if (r.mode != ReviewMode.GUESS || r.hint)
                            actions[R.string.source_details] = { explanation(r, r.node) }
                        actions[R.string.refresh_continuations] = { loadJoseki(r, true) }
                    }
                }
                actions[R.string.export_sgf] = { activity.export(r.savedSgf()) }
            } else {
                actions[R.string.discard_ai_play] = {
                    AlertDialog.Builder(activity).setTitle(activity.getString(R.string.discard_this_ai_continuation))
                        .setMessage(activity.getString(R.string.review_will_return_to_the_position_where))
                        .setNegativeButton(activity.getString(R.string.keep_playing), null).setPositiveButton(activity.getString(R.string.discard)) { _, _ ->
                            activity.safe { finishTakeover(r, discard = true) }
                        }.show()
                }
            }
            PopupMenu(activity, anchor).apply {
                actions.keys.forEach { menu.add(0, it, 0, it) }
                setOnMenuItemClickListener { item ->
                    actions[item.itemId]?.let { activity.safe(it) }
                    true
                }
                show()
            }
        }
    }

    private fun originalComment(r: StudyReview): String {
        val text = listOf(r.node["GC"], r.node["C"].takeUnless {
            r.game.elf && elfStats(r.node) != null
        }.orEmpty()).filter { it.isNotBlank() }.joinToString("\n\n")
        if (!r.isJoseki) return text
        if (r.mode == ReviewMode.GUESS && !r.hint) return ""
        return josekiLabels(activity, r.node).let { labels -> listOf(labels, text).filter(String::isNotBlank).joinToString("\n") }
    }

    private fun editNote(r: StudyReview) {
        val at = r.node
        val container = activity.column()
        val note = activity.field(activity.getString(R.string.personal_note_for_move, r.position.count), container, value = at[NOTE])
        note.isSingleLine = false
        note.minLines = 3
        originalComment(r).takeIf(String::isNotBlank)?.let { comment ->
            activity.text(if (r.entry.source == LibrarySource.JOSEKIPEDIA) activity.getString(R.string.josekipedia_explanation) else activity.getString(R.string.original_comments), container)
                .setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            activity.text(comment, container).apply {
                setLineSpacing(activity.dp(3).toFloat(), 1f)
                setTextIsSelectable(true)
            }
        }
        activity.form(activity.getString(R.string.notes), container) { r.note(note.text.toString(), at); redraw(r) }
    }

    private fun reviewPage(s: TrainingService) {
        val r = review ?: return
        reviewPlayers = if (takeover == null) emptyList() else activity.gamePlayerPanels()
        board = activity.gameBoard().apply {
            coordinates = r.entry.source == LibrarySource.JOSEKIPEDIA
            onPoint = { point -> activity.safe { play(r, point) } }
        }
        notesPreview = activity.text("").apply {
            minHeight = activity.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            if (!r.isJoseki) {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            } else setLineSpacing(activity.dp(3).toFloat(), 1f)
            textSize = 14f
            setTextColor(activity.palette.text)
            setOnClickListener { editNote(r) }
        }
        guidance = activity.gameStatus()
        reviewControls = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            activity.body.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        updateReview(s, r)
    }

    private fun updateReview(s: TrainingService, r: StudyReview) {
        val panel = reviewControls ?: return
        val pos = r.position
        val match = takeover
        val analysis = if (match == null) availableAnalysis(r).firstOrNull() else null
        reviewTitle?.text = if (match == null) r.entry.title else screenTitle
        noteButton?.apply {
            text = if (r.node[NOTE].isNotBlank() || originalComment(r).isNotBlank()) activity.getString(R.string.notes_detail) else activity.getString(R.string.notes)
            visibility = if (match == null) View.VISIBLE else View.GONE
        }
        aiButton?.apply {
            text = if (r.showAI) activity.getString(R.string.hide_ai_review) else activity.getString(R.string.show_ai_review)
            visibility = if (analysis != null) View.VISIBLE else View.GONE
        }
        notesPreview?.apply {
            val note = r.node[NOTE]
            val original = originalComment(r)
            text = when {
                r.isJoseki -> listOfNotNull(
                    original.takeIf(String::isNotBlank)?.let { activity.getString(R.string.josekipedia_explanation_detail, it) },
                    note.takeIf(String::isNotBlank)?.let { activity.getString(R.string.personal_note, it) }
                ).joinToString("\n\n")
                note.isNotBlank() -> activity.getString(R.string.note, note)
                original.isNotBlank() -> original
                else -> ""
            }
            if (r.isJoseki && original.isNotBlank()) references(r, this)
            visibility = if (match == null && text.isNotBlank()) View.VISIBLE else View.GONE
        }
        reviewMenu?.contentDescription = if (match == null) activity.getString(R.string.review_menu) else activity.getString(R.string.game_menu)
        reviewPlayers.forEachIndexed { index, player ->
            val color = index + 1
            val label = if (match == null) r.entry.meta(if (color == 1) "PB" else "PW").ifBlank { "${r.game.size}×${r.game.size}" }
                else if (color == match.side) activity.getString(R.string.you) else match.engine.title(activity)
            val details = activity.getString(R.string.captures_detail, pos.captures[color]) + if (color == 2) activity.getString(R.string.komi_detail_detail_detail, formatPoints(r.game.komi)) else ""
            activity.updatePlayerPanel(player, color, pos.next == color, label, details)
        }
        board?.apply {
            size = r.game.size
            expected = pos.board
            lastMove = r.game.move(r.node)?.point
            sgfMarks = r.game.markup(r.node)
            contentDescription = activity.getString(R.string.by_board_move, size, size, pos.count)
        }
        val joseki = josekiOptions(r)
        val displayed = analysis?.takeIf { r.showAI }
        val layers = displayed?.let(::studyLayers).orEmpty()
        if (r.analysisLayer !in layers) r.analysisLayer = layers.firstOrNull() ?: BoardAnalysis.BEST
        val candidates = displayed?.let { studyCandidates(r.game, pos, r.analysisLayer, it) }.orEmpty()
        val ownership = if (displayed != null && r.analysisLayer == BoardAnalysis.OWNERSHIP) {
            analysisMarks(BoardAnalysis.OWNERSHIP, displayed.result, r.game.size, "", pos.board).orEmpty()
        } else emptyList()
        showMarkers(r, candidates, ownership, joseki, displayed != null && layers.isNotEmpty())
        val branch = when {
            r.insideTemporary -> activity.getString(R.string.personal_variation)
            r.node.ancestors().any { it[PERSONAL].isNotEmpty() } -> activity.getString(R.string.saved_variation)
            r.entry.source == LibrarySource.JOSEKIPEDIA -> "Josekipedia"
            r.node.ancestors().any { it.parent != null && it !== it.parent?.children?.firstOrNull() } -> activity.getString(R.string.source_variation)
            else -> activity.getString(R.string.original_line)
        }
        positionLabel = activity.getString(R.string.move_to_play, pos.count, if (pos.next == 1) activity.getString(R.string.black_detail) else activity.getString(R.string.white_detail), branch) +
            (if (r.hasDrafts) activity.getString(R.string.unsaved) else "")
        activity.dock.removeAllViews()
        route = activity.text("", activity.dock).apply {
            minHeight = activity.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(activity.palette.jade)
            setOnClickListener { boardSettings(s, r) }
        }
        panel.removeAllViews()
        lightPage = null
        verify = null
        showCorrections = null
        if (match == null) {
            val pages = (r.optionLights.size + REVIEW_OPTION_LEDS - 1) / REVIEW_OPTION_LEDS
            if (r.physical && pages > 1) lightPage = activity.button(activity.getString(R.string.board_lights, r.ledPage + 1, pages), panel) {
                r.ledPage = (r.ledPage + 1) % pages
                redraw(r)
            }
            if (joseki.isNotEmpty()) josekiSummary(panel, r, joseki)
            if (displayed != null && layers.isNotEmpty()) analysisSummary(panel, r, displayed, layers, candidates)
            reviewNavigation(activity.dock, s, r)
            if (r.josekiFailed && !josekiBusy)
                activity.button(activity.getString(R.string.retry_josekipedia), panel) { loadJoseki(r, true) }
            val fork = r.node.ancestors().firstOrNull { it.parent != null && it.parent?.children?.firstOrNull() !== it }
            if ((fork != null || r.node[PERSONAL].isNotEmpty()) && r.entry.source != LibrarySource.JOSEKIPEDIA) activity.button(activity.getString(R.string.return_to_original_continuation), panel) {
                val parent = (fork ?: r.node.ancestors().first { it[PERSONAL].isNotEmpty() }).parent ?: r.game.root
                navigate(r, parent.children.firstOrNull { it[PERSONAL].isEmpty() } ?: parent)
            }
            if (!r.isJoseki) moveSlider(panel, r)
            activity.row(panel).also { bar ->
                activity.rowButton(bar, activity.getString(R.string.analyze)) { analysisActions(r) }
                if (!r.isJoseki && r.children.size > 1 && (r.mode != ReviewMode.GUESS || r.hint))
                    activity.rowButton(bar, activity.getString(R.string.continuations)) { branches(r) }
            }
        } else matchControls(activity.dock, r, match)
        if (r.physical) {
            activity.row(panel).also { bar ->
                verify = activity.rowButton(bar, activity.getString(R.string.confirm_colors)) {
                    r.confirmColors()
                    s.reviewBoard(r) { physicalMove(it) }
                    refresh(s)
                }.apply { visibility = View.GONE }
                showCorrections = activity.rowButton(bar, activity.getString(R.string.all_corrections)) {
                    AlertDialog.Builder(activity).setTitle(activity.getString(R.string.board_corrections)).setMessage(r.correctionText)
                        .setPositiveButton(activity.getString(R.string.close), null).show()
                }.apply { visibility = View.GONE }
            }
        }
        if (match == null) mistakeActions?.invoke(panel)
        if (match == null) reviewDetails(panel, r)
        if (!r.isJoseki) variationTree(panel, r)
        s.reviewBoard(r) { physicalMove(it) }
        refresh(s)
    }

    private val josekiReference = Regex("\\[([a-zA-Z]\\d{1,2})\\]")
    private fun showMarkers(r: StudyReview, candidates: List<StudyCandidate>, ownership: List<AnalysisMark>,
                            joseki: List<JosekiOption>, showingAnalysis: Boolean) {
        board?.reference = r.reference
        val guide = r.guidedMove
        val reviewBranches = if (!r.isJoseki && !r.playingAgainstAi && r.insidePersonalLine &&
            (r.mode != ReviewMode.GUESS || r.hint) && r.pickedCandidate == null) {
            r.children.mapNotNull(r.game::move).filter { it.point != null }
                .sortedByDescending { it == guide }
        } else emptyList()
        val colors = if (showingAnalysis) candidates.mapNotNull { item ->
            item.point?.let { BoardDot(it, item.screenRgb or 0xff000000.toInt(), item.rank) }
        } else joseki.mapNotNull { item ->
            item.move.point?.let { BoardDot(it, (item.preference?.screenRgb ?: 0x605b69) or 0xff000000.toInt(), label = item.number.toString(), highlighted = item.highlighted) }
        }.ifEmpty {
            if (showingAnalysis) emptyList() else reviewBranches.map { move ->
                BoardDot(requireNotNull(move.point), if (move == guide) 0xff1d6857.toInt() else 0xff345a81.toInt(),
                    hollow = move == guide)
            }
        }
        board?.dots = if (colors.isNotEmpty() || showingAnalysis) colors.distinctBy(BoardDot::point) else {
            val point = guide?.point?.takeUnless { r.isJoseki && r.pickedCandidate == null }
            if (point != null && r.position.board[point] == 0)
                listOf(BoardDot(point, if (guide.color == 1) 0xff1d6857.toInt() else 0xfff9f6d2.toInt(), hollow = true))
            else emptyList()
        }
        board?.analysisMarks = ownership
        r.optionOverlayActive = showingAnalysis || joseki.isNotEmpty() || reviewBranches.isNotEmpty()
        r.optionLights = when {
            ownership.isNotEmpty() -> ownership.groupBy { it.rgb and 255 == 0 }.values.flatMap { marks ->
                marks.sortedByDescending(AnalysisMark::weight).take(REVIEW_OPTION_LEDS / 2)
            }
            showingAnalysis -> candidates.mapNotNull { item -> item.point?.let { AnalysisMark(it, item.ledRgb, 1.0) } }
            reviewBranches.isNotEmpty() -> reviewBranches.map { move ->
                AnalysisMark(requireNotNull(move.point), if (move == guide) stoneLedRgb(move.color) else 0x000005, 1.0)
            }
            else -> joseki.sortedByDescending { it.highlighted }.mapNotNull { item ->
                item.move.point?.let { AnalysisMark(it, item.rgb, 1.0) }
            }
        }.distinctBy(AnalysisMark::point)
        r.ledPage = r.ledPage.coerceAtMost((r.optionLights.size - 1).coerceAtLeast(0) / REVIEW_OPTION_LEDS)
    }

    private fun josekiSummary(panel: LinearLayout, r: StudyReview, options: List<JosekiOption>) {
        activity.text(activity.getString(R.string.continuations_detail, options.size), panel).textSize = 14f
        val row = choiceStrip(panel)
        for (option in options) {
            val label = "${option.number} · ${r.game.coordinate(option.move.point)} · ${option.preference?.label?.let(activity::getString) ?: activity.getString(R.string.unrated)}"
            choiceChip(row, if (option.highlighted) "★ $label" else label, option.preference?.screenRgb ?: 0x605b69) { navigate(r, option.node) }
        }
    }

    private fun analysisSummary(panel: LinearLayout, r: StudyReview, evaluation: StudyEvaluation,
                                layers: List<BoardAnalysis>, candidates: List<StudyCandidate>) {
        if (layers.size > 1) activity.row(panel).also { bar ->
            for (layer in layers) {
                val label = when (layer) { BoardAnalysis.BEST -> activity.getString(R.string.candidates); BoardAnalysis.POLICY -> activity.getString(R.string.policy); else -> activity.getString(R.string.ownership) }
                activity.rowButton(bar, label, selected = r.analysisLayer == layer) {
                    r.analysisLayer = layer; r.pickedCandidate = null; r.ledPage = 0; redraw(r)
                }
            }
        }
        if (r.analysisLayer == BoardAnalysis.OWNERSHIP) {
            activity.text(activity.getString(R.string.estimated_ownership_of_empty_points_green_for), panel).textSize = 14f
        } else if (candidates.isNotEmpty()) {
            val label = if (r.analysisLayer == BoardAnalysis.POLICY) activity.getString(R.string.policy_probability) else
                activity.getString(R.string.candidates_win_chance, if (r.position.next == 1) activity.getString(R.string.black_detail) else activity.getString(R.string.white_detail))
            activity.text(label, panel).textSize = 14f
            val row = choiceStrip(panel)
            for (candidate in candidates) {
                val title = "${candidate.rank}  ${candidate.coordinate}" + candidate.detail.takeIf(String::isNotBlank)?.let { "  $it" }.orEmpty()
                choiceChip(row, title, candidate.screenRgb) { showCandidate(r, evaluation, candidate) }
            }
        }
    }

    private fun choiceStrip(panel: LinearLayout): LinearLayout {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        panel.addView(HorizontalScrollView(activity).apply { addView(row) })
        return row
    }

    private fun choiceChip(row: LinearLayout, title: String, rgb: Int, action: () -> Unit) {
        row.addView(Button(activity).apply {
            text = title
            textSize = 13f
            isAllCaps = false
            setPadding(activity.dp(12), 0, activity.dp(12), 0)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(10).toFloat()
                setColor(rgb or 0xff000000.toInt())
            }
            setOnClickListener { activity.safe(action) }
        }, LinearLayout.LayoutParams(-2, activity.dp(48)).apply { marginEnd = activity.dp(6) })
    }

    private fun region(s: TrainingService, entry: LibraryGame, game: StudyGame, origin: StudyNode, original: StudyReview?) {
        check(analyzer?.busy != true && fullReview == null) { activity.getString(R.string.finish_or_cancel_the_current_analysis_first) }
        val copy = entry.copy(game = game, overlay = JSONObject().put("position", JSONArray(origin.path())))
        val preview = StudyReview(copy, s.library, preview = true)
        preview.mode = ReviewMode.BROWSE
        preview.routing(original?.physical ?: (game.size in listOf(9, 13, 19)), original?.occupancy == true)
        preview.optionOverlayActive = true
        val local = StudyAnalysis(handler, s, activity)
        val panel = activity.column()
        val grid = GoBoardView(activity).apply { size = game.size; expected = preview.position.board }
        panel.addView(grid, LinearLayout.LayoutParams(-1, minOf(activity.resources.displayMetrics.widthPixels - activity.dp(48),
            activity.resources.displayMetrics.heightPixels / 2)))
        val status = activity.text(activity.getString(R.string.tap_two_opposite_corners), panel)
        val row = activity.row(panel)
        val options = activity.column()
        panel.addView(options)
        val dialog = AlertDialog.Builder(activity).setTitle(activity.getString(R.string.regional_analysis_local_katago))
            .setView(ScrollView(activity).apply { addView(panel) }).setNegativeButton(activity.getString(R.string.clear_and_return), null).create()
        var first: Int? = null
        fun reset() {
            local.close()
            preview.optionLights = emptyList()
            grid.dots = emptyList()
            grid.invalidate()
            options.removeAllViews()
        }
        val analyze = activity.rowButton(row, activity.getString(R.string.analyze_region)) {
            val selection = grid.region ?: return@rowButton
            reset()
            status.text = activity.getString(R.string.searching_inside_the_rectangle)
            val query = preview.game.query(preview.position, s.visits).put("region", JSONArray(selection))
            activity.withComputer(s, cancelled = { status.text = activity.getString(R.string.cancelled) }) {
                if (dialog.isShowing) local.analyze(StudyEngine.LOCAL, query) { result ->
                    if (!dialog.isShowing) return@analyze
                    result.onSuccess { evaluation ->
                        if (evaluation.result.optJSONArray("region")?.toString() != JSONArray(selection).toString()) {
                            status.text = activity.getString(R.string.update_your_desktop_companion_for_regional_analysis)
                            return@onSuccess
                        }
                        val moves = studyCandidates(game, preview.position, BoardAnalysis.BEST, evaluation)
                        status.text = activity.getString(R.string.restricted_candidates_only_moves, moves.size)
                        grid.dots = moves.mapNotNull { m -> m.point?.let { BoardDot(it, m.screenRgb or Color.BLACK, m.rank) } }
                        preview.optionLights = moves.mapNotNull { m -> m.point?.let { AnalysisMark(it, m.ledRgb, 1.0) } }
                        grid.invalidate()
                        for (m in moves) {
                            val infos = evaluation.result.getJSONArray("moveInfos")
                            val pv = (0 until infos.length()).map(infos::getJSONObject).firstOrNull {
                                it.optString("move").equals(m.coordinate, true)
                            }?.optJSONArray("pv")
                            if (pv == null) activity.text("${m.rank} · ${m.coordinate}  ${m.detail}", options)
                            else activity.button(activity.getString(R.string.sequence, m.rank, m.coordinate, m.detail), options) {
                                dialog.dismiss()
                                sequence(s, entry, game, origin, pv, original)
                            }
                        }
                    }.onFailure { status.text = it.message ?: activity.getString(R.string.regional_search_failed) }
                }
            }
        }
        analyze.isEnabled = false
        grid.onPoint = { p ->
            reset()
            val a = first
            if (a == null) {
                first = p
                grid.region = null
                grid.reference = p
                status.text = activity.getString(R.string.tap_the_opposite_corner, game.coordinate(p))
            } else {
                first = null
                grid.reference = null
                val n = game.size
                grid.region = listOf(minOf(a%n, p%n), maxOf(a%n, p%n), minOf(a/n, p/n), maxOf(a/n, p/n))
                status.text = activity.getString(R.string.tap_to_change, game.coordinate(a), game.coordinate(p))
            }
            analyze.isEnabled = first == null
        }
        activity.rowButton(row, activity.getString(R.string.reset)) {
            reset(); first = null; grid.reference = null; grid.region = null
            analyze.isEnabled = false; status.text = activity.getString(R.string.tap_two_opposite_corners)
        }
        if (preview.occupancy) activity.button(activity.getString(R.string.confirm_colors), panel) { preview.confirmColors() }
        dialog.setOnDismissListener {
            local.close()
            if (s.studyReview === preview) {
                original?.resetSensors()
                s.reviewBoard(original) { physicalMove(it) }
            }
        }
        s.reviewBoard(preview)
        dialog.show()
        dialog.window?.setLayout(-1, -2)
    }

    fun matchAnalysis(s: TrainingService, restricted: Boolean) {
        val saved = s.desktop?.optJSONObject("record")
        val id = if (s.remoteGame) s.game?.id else saved?.getString("id")
        val record = s.library.all().firstOrNull { it.legacy?.optString("id") == id } ?: error(activity.getString(R.string.save_the_position_first))
        val game = requireNotNull(record.game)
        val node = if (s.remoteGame) game.main().drop(s.game!!.moves.size).first()
            else game.node(saved!!.getJSONArray("path").let { path -> List(path.length()) { path.getInt(it) } })
        if (restricted) return region(s, record, game, node, null)
        val data = s.displayAnalysis ?: error(activity.getString(R.string.analyze_the_current_position_first))
        val moves = data.optJSONArray("moveInfos") ?: error(activity.getString(R.string.no_candidate_variations_available))
        val options = (0 until moves.length()).map { moves.getJSONObject(it) }.filter { it.has("pv") }
        require(options.isNotEmpty()) { activity.getString(R.string.no_candidate_variations_available) }
        choose(activity.getString(R.string.suggested_sequences), options.map { it.getString("move") }) {
            check(data === s.displayAnalysis || data.toString() == s.displayAnalysis?.toString()) { activity.getString(R.string.position_changed_select_again) }
            sequence(s, record, game, node, options[it].getJSONArray("pv"), null)
        }
    }

    private fun sequence(s: TrainingService, entry: LibraryGame, game: StudyGame, origin: StudyNode,
                         pv: JSONArray, original: StudyReview?) {
        val copy = entry.copy(game = game, overlay = JSONObject().put("position", JSONArray(origin.path())))
        val preview = StudyReview(copy, s.library, preview = true)
        val line = preview.sequence(pv)
        val panel = activity.column()
        val grid = GoBoardView(activity).apply { size = game.size }
        panel.addView(grid, LinearLayout.LayoutParams(-1, minOf(activity.resources.displayMetrics.widthPixels - activity.dp(48),
            activity.resources.displayMetrics.heightPixels / 2)))
        val status = activity.text("", panel)
        val controls = activity.row(panel)
        val dialog = AlertDialog.Builder(activity).setTitle(activity.getString(R.string.suggested_sequence)).setView(ScrollView(activity).apply { addView(panel) })
            .setNegativeButton(activity.getString(R.string.label_return), null).create()
        var automatic = false
        var delay = 1000L
        var next = 0L
        var onBoard = false
        var index = line.lastIndex
        lateinit var toggle: Button
        fun draw() {
            preview.go(line[index])
            val numbers = mutableMapOf<Int, Int>()
            for (i in 1..index) {
                val move = preview.game.move(line[i])!!
                move.point?.let { numbers[it] = i }
            }
            grid.expected = preview.position.board
            grid.sgfMarks = numbers.filterKeys { grid.expected[it] != 0 }.map { SgfMark(it.key, "LB", text = it.value.toString()) }
            grid.invalidate()
            preview.pickedCandidate = if (onBoard) line.getOrNull(index + 1)?.let { preview.game.move(it)?.point } else null
            preview.mode = if (preview.pickedCandidate != null) ReviewMode.GUIDED else ReviewMode.BROWSE
            toggle.text = if (automatic) activity.getString(R.string.pause) else activity.getString(R.string.animate)
            toggle.isEnabled = !onBoard
        }
        fun step(delta: Int) {
            check(!onBoard || delta < 0 || preview.physicalReady &&
                line.getOrNull(index + 1)?.let { preview.game.move(it)?.point } == null) { activity.getString(R.string.follow_the_board_lights_first) }
            automatic = false
            index = (index + delta).coerceIn(0, line.lastIndex)
            draw()
        }
        activity.rowButton(controls, activity.getString(R.string.prev)) { step(-1) }
        toggle = activity.rowButton(controls, activity.getString(R.string.animate)) {
            automatic = !automatic
            if (index == line.lastIndex) index = 0
            next = android.os.SystemClock.elapsedRealtime() + delay
            draw()
        }
        activity.rowButton(controls, activity.getString(R.string.next_detail)) { step(1) }
        val tools = activity.row(panel)
        val speed = activity.rowButton(tools, "1×") {}
        speed.setOnClickListener {
            delay = when (delay) { 1000L -> 500L; 500L -> 2000L; else -> 1000L }
            speed.text = "${1000.0 / delay}×"
        }
        if (game.size in listOf(9, 13, 19)) activity.rowButton(tools, activity.getString(R.string.play_on_board), 2f) {
            onBoard = true; index = 0; automatic = false
            preview.routing(true, original?.occupancy == true)
            draw()
            s.reviewBoard(preview) { point ->
                if (dialog.isShowing && preview.pickedCandidate == point) { index++; draw() }
                else preview.resetSensors()
            }
        }
        val confirm = activity.button(activity.getString(R.string.confirm_colors), panel) { preview.confirmColors() }
        fun keep(save: Boolean) {
            require(index > 0) { activity.getString(R.string.advance_at_least_one_move) }
            val target = original ?: StudyReview(copy, s.library)
            check(target.node.path() == origin.path()) { activity.getString(R.string.position_changed) }
            for (i in 1..index) target.play(preview.game.move(line[i])!!.point, true)
            if (save && !target.isDraft(origin)) target.resolve(true)
            dialog.dismiss()
            if (original != null) {
                original.mode = ReviewMode.GUIDED
                redraw(original)
            } else if (!save) {
                review = target
                this.entry = entry
                service = s
                analyzer = StudyAnalysis(handler, s, activity)
                evals.clear()
                s.reviewBoard(target) { physicalMove(it) }
                activity.go("Review")
            }
        }
        activity.button(activity.getString(R.string.continue_independently), panel) { keep(false) }
        if (original?.hasDrafts != true) activity.button(activity.getString(R.string.save_personal_variation), panel) { keep(true) }
        val ticker = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val now = android.os.SystemClock.elapsedRealtime()
                if (automatic && now >= next) {
                    index++
                    automatic = index < line.lastIndex
                    next = now + delay
                    draw()
                }
                val move = preview.game.move(line[index])
                val name = if (index == 0) activity.getString(R.string.start) else game.coordinate(move?.point)
                val guide = if (!onBoard) "" else if (index == line.lastIndex) activity.getString(R.string.end) else
                    activity.getString(R.string.next_detail_detail) + game.coordinate(preview.pickedCandidate) + "\n" + preview.physicalMessage
                status.text = "$index / ${line.lastIndex} · $name$guide"
                confirm.visibility = if (onBoard && preview.awaitingColors) View.VISIBLE else View.GONE
                handler.postDelayed(this, 150)
            }
        }
        dialog.setOnDismissListener {
            handler.removeCallbacks(ticker)
            if (s.studyReview === preview) {
                original?.resetSensors()
                s.reviewBoard(original) { physicalMove(it) }
            }
        }
        preview.routing(false)
        s.reviewBoard(preview)
        draw()
        dialog.show()
        dialog.window?.setLayout(-1, -2)
        ticker.run()
    }

    private fun showCandidate(r: StudyReview, value: StudyEvaluation, candidate: StudyCandidate) {
        val moves = value.result.optJSONArray("moveInfos")
        val move = if (moves == null) null else (0 until moves.length()).asSequence().mapNotNull(moves::optJSONObject)
            .firstOrNull { it.optString("move").equals(candidate.coordinate, true) }
        val pv = move?.optJSONArray("pv")
        val message = buildList {
            if (candidate.detail.isNotBlank()) add(candidate.detail)
            move?.optDouble("scoreLead")?.takeIf { it.isFinite() }?.let { add(activity.scoreLeadText(it)) }
            if (pv != null) add((0 until pv.length()).joinToString(" → ") { pv.getString(it) })
        }.joinToString("\n\n")
        val dialog = AlertDialog.Builder(activity).setTitle("${value.engine} · ${candidate.coordinate}")
            .setMessage(message.ifBlank { activity.getString(R.string.candidate, candidate.rank) }).setNegativeButton(activity.getString(R.string.close), null)
        val origin = r.node
        if (pv != null && pv.length() > 0) dialog.setNeutralButton(activity.getString(R.string.sequence_detail)) { _, _ ->
            activity.safe {
                if (review === r && origin === r.node) sequence(requireNotNull(service), r.entry, r.game, origin, pv, r)
            }
        }
        if (candidate.point != null && r.physical) dialog.setPositiveButton(activity.getString(R.string.guide_this_move)) { _, _ ->
            r.pickedCandidate = candidate.point
            redraw(r)
        }
        dialog.show()
    }

    private fun reviewNavigation(panel: LinearLayout, s: TrainingService, r: StudyReview) {
        if (r.isJoseki) {
            activity.row(panel).also { bar ->
                activity.rowButton(bar, activity.getString(R.string.previous_detail)) { r.node.parent?.let { navigate(r, it) } }.isEnabled = r.node.parent != null
                activity.rowButton(bar, activity.getString(R.string.return_to_start)) { navigate(r, r.game.root) }.isEnabled = r.node !== r.game.root
                if (r.mode == ReviewMode.GUESS && !r.hint) {
                    activity.rowButton(bar, activity.getString(R.string.hint)) { r.hint = true; redraw(r) }.isEnabled = r.children.isNotEmpty()
                } else {
                    activity.rowButton(bar, activity.getString(R.string.continuations)) { branches(r) }.isEnabled = r.children.isNotEmpty()
                }
            }
            panel.addView(SwitchCompat(activity).apply {
                minHeight = activity.dp(48)
                text = if (r.mode == ReviewMode.GUESS) {
                    if (r.hint) activity.getString(R.string.guess_hint_shown) else activity.getString(R.string.guess_continuations_hidden)
                } else activity.getString(R.string.guided_continuations_shown)
                contentDescription = activity.getString(R.string.guess_mode)
                isChecked = r.mode == ReviewMode.GUESS
                setOnCheckedChangeListener { _, guess ->
                    r.reference = null; board?.reference = null
                    r.mode = if (guess) ReviewMode.GUESS else ReviewMode.GUIDED
                    r.hint = false
                    redraw(r)
                }
            })
            return
        }
        activity.row(panel).also { bar ->
            activity.rowButton(bar, activity.getString(R.string.previous_detail)) { r.node.parent?.let { navigate(r, it) } }.isEnabled = r.node.parent != null
            activity.rowButton(bar, if (r.mode == ReviewMode.GUESS && !r.hint) activity.getString(R.string.hint) else activity.getString(R.string.next_detail)) {
                if (r.mode == ReviewMode.GUESS && !r.hint) { r.hint = true; redraw(r) }
                else r.next?.let { navigate(r, it) }
            }.isEnabled = r.next != null
            if (r.mode != ReviewMode.BROWSE) {
                activity.rowButton(bar, activity.getString(R.string.pass)) { play(r, null) }.isEnabled = !r.inputLocked
            }
        }
        activity.row(panel).also { bar ->
            ReviewMode.entries.forEach { mode ->
                activity.rowButton(bar, activity.getString(mode.label), selected = r.mode == mode) {
                    r.mode = mode
                    if (mode == ReviewMode.BROWSE) r.routing(false)
                    r.hint = false
                    s.reviewBoard(r) { physicalMove(it) }
                    redraw(r)
                }
            }
        }
    }

    private fun moveSlider(panel: LinearLayout, r: StudyReview) {
        val line = r.timeline()
        val first = if (r.game.move(r.game.root) == null) 0 else 1
        val current = r.position.count - first
        fun moveLabel(move: Int) = activity.getString(R.string.move, move + first, line.lastIndex + first)
        val label = activity.text(moveLabel(current), panel).apply {
            textSize = 13f
            setTextColor(activity.palette.muted)
        }
        val slider = SeekBar(activity).apply {
            max = line.lastIndex
            progress = current
            isEnabled = max > 0
            contentDescription = activity.getString(R.string.review_move_slider)
            progressTintList = android.content.res.ColorStateList.valueOf(activity.palette.jade)
            thumbTintList = progressTintList
        }
        panel.addView(slider, LinearLayout.LayoutParams(-1, activity.dp(48)))
        fun select(number: Int) {
            if (number == current) return
            slider.progress = current
            activity.safe { navigate(r, line[number]) }
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private var dragging = false
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) { dragging = false; select(bar.progress) }
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                label.text = moveLabel(progress)
                if (fromUser && !dragging) select(progress)
            }
        })
    }

    private fun matchControls(panel: LinearLayout, r: StudyReview, match: Takeover) {
        activity.text(if (match.engine == StudyEngine.LOCAL)
            activity.getString(R.string.izis_open_go_on_izis_runs_this)
        else activity.getString(R.string.izis_open_go_on_izis_runs_this_detail, match.engine.title(activity)), panel).textSize = 13f
        if (match.engine == StudyEngine.LOCAL) activity.button(
            activity.getString(R.string.ai_playing_speed_detail, match.speed?.label?.let(activity::getString) ?: activity.getString(R.string.label_default)), panel
        ) { activity.chooseOpponentSpeed(match.speed?.name) { match.speed = it; redraw(r) } }
        if (match.failure != null) activity.row(panel).also { bar ->
            activity.rowButton(bar, activity.getString(R.string.retry)) {
                if (!r.physical || service?.hardware?.active != true || r.physicalReady) aiTurn(r)
                else notify(activity.getString(R.string.match_the_physical_board_to_this_position))
            }
            activity.rowButton(bar, activity.getString(R.string.connection_help)) { takeoverConnection(r, match) }
        }
        activity.row(panel).also { bar ->
            activity.rowButton(bar, activity.getString(R.string.undo)) {
                analyzer?.close()
                r.undoAiPlay(match.side, match.origin)
                evals.keys.retainAll(r.game.root.flow().toSet())
                aiTurn(r)
            }.isEnabled = r.canUndoAiPlay(match.side, match.origin)
            activity.rowButton(bar, activity.getString(R.string.pass)) { play(r, null) }.isEnabled = !r.inputLocked && r.position.next == match.side
            activity.rowButton(bar, activity.getString(R.string.return_to_review)) { finishTakeover(r, discard = false) }
        }
    }

    private fun finishTakeover(r: StudyReview, discard: Boolean) {
        val match = takeover ?: return
        analyzer?.close()
        takeover = null
        if (discard) r.discardAiPlay(match.origin)
        r.inputLocked = false
        jobMessage = ""
        evals.keys.retainAll(r.game.root.flow().toSet())
        redraw(r)
        loadJoseki(r)
    }

    private fun variationTree(panel: LinearLayout, r: StudyReview) {
        val layout = variationLayout(r.game.root, r.node, r.mode == ReviewMode.GUESS && !r.hint)
        if (!layout.hasVariation) return
        heading(activity.getString(R.string.variation_tree), panel)
        val select: ((StudyNode) -> Unit)? = if (takeover == null) {
            { node -> activity.safe { navigate(r, node) } }
        } else null
        panel.addView(StudyVariationTree(activity, r, layout, select))
        if (r.hasDrafts && takeover == null) activity.text(activity.getString(R.string.unsaved_variations_choose_save_or_discard_when), panel).textSize = 13f
    }

    private fun reviewDetails(panel: LinearLayout, r: StudyReview) {
        if (analyzer?.busy == true || fullReview != null) activity.button(activity.getString(R.string.cancel_analysis), panel) { cancelAnalysis(r) }
        if (r.showAI) availableAnalysis(r).forEach { evaluation(panel, it) }
        if (evals.isNotEmpty()) activity.button(activity.getString(R.string.save_generated_analysis), panel) { saveAnalysis(r) }
    }

    private fun availableAnalysis(r: StudyReview) =
        (listOfNotNull(evals[r.node]) + recordedAnalysis(r.game, r.node)).distinctBy { it.engine to it.result.toString() }

    private fun boardSettings(s: TrainingService, r: StudyReview) {
        val actions = listOf(if (r.physical) activity.getString(R.string.touchscreen_only) else activity.getString(R.string.synchronize_physical_board),
            activity.getString(R.string.color_sensing_board), activity.getString(R.string.occupancy_only_sensors))
        choose(activity.getString(R.string.board_synchronization), actions) {
            when (it) {
                0 -> {
                    r.routing(!r.physical)
                    if (r.physical && r.mode == ReviewMode.BROWSE) r.mode = ReviewMode.GUIDED
                }
                1 -> r.routing(true, false)
                2 -> r.routing(true, true)
            }
            s.reviewBoard(r) { physicalMove(it) }
            redraw(r)
        }
    }

    fun refresh(s: TrainingService) {
        val r = review ?: return
        val boardView = board ?: return
        val match = takeover
        if (match?.settingUp == true && (!r.physical || !s.hardware.active || r.physicalReady)) {
            match.settingUp = false
            activity.safe { aiTurn(r) }
            return
        }
        val observed = if (r.physical) r.observed else null
        boardView.physical = if (r.occupancy) null else observed?.let { grid ->
            IntArray(r.position.board.size) { grid[BoardPosition.fullPoint(it, r.game.size)] }
        }
        boardView.pendingMove = r.pendingMove
        boardView.invalidate()
        lightPage?.visibility = if (s.hardware.active && r.physicalReady) View.VISIBLE else View.GONE
        val input = when {
            !r.physical -> activity.getString(R.string.touchscreen_only)
            !s.hardware.active -> activity.getString(R.string.touchscreen_board_unavailable)
            r.physicalReady -> activity.getString(R.string.board_synchronized)
            else -> activity.getString(R.string.synchronizing_board)
        }
        route?.apply {
            val label = "$positionLabel\n$input  ›"
            if (text.toString() != label) text = label
        }
        val nextMove = r.guidedMove?.takeIf { !r.isJoseki && r.mode == ReviewMode.GUIDED && match == null }?.let {
            activity.getString(R.string.next_detail_detail_detail, if (it.color == 1) activity.getString(R.string.black_detail) else activity.getString(R.string.white_detail), it.point?.let(r.game::coordinate) ?: activity.getString(R.string.pass))
        }
        val instructions = when {
            r.physical && s.hardware.active && r.correctionText.isNotBlank() -> r.correctionText.lineSequence().first()
            r.physical && s.hardware.active && r.awaitingColors -> r.physicalMessage
            jobMessage.isNotBlank() -> jobMessage
            josekiBusy -> activity.getString(R.string.loading_josekipedia_continuations)
            r.feedback.isNotBlank() -> r.feedback
            nextMove != null -> ""
            r.physical && !s.hardware.active -> ""
            r.physical -> r.physicalMessage.ifBlank { activity.getString(R.string.waiting_for_board_sensors) }
            else -> ""
        }
        guidance?.apply {
            val label = listOfNotNull(instructions.takeIf(String::isNotBlank), nextMove).joinToString("\n")
            if (text.toString() != label) text = label
            visibility = if (label.isBlank()) View.GONE else View.VISIBLE
        }
        verify?.visibility = if (r.physical && r.occupancy && r.awaitingColors) View.VISIBLE else View.GONE
        showCorrections?.visibility = if (r.correctionText.lineSequence().count() > 1) View.VISIBLE else View.GONE
    }

    private fun physicalMove(point: Int) {
        val r = review ?: return
        if (activity.page != "Review" || r.mode == ReviewMode.BROWSE) return
        activity.safe { play(r, point) }
    }

    private fun play(r: StudyReview, point: Int?) {
        if (r.mode == ReviewMode.BROWSE) { notify(activity.getString(R.string.choose_guided_or_guess_to_play_a)); return }
        check(!r.inputLocked) { activity.getString(R.string.wait_for_the_current_position_to_finish) }
        val aiTurn = takeover
        if (aiTurn != null) check(r.position.next == aiTurn.side) { activity.getString(R.string.wait_for_the_engine_s_move) }
        val before = if (r.showAI) evals[r.node] ?: recordedAnalysis(r.game, r.node).firstOrNull() else null
        val candidate = before?.result?.optJSONArray("moveInfos")?.let { moves ->
            (0 until moves.length()).map { moves.getJSONObject(it) }
                .firstOrNull { it.optString("move").equals(r.game.coordinate(point), true) }
        }
        r.play(point, aiTurn != null)
        if (candidate != null) {
            val text = candidate.optDouble("winrate").takeIf { it in 0.0..1.0 }?.let { activity.getString(R.string.black_f).format(it * 100) }.orEmpty()
            r.feedback += " · ${before!!.engine}$text"
        }
        redraw(r)
        loadJoseki(r)
        if (aiTurn != null) aiTurn(r)
    }

    private fun navigate(r: StudyReview, node: StudyNode) {
        if (r.node === node) return
        r.go(node)
        r.inputLocked = false
        josekiToken++
        josekiBusy = false
        if (analyzer?.busy != true) jobMessage = ""
        redraw(r)
        loadJoseki(r)
    }

    private fun comment(r: StudyReview, forward: Boolean) {
        fun commented(node: StudyNode) = node[NOTE].isNotBlank() || node["GC"].isNotBlank() ||
            node["C"].isNotBlank() && !(r.game.elf && elfStats(node) != null)
        val destination = if (forward) generateSequence(r.next) { it.children.firstOrNull() }.firstOrNull(::commented)
            else generateSequence(r.node.parent) { it.parent }.firstOrNull(::commented)
        if (destination == null) notify(activity.getString(R.string.no_more_comments_in_this_direction)) else navigate(r, destination)
    }

    private var referenceVersion = 0

    private fun references(r: StudyReview, view: TextView, close: () -> Unit = {}) {
        val origin = r.node
        val content = android.text.SpannableString(view.text)
        val options = josekiOptions(r)
        for (match in josekiReference.findAll(content)) {
            val point = runCatching { r.game.coordinate(match.groupValues[1]) }.getOrNull() ?: continue
            content.setSpan(object : android.text.style.ClickableSpan() {
                override fun onClick(widget: View) {
                    if (review !== r || origin !== r.node || r.mode == ReviewMode.GUESS && !r.hint) return
                    close()
                    val version = ++referenceVersion
                    r.reference = point
                    board?.reference = point
                    handler.postDelayed({
                        if (review === r && referenceVersion == version) {
                            r.reference = null
                            board?.reference = null
                        }
                    }, 3000)
                }
            }, match.range.first, match.range.last + 1, 0)
        }
        val text = android.text.SpannableStringBuilder(content)
        for (match in josekiReference.findAll(content).toList().asReversed()) {
            val point = runCatching { r.game.coordinate(match.groupValues[1]) }.getOrNull() ?: continue
            val number = options.firstOrNull { it.move.point == point }?.number ?: continue
            text.replace(match.range.first + 1, match.range.first + 1, "$number · ")
        }
        view.text = text
        view.movementMethod = android.text.method.LinkMovementMethod.getInstance()
    }

    private fun explanation(r: StudyReview, node: StudyNode) {
        val origin = r.node
        val panel = activity.column()
        val title = if (node === origin) "Josekipedia" else r.game.coordinate(r.game.move(node)?.point)
        val dialog = AlertDialog.Builder(activity).setTitle(title).setView(ScrollView(activity).apply { addView(panel) })
            .setNegativeButton(activity.getString(R.string.close), null).create()
        fun show(text: String) {
            if (text.isNotBlank()) references(r, activity.text(text, panel)) { dialog.dismiss() }
        }
        show(josekiLabels(activity, node))
        show(node["C"])
        josekiSources(node).takeIf(String::isNotBlank)?.let { activity.text(activity.getString(R.string.sources_detail, it), panel) }
        val langs = josekiMetadata(node)?.optJSONArray("_alllangs")
        if (langs != null && langs.length() > 1) activity.button(activity.getString(R.string.other_languages), panel) {
            val codes = (0 until langs.length()).map { langs.getString(it) }
            choose(activity.getString(R.string.language), codes.map { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } }) { i ->
                background({ sources.translation(node[JOSEKI].toLong(), codes[i]) }) { result ->
                    if (dialog.isShowing) result.onSuccess { show("${codes[i]}\n$it") }.onFailure(::failure)
                }
            }
        }
        if (node !== origin) activity.button(activity.getString(R.string.play_detail, title), panel) {
            dialog.dismiss()
            if (review === r && r.node === origin) navigate(r, node)
        }
        dialog.show()
    }

    private fun branches(r: StudyReview) {
        val children = r.children.toList()
        val source = josekiOptions(r).associateBy { it.node }
        if (r.isJoseki) {
            if (r.mode == ReviewMode.GUESS && !r.hint) return
            val start = r.node
            val panel = activity.column()
            val dialog = AlertDialog.Builder(activity).setTitle(activity.getString(R.string.continuations))
                .setView(ScrollView(activity).apply { addView(panel) }).setNegativeButton(activity.getString(R.string.close), null).create()
            for (child in children) {
                val option = source[child]
                val title = if (option == null) activity.getString(R.string.personal) + r.game.coordinate(r.game.move(child)?.point)
                    else (if (option.highlighted) "★ " else "") +
                        "${option.number} · ${r.game.coordinate(option.move.point)} · ${option.preference?.label?.let(activity::getString) ?: activity.getString(R.string.unrated)}"
                choiceChip(panel, title, option?.preference?.screenRgb ?: 0x605b69) {
                    dialog.dismiss()
                    if (r.node === start) navigate(r, child)
                }
                val preview = listOf(josekiLabels(activity, child), child["C"]).filter(String::isNotBlank).joinToString(" ")
                if (preview.isNotBlank() || josekiSources(child).isNotBlank()) {
                    activity.button(preview.take(105) + if (preview.length > 105) activity.getString(R.string.more) else activity.getString(R.string.details), panel) {
                        dialog.dismiss()
                        if (r.node === start) explanation(r, child)
                    }.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                }
            }
            dialog.show()
            return
        }
        choose(activity.getString(R.string.continuations), children.mapIndexed { i, node ->
            val move = r.game.move(node)
            listOf(if (move == null) activity.getString(R.string.setup_annotation) else listOfNotNull(source[node]?.number?.toString(), r.game.coordinate(move.point)).joinToString(" · "),
                if (node[PERSONAL].isNotEmpty()) activity.getString(R.string.personal_detail)
                else if (r.entry.source == LibrarySource.JOSEKIPEDIA) "Josekipedia"
                else if (i == 0) activity.getString(R.string.original) else activity.getString(R.string.variation),
                josekiClass(node)?.let(activity::getString).orEmpty(), if (node["C"].isNotBlank()) activity.getString(R.string.explanation) else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
        }) { navigate(r, children[it]) }
    }

    private fun resolve(r: StudyReview, save: Boolean) {
        if (takeover != null) { cancelAnalysis(r); takeover = null }
        if (save) persistAnalysis(r, evals.filterKeys(r::isDraft))
        r.resolve(save)
        r.inputLocked = false
        evals.keys.retainAll(r.game.root.flow().toSet())
        redraw(r)
    }

    private fun withSavedOrDiscarded(r: StudyReview, action: () -> Unit) {
        if (!r.hasDrafts) { action(); return }
        AlertDialog.Builder(activity).setTitle(activity.getString(R.string.save_review_variations))
            .setNeutralButton(activity.getString(R.string.keep_editing), null)
            .setNegativeButton(activity.getString(R.string.discard)) { _, _ -> activity.safe { resolve(r, false); action() } }
            .setPositiveButton(activity.getString(R.string.save)) { _, _ -> activity.safe { resolve(r, true); action() } }.show()
    }

    fun leave(action: () -> Unit) {
        val r = review
        if (r == null) { action(); return }
        withSavedOrDiscarded(r) {
            analyzer?.close()
            takeover = null
            fullReview = null
            josekiToken++
            josekiBusy = false
            review = null
            service?.reviewBoard(null)
            if (entry?.id == r.entry.id) entry = r.entry.copy(game = r.game)
            action()
        }
    }

    fun close() {
        retireSearch()
        analyzer?.close()
        service?.reviewBoard(null)
        io.shutdownNow()
        handler.removeCallbacksAndMessages(null)
    }

    private fun evaluation(panel: LinearLayout, value: StudyEvaluation) {
        heading(value.engine, panel)
        val summary = value.text(activity).substringAfter('\n', "")
        if (summary.isNotEmpty()) activity.text(summary, panel)
        value.result.optString("recordedText").takeIf { it.isNotBlank() }?.let { activity.text(it, panel) }
    }

    private fun performance(r: StudyReview, filter: Int = 0) {
        val line = r.node.ancestors() + r.game.main(r.node).drop(1).takeWhile { r.insidePersonalLine || it[PERSONAL].isEmpty() }
        val data = line.mapNotNull { n -> (evals[n] ?: recordedAnalysis(r.game, n).firstOrNull())?.let { n to it } }.toMap()
        val moves = reviewedMoves(r.game, line, data).groupBy { it.evaluation.sourceKey() }
            .maxByOrNull { it.value.size }?.value.orEmpty()
        val panel = activity.column()
        val dialog = AlertDialog.Builder(activity).setTitle(activity.getString(R.string.game_performance)).setView(ScrollView(activity).apply { addView(panel) })
            .setNegativeButton(activity.getString(R.string.close), null).create()
        val total = line.count { r.game.move(it) != null }
        val complete = total > 0 && moves.size == total
        activity.text((if (complete) activity.getString(R.string.complete) else activity.getString(R.string.partial)) + activity.getString(R.string.moves_on_this_line, moves.size, total), panel)
        moves.firstOrNull()?.let { activity.text(it.evaluation.sourceKey(), panel) }
        fun percent(n: Int, count: Int) = if (count == 0) "—" else "%.1f%%".format(n * 100.0 / count)
        for (color in 1..2) {
            val side = moves.filter { it.move.color == color }
            val count = line.count { r.game.move(it)?.color == color }
            val name = if (color == 1) activity.getString(R.string.black_detail) else activity.getString(R.string.white_detail)
            heading("$name · ${side.size}/$count · ${percent(side.size, count)}", panel)
            if (side.isEmpty()) continue
            val ranked = side.filter { it.top != null }
            activity.text(activity.getString(R.string.accuracy) + (accuracy(side)?.let { "%.1f / 100".format(it) } ?: "—") +
                activity.getString(R.string.mean_loss_f_pt).format(side.map { it.loss }.average()) +
                activity.getString(R.string.top_move_top_katrain_approved_ranked, percent(ranked.count { it.top == true }, ranked.size), percent(ranked.count { it.topFive == true }, ranked.size), percent(ranked.count { it.approved == true }, ranked.size), ranked.size) +
                lossLevels.dropLast(1).joinToString("  ") { level -> "≥${formatPoints(level)}: ${side.count { it.level == level }}" }, panel)
        }
        activity.text(activity.getString(R.string.each_loss_counts_once_at_its_highest), panel).textSize = 13f
        activity.button(activity.getString(R.string.analyze_this_line), panel) {
            dialog.dismiss()
            selectEngine(activity.getString(R.string.review_this_line)) { requestFull(r, it, line.asSequence()) }
        }
        val mistakes = moves.filter { it.loss >= .5 && (filter == 0 || it.move.color == filter) }.sortedByDescending { it.loss }
        heading(activity.getString(R.string.mistakes_largest_first), panel)
        activity.row(panel).also { row ->
            fun choice(label: String, side: Int) {
                activity.rowButton(row, label, selected = filter == side) { dialog.dismiss(); performance(r, side) }
            }
            choice(activity.getString(R.string.all), 0); choice(activity.getString(R.string.black_detail), 1); choice(activity.getString(R.string.white_detail), 2)
            r.entry.userColor?.let { choice(activity.getString(R.string.mine), if (it == "B") 1 else 2) }
        }
        fun visit(i: Int, practice: Boolean = false) {
            val m = mistakes[i]
            dialog.dismiss()
            if (review !== r) return
            r.mode = if (practice) ReviewMode.GUESS else ReviewMode.GUIDED
            r.showAI = !practice
            r.hint = false
            r.analysisLayer = BoardAnalysis.BEST
            navigate(r, m.before)
            r.feedback = if (practice) activity.getString(R.string.find_a_better_move) else activity.getString(R.string.played_pt_lost, m.played, "%.1f".format(m.loss)) +
                (m.winChange?.let { activity.getString(R.string.f_pp).format(it) } ?: "") +
                (m.realized?.let { activity.getString(R.string.f_pt_lost_after_reply).format(it) } ?: "")
            mistakeActions = { controls ->
                activity.row(controls).also { row ->
                    activity.rowButton(row, activity.getString(R.string.mistake)) { visit(i - 1) }.isEnabled = i > 0
                    activity.rowButton(row, activity.getString(R.string.practice)) { visit(i, true) }
                    activity.rowButton(row, activity.getString(R.string.mistake_detail)) { visit(i + 1) }.isEnabled = i < mistakes.lastIndex
                }
            }
            redraw(r)
        }
        mistakes.forEachIndexed { i, move ->
            val color = if (move.move.color == 1) activity.getString(R.string.black_detail) else activity.getString(R.string.white_detail)
            activity.button(activity.getString(R.string.pt, move.number, color, move.played, "%.1f".format(move.loss)), panel) { visit(i) }
        }
        dialog.show()
    }

    private fun analysisActions(r: StudyReview) {
        choose(activity.getString(R.string.ai_analysis), listOf(activity.getString(R.string.analyze_this_position), activity.getString(R.string.review_the_main_line), activity.getString(R.string.regional_analysis), activity.getString(R.string.kifubara_hosted_sgf_review_experimental))) {
            when (it) {
                0 -> selectEngine(activity.getString(R.string.analyze_this_position)) { provider -> requestPosition(r, provider) }
                1 -> selectEngine(activity.getString(R.string.review_the_main_line)) { provider -> requestFull(r, provider) }
                2 -> region(requireNotNull(service), r.entry, r.game, r.node, r)
                else -> hostedReview(r)
            }
        }
    }

    private fun hostedReview(r: StudyReview) {
        AlertDialog.Builder(activity).setTitle(activity.getString(R.string.send_sgf_to_kifubara))
            .setMessage(activity.getString(R.string.the_saved_game_including_its_comments_and))
            .setNegativeButton(activity.getString(R.string.cancel), null)
            .setPositiveButton(activity.getString(R.string.send_sgf)) { _, _ -> activity.safe {
                val sgf = r.savedSgf()
                jobMessage = activity.getString(R.string.uploading_sgf_to_kifubara)
                redraw(r)
                background({ sources.hostedReview(sgf, r.entry.source) }) { result ->
                    if (review !== r) return@background
                    result.onSuccess { url ->
                        jobMessage = activity.getString(R.string.hosted_review_ready)
                        activity.safe { activity.websiteOnPhone(activity.getString(R.string.kifubara_hosted_review), url) }
                    }.onFailure { jobMessage = it.message ?: activity.getString(R.string.kifubara_upload_failed) }
                    redraw(r)
                }
            } }.show()
    }

    private fun selectEngine(title: String, action: (StudyEngine) -> Unit) {
        val providers = listOf(engine) + StudyEngine.entries.filter { it != engine }
        val s = service ?: return
        val configured = providers.map { !s.credentials.get(it.credential).isNullOrBlank() }
        choose(title, providers.mapIndexed { i, p -> if (configured[i]) p.title(activity) else activity.getString(R.string.set_up_detail, p.title(activity)) }) { index ->
            val provider = providers[index]
            if (provider == StudyEngine.LOCAL) {
                val position = review?.node
                activity.withComputer(s) { if (position === review?.node) { engine = provider; action(provider) } }
            } else if (configured[index]) { engine = provider; action(provider) }
            else activity.configureProvider(s, provider.credential)
        }
    }

    private fun requestPosition(r: StudyReview, provider: StudyEngine) {
        val position = r.node
        val query = r.game.query(r.position, service?.visits ?: 64)
        check(fullReview == null && analyzer?.busy != true) { activity.getString(R.string.cancel_or_wait_for_the_active_analysis) }
        jobMessage = activity.getString(R.string.analyzing_move, r.position.count, provider.title(activity))
        analyzer?.analyze(provider, query) { result ->
            if (review !== r) return@analyze
            result.onSuccess {
                if (position in r.game.root.flow()) evals[position] = it
                if (r.node === position) r.showAI = true
                jobMessage = ""
            }.onFailure { jobMessage = it.message ?: activity.getString(R.string.position_analysis_failed) }
            redraw(r)
        }
        redraw(r)
    }

    private fun requestFull(r: StudyReview, provider: StudyEngine,
                            line: Sequence<StudyNode> = r.game.main().takeWhile { it[PERSONAL].isEmpty() }) {
        check(fullReview == null && analyzer?.busy != true) { activity.getString(R.string.cancel_or_wait_for_the_active_analysis) }
        val main = line.filter { it === r.game.root || r.game.move(it) != null ||
            listOf("AB", "AW", "AE", "PL").any(it.properties::containsKey) }.toList()
        require(main.isNotEmpty())
        fullReview = main
        var complete = 0
        fun step() {
            if (review !== r || fullReview !== main) return
            if (complete == main.size) {
                fullReview = null
                jobMessage = activity.getString(R.string.full_review_complete_positions, complete)
                redraw(r)
                return
            }
            val node = main[complete]
            val query = runCatching { r.game.query(r.game.position(node), service?.visits ?: 64) }.getOrElse {
                fullReview = null
                jobMessage = activity.getString(R.string.stopped_after_positions, complete, main.size, it.message.orEmpty())
                redraw(r)
                return
            }
            jobMessage = activity.getString(R.string.positions_reviewed, provider.title(activity), complete, main.size)
            analyzer?.analyze(provider, query) { result ->
                if (fullReview !== main || review !== r) return@analyze
                result.onSuccess {
                    evals[node] = it
                    complete++
                    r.showAI = true
                    handler.post { step() }
                }.onFailure {
                    fullReview = null
                    jobMessage = activity.getString(R.string.stopped_after_positions, complete, main.size, it.message.orEmpty())
                    redraw(r)
                }
            }
            redraw(r)
        }
        step()
    }

    private fun cancelAnalysis(r: StudyReview) {
        analyzer?.close()
        fullReview = null
        if (takeover != null) { takeover = null; r.inputLocked = false }
        jobMessage = activity.getString(R.string.analysis_cancelled)
        redraw(r)
    }

    private fun persistAnalysis(r: StudyReview, values: Map<StudyNode, StudyEvaluation>) {
        val before = values.keys.associateWith { it.properties[EVALUATION] }
        try {
            for ((node, value) in values) {
                val json = value.result.toString()
                if (json !in node.values(EVALUATION)) node.append(EVALUATION, json)
            }
            if (values.keys.any { !r.isDraft(it) }) r.persistTree()
        } catch (error: Exception) {
            for ((node, old) in before) if (old == null) node.properties.remove(EVALUATION) else node.properties[EVALUATION] = old
            throw error
        }
    }

    private fun saveAnalysis(r: StudyReview) {
        persistAnalysis(r, evals)
        jobMessage = if (evals.keys.any(r::isDraft))
            activity.getString(R.string.analysis_in_the_temporary_line_will_be)
            else activity.getString(R.string.analysis_saved_to_this_game)
        redraw(r)
    }

    private fun takeoverSettings(s: TrainingService, r: StudyReview) {
        check(fullReview == null && analyzer?.busy != true) { activity.getString(R.string.cancel_or_wait_for_the_active_analysis) }
        check(!josekiBusy) { activity.getString(R.string.wait_for_the_current_study_position_to) }
        choose(activity.getString(R.string.play_as), listOf(activity.getString(R.string.black_detail), activity.getString(R.string.white_detail))) { side ->
            selectEngine(activity.getString(R.string.opponent_engine)) { provider ->
                if (provider != StudyEngine.LOCAL) beginTakeover(r, Takeover(side + 1, provider, r.node))
                else s.reviewLocalCapabilities { result ->
                    if (review !== r) return@reviewLocalCapabilities
                    result.onSuccess { caps ->
                        if (!caps.optBoolean("local")) { notify(activity.getString(R.string.start_the_companion_with_local_katago)); return@onSuccess }
                        val options = if (caps.optBoolean("human_model")) listOf(activity.getString(R.string.full_strength), activity.getString(R.string.human_sl_rank)) else listOf(activity.getString(R.string.full_strength))
                        choose(activity.getString(R.string.katago_strength), options) { strength ->
                            if (strength == 0) beginTakeover(r, Takeover(side + 1, provider, r.node))
                            else {
                                val fields = activity.column()
                                val rank = activity.field(activity.getString(R.string.human_sl_rank_k_d), fields, value = "7k")
                                activity.form(activity.getString(R.string.human_sl_rank), fields) {
                                    val value = rank.text.toString().trim().lowercase()
                                    rankNumber(value)
                                    beginTakeover(r, Takeover(side + 1, provider, r.node, value))
                                }
                            }
                        }
                    }.onFailure(::failure)
                }
            }
        }
    }

    private fun takeoverConnection(r: StudyReview, match: Takeover) {
        val s = service ?: return
        fun show(message: String) {
            if (review !== r || takeover !== match || activity.isFinishing || activity.isDestroyed) return
            AlertDialog.Builder(activity).setTitle(activity.getString(R.string.connection, match.engine.title(activity))).setMessage(message)
                .setNegativeButton(activity.getString(R.string.close), null)
                .setPositiveButton(activity.getString(R.string.configure)) { _, _ -> activity.safe { activity.configureProvider(s, match.engine.credential) } }
                .show()
        }
        if (match.engine == StudyEngine.LOCAL) s.reviewLocalCapabilities { result ->
            show(result.fold(
                { if (it.optBoolean("local")) activity.getString(R.string.the_paired_companion_responded_and_offers_local)
                    else activity.getString(R.string.the_paired_companion_responded_start_local_katago) },
                { engineFailure(it) }))
        } else show(match.failure.orEmpty())
    }

    private fun engineFailure(error: Throwable): String {
        val detail = error.message.orEmpty()
        return when {
            error is java.net.SocketTimeoutException ->
                activity.getString(R.string.the_engine_did_not_respond_in_time)
            error is java.io.IOException ->
                activity.getString(R.string.izis_open_go_could_not_reach_the)
            else -> detail.ifBlank { activity.getString(R.string.the_engine_could_not_choose_a_move) }
        }
    }

    private fun beginTakeover(r: StudyReview, game: Takeover) {
        r.game.query(r.position, 1)
        if (r.mode == ReviewMode.BROWSE) r.mode = ReviewMode.GUIDED
        takeover = game
        service?.reviewBoard(r) { physicalMove(it) }
        r.inputLocked = true
        jobMessage = activity.getString(R.string.match_the_board_to_the_selected_position)
        redraw(r)
    }

    private fun aiTurn(r: StudyReview) {
        val game = takeover ?: return
        if (analyzer?.busy != false) return
        game.failure = null
        val twoPasses = r.aiGameOver(game.origin)
        if (twoPasses || r.position.next == game.side) {
            r.inputLocked = twoPasses
            jobMessage = if (twoPasses) activity.getString(R.string.both_players_passed_return_to_review_to) else activity.getString(R.string.your_turn)
            redraw(r)
            return
        }
        val origin = r.node
        val size = r.game.size
        val query = r.game.query(r.position, game.speed?.visits ?: if (game.rank == null) 400 else 64)
        if (game.engine == StudyEngine.LOCAL) {
            query.put("opponentMove", true)
            game.speed?.let { query.put("opponentMaxTime", it.seconds) }
        }
        if (game.rank != null) query.put("humanRank", game.rank)
        r.inputLocked = true
        jobMessage = activity.getString(R.string.is_choosing_a_move, game.engine.label)
        analyzer?.analyze(game.engine, query) { outcome ->
            if (review !== r || takeover !== game || origin !== r.node) return@analyze
            val result = outcome.mapCatching { analysis ->
                val candidates = if (game.rank == null) {
                    val moves = analysis.result.optJSONArray("moveInfos") ?: error(activity.getString(R.string.engine_supplied_no_candidates))
                    (0 until moves.length()).map { moves.getJSONObject(it).getString("move") }
                } else {
                    val policy = analysis.result.optJSONArray("humanPolicy") ?: error(activity.getString(R.string.the_engine_did_not_return_human_sl))
                    require(policy.length() == size * size + 1) { activity.getString(R.string.invalid_human_sl_policy) }
                    (0 until policy.length()).mapNotNull { index ->
                        val weight = policy.optDouble(index)
                        if (!weight.isFinite() || weight <= 0) null else {
                            val coordinate = if (index == size * size) "pass" else r.game.coordinate((size - 1 - index / size) * size + index % size)
                            coordinate to (-kotlin.math.ln(1 - kotlin.random.Random.nextDouble()) / weight)
                        }
                    }.sortedBy { it.second }.map { it.first }
                }
                val chosen = candidates.firstOrNull { coordinate ->
                    runCatching { r.game.legal(r.position, GoMove(r.position.next, r.game.coordinate(coordinate))) }.isSuccess
                } ?: error(activity.getString(R.string.engine_supplied_no_legal_move))
                r.play(r.game.coordinate(chosen), forceVariation = true)
                evals[origin] = analysis
                chosen
            }
            result.onSuccess {
                r.inputLocked = false
                jobMessage = activity.getString(R.string.played, game.engine.label, it)
                val ended = r.aiGameOver(game.origin)
                if (ended) { jobMessage += activity.getString(R.string.both_players_passed_return_to_review_to_detail); r.inputLocked = true }
            }.onFailure {
                game.failure = engineFailure(it)
                jobMessage = game.failure.orEmpty()
            }
            redraw(r)
        }
        redraw(r)
    }
}
