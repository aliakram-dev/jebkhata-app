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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.Flow
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.PersonSummary
import com.jebkhata.app.ui.EntryMode
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AddFab
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.Avatar
import com.jebkhata.app.ui.components.FilterChipPill
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.StatBox
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate

/** Udhaar tab (design page 3): who owes whom, oldest unpaid on top. */
@Composable
fun UdhaarScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    val today = LocalDate.now()
    val people = remember(data) { Ledger.peopleSummaries(data, today) }
    val owedToMe = Ledger.withFriends(people)
    val iOwe = Ledger.youOwe(people)
    var filter by rememberSaveable { mutableIntStateOf(0) }

    val open = people.filter { it.net != 0L }.filter {
        when (filter) {
            1 -> it.net > 0
            2 -> it.net < 0
            3 -> it.dueDate != null && (it.overdue || Dates.isThisWeek(it.dueDate, today))
            else -> true
        }
    }
    val settled = if (filter == 0) people.filter { it.net == 0L } else emptyList()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Udhaar", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    if (repo.cloud != null) TextButton(onClick = { nav.go(Screen.Join()) }) { Text("Join") }
                    AlertsBell()
                    IconButton(onClick = { nav.go(Screen.Search) }) { Icon(Icons.Outlined.Search, "Search") }
                }
            }
            item {
                AppCard(padding = PaddingValues(20.dp)) {
                    val net = owedToMe - iOwe
                    Text("Net udhaar", style = MaterialTheme.typography.bodyLarge, color = C.muted)
                    Text(
                        Money.signedRs(net), fontSize = 36.sp, fontWeight = FontWeight.Bold,
                        color = when { net > 0 -> C.gain; net < 0 -> C.loss; else -> C.ink },
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatBox("They owe you", Money.plain(owedToMe), C.gainBg, C.gain, Modifier.weight(1f))
                        StatBox("You owe", Money.plain(iOwe), C.lossBg, C.loss, Modifier.weight(1f))
                    }
                }
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    val labels = listOf("All", "They owe", "I owe", "Due this week")
                    items(labels.size) { i -> FilterChipPill(labels[i], filter == i) { filter = i } }
                }
            }
            if (people.isEmpty()) {
                item {
                    Text(
                        "No udhaar yet. When you lend money to a friend or borrow from one, add it here. " +
                            "It won't count as spending.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 16.dp),
                    )
                }
            }
            if (open.isNotEmpty()) {
                item { SectionLabel("OPEN", Modifier) }
                item { PeopleCard(open, data, today) }
            } else if (people.isNotEmpty() && filter != 0) {
                item {
                    Text("Nobody here.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(6.dp))
                }
            }
            if (settled.isNotEmpty()) {
                item { SectionLabel("SETTLED") }
                item { PeopleCard(settled, data, today) }
            }
            if (people.isNotEmpty()) {
                item {
                    Text(
                        "Oldest unpaid comes first, so forgotten udhaar stays on top.",
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 20.dp),
                    )
                }
            }
        }
        AddFab(
            "Add udhaar",
            onClick = { nav.go(Screen.AddEntry(EntryMode.UDHAAR)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@Composable
private fun PeopleCard(list: List<PersonSummary>, data: AppData, today: LocalDate) {
    AppCard {
        list.forEachIndexed { i, p ->
            if (i > 0) RowDivider(start = 76.dp)
            PersonRow(p, data, today)
        }
    }
}

@Composable
internal fun PersonRow(p: PersonSummary, data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val (avBg, avFg) = when {
        p.net > 0 -> C.gainBg to C.gain
        p.net < 0 -> C.lossBg to C.loss
        else -> C.chip to C.muted
    }
    val subtitle: String
    val subColor = if (p.overdue) C.loss else C.muted
    if (p.net != 0L) {
        val whenPart = when {
            p.overdue && p.dueDate != null -> "Overdue since ${Dates.short(p.dueDate)}"
            else -> whenText(p, today).replaceFirstChar { it.uppercase() }
        }
        subtitle = listOf(whenPart, p.latestReason).filter { it.isNotBlank() }.joinToString(" · ")
    } else {
        val last = Ledger.entryViews(data.entriesOf(p.person.id)).lastOrNull()
        subtitle = when {
            last == null -> "No entries yet"
            last.flow == Flow.GET_BACK -> "Paid back ${Dates.short(last.entry.date)}"
            last.flow == Flow.PAY_BACK -> "You paid back ${Dates.short(last.entry.date)}"
            last.flow == Flow.WRITE_OFF -> "Written off ${Dates.short(last.entry.date)}"
            else -> "Settled ${Dates.short(last.entry.date)}"
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable { nav.go(Screen.PersonPage(p.person.id)) }
            .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(p.person.name, bg = avBg, fg = avFg)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    p.person.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = C.ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (p.person.khataLive) LiveBadge(Modifier.padding(start = 8.dp))
            }
            Text(subtitle, fontSize = 14.sp, color = subColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (p.net != 0L) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    Money.plain(kotlin.math.abs(p.net)), fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    color = if (p.net > 0) C.gain else C.loss,
                )
                Text(if (p.net > 0) "Owes you" else "You owe", fontSize = 13.sp, color = C.muted)
            }
        } else {
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(C.chip).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text("Settled", fontSize = 13.sp, color = C.muted, fontWeight = FontWeight.Medium)
            }
        }
    }
}
