package com.perde.oynatici

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.Normalizer

/** Sağ kenardaki ince alfabe şeridi: harfe dokun ya da parmağını kaydır, o harfle başlayan ilk şarkıya gider. */
object AlphaIndex {
    val LETTERS = listOf("#", "A", "B", "C", "Ç", "D", "E", "F", "G", "Ğ", "H", "I", "İ", "J", "K", "L", "M", "N", "O", "Ö", "P", "Q", "R", "S", "Ş", "T", "U", "Ü", "V", "W", "X", "Y", "Z")

    /** Başlığın ilk harfi (Türkçe büyük harf); harf değilse "#". "The " öneki atlanmaz: listede yazdığı gibi. */
    fun letterOf(title: String): String {
        val c = title.trimStart { !it.isLetterOrDigit() }.firstOrNull() ?: return "#"
        if (!c.isLetter()) return "#"
        val up = c.toString().uppercase(TR)
        if (up in LETTERS) return up
        // é, à, ñ gibi aksanlıları temel harfe indir
        val base = Normalizer.normalize(up, Normalizer.Form.NFD).firstOrNull()?.toString()?.uppercase(TR) ?: return "#"
        return if (base in LETTERS) base else "#"
    }

    /** Her harf için listede ilk görüldüğü sıra. */
    fun firstIndex(titles: List<String>): Map<String, Int> {
        val m = HashMap<String, Int>()
        titles.forEachIndexed { i, t -> m.putIfAbsent(letterOf(t), i) }
        return m
    }
}

/**
 * @param titles listedeki öğelerin başlıkları (sırasıyla)
 * @param offset listede şarkılardan önce gelen öğe sayısı (başlık, Çal düğmeleri…)
 */
@Composable
fun AlphaBar(titles: List<String>, state: LazyListState, offset: Int, modifier: Modifier = Modifier) {
    if (titles.size < 15) return
    val first = remember(titles) { AlphaIndex.firstIndex(titles) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var active by remember { mutableStateOf<String?>(null) }
    var h by remember { mutableStateOf(1f) }
    val letters = AlphaIndex.LETTERS
    fun jump(y: Float) {
        val i = ((y / h) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        // o harf yoksa sonraki ilk var olan harfe
        val l = (i..letters.lastIndex).map { letters[it] }.firstOrNull { it in first } ?: (i downTo 0).map { letters[it] }.firstOrNull { it in first } ?: return
        if (l != active) {
            active = l
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { state.scrollToItem(first.getValue(l) + offset) }
        }
    }
    Box(modifier.fillMaxHeight().padding(vertical = 8.dp)) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(22.dp)
                .background(if (active != null) Accent.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(11.dp))
                .pointerInput(first) {
                    h = size.height.toFloat()
                    detectTapGestures(onPress = { o -> h = size.height.toFloat(); jump(o.y); tryAwaitRelease(); active = null })
                }
                .pointerInput(first) {
                    detectVerticalDragGestures(
                        onDragStart = { o -> h = size.height.toFloat(); jump(o.y) },
                        onDragEnd = { active = null }, onDragCancel = { active = null },
                    ) { ch, _ -> jump(ch.position.y) }
                },
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEach { l ->
                val has = l in first
                Text(l, fontSize = 10.sp, lineHeight = 10.sp,
                    fontWeight = if (l == active) FontWeight.Bold else FontWeight.Normal,
                    color = when { l == active -> Accent; has -> Accent.copy(alpha = 0.85f); else -> Muted.copy(alpha = 0.35f) })
            }
        }
        // Basılı harfi büyük göster
        active?.let { l ->
            Box(Modifier.align(Alignment.Center).padding(end = 40.dp).background(Accent, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 8.dp)) {
                Text(l, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
            }
        }
    }
}
