package com.nazario.drumchart

import android.app.Activity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

private data class LiveEntry(
    val song: Song,
    val item: SetItem?,
    val next: Song?,
    val linkedToNext: Boolean,
    val inMedley: Boolean,
    val medleyTitle: String = "",
    val medleySongs: List<String> = emptyList(),
    val medleyPos: Int = -1,
)

private data class LivePal(
    val bg: Color, val fg: Color, val muted: Color, val faint: Color, val chip: Color,
    val panel: Color, val accent: Color, val staffBg: Color, val staffFg: Color,
    val slower: Color, val faster: Color,
    val card: Color = Color(0xFF1C1C1C), val cardBorder: Color = Color(0xFF3A3A3A),
)

private val DarkPal = LivePal(
    Color.Black, Color.White, Color.Gray, Color.DarkGray, Color(0xFF222222),
    Color(0xFF1E1808), Amber, Color(0xFF111111), Color.White,
    Color(0xFF64B5F6), Color(0xFFFF8A65),
)
private val LightPal = LivePal(
    Color.White, Color.Black, Color(0xFF505050), Color(0xFF9E9E9E), Color(0xFFE6E6E6),
    Color(0xFFFFF3D6), Color(0xFFB26A00), Color.White, Color.Black,
    Color(0xFF1565C0), Color(0xFFD84315),
    card = Color(0xFFF1F1F1), cardBorder = Color(0xFFBDBDBD),
)

/** Una pagina della modalità live: un brano singolo oppure un medley intero. */
private sealed interface LPage {
    data class Single(val index: Int, val e: LiveEntry) : LPage
    /** Pagina con più brani uno sotto l'altro: un medley, oppure (isMedley = false) brani singoli consecutivi. */
    data class Medley(val title: String, val first: Int, val items: List<LiveEntry>, val isMedley: Boolean = true) : LPage
}

