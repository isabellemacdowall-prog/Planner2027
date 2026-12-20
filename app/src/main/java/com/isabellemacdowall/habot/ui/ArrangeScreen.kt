package com.isabellemacdowall.habot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.isabellemacdowall.habot.DEFAULT_LAYOUT
import com.isabellemacdowall.habot.MainActivity
import com.isabellemacdowall.habot.SECTION_NAMES
import com.isabellemacdowall.habot.Store
import kotlin.math.roundToInt

private val ROW = 72.dp
private val GAP = 8.dp

/** Press and hold a section, then drag it to a new place. The switch shows or hides it. */
@Composable
fun ArrangeScreen(act: MainActivity, rev: Int, onBack: () -> Unit) {
    val p = LocalPal.current
    val s = remember(rev) { Store.settings(act) }
    var order by remember { mutableStateOf(Store.layout(act)) }
    var hidden by remember { mutableStateOf(Store.hidden(act)) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val pitch = with(LocalDensity.current) { (ROW + GAP).toPx() }

    fun save(o: List<String> = order, h: Set<String> = hidden) {
        Store.saveLayout(act, o, h)
        act.bump()
    }

    Column(
        Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState(), enabled = dragging == null).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("‹ Done", small = true, onClick = onBack)
            Spacer(Modifier.width(12.dp))
            Text("Arrange", color = p.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 26.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text("Press and hold a section, then drag it. Tap Shown to hide a section.", color = p.soft, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Text("Greeting and stats always stay at the top", color = p.soft, fontSize = 12.sp)
        Spacer(Modifier.height(GAP))

        Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
            order.forEach { key -> androidx.compose.runtime.key(key) {
                val (title, desc) = SECTION_NAMES[key] ?: (key to "")
                val isDragged = dragging == key
                Row(
                    Modifier
                        .zIndex(if (isDragged) 1f else 0f)
                        .offset { IntOffset(0, if (isDragged) dragY.roundToInt() else 0) }
                        .then(if (isDragged) Modifier.shadow(10.dp, RoundedCornerShape(18.dp)) else Modifier)
                        .fillMaxWidth().height(ROW)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isDragged) p.band else p.card)
                        .border(1.dp, if (isDragged) p.accent else p.line, RoundedCornerShape(18.dp))
                        .pointerInput(key) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragging = key; dragY = 0f },
                                onDragEnd = { dragging = null; dragY = 0f; save() },
                                onDragCancel = { dragging = null; dragY = 0f; save() },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragY += amount.y
                                    val from = order.indexOf(key)
                                    val steps = (dragY / pitch).roundToInt()
                                    val to = (from + steps).coerceIn(0, order.size - 1)
                                    if (to != from) {
                                        order = order.toMutableList().apply { add(to, removeAt(from)) }
                                        dragY -= (to - from) * pitch
                                    }
                                },
                            )
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("⋮⋮", color = p.soft, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, color = if (key in hidden) p.soft else p.ink, textDecoration = if (key in hidden) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(desc, color = p.soft, fontSize = 12.sp, maxLines = 1)
                    }
                    val shown = key !in hidden
                    Pill(if (shown) "Shown" else "Hidden", filled = shown, small = true) {
                        val h = if (shown) hidden + key else hidden - key
                        hidden = h
                        save(order, h)
                    }
                }
            } }
        }
        Spacer(Modifier.height(16.dp))
        Pill("Reset to default") { order = DEFAULT_LAYOUT; hidden = emptySet(); save(DEFAULT_LAYOUT, emptySet()) }
        Spacer(Modifier.height(24.dp))
    }
}
