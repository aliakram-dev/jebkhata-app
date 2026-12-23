package com.jebkhata.app.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.Flow
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.PersonSummary
import com.jebkhata.app.domain.SpendableSummary
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.ui.EntryMode
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AddFab
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.CatIcons
import com.jebkhata.app.ui.components.CategoryIcon
import com.jebkhata.app.ui.components.EmptyNote
import com.jebkhata.app.ui.components.MonthSwitcher
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.StatBox
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun HomeScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    val month = nav.month
    val today = LocalDate.now()
    val summary = remember(data, month) { Ledger.spendable(data, month) }
    val feed = remember(data, month) { Ledger.feed(data, month) }
    val nudge = remember(data) { Ledger.reminder(Ledger.peopleSummaries(data, today)) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp)) {
            item {
                MonthSwitcher(month, onChange = { nav.month = it }) {
                    AlertsBell()
                    IconButton(onClick = { nav.go(Screen.Search) }) { Icon(Icons.Filled.Search, "Search", tint = C.ink) }
                }
            }
            item { SpendableCard(summary, month, YearMonth.from(today)) }
            if (nudge != null && month == YearMonth.from(today)) {
                item {
                    Spacer(Modifier.height(14.dp))
                    ReminderBanner(nudge, today) { nav.go(Screen.PersonPage(nudge.person.id)) }
                }
            }
            if (feed.isEmpty()) {
                item {
                    Spacer(Modifier.height(18.dp))
                    AppCard { EmptyNote("No entries in ${Dates.month(month)} yet. Tap Add to log your first one.") }
                }
            }
            feed.forEach { day ->
                item(key = "h${day.date}") {
                    SectionLabel(Dates.dayHeader(day.date, today), trailing = if (day.total != 0L) Money.signed(day.total) else null)
                }
                item(key = "d${day.date}") {
                    AppCard {
                        day.items.forEachIndexed { i, item ->
                            if (i > 0) RowDivider(start = 76.dp)
                            FeedRow(item, data)
                        }
                    }
                }
            }
        }
        AddFab("Add", onClick = { nav.go(Screen.AddEntry(EntryMode.EXPENSE)) }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
}

@Composable
private fun SpendableCard(s: SpendableSummary, month: YearMonth, thisMonth: YearMonth) {
    val title = when {
        month == thisMonth -> "Spendable this month"
        month.isBefore(thisMonth) -> "Spendable at end of ${Dates.monthShort(month)}"
        else -> "Spendable by end of ${Dates.monthShort(month)}"
    }
    AppCard(padding = PaddingValues(20.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = C.muted)
        Text(
            Money.rs(s.spendable),
            style = MaterialTheme.typography.displayLarge,
            color = if (s.spendable < 0) C.loss else C.ink,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatBox("With friends", Money.rs(s.withFriends), C.lentBg, C.lent, Modifier.weight(1f))
            StatBox("Spent", Money.rs(s.spent), C.spentBg, C.ink, Modifier.weight(1f), labelColor = C.muted)
        }
        Spacer(Modifier.height(14.dp))
        Text(breakdown(s), style = MaterialTheme.typography.bodyMedium)
    }
}

/** "10,000 income − 1,500 spent − 2,000 lent + 500 borrowed", so the number is never a mystery. */
private fun breakdown(s: SpendableSummary): String {
    // Each term is a signed amount and a word. The first term is written without a leading "+".
    val terms = buildList {
        if (s.carried != 0L) add(s.carried to "from before")
        add(s.income to "income")
        add(-s.spent to "spent")
        if (s.withFriends > 0) add(-s.withFriends to "lent")
        if (s.youOwe > 0) add(s.youOwe to "borrowed")
    }
    return terms.mapIndexed { i, (value, word) ->
        val abs = Money.plain(kotlin.math.abs(value))
        when {
            i == 0 && value < 0 -> "\u2212$abs $word"
            i == 0 -> "$abs $word"
            value < 0 -> "\u2212 $abs $word"
            else -> "+ $abs $word"
        }
    }.joinToString(" ")
}

@Composable
private fun ReminderBanner(p: PersonSummary, today: LocalDate, onClick: () -> Unit) {
    val text: AnnotatedString = buildAnnotatedString {
        val amount = Money.rs(kotlin.math.abs(p.net))
        if (p.net > 0) {
            append("${p.person.name} has ")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(amount) }
            append(" of yours")
        } else {
            append("You owe ${p.person.name} ")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(amount) }
        }
        append(" · ")
        append(whenText(p, today))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(C.warnBg)
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(C.warnDot))
        Spacer(Modifier.width(12.dp))
        Text(text, color = C.warnText, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = C.warnText)
    }
}

/** "due Dec 25", "overdue since Dec 15" or "since Dec 2". */
internal fun whenText(p: PersonSummary, today: LocalDate): String = when {
    p.dueDate != null && p.overdue -> "overdue since ${Dates.short(p.dueDate)}"
    p.dueDate != null -> if (p.dueDate == today) "due today" else "due ${Dates.short(p.dueDate)}"
    p.openSince != null -> "since ${Dates.short(p.openSince)}"
    else -> ""
}

@Composable
private fun FeedRow(item: Ledger.FeedItem, data: AppData) {
    val nav = LocalNav.current
    when (item) {
        is Ledger.FeedItem.TxnItem -> {
            val t = item.txn
            val cat = data.category(t.categoryId)
            val title = t.note.ifBlank { cat?.name ?: "Entry" }
            val sub = listOfNotNull(cat?.name, data.account(t.accountId)?.name).joinToString(" · ")
            val amount = if (t.type == TxnType.INCOME) Money.signed(t.amount) else Money.signed(-t.amount)
            EntryRow(
                icon = { CategoryIcon(CatIcons.of(cat?.icon ?: "other"), cat?.color ?: "gray") },
                title = title, subtitle = sub, amount = amount,
                amountColor = if (t.type == TxnType.INCOME) C.gain else C.ink,
                onClick = {
                    nav.go(Screen.AddEntry(if (t.type == TxnType.INCOME) EntryMode.INCOME else EntryMode.EXPENSE, txnId = t.id))
                },
            )
        }
        is Ledger.FeedItem.UdhaarItem -> {
            val v = item.view
            val name = item.person.name
            val title = when (v.flow) {
                Flow.LEND -> "Lent to $name"
                Flow.GET_BACK -> "Got back from $name"
                Flow.BORROW -> "Borrowed from $name"
                Flow.PAY_BACK -> "Paid back $name"
                Flow.WRITE_OFF -> "Let go of $name's udhaar"
            }
            val outgoing = v.flow == Flow.LEND || v.flow == Flow.PAY_BACK
            val sub = listOfNotNull(data.account(v.entry.accountId)?.name, "not spending").joinToString(" · ")
            EntryRow(
                icon = { CategoryIcon(CatIcons.udhaar, if (outgoing) "orange" else "green") },
                title = title, subtitle = sub, amount = Money.plain(v.entry.amount),
                amountColor = if (outgoing) C.lent else C.gain,
                onClick = { nav.go(Screen.PersonPage(item.person.id)) },
            )
        }
    }
}

@Composable
internal fun EntryRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    amount: String,
    amountColor: Color,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = C.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(amount, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = amountColor)
    }
}
