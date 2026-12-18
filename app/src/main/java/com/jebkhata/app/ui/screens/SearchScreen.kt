package com.jebkhata.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.ui.EntryMode
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.CatIcons
import com.jebkhata.app.ui.components.CategoryIcon
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate

/** Search people, notes, categories and amounts across all months. */
@Composable
fun SearchScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val today = LocalDate.now()
    val query = q.trim().lowercase()
    val digits = query.filter { it.isDigit() }

    val people = if (query.isEmpty()) emptyList() else Ledger.peopleSummaries(data, today).filter {
        it.person.name.lowercase().contains(query) || (digits.length >= 4 && it.person.phone.filter(Char::isDigit).contains(digits))
    }
    val txns = if (query.isEmpty()) emptyList() else data.txns.filter { t ->
        t.note.lowercase().contains(query) ||
            data.category(t.categoryId)?.name?.lowercase()?.contains(query) == true ||
            (digits.isNotEmpty() && digits == query && t.amount.toString() == digits)
    }.sortedWith(compareByDescending<com.jebkhata.app.domain.Txn> { it.date }.thenByDescending { it.createdAt }).take(100)

    Column(Modifier.fillMaxSize()) {
        BackHeader("Search", onBack = { nav.back() })
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Name, note, category or amount") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = C.card, focusedContainerColor = C.card),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
        )
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            if (people.isNotEmpty()) {
                item { SectionLabel("PEOPLE") }
                item { AppCard { people.forEach { PersonRow(it, data, today) } } }
            }
            if (txns.isNotEmpty()) {
                item { SectionLabel("ENTRIES") }
                items(txns, key = { it.id }) { t ->
                    val cat = data.category(t.categoryId)
                    AppCard(Modifier.padding(bottom = 6.dp)) {
                        EntryRow(
                            icon = { CategoryIcon(CatIcons.of(cat?.icon ?: "other"), cat?.color ?: "gray") },
                            title = t.note.ifBlank { cat?.name ?: "Entry" },
                            subtitle = listOfNotNull(Dates.full(t.date), cat?.name).joinToString(" · "),
                            amount = Money.signed(if (t.type == TxnType.INCOME) t.amount else -t.amount),
                            amountColor = if (t.type == TxnType.INCOME) C.gain else C.ink,
                            onClick = {
                                nav.go(Screen.AddEntry(if (t.type == TxnType.INCOME) EntryMode.INCOME else EntryMode.EXPENSE, txnId = t.id))
                            },
                        )
                    }
                }
            }
            if (query.isNotEmpty() && people.isEmpty() && txns.isEmpty()) {
                item {
                    Text("Nothing found for \"${q.trim()}\".", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(6.dp, 20.dp))
                }
            }
        }
    }
}
