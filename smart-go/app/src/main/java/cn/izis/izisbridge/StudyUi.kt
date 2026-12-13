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
    val screenTitle get() = if (takeover == null) "Review" else "Match"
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
    private fun failure(problem: Throwable) = notify(problem.message?.take(220) ?: "Request failed")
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
        }.setNegativeButton("Close", null).show()
    }

    fun openCollection(name: String) {
        clearLibraryFilters()
        filter = name
        search = ""
        activity.go("Library")
    }

    private val layouts = listOf("Compact list", "Thumbnails", "Grid")
    private val layout get() = activity.uiPrefs.getString("libraryLayout", "Thumbnails")

    fun layoutSelector(bar: LinearLayout) {
        activity.toolbarButton(bar, "$layout  ▾", 126) {
            choose("Library layout", layouts) { index ->
                activity.uiPrefs.edit().putString("libraryLayout", layouts[index]).apply()
                activity.go("Library")
            }
        }.contentDescription = "Library layout, $layout"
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
                        else choose("Source versions", versions.map {
                            "${it.title}\n${origin(it)} · ${recordTags(it)}" + if (it.favorite) " · Favorite" else ""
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
                    record.moveCount.takeIf { it >= 0 }?.let { "$it moves" }, record.outcome)
                val date = record.date.takeUnless { it.equals("none", true) || it == "?" }.orEmpty()
                val source = listOf(date, record.sourceLabel, if (!record.offline) "Online" else "",
                    if (versions.size > 1) "${versions.size} source versions" else "",
                    if (versions.size > 1 && versions.any { it.favorite }) "★" else "",
                    if (record.comments) "Comments" else "", record.analysis)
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
                        contentDescription = if (record.favorite) "Remove ${record.title} from favorites" else "Favorite ${record.title}"
                    }
                }
                if (record.resumable) {
                    activity.rowButton(activity.row(card), "Continue game", selected = true) {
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
                activity.rowButton(bar, name, selected = filter == name) {
                    filter = name
                    cwiCollection = null
                    indexedPage = 0
                    activity.go("Library")
                }
        }
        val input = activity.field("Search games", activity.body, value = search)
        input.isSingleLine = true
        activity.row().also { bar ->
            activity.rowButton(bar, "Unfinished", selected = filter == "Unfinished") { openCollection("Unfinished") }
            activity.rowButton(bar, "Filters") { filters() }
            activity.rowButton(bar, "Sources") { activity.go(if (filter == "Historical") "Historical Sources" else "Library sources") }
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
            val status = activity.text("Searching collection…", list)
            val progress = object : Runnable {
                override fun run() {
                    if (!current()) return
                    status.text = if (s.library.historical.upgrading)
                        "Updating Library indexes. This only happens once." else "Searching collection…"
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
                if (groups.isNotEmpty()) activity.text("Page ${page + 1}  ·  $tab", list).apply {
                    textSize = 14f
                    setTextColor(activity.palette.muted)
                }
                if (errors > 0) activity.text("Some game records could not be read. Their saved data was kept.", list)
                if (groups.isEmpty()) {
                    activity.text(if (tab == "Favorites" && search.isBlank()) "No favorites match. Star a game in your Library to find it here." else "No matching games", list)
                    if (search.isNotBlank() || criteria.source != null || criteria.size != null || flag != "Any content" ||
                        playerFilter.isNotBlank() || eventFilter.isNotBlank() || yearFilter != null || cwiCollection != null)
                        activity.button("Clear search and filters", list) { openCollection(tab) }
                }
                libraryCards(s, list, groups.take(LIBRARY_PAGE), signal)
                if (page > 0 || groups.size > LIBRARY_PAGE) activity.row(list).also { row ->
                    if (page > 0) activity.rowButton(row, "Previous games") { indexedPage--; activity.go("Library") }
                    if (groups.size > LIBRARY_PAGE) activity.rowButton(row, "More games") { indexedPage++; activity.go("Library") }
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
                        }.onFailure { status.text = "Could not load this collection. Change the search or try again."; failure(it) }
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
        record.id.startsWith("cwi-") -> "Online catalog"
        record.source == LibrarySource.ELF && record.metadata.optString("attribution").contains("smartgo.com") -> "Publisher download"
        record.source in listOf(LibrarySource.GOGOD, LibrarySource.CWI) -> "Collection import"
        record.source.historical || record.source in listOf(LibrarySource.SGF, LibrarySource.FOX) -> "Imported file"
        else -> record.sourceLabel
    }
    private fun recordTags(record: LibraryGame) = listOf(
        if (filter == "Unfinished") "Continue game" else record.sourceLabel,
        record.moveCount.takeIf { it >= 0 }?.let { "$it moves" }.orEmpty(), record.outcome, record.matchDetails,
        record.legacy?.optLong("saved_at")?.let { java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(it)) } ?: record.date,
        record.size.takeIf { it > 0 }?.let { "$it×$it" }.orEmpty(), if (record.comments) "Comments" else "", record.analysis.replace("Complete AI", "AI at every move").replace("Partial AI", "AI at some moves"),
        if (record.offline) "Offline" else "Online").filter(String::isNotBlank).joinToString(" · ")

    private fun filters() {
        fun change() { indexedPage = 0; activity.go("Library") }
        fun field(label: String, initial: String, apply: (String) -> Unit) {
            val panel = activity.column()
            val input = activity.field(label, panel, value = initial)
            activity.form(label, panel) { apply(input.text.toString().trim()); change() }
        }
        choose("Library filters", listOf("Source", "Board size", "Year or date prefix", "Player", "Tournament or event", "Game content", "Sort", "Clear filters")) { option ->
            when (option) {
                0 -> {
                    val sources = LibrarySource.entries.filter { it != LibrarySource.JOSEKIPEDIA }
                    choose("Source", listOf("Any source") + sources.map { it.label }) {
                        sourceFilter = sources.getOrNull(it - 1); change()
                    }
                }
                1 -> field("Board size (blank for any)", sizeFilter?.toString().orEmpty()) {
                    val size = it.toIntOrNull()
                    require(it.isEmpty() || size != null && size in 2..25) { "Enter a board size from 2 to 25" }
                    sizeFilter = size
                }
                2 -> field("Year or date prefix, e.g. 193 or 1933-04", yearFilter.orEmpty()) { yearFilter = it.ifBlank { null } }
                3 -> field("Player", playerFilter) { playerFilter = it }
                4 -> field("Tournament or event", eventFilter) { eventFilter = it }
                5 -> {
                    val choices = listOf("Any content", "With comments", "Any AI analysis", "Complete AI", "Partial AI", "Favorites", "Offline", "Online only")
                    choose("Game content", choices.map { it.replace("Complete AI", "AI at every move").replace("Partial AI", "AI at some moves") }) { flag = choices[it]; change() }
                }
                6 -> {
                    val choices = listOf("Newest first", "Oldest first", "Title", "Source", "Board size", "Comments", "AI coverage", "Favorites")
                    choose("Sort games", choices) { sort = choices[it]; change() }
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
        activity.button(if (savedPath(record).isNotEmpty()) "Resume review" else "Review game") { openReview(s, record) }
        for ((label, key) in listOf("Black" to "PB", "White" to "PW", "Event" to "EV", "Result" to "RE",
            "Rules" to "RU", "Komi" to "KM", "Source" to "SO", "Copyright" to "CP")) {
            val value = record.meta(key)
            if (value.isNotBlank()) activity.text("$label · $value")
        }
        record.metadata.optString("participants").takeIf { it.isNotBlank() && record.meta("PB").isBlank() }
            ?.let { activity.text("Players · $it") }
        record.metadata.optString("attribution").takeIf(String::isNotBlank)?.let { activity.text(it) }
        if (record.meta("GC").isNotBlank()) activity.text(record.meta("GC"))
        if (record.id.startsWith("cwi-") && !record.offline) activity.button("Save offline") {
            materialize(record) { loaded -> s.library.update(loaded, "keep", true); openDetails(loaded) }
        }
        record.legacy?.takeIf { record.resumable }?.let { legacy ->
            activity.button("Continue match") { activity.continueGame(s, legacy) }
        }
        activity.row().also { bar ->
            activity.rowButton(bar, if (record.favorite) "★ Favorite" else "☆ Favorite", selected = record.favorite) {
                materialize(record) {
                    s.library.update(it, "favorite", !it.favorite)
                    openDetails(it)
                }
            }
            activity.rowButton(bar, "Rename") {
                materialize(record) {
                    val fields = activity.column()
                    val name = activity.field("Display name", fields, value = it.overlay.optString("title"))
                    activity.form("Rename game", fields) {
                        s.library.update(it, "title", name.text.toString().trim().take(100))
                        openDetails(it)
                    }
                }
            }
        }
        activity.button(if (record.mine) "Remove from My Games" else "Add to My Games") {
            materialize(record) { s.library.update(it, "mine", !it.mine); openDetails(it) }
        }
        activity.button("Export SGF") { materialize(record) { activity.export(reference(it).root.sgf()) } }
        record.legacy?.takeUnless(s::isOpen)?.let { legacy ->
            activity.button("Delete saved game") {
                AlertDialog.Builder(activity).setTitle("Delete ${record.title}?").setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ -> activity.safe {
                        s.deleteSaved(legacy) { ok -> if (ok) activity.go("Library") else activity.showNotice(s) }
                    } }.show()
            }
        }
    }

    private fun reference(record: LibraryGame) = requireNotNull(record.game) { "This SGF could not be opened" }

    private fun materialize(record: LibraryGame, done: (LibraryGame) -> Unit) {
        val s = service ?: return
        if (record.game != null || (!record.indexed && record.source != LibrarySource.OGS)) { done(record); return }
        val page = activity.page
        if (!record.offline) notify("Loading ${record.sourceLabel} game…")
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
        heading("IZIS Board")
        activity.text("Games saved on this board appear automatically.")
        activity.button("Refresh desktop games") { activity.withComputer(s) { s.desktopCommand("library") { ok ->
            sourceStatus = if (ok) "Desktop games refreshed" else s.notice.ifBlank { "Desktop unavailable" }
            if (activity.page == "Library sources") activity.go("Library sources")
        } } }
        heading("OGS")
        activity.text("Link your public game history using the numeric player ID in your OGS profile link.")
        val player = activity.field("OGS player ID", activity.body, value = s.library.ogsPlayer)
        activity.button(if (sourceBusy) "Refreshing…" else "Link / refresh OGS") {
            syncOgs(s, player.text.toString().trim(), 1)
        }.isEnabled = !sourceBusy
        nextOgsPage?.let { page -> activity.button("Load older OGS games") { syncOgs(s, s.library.ogsPlayer, page) }.isEnabled = !sourceBusy }
        if (sourceStatus.isNotBlank()) activity.text(sourceStatus)
        heading("Fox Weiqi")
        activity.text("Export a game as SGF in Fox Weiqi, then import it here. Account sync is unavailable.")
        activity.button("Import Fox SGF") { pick(LibrarySource.FOX) }
        activity.button("Historical Sources") { activity.go("Historical Sources") }
        heading("SGF files")
        activity.button("Import SGF") { pick(LibrarySource.SGF) }
    }

    private fun historicalSources(s: TrainingService) {
        val free = android.text.format.Formatter.formatFileSize(activity, activity.filesDir.usableSpace)
        activity.text("$free available on this device. The full CWI import used about 1.2 GB during indexing.")
        heading("Andries Brouwer / CWI")
        activity.text("Browse public collections. Opening a collection indexes the metadata on its page. Individual SGFs download when opened.")
        activity.row().also { row ->
            activity.rowButton(row, "Players") { browseCwi(s, false) }
            activity.rowButton(row, "Tournaments") { browseCwi(s, true) }
        }
        activity.button("CWI archive website · phone QR") { activity.websiteOnPhone("CWI archive downloads", CWI_INDEX) }
        activity.button("Import CWI ZIP or .tar.gz") { pick(LibrarySource.CWI, archive = true) }
        heading("ELF OpenGo / GoGoD")
        activity.text("Download one annotated GoGoD record by game ID. Recorded ELF analysis is shown in Review.")
        activity.button("Download a GoGoD / ELF game") {
            val fields = activity.column()
            val name = activity.field("GoGoD game ID", fields)
            activity.form("Download an ELF game", fields) {
                val id = name.text.toString().trim()
                notify("Downloading ELF SGF…")
                background({ sources.historicalGame(id) }) { result ->
                    result.onSuccess { bytes -> activity.safe { importBytes(s, bytes, LibrarySource.ELF, false,
                        "SmartGo / ELF OpenGo · https://smartgo.com/gogod/?sgf=$id") } }.onFailure(::failure)
                }
            }
        }
        heading("Kifubara")
        activity.text("Browse the external catalog on your phone, then import an SGF here.")
        activity.button("Kifubara catalog · phone QR") { activity.websiteOnPhone("Kifubara catalog", KIFUBARA_GAMES) }
        activity.button("Import Kifubara SGF") { pick(LibrarySource.KIFUBARA) }
        heading("GoGoD collection")
        activity.text("Import a ZIP of SGFs that you obtained from GoGoD. Imported games are stored on this device.")
        activity.button("GoGoD website · phone QR") { activity.websiteOnPhone("GoGoD website", GOGOD_HOME) }
        activity.button("Import GoGoD ZIP") { pick(LibrarySource.GOGOD, archive = true) }
        activity.button("Import other historical SGF") { pick(LibrarySource.HISTORICAL) }
    }

    private fun browseCwi(s: TrainingService, tournaments: Boolean) {
        fun show(collections: List<CwiCollection>) {
            val options = collections.filter { it.tournament == tournaments }
            check(options.isNotEmpty()) { "CWI did not list any matching collections" }
            choose(if (tournaments) "CWI tournaments" else "CWI players", options.map { it.title }) { index ->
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
        notify("Indexing ${collection.title}…")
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
                        notify("${page.games.size} CWI games indexed")
                        activity.go("Library")
                    }
                    page.sections.isNotEmpty() -> choose(collection.title, page.sections.map { it.title }) {
                        loadCwiCollection(s, page.sections[it])
                    }
                    else -> cwiFallback(collection, "This page does not list direct SGF downloads.")
                }
            }.onFailure { cwiFallback(collection, it.message ?: "CWI collection unavailable") }
        }
    }

    private fun cwiFallback(collection: CwiCollection, message: String) {
        AlertDialog.Builder(activity).setTitle(collection.title).setMessage(message)
            .setNegativeButton("Close", null).setPositiveButton("Phone QR") { _, _ ->
                activity.safe { activity.websiteOnPhone(collection.title, collection.url) }
            }.show()
    }

    private fun syncOgs(s: TrainingService, player: String, page: Int) {
        require(player.matches(Regex("[1-9][0-9]{0,11}"))) { "Enter the numeric OGS player ID" }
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
                    sourceStatus = "${rows.size} OGS games indexed"
                }
            }.onFailure { sourceStatus = it.message ?: "OGS sync failed" }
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
        else choose("Who played this game?", listOf("I played", "Other players")) { open(it == 0) }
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
            val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readStudyDocument() } ?: error("Cannot open document")
            s.library.import(bytes, source, mine, attribution)
        }) { result -> result.onSuccess { imported(source, mine, "Imported $it SGF records") }.onFailure(::failure) }
    }

    private fun importArchive(s: TrainingService, source: LibrarySource, uri: Uri) {
        val cancelled = AtomicBoolean()
        val dialog = AlertDialog.Builder(activity).setTitle("Import ${source.label} archive")
            .setMessage("Checking SGF files…").setCancelable(false).setNegativeButton("Cancel", null).create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            cancelled.set(true)
            dialog.setMessage("Cancelling import…")
            it.isEnabled = false
        }
        background({
            val attribution = if (source == LibrarySource.CWI) "Andries Brouwer / CWI · $CWI_HOME" else "User-provided GoGoD · $GOGOD_HOME"
            activity.contentResolver.openInputStream(uri)?.use { stream ->
                s.library.historical.importArchive(source, stream, attribution, {
                    if (cancelled.get() || activity.isDestroyed) throw CancellationException()
                }, { count ->
                    if (count == 1 || count % 250 == 0) handler.post {
                        if (!cancelled.get() && dialog.isShowing) dialog.setMessage("${java.text.NumberFormat.getIntegerInstance().format(count)} SGF files checked\nGames appear when the import finishes.")
                    }
                })
            } ?: error("Cannot open archive")
        }) { result ->
            dialog.dismiss()
            result.onSuccess { imported(source, false, "${it.added} imported · ${it.existing} already present · ${it.skipped} invalid files skipped") }
                .onFailure { if (it is CancellationException) notify("Archive import cancelled") else failure(it) }
        }
    }

    private fun importBytes(s: TrainingService, bytes: ByteArray, source: LibrarySource, mine: Boolean, attribution: String = "") {
        background({ s.library.import(bytes, source, mine, attribution) }) { result ->
            result.onSuccess { imported(source, mine, if (it == 0) "Already in the Library" else "Imported $it SGF records") }.onFailure(::failure)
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
        activity.text(if (path.isEmpty()) "Start at the empty board and follow a continuation." else
            "Your study resumes at move ${record.game?.let { it.position(it.node(path)).count } ?: 0}.")

        activity.button(if (savedPath(record).isEmpty()) "Explore Josekipedia" else "Continue Josekipedia study") {
            openReview(s, record)
        }
        if (savedPath(record).isNotEmpty()) activity.button("Start at the empty board") {
            s.library.update(record, "position", JSONArray())
            openReview(s, record)
        }
        activity.text("Guided reveals the next moves. Guess keeps them hidden until you ask for a hint.").setTextColor(activity.palette.muted)
        val game = record.game ?: return
        val favorites = game.root.flow().filter { it[STUDY_FAVORITE] == "1" }.toList()
        if (favorites.isNotEmpty()) {
            heading("Favorite positions")
            favorites.forEach { node ->
                val moves = node.ancestors().mapNotNull(game::move)
                val label = if (moves.isEmpty()) "Empty board" else moves.joinToString(" · ") { game.coordinate(it.point) }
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
                if (r.feedback.startsWith("Josekipedia unavailable")) r.feedback = ""
                mergeJoseki(node, data)
                r.persistTree()
            }.onFailure(::failure) }.onFailure {
                r.feedback = "Josekipedia unavailable. Check your internet connection."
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
                    .setPositiveButton("Close", null).show()
            }
        }
        noteButton = activity.toolbarButton(bar, "Notes", width = 66) { editNote(r) }
        aiButton = activity.toolbarButton(bar, "Show AI review", width = 98) {
            r.showAI = !r.showAI
            r.pickedCandidate = null
            r.ledPage = 0
            redraw(r)
        }
        reviewMenu = activity.menuButton(bar, "Review menu") { anchor ->
            val actions = linkedMapOf<String, () -> Unit>("Board synchronization" to { boardSettings(s, r) })
            if (takeover == null) {
                if (!r.isJoseki || r.insidePersonalLine) actions["Score position"] = {
                    val estimate = availableAnalysis(r).firstNotNullOfOrNull { analysis ->
                        analysis.result.optJSONObject("rootInfo")?.optDouble("scoreLead")?.takeIf(Double::isFinite)
                            ?.let { "${scoreLeadText(it)} · ${analysis.engine}" }
                    }
                    activity.scoreReview(r.game, r.position, estimate)
                }
                actions["Play vs AI from here"] = { takeoverSettings(s, r) }
                if (!r.isJoseki) actions["Game performance"] = { performance(r) }
                actions["Run analysis"] = { analysisActions(r) }
                if (fullReview != null || analyzer?.busy == true) actions["Cancel analysis"] = { cancelAnalysis(r) }
                if (evals.isNotEmpty()) actions["Save generated analysis"] = { saveAnalysis(r) }
                if (r.children.size > 1 && (r.mode != ReviewMode.GUESS || r.hint)) {
                    actions["Continuations"] = { branches(r) }
                }
                actions["Previous comment"] = { comment(r, false) }
                actions["Next comment"] = { comment(r, true) }
                if (r.entry.source == LibrarySource.JOSEKIPEDIA) {
                    actions["Pass"] = { play(r, null) }
                    actions[if (r.node[STUDY_FAVORITE] == "1") "Remove favorite" else "Favorite position"] = {
                        r.favorite(); redraw(r)
                    }
                    if (r.node[JOSEKI].isNotEmpty()) {
                        if (r.mode != ReviewMode.GUESS || r.hint)
                            actions["Source details"] = { explanation(r, r.node) }
                        actions["Refresh continuations"] = { loadJoseki(r, true) }
                    }
                }
                actions["Export SGF"] = { activity.export(r.savedSgf()) }
            } else {
                actions["Discard AI play"] = {
                    AlertDialog.Builder(activity).setTitle("Discard this AI continuation?")
                        .setMessage("Review will return to the position where you started playing.")
                        .setNegativeButton("Keep playing", null).setPositiveButton("Discard") { _, _ ->
                            activity.safe { finishTakeover(r, discard = true) }
                        }.show()
                }
            }
            PopupMenu(activity, anchor).apply {
                actions.keys.forEach { menu.add(it) }
                setOnMenuItemClickListener { item ->
                    actions[item.title.toString()]?.let { activity.safe(it) }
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
        return josekiLabels(r.node).let { labels -> listOf(labels, text).filter(String::isNotBlank).joinToString("\n") }
    }

    private fun editNote(r: StudyReview) {
        val at = r.node
        val container = activity.column()
        val note = activity.field("Personal note for move ${r.position.count}", container, value = at[NOTE])
        note.isSingleLine = false
        note.minLines = 3
        originalComment(r).takeIf(String::isNotBlank)?.let { comment ->
            activity.text(if (r.entry.source == LibrarySource.JOSEKIPEDIA) "Josekipedia explanation" else "Original comments", container)
                .setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            activity.text(comment, container).apply {
                setLineSpacing(activity.dp(3).toFloat(), 1f)
                setTextIsSelectable(true)
            }
        }
        activity.form("Notes", container) { r.note(note.text.toString(), at); redraw(r) }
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
            text = if (r.node[NOTE].isNotBlank() || originalComment(r).isNotBlank()) "Notes •" else "Notes"
            visibility = if (match == null) View.VISIBLE else View.GONE
        }
        aiButton?.apply {
            text = if (r.showAI) "Hide AI review" else "Show AI review"
            visibility = if (analysis != null) View.VISIBLE else View.GONE
        }
        notesPreview?.apply {
            val note = r.node[NOTE]
            val original = originalComment(r)
            text = when {
                r.isJoseki -> listOfNotNull(
                    original.takeIf(String::isNotBlank)?.let { "Josekipedia explanation\n$it" },
                    note.takeIf(String::isNotBlank)?.let { "Personal note\n$it" }
                ).joinToString("\n\n")
                note.isNotBlank() -> "Note · $note"
                original.isNotBlank() -> original
                else -> ""
            }
            if (r.isJoseki && original.isNotBlank()) references(r, this)
            visibility = if (match == null && text.isNotBlank()) View.VISIBLE else View.GONE
        }
        reviewMenu?.contentDescription = if (match == null) "Review menu" else "Game menu"
        reviewPlayers.forEachIndexed { index, player ->
            val color = index + 1
            val label = if (match == null) r.entry.meta(if (color == 1) "PB" else "PW").ifBlank { "${r.game.size}×${r.game.size}" }
                else if (color == match.side) "You" else match.engine.label
            val details = "${pos.captures[color]} captures" + if (color == 2) "  ·  Komi ${formatPoints(r.game.komi)}" else ""
            activity.updatePlayerPanel(player, color, pos.next == color, label, details)
        }
        board?.apply {
            size = r.game.size
            expected = pos.board
            lastMove = r.game.move(r.node)?.point
            sgfMarks = r.game.markup(r.node)
            contentDescription = "${size} by ${size} board, move ${pos.count}"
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
            r.insideTemporary -> "Personal variation"
            r.node.ancestors().any { it[PERSONAL].isNotEmpty() } -> "Saved variation"
            r.entry.source == LibrarySource.JOSEKIPEDIA -> "Josekipedia"
            r.node.ancestors().any { it.parent != null && it !== it.parent?.children?.firstOrNull() } -> "Source variation"
            else -> "Original line"
        }
        positionLabel = "Move ${pos.count} · ${if (pos.next == 1) "Black" else "White"} to play · $branch" +
            (if (r.hasDrafts) " · Unsaved" else "")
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
            if (r.physical && pages > 1) lightPage = activity.button("Board lights ${r.ledPage + 1}/$pages", panel) {
                r.ledPage = (r.ledPage + 1) % pages
                redraw(r)
            }
            if (joseki.isNotEmpty()) josekiSummary(panel, r, joseki)
            if (displayed != null && layers.isNotEmpty()) analysisSummary(panel, r, displayed, layers, candidates)
            reviewNavigation(activity.dock, s, r)
            if (r.feedback.startsWith("Josekipedia unavailable") && !josekiBusy)
                activity.button("Retry Josekipedia", panel) { loadJoseki(r, true) }
            val fork = r.node.ancestors().firstOrNull { it.parent != null && it.parent?.children?.firstOrNull() !== it }
            if ((fork != null || r.node[PERSONAL].isNotEmpty()) && r.entry.source != LibrarySource.JOSEKIPEDIA) activity.button("Return to original continuation", panel) {
                val parent = (fork ?: r.node.ancestors().first { it[PERSONAL].isNotEmpty() }).parent ?: r.game.root
                navigate(r, parent.children.firstOrNull { it[PERSONAL].isEmpty() } ?: parent)
            }
            if (!r.isJoseki) moveSlider(panel, r)
            activity.row(panel).also { bar ->
                activity.rowButton(bar, "Analyze") { analysisActions(r) }
                if (!r.isJoseki && r.children.size > 1 && (r.mode != ReviewMode.GUESS || r.hint))
                    activity.rowButton(bar, "Continuations") { branches(r) }
            }
        } else matchControls(activity.dock, r, match)
        if (r.physical) {
            activity.row(panel).also { bar ->
                verify = activity.rowButton(bar, "Confirm colors") {
                    r.confirmColors()
                    s.reviewBoard(r) { physicalMove(it) }
                    refresh(s)
                }.apply { visibility = View.GONE }
                showCorrections = activity.rowButton(bar, "All corrections") {
                    AlertDialog.Builder(activity).setTitle("Board corrections").setMessage(r.correctionText)
                        .setPositiveButton("Close", null).show()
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
        activity.text("${options.size} continuations", panel).textSize = 14f
        val row = choiceStrip(panel)
        for (option in options) {
            val label = "${option.number} · ${r.game.coordinate(option.move.point)} · ${option.preference?.label ?: "Unrated"}"
            choiceChip(row, if (option.highlighted) "★ $label" else label, option.preference?.screenRgb ?: 0x605b69) { navigate(r, option.node) }
        }
    }

    private fun analysisSummary(panel: LinearLayout, r: StudyReview, evaluation: StudyEvaluation,
                                layers: List<BoardAnalysis>, candidates: List<StudyCandidate>) {
        if (layers.size > 1) activity.row(panel).also { bar ->
            for (layer in layers) {
                val label = when (layer) { BoardAnalysis.BEST -> "Candidates"; BoardAnalysis.POLICY -> "Policy"; else -> "Ownership" }
                activity.rowButton(bar, label, selected = r.analysisLayer == layer) {
                    r.analysisLayer = layer; r.pickedCandidate = null; r.ledPage = 0; redraw(r)
                }
            }
        }
        if (r.analysisLayer == BoardAnalysis.OWNERSHIP) {
            activity.text("Estimated ownership of empty points · green for Black, ivory for White", panel).textSize = 14f
        } else if (candidates.isNotEmpty()) {
            val label = if (r.analysisLayer == BoardAnalysis.POLICY) "Policy probability" else
                "Candidates · ${if (r.position.next == 1) "Black" else "White"} win chance"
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
        check(analyzer?.busy != true && fullReview == null) { "Finish or cancel the current analysis first" }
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
        val status = activity.text("Tap two opposite corners.", panel)
        val row = activity.row(panel)
        val options = activity.column()
        panel.addView(options)
        val dialog = AlertDialog.Builder(activity).setTitle("Regional analysis · Local KataGo")
            .setView(ScrollView(activity).apply { addView(panel) }).setNegativeButton("Clear and return", null).create()
        var first: Int? = null
        fun reset() {
            local.close()
            preview.optionLights = emptyList()
            grid.dots = emptyList()
            grid.invalidate()
            options.removeAllViews()
        }
        val analyze = activity.rowButton(row, "Analyze region") {
            val selection = grid.region ?: return@rowButton
            reset()
            status.text = "Searching inside the rectangle…"
            val query = preview.game.query(preview.position, s.visits).put("region", JSONArray(selection))
            activity.withComputer(s, cancelled = { status.text = "Cancelled" }) {
                if (dialog.isShowing) local.analyze(StudyEngine.LOCAL, query) { result ->
                    if (!dialog.isShowing) return@analyze
                    result.onSuccess { evaluation ->
                        if (evaluation.result.optJSONArray("region")?.toString() != JSONArray(selection).toString()) {
                            status.text = "Update your desktop companion for regional analysis."
                            return@onSuccess
                        }
                        val moves = studyCandidates(game, preview.position, BoardAnalysis.BEST, evaluation)
                        status.text = "Restricted candidates only · ${moves.size} moves"
                        grid.dots = moves.mapNotNull { m -> m.point?.let { BoardDot(it, m.screenRgb or Color.BLACK, m.rank) } }
                        preview.optionLights = moves.mapNotNull { m -> m.point?.let { AnalysisMark(it, m.ledRgb, 1.0) } }
                        grid.invalidate()
                        for (m in moves) {
                            val infos = evaluation.result.getJSONArray("moveInfos")
                            val pv = (0 until infos.length()).map(infos::getJSONObject).firstOrNull {
                                it.optString("move").equals(m.coordinate, true)
                            }?.optJSONArray("pv")
                            if (pv == null) activity.text("${m.rank} · ${m.coordinate}  ${m.detail}", options)
                            else activity.button("${m.rank} · ${m.coordinate}  ${m.detail}  › Sequence", options) {
                                dialog.dismiss()
                                sequence(s, entry, game, origin, pv, original)
                            }
                        }
                    }.onFailure { status.text = it.message ?: "Regional search failed" }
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
                status.text = "${game.coordinate(p)} · Tap the opposite corner"
            } else {
                first = null
                grid.reference = null
                val n = game.size
                grid.region = listOf(minOf(a%n, p%n), maxOf(a%n, p%n), minOf(a/n, p/n), maxOf(a/n, p/n))
                status.text = "${game.coordinate(a)} – ${game.coordinate(p)} · Tap to change"
            }
            analyze.isEnabled = first == null
        }
        activity.rowButton(row, "Reset") {
            reset(); first = null; grid.reference = null; grid.region = null
            analyze.isEnabled = false; status.text = "Tap two opposite corners."
        }
        if (preview.occupancy) activity.button("Confirm colors", panel) { preview.confirmColors() }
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
        val record = s.library.all().firstOrNull { it.legacy?.optString("id") == id } ?: error("Save the position first")
        val game = requireNotNull(record.game)
        val node = if (s.remoteGame) game.main().drop(s.game!!.moves.size).first()
            else game.node(saved!!.getJSONArray("path").let { path -> List(path.length()) { path.getInt(it) } })
        if (restricted) return region(s, record, game, node, null)
        val data = s.displayAnalysis ?: error("Analyze the current position first")
        val moves = data.optJSONArray("moveInfos") ?: error("No candidate variations available")
        val options = (0 until moves.length()).map { moves.getJSONObject(it) }.filter { it.has("pv") }
        require(options.isNotEmpty()) { "No candidate variations available" }
        choose("Suggested sequences", options.map { it.getString("move") }) {
            check(data === s.displayAnalysis || data.toString() == s.displayAnalysis?.toString()) { "Position changed. Select again." }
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
        val dialog = AlertDialog.Builder(activity).setTitle("Suggested sequence").setView(ScrollView(activity).apply { addView(panel) })
            .setNegativeButton("Return", null).create()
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
            toggle.text = if (automatic) "Pause" else "Animate"
            toggle.isEnabled = !onBoard
        }
        fun step(delta: Int) {
            check(!onBoard || delta < 0 || preview.physicalReady &&
                line.getOrNull(index + 1)?.let { preview.game.move(it)?.point } == null) { "Follow the board lights first" }
            automatic = false
            index = (index + delta).coerceIn(0, line.lastIndex)
            draw()
        }
        activity.rowButton(controls, "‹ Prev") { step(-1) }
        toggle = activity.rowButton(controls, "Animate") {
            automatic = !automatic
            if (index == line.lastIndex) index = 0
            next = android.os.SystemClock.elapsedRealtime() + delay
            draw()
        }
        activity.rowButton(controls, "Next ›") { step(1) }
        val tools = activity.row(panel)
        val speed = activity.rowButton(tools, "1×") {}
        speed.setOnClickListener {
            delay = when (delay) { 1000L -> 500L; 500L -> 2000L; else -> 1000L }
            speed.text = "${1000.0 / delay}×"
        }
        if (game.size in listOf(9, 13, 19)) activity.rowButton(tools, "Play on board", 2f) {
            onBoard = true; index = 0; automatic = false
            preview.routing(true, original?.occupancy == true)
            draw()
            s.reviewBoard(preview) { point ->
                if (dialog.isShowing && preview.pickedCandidate == point) { index++; draw() }
                else preview.resetSensors()
            }
        }
        val confirm = activity.button("Confirm colors", panel) { preview.confirmColors() }
        fun keep(save: Boolean) {
            require(index > 0) { "Advance at least one move" }
            val target = original ?: StudyReview(copy, s.library)
            check(target.node.path() == origin.path()) { "Position changed" }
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
        activity.button("Continue independently", panel) { keep(false) }
        if (original?.hasDrafts != true) activity.button("Save personal variation", panel) { keep(true) }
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
                val name = if (index == 0) "Start" else game.coordinate(move?.point)
                val guide = if (!onBoard) "" else if (index == line.lastIndex) " · End" else
                    " · Next " + game.coordinate(preview.pickedCandidate) + "\n" + preview.physicalMessage
                status.text = "$index / ${line.lastIndex} · $name$guide"
                confirm.visibility = if (onBoard && preview.physicalMessage.startsWith("Occupancy matches")) View.VISIBLE else View.GONE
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
            move?.optDouble("scoreLead")?.takeIf { it.isFinite() }?.let { add(scoreLeadText(it)) }
            if (pv != null) add((0 until pv.length()).joinToString(" → ") { pv.getString(it) })
        }.joinToString("\n\n")
        val dialog = AlertDialog.Builder(activity).setTitle("${value.engine} · ${candidate.coordinate}")
            .setMessage(message.ifBlank { "Candidate ${candidate.rank}" }).setNegativeButton("Close", null)
        val origin = r.node
        if (pv != null && pv.length() > 0) dialog.setNeutralButton("Sequence") { _, _ ->
            activity.safe {
                if (review === r && origin === r.node) sequence(requireNotNull(service), r.entry, r.game, origin, pv, r)
            }
        }
        if (candidate.point != null && r.physical) dialog.setPositiveButton("Guide this move") { _, _ ->
            r.pickedCandidate = candidate.point
            redraw(r)
        }
        dialog.show()
    }

    private fun reviewNavigation(panel: LinearLayout, s: TrainingService, r: StudyReview) {
        if (r.isJoseki) {
            activity.row(panel).also { bar ->
                activity.rowButton(bar, "‹ Previous") { r.node.parent?.let { navigate(r, it) } }.isEnabled = r.node.parent != null
                activity.rowButton(bar, "Return to start") { navigate(r, r.game.root) }.isEnabled = r.node !== r.game.root
                if (r.mode == ReviewMode.GUESS && !r.hint) {
                    activity.rowButton(bar, "Hint") { r.hint = true; redraw(r) }.isEnabled = r.children.isNotEmpty()
                } else {
                    activity.rowButton(bar, "Continuations") { branches(r) }.isEnabled = r.children.isNotEmpty()
                }
            }
            panel.addView(SwitchCompat(activity).apply {
                minHeight = activity.dp(48)
                text = if (r.mode == ReviewMode.GUESS) {
                    if (r.hint) "Guess · hint shown" else "Guess · continuations hidden"
                } else "Guided · continuations shown"
                contentDescription = "Guess mode"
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
            activity.rowButton(bar, "‹ Previous") { r.node.parent?.let { navigate(r, it) } }.isEnabled = r.node.parent != null
            activity.rowButton(bar, if (r.mode == ReviewMode.GUESS && !r.hint) "Hint" else "Next ›") {
                if (r.mode == ReviewMode.GUESS && !r.hint) { r.hint = true; redraw(r) }
                else r.next?.let { navigate(r, it) }
            }.isEnabled = r.next != null
            if (r.mode != ReviewMode.BROWSE) {
                activity.rowButton(bar, "Pass") { play(r, null) }.isEnabled = !r.inputLocked
            }
        }
        activity.row(panel).also { bar ->
            ReviewMode.entries.forEach { mode ->
                activity.rowButton(bar, mode.label, selected = r.mode == mode) {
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
        fun moveLabel(move: Int) = "Move ${move + first} / ${line.lastIndex + first}"
        val label = activity.text(moveLabel(current), panel).apply {
            textSize = 13f
            setTextColor(activity.palette.muted)
        }
        val slider = SeekBar(activity).apply {
            max = line.lastIndex
            progress = current
            isEnabled = max > 0
            contentDescription = "Review move slider"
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
            "IZIS Open Go on IZIS runs this variation. The desktop supplies KataGo analysis."
        else "IZIS Open Go on IZIS runs this variation with ${match.engine.label} analysis.", panel).textSize = 13f
        if (match.engine == StudyEngine.LOCAL) activity.button(
            "AI playing speed · ${match.speed?.label ?: "Default"}", panel
        ) { activity.chooseOpponentSpeed(match.speed?.name) { match.speed = it; redraw(r) } }
        if (match.failure != null) activity.row(panel).also { bar ->
            activity.rowButton(bar, "Retry") {
                if (!r.physical || service?.hardware?.active != true || r.physicalReady) aiTurn(r)
                else notify("Match the physical board to this position, then retry.")
            }
            activity.rowButton(bar, "Connection help") { takeoverConnection(r, match) }
        }
        activity.row(panel).also { bar ->
            activity.rowButton(bar, "Undo") {
                analyzer?.close()
                r.undoAiPlay(match.side, match.origin)
                evals.keys.retainAll(r.game.root.flow().toSet())
                aiTurn(r)
            }.isEnabled = r.canUndoAiPlay(match.side, match.origin)
            activity.rowButton(bar, "Pass") { play(r, null) }.isEnabled = !r.inputLocked && r.position.next == match.side
            activity.rowButton(bar, "Return to Review") { finishTakeover(r, discard = false) }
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
        heading("Variation tree", panel)
        val select: ((StudyNode) -> Unit)? = if (takeover == null) {
            { node -> activity.safe { navigate(r, node) } }
        } else null
        panel.addView(StudyVariationTree(activity, r, layout, select))
        if (r.hasDrafts && takeover == null) activity.text("Unsaved variations · choose Save or Discard when you leave Review", panel).textSize = 13f
    }

    private fun reviewDetails(panel: LinearLayout, r: StudyReview) {
        if (analyzer?.busy == true || fullReview != null) activity.button("Cancel analysis", panel) { cancelAnalysis(r) }
        if (r.showAI) availableAnalysis(r).forEach { evaluation(panel, it) }
        if (evals.isNotEmpty()) activity.button("Save generated analysis", panel) { saveAnalysis(r) }
    }

    private fun availableAnalysis(r: StudyReview) =
        (listOfNotNull(evals[r.node]) + recordedAnalysis(r.game, r.node)).distinctBy { it.engine to it.result.toString() }

    private fun boardSettings(s: TrainingService, r: StudyReview) {
        val actions = listOf(if (r.physical) "Touchscreen only" else "Synchronize physical board",
            "Color-sensing board", "Occupancy-only sensors")
        choose("Board synchronization", actions) {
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
            !r.physical -> "Touchscreen only"
            !s.hardware.active -> "Touchscreen · board unavailable"
            r.physicalReady -> "Board synchronized"
            else -> "Synchronizing board"
        }
        route?.apply {
            val label = "$positionLabel\n$input  ›"
            if (text.toString() != label) text = label
        }
        val nextMove = r.guidedMove?.takeIf { !r.isJoseki && r.mode == ReviewMode.GUIDED && match == null }?.let {
            "Next · ${if (it.color == 1) "Black" else "White"} ${it.point?.let(r.game::coordinate) ?: "passes"}"
        }
        val instructions = when {
            r.physical && s.hardware.active && r.correctionText.isNotBlank() -> r.correctionText.lineSequence().first()
            r.physical && s.hardware.active && r.physicalMessage.startsWith("Occupancy matches") -> r.physicalMessage
            jobMessage.isNotBlank() -> jobMessage
            josekiBusy -> "Loading Josekipedia continuations…"
            r.feedback.isNotBlank() -> r.feedback
            nextMove != null -> ""
            r.physical && !s.hardware.active -> ""
            r.physical -> r.physicalMessage.ifBlank { "Waiting for board sensors" }
            else -> ""
        }
        guidance?.apply {
            val label = listOfNotNull(instructions.takeIf(String::isNotBlank), nextMove).joinToString("\n")
            if (text.toString() != label) text = label
            visibility = if (label.isBlank()) View.GONE else View.VISIBLE
        }
        verify?.visibility = if (r.physical && r.occupancy && r.physicalMessage.startsWith("Occupancy matches")) View.VISIBLE else View.GONE
        showCorrections?.visibility = if (r.correctionText.lineSequence().count() > 1) View.VISIBLE else View.GONE
    }

    private fun physicalMove(point: Int) {
        val r = review ?: return
        if (activity.page != "Review" || r.mode == ReviewMode.BROWSE) return
        activity.safe { play(r, point) }
    }

    private fun play(r: StudyReview, point: Int?) {
        if (r.mode == ReviewMode.BROWSE) { notify("Choose Guided or Guess to play a move."); return }
        check(!r.inputLocked) { "Wait for the current position to finish loading or analyzing" }
        val aiTurn = takeover
        if (aiTurn != null) check(r.position.next == aiTurn.side) { "Wait for the engine’s move" }
        val before = if (r.showAI) evals[r.node] ?: recordedAnalysis(r.game, r.node).firstOrNull() else null
        val candidate = before?.result?.optJSONArray("moveInfos")?.let { moves ->
            (0 until moves.length()).map { moves.getJSONObject(it) }
                .firstOrNull { it.optString("move").equals(r.game.coordinate(point), true) }
        }
        r.play(point, aiTurn != null)
        if (candidate != null) {
            val text = candidate.optDouble("winrate").takeIf { it in 0.0..1.0 }?.let { " · Black %.1f%%".format(it * 100) }.orEmpty()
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
        if (destination == null) notify("No more comments in this direction") else navigate(r, destination)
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
            .setNegativeButton("Close", null).create()
        fun show(text: String) {
            if (text.isNotBlank()) references(r, activity.text(text, panel)) { dialog.dismiss() }
        }
        show(josekiLabels(node))
        show(node["C"])
        josekiSources(node).takeIf(String::isNotBlank)?.let { activity.text("Sources\n$it", panel) }
        val langs = josekiMetadata(node)?.optJSONArray("_alllangs")
        if (langs != null && langs.length() > 1) activity.button("Other languages", panel) {
            val codes = (0 until langs.length()).map { langs.getString(it) }
            choose("Language", codes.map { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } }) { i ->
                background({ sources.translation(node[JOSEKI].toLong(), codes[i]) }) { result ->
                    if (dialog.isShowing) result.onSuccess { show("${codes[i]}\n$it") }.onFailure(::failure)
                }
            }
        }
        if (node !== origin) activity.button("Play $title", panel) {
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
            val dialog = AlertDialog.Builder(activity).setTitle("Continuations")
                .setView(ScrollView(activity).apply { addView(panel) }).setNegativeButton("Close", null).create()
            for (child in children) {
                val option = source[child]
                val title = if (option == null) "Personal · " + r.game.coordinate(r.game.move(child)?.point)
                    else (if (option.highlighted) "★ " else "") +
                        "${option.number} · ${r.game.coordinate(option.move.point)} · ${option.preference?.label ?: "Unrated"}"
                choiceChip(panel, title, option?.preference?.screenRgb ?: 0x605b69) {
                    dialog.dismiss()
                    if (r.node === start) navigate(r, child)
                }
                val preview = listOf(josekiLabels(child), child["C"]).filter(String::isNotBlank).joinToString(" ")
                if (preview.isNotBlank() || josekiSources(child).isNotBlank()) {
                    activity.button(preview.take(105) + if (preview.length > 105) "…  More" else "  › Details", panel) {
                        dialog.dismiss()
                        if (r.node === start) explanation(r, child)
                    }.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                }
            }
            dialog.show()
            return
        }
        choose("Continuations", children.mapIndexed { i, node ->
            val move = r.game.move(node)
            listOf(if (move == null) "Setup / annotation" else listOfNotNull(source[node]?.number?.toString(), r.game.coordinate(move.point)).joinToString(" · "),
                if (node[PERSONAL].isNotEmpty()) "Personal"
                else if (r.entry.source == LibrarySource.JOSEKIPEDIA) "Josekipedia"
                else if (i == 0) "Original" else "Variation",
                josekiClass(node).orEmpty(), if (node["C"].isNotBlank()) "Explanation" else "")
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
        AlertDialog.Builder(activity).setTitle("Save review variations?")
            .setNeutralButton("Keep editing", null)
            .setNegativeButton("Discard") { _, _ -> activity.safe { resolve(r, false); action() } }
            .setPositiveButton("Save") { _, _ -> activity.safe { resolve(r, true); action() } }.show()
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
        val summary = value.text().substringAfter('\n', "")
        if (summary.isNotEmpty()) activity.text(summary, panel)
        value.result.optString("recordedText").takeIf { it.isNotBlank() }?.let { activity.text(it, panel) }
    }

    private fun performance(r: StudyReview, filter: Int = 0) {
        val line = r.node.ancestors() + r.game.main(r.node).drop(1).takeWhile { r.insidePersonalLine || it[PERSONAL].isEmpty() }
        val data = line.mapNotNull { n -> (evals[n] ?: recordedAnalysis(r.game, n).firstOrNull())?.let { n to it } }.toMap()
        val moves = reviewedMoves(r.game, line, data).groupBy { it.evaluation.sourceKey() }
            .maxByOrNull { it.value.size }?.value.orEmpty()
        val panel = activity.column()
        val dialog = AlertDialog.Builder(activity).setTitle("Game performance").setView(ScrollView(activity).apply { addView(panel) })
            .setNegativeButton("Close", null).create()
        val total = line.count { r.game.move(it) != null }
        val complete = total > 0 && moves.size == total
        activity.text((if (complete) "Complete" else "Partial") + " · ${moves.size}/$total moves on this line", panel)
        moves.firstOrNull()?.let { activity.text(it.evaluation.sourceKey(), panel) }
        fun percent(n: Int, count: Int) = if (count == 0) "—" else "%.1f%%".format(n * 100.0 / count)
        for (color in 1..2) {
            val side = moves.filter { it.move.color == color }
            val count = line.count { r.game.move(it)?.color == color }
            val name = if (color == 1) "Black" else "White"
            heading("$name · ${side.size}/$count · ${percent(side.size, count)}", panel)
            if (side.isEmpty()) continue
            val ranked = side.filter { it.top != null }
            activity.text("Accuracy " + (accuracy(side)?.let { "%.1f / 100".format(it) } ?: "—") +
                " · Mean loss %.2f pt\n".format(side.map { it.loss }.average()) +
                "Top move ${percent(ranked.count { it.top == true }, ranked.size)} · Top 5 ${percent(ranked.count { it.topFive == true }, ranked.size)}\nKaTrain approved ${percent(ranked.count { it.approved == true }, ranked.size)} (${ranked.size} ranked)\n" +
                lossLevels.dropLast(1).joinToString("  ") { level -> "≥${formatPoints(level)}: ${side.count { it.level == level }}" }, panel)
        }
        activity.text("Each loss counts once at its highest threshold. KaTrain accepts alternatives in the top five under 0.5 points loss.", panel).textSize = 13f
        activity.button("Analyze this line…", panel) {
            dialog.dismiss()
            selectEngine("Review this line") { requestFull(r, it, line.asSequence()) }
        }
        val mistakes = moves.filter { it.loss >= .5 && (filter == 0 || it.move.color == filter) }.sortedByDescending { it.loss }
        heading("Mistakes · largest first", panel)
        activity.row(panel).also { row ->
            fun choice(label: String, side: Int) {
                activity.rowButton(row, label, selected = filter == side) { dialog.dismiss(); performance(r, side) }
            }
            choice("All", 0); choice("Black", 1); choice("White", 2)
            r.entry.userColor?.let { choice("Mine", if (it == "B") 1 else 2) }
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
            r.feedback = if (practice) "Find a better move" else "Played ${m.played} · %.1f pt lost".format(m.loss) +
                (m.winChange?.let { " · %+.1f pp".format(it) } ?: "") +
                (m.realized?.let { " · %.1f pt lost after reply".format(it) } ?: "")
            mistakeActions = { controls ->
                activity.row(controls).also { row ->
                    activity.rowButton(row, "‹ Mistake") { visit(i - 1) }.isEnabled = i > 0
                    activity.rowButton(row, "Practice") { visit(i, true) }
                    activity.rowButton(row, "Mistake ›") { visit(i + 1) }.isEnabled = i < mistakes.lastIndex
                }
            }
            redraw(r)
        }
        mistakes.forEachIndexed { i, move ->
            val color = if (move.move.color == 1) "Black" else "White"
            activity.button("${move.number} · $color ${move.played} · %.1f pt".format(move.loss), panel) { visit(i) }
        }
        dialog.show()
    }

    private fun analysisActions(r: StudyReview) {
        choose("AI analysis", listOf("Analyze this position", "Review the main line", "Regional analysis", "Kifubara hosted SGF review · Experimental")) {
            when (it) {
                0 -> selectEngine("Analyze this position") { provider -> requestPosition(r, provider) }
                1 -> selectEngine("Review the main line") { provider -> requestFull(r, provider) }
                2 -> region(requireNotNull(service), r.entry, r.game, r.node, r)
                else -> hostedReview(r)
            }
        }
    }

    private fun hostedReview(r: StudyReview) {
        AlertDialog.Builder(activity).setTitle("Send SGF to Kifubara?")
            .setMessage("The saved game, including its comments and variations, will be uploaded to Kifubara. Scan the result link to open it on your phone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Send SGF") { _, _ -> activity.safe {
                val sgf = r.savedSgf()
                jobMessage = "Uploading SGF to Kifubara…"
                redraw(r)
                background({ sources.hostedReview(sgf, r.entry.source) }) { result ->
                    if (review !== r) return@background
                    result.onSuccess { url ->
                        jobMessage = "Hosted review ready"
                        activity.safe { activity.websiteOnPhone("Kifubara hosted review", url) }
                    }.onFailure { jobMessage = it.message ?: "Kifubara upload failed" }
                    redraw(r)
                }
            } }.show()
    }

    private fun selectEngine(title: String, action: (StudyEngine) -> Unit) {
        val providers = listOf(engine) + StudyEngine.entries.filter { it != engine }
        val s = service ?: return
        val configured = providers.map { !s.credentials.get(it.credential).isNullOrBlank() }
        choose(title, providers.mapIndexed { i, p -> if (configured[i]) p.label else "${p.label} · Set up" }) { index ->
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
        check(fullReview == null && analyzer?.busy != true) { "Cancel or wait for the active analysis" }
        jobMessage = "Analyzing move ${r.position.count} · ${provider.label}"
        analyzer?.analyze(provider, query) { result ->
            if (review !== r) return@analyze
            result.onSuccess {
                if (position in r.game.root.flow()) evals[position] = it
                if (r.node === position) r.showAI = true
                jobMessage = ""
            }.onFailure { jobMessage = it.message ?: "Position analysis failed" }
            redraw(r)
        }
        redraw(r)
    }

    private fun requestFull(r: StudyReview, provider: StudyEngine,
                            line: Sequence<StudyNode> = r.game.main().takeWhile { it[PERSONAL].isEmpty() }) {
        check(fullReview == null && analyzer?.busy != true) { "Cancel or wait for the active analysis" }
        val main = line.filter { it === r.game.root || r.game.move(it) != null ||
            listOf("AB", "AW", "AE", "PL").any(it.properties::containsKey) }.toList()
        require(main.isNotEmpty())
        fullReview = main
        var complete = 0
        fun step() {
            if (review !== r || fullReview !== main) return
            if (complete == main.size) {
                fullReview = null
                jobMessage = "Full review complete · $complete positions"
                redraw(r)
                return
            }
            val node = main[complete]
            val query = runCatching { r.game.query(r.game.position(node), service?.visits ?: 64) }.getOrElse {
                fullReview = null
                jobMessage = "Stopped after $complete/${main.size} positions · ${it.message.orEmpty()}"
                redraw(r)
                return
            }
            jobMessage = "${provider.label} · $complete/${main.size} positions reviewed"
            analyzer?.analyze(provider, query) { result ->
                if (fullReview !== main || review !== r) return@analyze
                result.onSuccess {
                    evals[node] = it
                    complete++
                    r.showAI = true
                    handler.post { step() }
                }.onFailure {
                    fullReview = null
                    jobMessage = "Stopped after $complete/${main.size} positions · ${it.message.orEmpty()}"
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
        jobMessage = "Analysis cancelled"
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
            "Analysis in the temporary line will be kept when you save the variation."
            else "Analysis saved to this game"
        redraw(r)
    }

    private fun takeoverSettings(s: TrainingService, r: StudyReview) {
        check(fullReview == null && analyzer?.busy != true) { "Cancel or wait for the active analysis" }
        check(!josekiBusy) { "Wait for the current study position to load" }
        choose("Play as", listOf("Black", "White")) { side ->
            selectEngine("Opponent engine") { provider ->
                if (provider != StudyEngine.LOCAL) beginTakeover(r, Takeover(side + 1, provider, r.node))
                else s.reviewLocalCapabilities { result ->
                    if (review !== r) return@reviewLocalCapabilities
                    result.onSuccess { caps ->
                        if (!caps.optBoolean("local")) { notify("Start the companion with Local KataGo."); return@onSuccess }
                        val options = if (caps.optBoolean("human_model")) listOf("Full strength", "Human SL rank") else listOf("Full strength")
                        choose("KataGo strength", options) { strength ->
                            if (strength == 0) beginTakeover(r, Takeover(side + 1, provider, r.node))
                            else {
                                val fields = activity.column()
                                val rank = activity.field("Human SL rank · 20k–9d", fields, value = "7k")
                                activity.form("Human SL rank", fields) {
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
            AlertDialog.Builder(activity).setTitle("${match.engine.label} connection").setMessage(message)
                .setNegativeButton("Close", null)
                .setPositiveButton("Configure") { _, _ -> activity.safe { activity.configureProvider(s, match.engine.credential) } }
                .show()
        }
        if (match.engine == StudyEngine.LOCAL) s.reviewLocalCapabilities { result ->
            show(result.fold(
                { if (it.optBoolean("local")) "The paired companion responded and offers Local KataGo. Try the move again."
                    else "The paired companion responded. Start Local KataGo there, then retry." },
                { engineFailure(it) }))
        } else show(match.failure.orEmpty())
    }

    private fun engineFailure(error: Throwable): String {
        val detail = error.message.orEmpty()
        return when {
            error is java.net.SocketTimeoutException || detail.contains("timed out", true) ->
                "The engine did not respond in time. Check its connection and retry."
            error is java.io.IOException ->
                "IZIS Open Go could not reach the engine. Check its connection and retry."
            else -> detail.ifBlank { "The engine could not choose a move. Check its connection and retry." }
        }
    }

    private fun beginTakeover(r: StudyReview, game: Takeover) {
        r.game.query(r.position, 1)
        if (r.mode == ReviewMode.BROWSE) r.mode = ReviewMode.GUIDED
        takeover = game
        service?.reviewBoard(r) { physicalMove(it) }
        r.inputLocked = true
        jobMessage = "Match the board to the selected position"
        redraw(r)
    }

    private fun aiTurn(r: StudyReview) {
        val game = takeover ?: return
        if (analyzer?.busy != false) return
        game.failure = null
        val twoPasses = r.aiGameOver(game.origin)
        if (twoPasses || r.position.next == game.side) {
            r.inputLocked = twoPasses
            jobMessage = if (twoPasses) "Both players passed. Return to Review to keep working on this variation." else "Your turn"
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
        jobMessage = "${game.engine.label} is choosing a move…"
        analyzer?.analyze(game.engine, query) { outcome ->
            if (review !== r || takeover !== game || origin !== r.node) return@analyze
            val result = outcome.mapCatching { analysis ->
                val candidates = if (game.rank == null) {
                    val moves = analysis.result.optJSONArray("moveInfos") ?: error("Engine supplied no candidates")
                    (0 until moves.length()).map { moves.getJSONObject(it).getString("move") }
                } else {
                    val policy = analysis.result.optJSONArray("humanPolicy") ?: error("The engine did not return Human SL policy")
                    require(policy.length() == size * size + 1) { "Invalid Human SL policy" }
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
                } ?: error("Engine supplied no legal move")
                r.play(r.game.coordinate(chosen), forceVariation = true)
                evals[origin] = analysis
                chosen
            }
            result.onSuccess {
                r.inputLocked = false
                jobMessage = "${game.engine.label} played $it"
                val ended = r.aiGameOver(game.origin)
                if (ended) { jobMessage += "\nBoth players passed. Return to Review to keep working on this variation."; r.inputLocked = true }
            }.onFailure {
                game.failure = engineFailure(it)
                jobMessage = game.failure.orEmpty()
            }
            redraw(r)
        }
        redraw(r)
    }
}
