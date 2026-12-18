package com.jebkhata.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Tab
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BudgetDialog
import com.jebkhata.app.ui.components.CatIcons
import com.jebkhata.app.ui.components.CategoryIcon
import com.jebkhata.app.ui.components.MonthSwitcher
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.StatBox
import com.jebkhata.app.ui.theme.C
import com.jebkhata.app.ui.theme.Tints

/** Stats tab (design page 6): where the money went this month, against budgets. */
@Composable
fun StatsScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    val stats = remember(data, nav.month) { Ledger.monthStats(data, nav.month) }
    var budgetFor by remember { mutableStateOf<Category?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        MonthSwitcher(nav.month, onChange = { nav.month = it })
        AppCard(padding = PaddingValues(20.dp)) {
            if (stats.spent == 0L) {
                Text("Nothing spent this month yet.", style = MaterialTheme.typography.bodyLarge, color = C.muted)
                if (stats.income > 0) {
                    Text("Income: ${Money.rs(stats.income)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                }
            } else {
                SpendDonut(stats)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (stats.hasBudget) {
                    StatBox("Budget", Money.rs(stats.budgetTotal), C.spentBg, C.ink, Modifier.weight(1f), labelColor = C.muted)
                    val left = stats.leftToSpend
                    StatBox(
                        if (left >= 0) "Left to spend" else "Over budget",
                        Money.rs(kotlin.math.abs(left)),
                        if (left >= 0) C.gainBg else C.lossBg,
                        if (left >= 0) C.gain else C.loss,
                        Modifier.weight(1f),
                    )
                } else {
                    StatBox("Income", Money.rs(stats.income), C.gainBg, C.gain, Modifier.weight(1f))
                    StatBox("No budget yet", "Set one below", C.spentBg, C.ink, Modifier.weight(1f), labelColor = C.muted)
                }
            }
        }

        if (stats.byCategory.isNotEmpty()) {
            SectionLabel("BY CATEGORY · AGAINST BUDGET")
            AppCard {
                stats.byCategory.forEachIndexed { i, row ->
                    if (i > 0) RowDivider()
                    CategoryBudgetRow(row, onSetBudget = { budgetFor = row.category })
                }
            }
        }

        val udhaarMoved = stats.lent + stats.gotBack + stats.borrowed + stats.paidBack
        if (udhaarMoved > 0) {
            Spacer(Modifier.height(14.dp))
            val parts = buildList {
                if (stats.lent > 0) add("lent ${Money.plain(stats.lent)}")
                if (stats.gotBack > 0) add("got back ${Money.plain(stats.gotBack)}")
                if (stats.borrowed > 0) add("borrowed ${Money.plain(stats.borrowed)}")
                if (stats.paidBack > 0) add("paid back ${Money.plain(stats.paidBack)}")
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.lentBg)
                    .clickable { nav.openTab(Tab.UDHAAR) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Udhaar: ") }
                            append(parts.joinToString(" · "))
                        },
                        color = C.lent, fontSize = 15.sp,
                    )
                    Text("Not counted as spending.", fontSize = 14.sp, color = C.lent)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.lent)
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    budgetFor?.let { c ->
        BudgetDialog(c, onSave = { repo.setBudget(c, it) }, onDismiss = { budgetFor = null })
    }
}

@Composable
private fun SpendDonut(stats: Ledger.MonthStats) {
    // Top 4 categories get their own slice, the rest are grouped.
    val withSpend = stats.byCategory.filter { it.spent > 0 }
    val top = withSpend.take(4)
    val rest = withSpend.drop(4).sumOf { it.spent }
    val slices: List<Triple<String, Long, Color>> =
        top.map { Triple(it.category.name, it.spent, Tints.of(it.category.color).fg) } +
            (if (rest > 0) listOf(Triple("Others", rest, C.faint)) else emptyList())
    val total = stats.spent.toFloat()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(140.dp)) {
                val stroke = 26.dp.toPx()
                val gap = if (slices.size > 1) 2f else 0f
                var start = -90f
                slices.forEach { (_, amount, color) ->
                    val sweep = amount / total * 360f
                    drawArc(
                        color = color,
                        startAngle = start + gap / 2,
                        sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke),
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Spent", fontSize = 13.sp, color = C.muted)
                Text(Money.plain(stats.spent), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.ink)
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            slices.forEach { (name, amount, color) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(color))
                    Spacer(Modifier.width(10.dp))
                    Text(name, fontSize = 15.sp, color = C.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Math.round(amount * 100f / total)}%", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun CategoryBudgetRow(row: Ledger.CategorySpend, onSetBudget: () -> Unit) {
    val c = row.category
    Row(Modifier.fillMaxWidth().clickable(onClick = onSetBudget).padding(16.dp), verticalAlignment = Alignment.Top) {
        CategoryIcon(CatIcons.of(c.icon), c.color)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = C.ink)) { append(Money.plain(row.spent)) }
                        row.budget?.let { withStyle(SpanStyle(color = C.muted)) { append(" / ${Money.plain(it)}") } }
                    },
                    fontSize = 16.sp,
                )
            }
            val used = row.used
            if (used == null) {
                Text("No budget yet · Set one", fontSize = 14.sp, color = C.brand, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
            } else {
                val warn = used >= 0.9f
                val barColor = if (used > 1f) C.loss else if (warn) Color(0xFFC2410C) else Tints.of(c.color).fg
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(C.chip)) {
                    Box(Modifier.fillMaxWidth(used.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape).background(barColor))
                }
                val left = row.left ?: 0
                val text = when {
                    left < 0 -> "Over by ${Money.plain(-left)}"
                    warn -> "${Math.round(used * 100)}% used · only ${Money.plain(left)} left"
                    else -> "${Money.plain(left)} left"
                }
                Text(
                    text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp),
                    color = if (warn) C.loss else C.muted, fontWeight = if (warn) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}