private fun buildPages(entries: List<LiveEntry>): List<LPage> {
    val out = mutableListOf<LPage>()
    var i = 0
    while (i < entries.size) {
        val e = entries[i]
        if (e.inMedley && e.medleyPos == 0) {
            val n = e.medleySongs.size.coerceAtLeast(1)
            out += LPage.Medley(e.medleyTitle, i, entries.subList(i, (i + n).coerceAtMost(entries.size)).toList())
            i += n
        } else {
            // brani singoli consecutivi: tutti nella stessa pagina, fino al prossimo medley
            val start = i
            while (i < entries.size && !(entries[i].inMedley && entries[i].medleyPos == 0)) i++
            out += LPage.Medley("", start, entries.subList(start, i).toList(), isMedley = false)
        }
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiveScreen(setlistId: String?, songId: String?, nav: Nav) {
    val setlist = Repo.setlist(setlistId)
    val entries = remember(setlistId, songId, Repo.data) {
        if (setlist != null) {
            val pairs = setlist.items.mapNotNull { it -> Repo.song(it.songId)?.let { s -> it to s } }
            val chains = medleyChains(pairs.map { it.first })
            pairs.mapIndexed { i, (item, song) ->
                val next = pairs.getOrNull(i + 1)?.second
                val linked = chains.linksNext(i)
                val chain = chains.find { i in it }
                if (chain != null) {
                    LiveEntry(
                        song, item, next, linked, true,
                        medleyTitle = pairs[chain.first()].first.medleyTitle.ifBlank { "Medley" },
                        medleySongs = chain.map { pairs[it].second.title },
                        medleyPos = chain.indexOf(i),
                    )
                } else {
                    LiveEntry(song, item, next, linked, false)
                }
            }
        } else {
            listOfNotNull(Repo.song(songId)?.let { LiveEntry(it, null, null, false, false) })
        }
    }

    val view = LocalView.current
    val activity = LocalContext.current as? Activity
    val pal = if (Repo.liveLight) LightPal else DarkPal

    // Modalità live: schermo sempre acceso e barre di sistema nascoste
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        val ctrl = activity?.let { WindowCompat.getInsetsController(it.window, view) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = false
            ctrl?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize().background(pal.bg), contentAlignment = Alignment.Center) {
            TextButton(onClick = { nav.back() }) { Text("Nessun brano. Torna indietro") }
        }
        return
    }

    val pages = remember(entries) { buildPages(entries) }
    val listStates = remember(pages) { pages.map { LazyListState() } }
    // brano corrente dentro ogni medley (indice esplicito, non dedotto dallo scorrimento)
    val medleyPos = remember(pages) { mutableStateListOf<Int>().apply { repeat(pages.size) { add(0) } } }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    var jump by remember { mutableStateOf(false) }
    val st = Repo.settings

    // Lampeggio del titolo del brano corrente (pedale o tocco a due dita)
    var blinkOn by remember { mutableStateOf(false) }
    var blinkPhase by remember { mutableStateOf(false) }
    LaunchedEffect(blinkOn, st.blinkFast) {
        blinkPhase = false
        while (blinkOn) {
            blinkPhase = !blinkPhase
            delay(if (st.blinkFast) 280L else 600L)
        }
        blinkPhase = false
    }
    // cambiando brano il lampeggio si spegne
    val curItem = medleyPos.getOrNull(pager.currentPage) ?: 0
    // a ogni cambio brano: lampeggio automatico (se attivo nelle Impostazioni), altrimenti spento
    LaunchedEffect(pager.currentPage, curItem) {
        val cfg = Repo.settings
        if (cfg.autoBlink) {
            blinkOn = true
            if (cfg.autoBlinkSecs > 0) {
                delay(cfg.autoBlinkSecs * 1000L)
                blinkOn = false
            }
        } else blinkOn = false
    }

    /** Avanti/indietro: dentro un medley scorre al brano successivo, poi passa alla pagina dopo. */
    fun step(delta: Int) {
        // targetPage: se il cambio pagina è ancora in corso si ragiona già sulla pagina di arrivo
        val p = pager.targetPage
        val page = pages.getOrNull(p) ?: return
        if (page is LPage.Medley) {
            val target = medleyPos[p] + delta
            if (target in page.items.indices) {
                medleyPos[p] = target
                val ls = listStates[p]
                // medley: il brano sale in cima; singoli: si scorre solo se il brano non è già tutto visibile
                val info = ls.layoutInfo.visibleItemsInfo.find { it.index == target }
                val fullyVisible = info != null && info.offset >= 0 &&
                    info.offset + info.size <= ls.layoutInfo.viewportEndOffset
                if (page.isMedley || !fullyVisible) scope.launch { ls.animateScrollToItem(target) }
                return
            }
        }
        val np = (p + delta).coerceIn(0, pages.lastIndex)
        if (np == p) return
        val nextPage = pages[np]
        if (nextPage is LPage.Medley) {
            val k = if (delta > 0) 0 else nextPage.items.lastIndex
            medleyPos[np] = k
            // non sospende: funziona anche se la pagina del medley non è ancora stata disegnata
            listStates[np].requestScrollToItem(k)
        }
        scope.launch { pager.animateScrollToPage(np) }
    }

    // Pedale Bluetooth / tastiera (tasti configurabili nelle Impostazioni)
    DisposableEffect(pages) {
        val main = activity as? MainActivity
        main?.keyListener = { code ->
            val cfg = Repo.settings
            if (!cfg.pedalEnabled) false
            else when (code) {
                in cfg.keysNext -> { step(1); true }
                in cfg.keysPrev -> { step(-1); true }
                in cfg.keysBlink -> { blinkOn = !blinkOn; true }
                else -> false
            }
        }
        onDispose { main?.keyListener = null }
    }
    val onStep by rememberUpdatedState<(Int) -> Unit> { d -> step(d) }
    val topZone = with(LocalDensity.current) { 72.dp.toPx() }

    val scale = Repo.liveScale
    val total = entries.size
    val inv = blinkOn && blinkPhase
    Box(
        Modifier.fillMaxSize().background(pal.bg)
            // gesti: tocco a due dita = lampeggio, tocco sui bordi = avanti/indietro (osservati senza bloccare lo scorrimento)
            .pointerInput(st.edgeTap, st.twoFingerDoubleNext) {
                // ultimo tocco a due dita: serve a riconoscere il doppio tocco
                var lastTwoTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val start = down.position
                    var maxPointers = 1
                    var moved = false
                    var endTime = down.uptimeMillis
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = ev.changes.count { it.pressed }
                        if (pressed > maxPointers) maxPointers = pressed
                        ev.changes.firstOrNull { it.id == down.id }?.let {
                            if ((it.position - start).getDistance() > viewConfiguration.touchSlop) moved = true
                            endTime = it.uptimeMillis
                        }
                        if (pressed == 0) break
                    }
                    if (maxPointers >= 2) {
                        // doppio tocco con due dita = brano successivo (il titolo lampeggia col lampeggio automatico)
                        val isTap = !moved && endTime - down.uptimeMillis < 500
                        if (isTap && st.twoFingerDoubleNext) {
                            if (down.uptimeMillis - lastTwoTap < 450) {
                                lastTwoTap = 0L
                                onStep(1)
                            } else lastTwoTap = endTime
                        }
                    } else if (st.edgeTap && !moved && endTime - down.uptimeMillis < 450 && start.y > topZone) {
                        val w = size.width
                        if (start.x < w * 0.18f) onStep(-1) else if (start.x > w * 0.82f) onStep(1)
                    }
                }
            }
    ) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), userScrollEnabled = st.swipe) { p ->
            when (val page = pages[p]) {
                is LPage.Single -> SinglePage(page.e, page.index, total, setlist?.name, scale, pal, inv && p == pager.currentPage)
                is LPage.Medley -> MedleyPage(
                    page, listStates[p], medleyPos[p], { medleyPos[p] = it },
                    total, setlist?.name, scale, pal, inv && p == pager.currentPage,
                )
            }
        }
        // Comandi piccoli in alto a destra
        Row(
            Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (entries.size > 1) {
                TextButton(onClick = { jump = true }) { Text("☰", color = pal.muted, fontSize = 22.sp) }
            }
            TextButton(onClick = { Repo.toggleLiveLight() }) {
                Text(if (Repo.liveLight) "☾" else "☀", color = pal.muted, fontSize = 20.sp)
            }
            TextButton(onClick = { Repo.changeLiveScale(scale - 0.1f) }) { Text("A−", color = pal.muted, fontSize = 18.sp) }
            TextButton(onClick = { Repo.changeLiveScale(scale + 0.1f) }) { Text("A+", color = pal.muted, fontSize = 18.sp) }
            IconButton(onClick = { nav.back() }) { Icon(Icons.Default.Close, "Esci", tint = pal.muted) }
        }
    }

    if (jump) {
        // brano attuale (indice in entries)
        val curPage = pages[pager.currentPage]
        val curEntry = when (curPage) {
            is LPage.Single -> curPage.index
            is LPage.Medley -> curPage.first + medleyPos[pager.currentPage].coerceIn(0, curPage.items.lastIndex)
        }
        AlertDialog(
            onDismissRequest = { jump = false },
            title = { Text(setlist?.name?.ifBlank { null } ?: "Scaletta") },
            text = {
                LazyColumn(Modifier.heightIn(max = 520.dp)) {
                    itemsIndexed(entries) { i, e ->
                        if (e.inMedley && e.medleyPos == 0) {
                            Text(e.medleyTitle.uppercase(), color = Amber, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                        }
                        val cur = i == curEntry
                        Text(
                            "${i + 1}. ${e.song.title}",
                            fontSize = 19.sp,
                            fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal,
                            color = if (cur) Color.Black else Color.Unspecified,
                            modifier = Modifier.fillMaxWidth()
                                .background(if (cur) Amber else Color.Transparent, RoundedCornerShape(6.dp))
                                .clickable {
                                    jump = false
                                    val pIdx = pages.indexOfFirst { pg ->
                                        when (pg) {
                                            is LPage.Single -> pg.index == i
                                            is LPage.Medley -> i in pg.first until pg.first + pg.items.size
                                        }
                                    }.coerceAtLeast(0)
                                    scope.launch {
                                        val pg = pages[pIdx]
                                        if (pg is LPage.Medley) {
                                            medleyPos[pIdx] = i - pg.first
                                            listStates[pIdx].requestScrollToItem(i - pg.first)
                                        }
                                        pager.scrollToPage(pIdx)
                                    }
                                }
                                .padding(start = if (e.inMedley) 18.dp else 6.dp, top = 9.dp, bottom = 9.dp, end = 6.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { jump = false }) { Text("Chiudi") } },
        )
    }
}

@Composable
private fun SinglePage(e: LiveEntry, index: Int, total: Int, setName: String?, scale: Float, pal: LivePal, inv: Boolean) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        val pos = if (total > 1) "${index + 1}/$total" else ""
        Text(
            listOfNotNull(pos.ifBlank { null }, setName?.ifBlank { null }).joinToString("  ·  "),
            color = pal.muted, fontSize = 15.sp,
        )
        SongHeader(e.song, scale, pal, big = true, endPad = 260.dp, inverted = inv)
        Column(Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp).verticalScroll(rememberScrollState())) {
            SongStructure(e.song, scale, pal)
        }
        NextInfo(e, total, scale, pal)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedleyPage(
    page: LPage.Medley, ls: LazyListState, pos: Int, setPos: (Int) -> Unit,
    total: Int, setName: String?, scale: Float, pal: LivePal, inv: Boolean,
) {
    fun s(v: Float): TextUnit = (v * scale).sp
    val scope = rememberCoroutineScope()
    val cur = pos.coerceIn(0, page.items.lastIndex)
    // se scorri il medley col dito, il brano corrente diventa quello arrivato in cima
    val dragged by ls.interactionSource.collectIsDraggedAsState()
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (dragged) touched = true
        else if (touched) {
            snapshotFlow { ls.isScrollInProgress }.first { !it }
            touched = false
            setPos(ls.firstVisibleItemIndex.coerceIn(0, page.items.lastIndex))
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        val from = page.first + 1
        val to = page.first + page.items.size
        Text(
            listOfNotNull(if (from == to) "$from/$total" else "Brani $from–$to di $total", setName?.ifBlank { null })
                .joinToString("  ·  "),
            color = pal.muted, fontSize = 15.sp,
        )
        if (page.isMedley) {
            Text(
                page.title.uppercase(), color = pal.accent, fontSize = s(30f), fontWeight = FontWeight.Black,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 260.dp),
            )
            // elenco dei brani del medley: tocca per andare al brano
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            ) {
                page.items.forEachIndexed { k, e ->
                    val isCur = k == cur
                    Text(
                        "${k + 1}. ${e.song.title}",
                        color = if (isCur) Color.Black else if (k < cur) pal.faint else pal.fg,
                        fontSize = s(16f),
                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .background(if (isCur) Amber else pal.chip, RoundedCornerShape(4.dp))
                            .clickable { setPos(k); scope.launch { ls.animateScrollToItem(k) } }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    if (k < page.items.lastIndex) Text("›", color = pal.muted, fontSize = s(16f))
                }
            }
            HorizontalDivider(color = pal.faint.copy(alpha = 0.5f))
        }

        // brani uno sotto l'altro, scorrimento verticale
        LazyColumn(state = ls, modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(page.items) { k, e ->
                val isCur = k == cur
                val bare = e.song.sections.isEmpty() && e.song.note.isBlank() && e.song.attacco.isBlank()
                Row(
                    Modifier.fillMaxWidth().padding(top = if (bare) 6.dp else 12.dp, bottom = if (bare) 6.dp else 8.dp)
                        .then(if (!page.isMedley) Modifier.clickable { setPos(k) } else Modifier),
                    verticalAlignment = if (bare) Alignment.CenterVertically else Alignment.Top,
                ) {
                    Box(
                        Modifier.width(5.dp).heightIn(min = if (bare) 48.dp else 60.dp)
                            .background(if (isCur) Amber else pal.faint.copy(alpha = 0.4f), RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    if (bare && !page.isMedley) {
                        // solo titolo: numero di posizione e titolo bello grande
                        Text(
                            "${page.first + k + 1}", color = if (isCur) Amber else pal.muted,
                            fontSize = s(40f), fontWeight = FontWeight.Black,
                            modifier = Modifier.widthIn(min = (64 * scale).dp),
                        )
                        LiveTitle(e.song.title, Repo.settings, big = true, scale = scale, inverted = inv && isCur,
                            modifier = Modifier.weight(1f))
                        e.song.bpm?.let {
                            Text("♩ $it", color = pal.accent, fontSize = s(26f), fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 8.dp))
                        }
                    } else {
                        Column(Modifier.weight(1f)) {
                            Text("${page.first + k + 1}/$total", color = pal.muted, fontSize = 14.sp)
                            SongHeader(e.song, scale, pal, big = false, endPad = 0.dp, inverted = inv && isCur)
                            if (!bare) {
                                Spacer(Modifier.height(8.dp))
                                SongStructure(e.song, scale, pal)
                            }
                            // tra singoli il prossimo è già visibile: lo indico solo sull'ultimo della pagina
                            if (page.isMedley || k == page.items.lastIndex) NextInfo(e, total, scale, pal)
                        }
                    }
                }
            }
            // medley: spazio finale perché anche l'ultimo brano possa arrivare in cima; singoli: niente scorrimento inutile
            item { if (page.isMedley) Spacer(Modifier.fillParentMaxHeight(1f)) else Spacer(Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun SongHeader(song: Song, scale: Float, pal: LivePal, big: Boolean, endPad: Dp, inverted: Boolean = false) {
    fun s(v: Float): TextUnit = (v * scale).sp
    LiveTitle(song.title, Repo.settings, big, scale, inverted, Modifier.padding(end = endPad))
    if (song.artist.isNotBlank()) Text(song.artist, color = pal.muted, fontSize = s(18f))
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        song.bpm?.let {
            Text("♩ $it", color = pal.accent, fontSize = s(if (big) 30f else 26f), fontWeight = FontWeight.Bold)
            Spacer(Modifier.widthIn(min = 20.dp).padding(horizontal = 10.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongStructure(song: Song, scale: Float, pal: LivePal) {
    fun s(v: Float): TextUnit = (v * scale).sp
    // tutti i blocchi uguali, in griglia, nell'ordine del brano
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        var n = 0
        if (song.attacco.isNotBlank()) {
            n++
            BlockCard(n, "ATTACCO", Color(0xFFB0BEC5), scale, pal) {
                Text(song.attacco, color = pal.fg, fontSize = s(26f), fontWeight = FontWeight.Black, lineHeight = s(30f))
            }
        }
        song.sections.forEach { sec ->
            n++
            SectionBlock(n, sec, song.bpm, scale, pal)
        }
    }
    if (song.note.isNotBlank()) {
        Text(song.note, color = pal.fg, fontSize = s(20f), modifier = Modifier.padding(top = 14.dp))
    }
}

/** Raccordo verso il brano successivo del medley, oppure "Prossimo: ...". */
@Composable
private fun NextInfo(e: LiveEntry, total: Int, scale: Float, pal: LivePal) {
    fun s(v: Float): TextUnit = (v * scale).sp
    val next = e.next
    if (e.linkedToNext && next != null) {
        Column(
            Modifier.fillMaxWidth().padding(top = 10.dp)
                .border(BorderStroke(2.dp, pal.accent), RoundedCornerShape(10.dp))
                .background(pal.panel, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text("RACCORDO → ${next.title}", color = pal.accent, fontSize = s(24f), fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                bpmChange(e.song.bpm, next.bpm)?.let {
                    val from = e.song.bpm ?: 0
                    val to = next.bpm ?: 0
                    val c = when {
                        to < from -> pal.slower
                        to > from -> pal.faster
                        else -> pal.muted
                    }
                    Text(it.text, color = c, fontSize = s(24f), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.padding(horizontal = 12.dp))
                }
                val counts = e.item?.counts.orEmpty()
                if (counts.isNotBlank()) Text(counts, color = pal.fg, fontSize = s(24f), fontWeight = FontWeight.Bold)
            }
            val tn = e.item?.transNote.orEmpty()
            if (tn.isNotBlank()) Text(tn, color = pal.fg, fontSize = s(19f))
        }
    } else if (next != null) {
        Text(
            "Prossimo: ${next.title}" + (next.bpm?.let { "  ·  ♩ $it" } ?: ""),
            color = pal.muted, fontSize = s(18f), modifier = Modifier.padding(top = 10.dp),
        )
    } else if (total > 1) {
        Text("Fine scaletta", color = pal.faint, fontSize = s(16f), modifier = Modifier.padding(top = 10.dp))
    }
}

/** Scheda uniforme: striscia colorata in alto, numero d'ordine, nome, contenuto. */
@Composable
private fun BlockCard(
    n: Int, name: String, stripe: Color, scale: Float, pal: LivePal,
    wide: Boolean = false, content: @Composable () -> Unit,
) {
    fun s(v: Float): TextUnit = (v * scale).sp
    val w = (190 * scale).dp
    Column(
        (if (wide) Modifier.fillMaxWidth() else Modifier.width(w))
            .heightIn(min = (118 * scale).dp)
            .background(pal.card, RoundedCornerShape(10.dp))
            .border(1.dp, pal.cardBorder, RoundedCornerShape(10.dp))
    ) {
        Box(Modifier.fillMaxWidth().height((7 * scale).dp).background(stripe, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, color = pal.fg, fontSize = s(19f), fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text("$n", color = pal.muted, fontSize = s(14f))
            }
            content()
        }
    }
}

@Composable
private fun SectionBlock(n: Int, sec: Section, songBpm: Int?, scale: Float, pal: LivePal) {
    fun s(v: Float): TextUnit = (v * scale).sp
    BlockCard(n, sec.name.ifBlank { "—" }.uppercase(), sectionColor(sec.name), scale, pal, wide = sec.groove != null) {
        // con 0 battute il numero non compare: restano solo nome e appunti
        if (sec.bars > 0 || sec.repeat > 1) Row(verticalAlignment = Alignment.Bottom) {
            if (sec.bars > 0) {
                Text("${sec.bars}", color = pal.fg, fontSize = s(40f), fontWeight = FontWeight.Black, lineHeight = s(42f))
                Text(" batt.", color = pal.muted, fontSize = s(15f),
                    modifier = Modifier.padding(bottom = (6 * scale).dp))
            }
            if (sec.repeat > 1) {
                Text((if (sec.bars > 0) "  " else "") + "×${sec.repeat}", color = pal.accent, fontSize = s(32f),
                    fontWeight = FontWeight.Black, lineHeight = s(36f))
            }
        }
        // cambio di BPM o di tempo solo per questa sezione
        val extra = listOfNotNull(
            sec.bpm?.takeIf { it != songBpm }?.let { b ->
                "♩ $b" + when {
                    songBpm == null -> ""
                    b < songBpm -> " ▼"
                    else -> " ▲"
                }
            },
            sec.meter.ifBlank { null },
        )
        if (extra.isNotEmpty()) {
            Text(extra.joinToString("  ·  "), color = pal.accent, fontSize = s(17f), fontWeight = FontWeight.Bold)
        }
        if (sec.note.isNotBlank()) {
            Text(sec.note, color = pal.fg.copy(alpha = 0.85f), fontSize = s(16f), lineHeight = s(19f))
        }
        sec.groove?.let { gr ->
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier.background(pal.staffBg, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp)
            ) { GrooveStaff(gr, 0.9f * scale, pal.staffFg) }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * Titolo del brano in live, con colore e stile scelti nelle Impostazioni.
 * inverted = fase "accesa" del lampeggio: inverte testo colorato e fascia colorata.
 */
@Composable
fun LiveTitle(text: String, st: AppSettings, big: Boolean, scale: Float, inverted: Boolean, modifier: Modifier = Modifier) {
    val base = st.titleColorC
    val c = if (Repo.liveLight && st.titleColor == 0xFFFFFFFF) Color.Black else base
    val size = ((if (big) 40f else 32f) * scale).sp
    val lh = ((if (big) 44f else 36f) * scale).sp
    val banner = st.titleBanner != inverted
    Box(modifier) {
        if (banner) {
            Text(
                text, color = if (c.luminance() > 0.45f) Color.Black else Color.White,
                fontSize = size, lineHeight = lh, fontWeight = FontWeight.Black,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.background(c, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 2.dp),
            )
        } else {
            Text(
                text, color = c, fontSize = size, lineHeight = lh, fontWeight = FontWeight.Black,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
    }
}
