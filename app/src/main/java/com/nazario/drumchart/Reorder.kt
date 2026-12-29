package com.nazario.drumchart

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Un blocco della scaletta: un brano singolo oppure un intero medley. */
private data class Block(val items: List<SetItem>, val medley: Boolean)

private fun toBlocks(items: List<SetItem>): List<Block> {
    val chains = medleyChains(items)
    val out = mutableListOf<Block>()
    var i = 0
    while (i < items.size) {
        val c = chains.find { it.first() == i }
        if (c != null) {
            out += Block(c.map { items[it] }, true)
            i = c.last() + 1
        } else {
            out += Block(listOf(items[i]), false)
            i++
        }
    }
    return out
}

/** Ricompone la scaletta: i medley restano agganciati (ultimo brano "chiude"), i singoli restano singoli. */
private fun fromBlocks(blocks: List<Block>): List<SetItem> = blocks.flatMap { b ->
    if (b.medley) b.items.mapIndexed { k, it -> it.copy(role = if (k == b.items.lastIndex) ROLE_END else ROLE_IN) }
    else b.items.map { it.copy(role = ROLE_SINGLE) }
}

/**
 * Riordino della scaletta: trascina con la maniglia ☰ oppure tocca il numero e scrivi la nuova posizione.
 * I medley si spostano come un blocco unico.
 */
@Composable
fun ReorderDialog(items: List<SetItem>, onDismiss: () -> Unit, onApply: (List<SetItem>) -> Unit) {
    var blocks by remember { mutableStateOf(toBlocks(items)) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var askPos by remember { mutableIntStateOf(-1) }
    val rowH = 72.dp
    val rowPx = with(LocalDensity.current) { rowH.toPx() }

    fun move(from: Int, to: Int) {
        if (from == to || from !in blocks.indices) return
        blocks = blocks.moved(from, to.coerceIn(0, blocks.lastIndex))
    }

    fun target(): Int =
        if (dragIndex < 0) -1 else (dragIndex + (dragOffset / rowPx).roundToInt()).coerceIn(0, blocks.lastIndex)

    // numero d'ordine del primo brano di ogni blocco (come in scaletta)
    val firstNumbers = remember(blocks) {
        var n = 1
        blocks.map { b -> n.also { n += b.items.size } }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Riordina scaletta", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Annulla") }
                    Button(onClick = { onApply(fromBlocks(blocks)) }) { Text("Fatto") }
                }
                Text(
                    "Tieni premuta la maniglia ☰ e trascina, oppure tocca il numero e scrivi la nuova posizione. " +
                        "Un medley si sposta tutto insieme.",
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp),
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    val t = target()
                    blocks.forEachIndexed { i, b ->
                        val isDrag = i == dragIndex
                        // gli altri blocchi si spostano per mostrare dove cadrà quello trascinato
                        val shift = when {
                            dragIndex < 0 || isDrag -> 0f
                            t > dragIndex && i in (dragIndex + 1)..t -> -rowPx
                            t < dragIndex && i in t until dragIndex -> rowPx
                            else -> 0f
                        }
                        val songs = b.items.mapNotNull { Repo.song(it.songId) }
                        Row(
                            Modifier.fillMaxWidth().height(rowH).zIndex(if (isDrag) 1f else 0f)
                                .graphicsLayer { translationY = if (isDrag) dragOffset else shift }
                                .padding(vertical = 3.dp)
                                .then(if (isDrag) Modifier.shadow(8.dp, RoundedCornerShape(8.dp)) else Modifier)
                                .background(
                                    if (b.medley) Color(0xFF2A2210) else Color(0xFF1E1E1E),
                                    RoundedCornerShape(8.dp),
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // numero d'ordine: tocca per scrivere la nuova posizione
                            Box(
                                Modifier.padding(start = 8.dp).size(48.dp)
                                    .background(Color(0xFF333333), RoundedCornerShape(6.dp))
                                    .clickable { askPos = i },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${i + 1}", fontWeight = FontWeight.Black, fontSize = 20.sp, color = Amber)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                if (b.medley) {
                                    Text(
                                        b.items.first().medleyTitle.ifBlank { "Medley" }.uppercase(),
                                        color = Amber, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${songs.size} brani: " + songs.joinToString(" › ") { it.title },
                                        color = Color.Gray, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text(songs.firstOrNull()?.title ?: "(brano eliminato)", maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                                    Text("Brano n. ${firstNumbers.getOrElse(i) { i + 1 }}", color = Color.Gray, fontSize = 13.sp)
                                }
                            }
                            // maniglia per trascinare
                            Box(
                                Modifier.size(56.dp).pointerInput(i) {
                                    detectDragGestures(
                                        onDragStart = { dragIndex = i; dragOffset = 0f },
                                        onDragEnd = { move(dragIndex, target()); dragIndex = -1; dragOffset = 0f },
                                        onDragCancel = { dragIndex = -1; dragOffset = 0f },
                                        onDrag = { change, amount -> change.consume(); dragOffset += amount.y },
                                    )
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("☰", fontSize = 26.sp, color = Color.LightGray)
                            }
                        }
                    }
                    Spacer(Modifier.height(40.dp))
                }
            }
        }
    }

    if (askPos >= 0) {
        var text by remember(askPos) { mutableStateOf("") }
        val from = askPos
        AlertDialog(
            onDismissRequest = { askPos = -1 },
            title = { Text("Sposta in posizione") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Posizione attuale: ${from + 1} di ${blocks.size}", color = Color.Gray)
                    OutlinedTextField(
                        value = text, onValueChange = { v -> text = v.filter { it.isDigit() }.take(3) },
                        singleLine = true, placeholder = { Text("1 – ${blocks.size}") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { move(from, (text.toIntOrNull() ?: (from + 1)) - 1); askPos = -1 },
                    enabled = text.toIntOrNull() in 1..blocks.size,
                ) { Text("Sposta") }
            },
            dismissButton = { TextButton(onClick = { askPos = -1 }) { Text("Annulla") } },
        )
    }
}
