@file:OptIn(ExperimentalLayoutApi::class)

package com.example.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BusinessWords
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.components.semanticCrimsonColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Blue is what was booked or expected, gold is what really happened. Both can be told apart by everyone, on light and dark. */
@Composable
internal fun plannedColor(): Color = if (LocalStudioTheme.current.isDark) Color(0xFF3D8FD1) else Color(0xFF2F6FB3)

@Composable
internal fun realColor(): Color = if (LocalStudioTheme.current.isDark) Color(0xFFC08A2D) else Color(0xFFA8741A)

internal fun plain(n: Double): String = String.format(Locale.US, "%,d", Math.round(n))

/** One card of the analysis: what it is about, the numbers, then which days and records they come from. */
@Composable
internal fun AnalysisCard(
    title: String,
    tag: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    source: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    MoneyCard(modifier = modifier.testTag(tag)) {
        CardTitle(title, hint)
        content()
        if (!source.isNullOrEmpty()) SourceLine(source)
    }
}

@Composable
internal fun SourceLine(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
internal fun LinkButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
        modifier = modifier.heightIn(min = 44.dp)
    ) { Text(text, fontWeight = FontWeight.Bold, color = linkColor()) }
}

internal class FigureOf(val name: String, val value: String, val hint: String? = null, val bad: Boolean = false)

