package com.jebkhata.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.EntryView
import com.jebkhata.app.domain.Flow
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.PersonSummary
import com.jebkhata.app.domain.StatementBuilder
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import com.jebkhata.app.share.Sharer
import com.jebkhata.app.ui.EntryMode
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.Avatar
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.DatePickDialog
import com.jebkhata.app.ui.components.PersonDialog
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.StatBox
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate
import java.time.YearMonth

/** One friend's udhaar page (design page 4). */
@Composable
fun PersonScreen(personId: Long) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val data by repo.data.collectAsState()
    val today = LocalDate.now()
    val person = data.person(personId)
    if (person == null) {
        // Deleted from this page: just leave.
        Column(Modifier.fillMaxSize()) { BackHeader("", onBack = { nav.back() }) }
        return
    }
    val entries = data.entriesOf(personId)
    val summary = remember(data, personId) { Ledger.personSummary(person, entries, today) }
    val views = remember(data, personId) { Ledger.entryViews(entries) }

    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmWriteOff by remember { mutableStateOf(false) }
    var pickDue by remember { mutableStateOf(false) }
    var theirEntry by remember { mutableStateOf<UdhaarEntry?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackHeader("", onBack = { nav.back() }) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit name or number") }, onClick = { menu = false; editing = true })
                    DropdownMenuItem(text = { Text("Delete ${person.name}", color = C.loss) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 16.dp)) {
                    Avatar(person.name, size = 56.dp, bg = C.brandSoft, fg = C.brand)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(person.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.ink)
                        if (person.phone.isNotBlank()) Text(person.phone, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { SummaryCard(summary, today) }
            item {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBox("You gave", Money.rs(summary.totalGave), C.lentBg, C.lent, Modifier.weight(1f))
                    StatBox("You got", Money.rs(summary.totalGot), C.gainBg, C.gain, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val canRemind = summary.net > 0
                    ActionTile(Icons.Outlined.NotificationsActive, "Remind", Modifier.weight(1f), enabled = canRemind) {
                        val text = StatementBuilder.reminderText(person, summary.net, repo.prefs.userName)
                        Sharer.sendMessage(context, StatementBuilder.whatsAppNumber(person.phone), text)
                    }
                    ActionTile(Icons.Outlined.Description, "Statement", Modifier.weight(1f), enabled = entries.isNotEmpty()) {
                        nav.go(Screen.Statement(personId))
                    }
                    ActionTile(
                        Icons.Outlined.CalendarMonth,
                        summary.dueDate?.let { "Due ${Dates.short(it)}" } ?: "Due date",
                        Modifier.weight(1f), enabled = summary.net != 0L,
                    ) { pickDue = true }
                }
            }
            if (repo.cloud != null) item { LiveCard(person) }
            if (views.isEmpty()) {
                item {
                    Text(
                        "No udhaar with ${person.name} yet. Use the buttons below when you give or get money.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 24.dp),
                    )
                }
            }
            // Newest month first, newest entry first inside it.
            views.asReversed().groupBy { YearMonth.from(it.entry.date) }.forEach { (month, list) ->
                item(key = "m$month") { SectionLabel(Dates.month(month).uppercase()) }
                item(key = "c$month") {
                    AppCard {
                        list.forEachIndexed { i, v ->
                            if (i > 0) RowDivider(start = 40.dp)
                            EntryLine(v, person.name) {
                                if (v.entry.kind == UdhaarKind.WRITE_OFF) {
                                    // The write off is undone by deleting its Lost udhaar expense.
                                    data.txns.firstOrNull { it.linkedUdhaarId == v.entry.id }?.let {
                                        nav.go(Screen.AddEntry(EntryMode.EXPENSE, txnId = it.id))
                                    }
                                } else if (!v.entry.mine) {
                                    theirEntry = v.entry
                                } else {
                                    nav.go(Screen.AddEntry(EntryMode.UDHAAR, udhaarId = v.entry.id))
                                }
                            }
                        }
                    }
                }
            }
            if (summary.net > 0) {
                item {
                    TextButton(onClick = { confirmWriteOff = true }, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Won't come back? Write it off", color = C.muted)
                    }
                }
            }
        }
        // Bottom actions, as in the design: "I gave · Diye" and "I got back · Liye".
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { nav.go(Screen.AddEntry(EntryMode.UDHAAR, personId = personId, kind = UdhaarKind.GAVE)) },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, C.lent),
            ) { Text("I gave · Diye", color = C.lent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            Button(
                onClick = { nav.go(Screen.AddEntry(EntryMode.UDHAAR, personId = personId, kind = UdhaarKind.GOT)) },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.brand),
            ) {
                Text(if (summary.net > 0) "I got back · Liye" else "I got · Liye", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    theirEntry?.let { TheirEntryDialog(it, person.name, onDismiss = { theirEntry = null }) }
    if (editing) {
        PersonDialog(person, onSave = { repo.savePerson(it) }, onDismiss = { editing = false })
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete ${person.name}?",
            text = "All udhaar entries with ${person.name} will be deleted too. This can't be undone." +
                if (person.khataLive) " You'll be disconnected, and ${person.name} keeps their own copy." else "",
            confirm = "Delete", danger = true,
            onConfirm = { nav.back(); repo.deletePerson(personId) },
            onDismiss = { confirmDelete = false },
        )
    }
    if (confirmWriteOff) {
        ConfirmDialog(
            title = "Write off ${Money.rs(summary.net)}?",
            text = "${person.name} won't owe you anything after this. The ${Money.rs(summary.net)} counts as spending under Lost udhaar. Your spendable money stays the same, because the cash already left." +
                if (person.khataLive) " ${person.name} won't see this write off." else "",
            confirm = "Write off",
            onConfirm = { repo.writeOff(person, today) },
            onDismiss = { confirmWriteOff = false },
        )
    }
    if (pickDue) {
        DatePickDialog(
            initial = summary.dueDate ?: today.plusWeeks(1),
            onPick = { repo.setDueDate(person, it) },
            onDismiss = { pickDue = false },
            clearLabel = if (person.dueDate != null) "Remove" else null,
            onClear = { repo.setDueDate(person, null) },
        )
    }
}

@Composable
private fun SummaryCard(s: PersonSummary, today: LocalDate) {
    val name = s.person.name
    val (title, amount, color, bg) = when {
        s.net > 0 -> Quad("$name will give you", Money.rs(s.net), C.lent, C.lentBg)
        s.net < 0 -> Quad("You will give $name", Money.rs(-s.net), C.loss, C.lossBg)
        else -> Quad("All settled with $name", "Rs 0", C.gain, C.gainBg)
    }
    AppCard(padding = PaddingValues(20.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = C.muted)
        Text(amount, fontSize = 36.sp, fontWeight = FontWeight.Bold, color = color)
        val sub = when {
            s.net == 0L && s.writtenOff > 0 -> "You wrote off ${Money.rs(s.writtenOff)}"
            s.net == 0L -> s.lastEntryDate?.let { "Last entry ${Dates.short(it)}" } ?: "No entries yet"
            else -> whenText(s, today).replaceFirstChar { it.uppercase() }
        }
        if (sub.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (s.overdue) C.warnBg else bg).padding(horizontal = 10.dp, vertical = 5.dp)) {
                Text(sub, fontSize = 14.sp, color = if (s.overdue) C.warnText else color, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private data class Quad(val a: String, val b: String, val c: Color, val d: Color)

@Composable
private fun ActionTile(icon: ImageVector, label: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(C.card)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val tint = if (enabled) C.brand else C.faint
        Icon(icon, null, tint = tint)
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 14.sp, color = if (enabled) C.ink else C.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EntryLine(v: EntryView, name: String, onClick: () -> Unit) {
    val e = v.entry
    val title = when (v.flow) {
        Flow.LEND -> "You gave"
        Flow.GET_BACK -> "$name paid back"
        Flow.BORROW -> "$name gave you"
        Flow.PAY_BACK -> "You paid back"
        Flow.WRITE_OFF -> "You wrote it off"
    }
    val outgoing = e.kind == UdhaarKind.GAVE
    val dot = when (v.flow) {
        Flow.LEND, Flow.PAY_BACK -> C.lent
        Flow.WRITE_OFF -> C.faint
        else -> C.gain
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = C.ink)
            val sub = listOf(Dates.short(e.date), e.reason).filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!e.mine) Text("Added by $name", style = MaterialTheme.typography.bodySmall)
            if (e.disputed) {
                Text(
                    if (e.mine) "$name says this is not correct" else "You marked this not correct",
                    fontSize = 13.sp, color = C.loss, fontWeight = FontWeight.Medium,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (outgoing) "+" else "\u2212") + Money.plain(e.amount),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = if (outgoing) C.lent else if (v.flow == Flow.WRITE_OFF) C.muted else C.gain,
            )
            Text(StatementBuilder.balanceLabel(v.balanceAfter), fontSize = 13.sp, color = C.muted)
        }
    }
}