/** Small numbers under their names, two in a row. */
@Composable
internal fun Figures(figures: List<FigureOf>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        figures.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { f ->
                    Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Muted(f.name)
                        Text(
                            text = f.value,
                            fontFamily = MoneyFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (f.bad) semanticCrimsonColor() else MaterialTheme.colorScheme.onSurface
                        )
                        if (f.hint != null) SourceLine(f.hint)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

internal class KeyItem(val color: Color, val name: String, val value: String? = null)

@Composable
internal fun ChartKey(vararg items: KeyItem) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { k ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(k.color))
                Muted(k.name)
                if (k.value != null) Text(k.value, fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

/** "80 ألف", "1.2 مليون" on the side of a chart. */
internal fun shortMoney(value: Double, t: BusinessWords): String {
    val size = abs(value)
    return when {
        size >= 1_000_000 -> t.number(value / 1_000_000).let { t.say("$it مليون", "${it}M") }
        size >= 1000 -> t.number(value / 1000).let { t.say("$it ألف", "${it}K") }
        else -> t.number(value)
    }
}

/** Under a column: the number of the month in Arabic, three letters in English. */
internal fun shortMonth(month: Int, t: BusinessWords): String = t.say("${month % 12 + 1}", t.monthName(month % 12).take(3))

internal fun shortWeekday(slot: Int, t: BusinessWords): String = t.weekday(slot).let { if (t.language.isEnglish) it.take(3) else it.removePrefix("ال") }

/** Round lines for the scale, three or four of them, always with zero. */
internal fun scaleOf(values: List<Double>): List<Double> {
    val top = maxOf(0.0, values.maxOrNull() ?: 0.0)
    val bottom = minOf(0.0, values.minOrNull() ?: 0.0)
    if (top == bottom) return listOf(0.0, 1.0)
    val rough = (top - bottom) / 3
    val power = 10.0.pow(floor(log10(rough)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * power }.find { it >= rough * 0.999 } ?: (10 * power)
    val first = floor(bottom / step).toInt()
    return (first..ceil(top / step).toInt()).map { it * step }
}

internal class ColumnOf(
    val id: Int,
    /** Short, under the column. */
    val name: String,
    /** For people who listen to the screen: the full name and the numbers. */
    val spoken: String,
    vararg val values: Pair<Double, Color>
)

/** Columns above and below one zero line. Tapping one shows its numbers beside the key. */
@Composable
internal fun ColumnChart(
    columns: List<ColumnOf>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    tick: (Double) -> String,
    height: Dp = 116.dp,
    tag: String = "column"
) {
    val lines = scaleOf(columns.flatMap { c -> c.values.map { it.first } })
    val bottom = lines.first()
    val top = lines.last()
    fun down(value: Double): Float = ((top - value) / (top - bottom)).toFloat()
    val quiet = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val zero = MaterialTheme.colorScheme.outline
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // The scale has its own room beside the columns, as wide as its longest number.
        Box(modifier = Modifier.height(height + 16.dp).clearAndSetSemantics {}) {
            lines.forEach { line ->
                Text(
                    text = tick(line),
                    style = TextStyle(fontFamily = MoneyFontFamily, fontSize = 10.sp, color = muted),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(y = height * down(line)).height(16.dp).wrapContentHeight(unbounded = true)
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            Box(
                Modifier.fillMaxWidth().height(height + 16.dp).drawBehind {
                    lines.forEach { line ->
                        val y = 8.dp.toPx() + height.toPx() * down(line)
                        drawLine(
                            color = if (line == 0.0) zero else quiet,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                columns.forEach { c ->
                    val on = c.id == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f) else Color.Transparent)
                            .selectable(selected = on, onClick = { onSelect(c.id) })
                            .semantics(mergeDescendants = true) { contentDescription = c.spoken }
                            .testTag("${tag}_${c.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(height + 16.dp).drawBehind {
                                val gap = 2.dp.toPx()
                                val n = c.values.size
                                val wide = minOf((if (n == 1) 18.dp else 10.dp).toPx(), (size.width - gap * (n + 1)) / n)
                                val start = (size.width - wide * n - gap * (n - 1)) / 2
                                val base = 8.dp.toPx() + height.toPx() * down(0.0)
                                val round = CornerRadius(minOf(4.dp.toPx(), wide / 2))
                                c.values.forEachIndexed { i, (value, color) ->
                                    if (value == 0.0) return@forEachIndexed
                                    val place = if (layoutDirection == LayoutDirection.Rtl) n - 1 - i else i
                                    val x = start + place * (wide + gap)
                                    val tall = maxOf(2.dp.toPx(), abs(8.dp.toPx() + height.toPx() * down(value) - base))
                                    // The rounded end is the one that carries the number; the other stands on zero.
                                    val bar = if (value > 0) {
                                        RoundRect(Rect(Offset(x, base - tall), Size(wide, tall)), topLeft = round, topRight = round)
                                    } else {
                                        RoundRect(Rect(Offset(x, base), Size(wide, tall)), bottomLeft = round, bottomRight = round)
                                    }
                                    drawPath(Path().apply { addRoundRect(bar) }, color)
                                }
                            }
                        )
                        Text(
                            text = c.name,
                            fontSize = 10.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            color = if (on) MaterialTheme.colorScheme.onSurface else muted,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(bottom = 6.dp).clearAndSetSemantics {}
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShareBar(share: Double, color: Color, height: Dp = 6.dp) {
    val part = if (share > 0) share.coerceIn(0.015, 1.0).toFloat() else 0f
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (part > 0f) Box(Modifier.fillMaxWidth(part).height(height).clip(CircleShape).background(color))
    }
}

/** "أجور المصورين ...... 12,000" over a bar of its share. */
@Composable
internal fun Part(name: String, value: String, share: Double?, hint: String? = null, color: Color = LocalStudioTheme.current.accent, strong: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
            Text(text = value, fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        if (share != null) ShareBar(share, color)
        if (hint != null) Muted(hint)
    }
}

/** A name at one end and its number at the other. */
@Composable
internal fun Fact(name: String, value: String, bad: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            text = value,
            fontFamily = MoneyFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            textAlign = TextAlign.End,
            color = if (bad) semanticCrimsonColor() else MaterialTheme.colorScheme.onSurface
        )
    }
}

internal class CellOf(val text: String, val color: Color? = null, val ltr: Boolean = false)
internal class RowOf(val name: String, val cells: List<CellOf>, val strong: Boolean = false)

/** Numbers side by side, for comparing and for whoever wants them exact. */
@Composable
internal fun NumberTable(headers: List<String>, rows: List<RowOf>, tag: String) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(modifier = Modifier.testTag(tag)) {
        Row(modifier = Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Spacer(Modifier.weight(1.15f))
            headers.forEach { h ->
                Text(
                    text = h,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        rows.forEach { row ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            Row(
                modifier = Modifier.padding(vertical = 8.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (row.strong) FontWeight.ExtraBold else FontWeight.Medium,
                    modifier = Modifier.weight(1.15f)
                )
                row.cells.forEach { cell ->
                    Text(
                        text = cell.text,
                        style = TextStyle(
                            fontFamily = MoneyFontFamily,
                            fontSize = 12.5.sp,
                            fontWeight = if (row.strong) FontWeight.ExtraBold else FontWeight.SemiBold,
                            textDirection = if (cell.ltr) TextDirection.Ltr else TextDirection.Content,
                            // "End" follows the text's own direction, so the side is named outright.
                            textAlign = if (rtl) TextAlign.Left else TextAlign.Right
                        ),
                        color = cell.color ?: MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** A state in a few words, with its own mark so it never depends on colour alone. */
@Composable
internal fun StatePill(text: String, color: Color, icon: ImageVector? = null) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.13f)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
        }
    }
}

/** The first few, and the rest on a tap. */
@Composable
internal fun <T> Expandable(items: List<T>, first: Int, content: @Composable (T) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    (if (all) items else items.take(first)).forEach { content(it) }
    if (items.size > first) ShowAllButton(all, items.size) { all = !all }
}

/** Reasons under an answer, one dot each. */
@Composable
internal fun DotLines(lines: List<String>, t: BusinessWords) {
    lines.forEach { line -> DotLine { Text(t.sentence(line), style = MaterialTheme.typography.bodyMedium) } }
}

@Composable
internal fun DotLine(content: @Composable ColumnScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 8.dp).size(6.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
        Column(modifier = Modifier.weight(1f), content = content)
    }
}
