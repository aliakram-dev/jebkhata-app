package com.jebkhata.app.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import com.jebkhata.app.domain.Live
import com.jebkhata.app.domain.StatementBuilder
import com.jebkhata.app.share.Sharer
import com.jebkhata.app.ui.EntryMode
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.Avatar
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.CatIcons
import com.jebkhata.app.ui.components.CategoryDialog
import com.jebkhata.app.ui.components.CategoryIcon
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.DatePickDialog
import com.jebkhata.app.ui.components.PersonDialog
import com.jebkhata.app.ui.components.PickDialog
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.Segmented
import com.jebkhata.app.ui.components.TileShape
import com.jebkhata.app.ui.components.ValueRow
import com.jebkhata.app.ui.theme.C
import java.time.LocalDate

/**
 * Add entry screen (design page 2). Also used to edit an entry: pass txnId or udhaarId.
 * The Udhaar tab records "I gave (Diye)" or "I got (Liye)" with a person.
 */
@Composable
fun AddEntryScreen(args: Screen.AddEntry) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val data by repo.data.collectAsState()
    val today = LocalDate.now()

    val editTxn = remember { data.txns.firstOrNull { it.id == args.txnId } }
    val editUdhaar = remember { data.udhaar.firstOrNull { it.id == args.udhaarId } }
    val isEdit = editTxn != null || editUdhaar != null
    // A Lost udhaar expense comes from a write off. Changing it here would break the balance.
    val fromWriteOff = editTxn?.linkedUdhaarId != null

    var mode by rememberSaveable {
        mutableStateOf(
            when {
                editUdhaar != null -> EntryMode.UDHAAR
                editTxn != null -> if (editTxn.type == TxnType.INCOME) EntryMode.INCOME else EntryMode.EXPENSE
                else -> args.mode
            }
        )
    }
    var amountText by rememberSaveable { mutableStateOf((editTxn?.amount ?: editUdhaar?.amount)?.toString() ?: "") }
    var expenseCat by rememberSaveable { mutableLongStateOf(editTxn?.takeIf { it.type == TxnType.EXPENSE }?.categoryId ?: 0L) }
    var incomeCat by rememberSaveable { mutableLongStateOf(editTxn?.takeIf { it.type == TxnType.INCOME }?.categoryId ?: 0L) }
    var accountId by rememberSaveable { mutableLongStateOf(editTxn?.accountId ?: editUdhaar?.accountId ?: data.accounts.firstOrNull()?.id ?: 0L) }
    var dateDay by rememberSaveable { mutableLongStateOf((editTxn?.date ?: editUdhaar?.date ?: today).toEpochDay()) }
    var note by rememberSaveable { mutableStateOf(editTxn?.note ?: editUdhaar?.reason ?: "") }
    var personId by rememberSaveable { mutableLongStateOf(editUdhaar?.personId ?: args.personId) }
    var kind by rememberSaveable { mutableStateOf(editUdhaar?.kind ?: args.kind) }

    var showAccounts by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var showNewCat by remember { mutableStateOf(false) }
    var showNewPerson by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val amount = Money.parse(amountText)
    val date = LocalDate.ofEpochDay(dateDay)
    val catType = if (mode == EntryMode.INCOME) TxnType.INCOME else TxnType.EXPENSE
    val categories = data.categories.filter { it.type == catType && !it.isSystem }
    val selectedCat = if (mode == EntryMode.INCOME) incomeCat else expenseCat
    val person = data.person(personId)
    val currentNet = remember(data, personId) { Ledger.net(data.entriesOf(personId).filter { it.id != editUdhaar?.id }) }

    val canSave = !fromWriteOff && amount != null && amount > 0 && when (mode) {
        EntryMode.UDHAAR -> person != null
        else -> categories.any { it.id == selectedCat }
    }

    fun save(tellOnWhatsApp: Boolean = false) {
        val a = amount ?: return
        val acct = accountId.takeIf { id -> data.accounts.any { it.id == id } }
        if (mode == EntryMode.UDHAAR) {
            repo.saveUdhaar(
                UdhaarEntry(editUdhaar?.id ?: 0, personId, kind, a, note.trim(), acct, date, editUdhaar?.createdAt ?: 0)
            )
        } else {
            repo.saveTxn(
                Txn(editTxn?.id ?: 0, catType, a, selectedCat, acct, note.trim(), date, editTxn?.createdAt ?: 0)
            )
        }
        if (tellOnWhatsApp && person != null) {
            val net = currentNet + if (kind == UdhaarKind.GAVE) a else -a
            Sharer.sendMessage(
                context, StatementBuilder.whatsAppNumber(person.phone),
                Live.entryText(person.name, kind, a, note, date, net, repo.prefs.userName),
            )
        }
        nav.back()
    }

    Column(Modifier.fillMaxSize()) {
        BackHeader(if (isEdit) "Edit entry" else "Add entry", onBack = { nav.back() }) {
            if (isEdit) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete", tint = C.loss) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            if (fromWriteOff) {
                AppCard(padding = PaddingValues(16.dp)) {
                    Text(
                        "This expense came from writing off udhaar. To undo it, delete it here or delete the write off on the person's page.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            // Editing keeps the kind of entry. Income and expense can still swap with each other.
            if (editUdhaar == null && !fromWriteOff) {
                val options = if (editTxn != null) listOf("Expense", "Income") else listOf("Expense", "Income", "Udhaar")
                Segmented(options, selected = mode.ordinal, onSelect = { mode = EntryMode.entries[it] })
            }

            AmountInput(
                label = when (mode) {
                    EntryMode.EXPENSE -> "You spent"
                    EntryMode.INCOME -> "You received"
                    EntryMode.UDHAAR -> if (kind == UdhaarKind.GAVE) "You gave" else "You got"
                },
                text = amountText,
                onText = { amountText = it.filter { c -> c.isDigit() || c == '+' || c == '-' || c == ',' } },
                autoFocus = !isEdit,
            )

            when (mode) {
                EntryMode.UDHAAR -> UdhaarPart(
                    people = data.people.sortedBy { it.name.lowercase() },
                    personId = personId,
                    lockedPerson = editUdhaar != null || args.personId != 0L,
                    onPerson = { personId = it },
                    onNewPerson = { showNewPerson = true },
                    kind = kind,
                    onKind = { kind = it },
                    personName = person?.name,
                    currentNet = currentNet,
                )
                else -> CategoryGrid(
                    categories = categories,
                    selected = selectedCat,
                    onSelect = { if (mode == EntryMode.INCOME) incomeCat = it else expenseCat = it },
                    onNew = { showNewCat = true },
                )
            }

            Spacer(Modifier.height(16.dp))
            AppCard {
                ValueRow("Account", data.account(accountId)?.name ?: "None", onClick = { showAccounts = true })
                RowDivider()
                ValueRow("Date", Dates.pickerLabel(date, today), onClick = { showDate = true })
                RowDivider()
                NoteRow(if (mode == EntryMode.UDHAAR) "Reason" else "Note", note) { note = it }
            }
            Spacer(Modifier.height(24.dp))
        }
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PrimaryButton("Save", onClick = { save() }, enabled = canSave)
            if (mode == EntryMode.UDHAAR && person?.khataLive == true && !isEdit) {
                TextButton(onClick = { save(tellOnWhatsApp = true) }, enabled = canSave) { Text("Save and tell ${person.name} on WhatsApp") }
            }
        }
    }

    if (showAccounts) {
        PickDialog("Account", data.accounts, data.account(accountId), { it.name }, { accountId = it.id }, { showAccounts = false })
    }
    if (showDate) {
        DatePickDialog(date, onPick = { dateDay = it.toEpochDay() }, onDismiss = { showDate = false })
    }
    if (showNewCat) {
        CategoryDialog(
            initial = null, type = catType,
            onSave = { c -> repo.saveCategory(c) { id -> if (c.type == TxnType.INCOME) incomeCat = id else expenseCat = id } },
            onDelete = null, onDismiss = { showNewCat = false },
        )
    }
    if (showNewPerson) {
        PersonDialog(null, onSave = { p -> repo.savePerson(p) { id -> personId = id } }, onDismiss = { showNewPerson = false })
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this entry?",
            text = if (fromWriteOff) "The write off will be undone and the friend will owe this money again." else "This can't be undone.",
            confirm = "Delete", danger = true,
            onConfirm = {
                editTxn?.let { repo.deleteTxn(it) }
                editUdhaar?.let { repo.deleteUdhaar(it.id) }
                nav.back()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun AmountInput(label: String, text: String, onText: (String) -> Unit, autoFocus: Boolean) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) runCatching { focus.requestFocus() } }
    val parsed = Money.parse(text)
    Column(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = C.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Rs ", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = C.ink)
            BasicTextField(
                value = text,
                onValueChange = onText,
                singleLine = true,
                textStyle = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold, color = C.ink),
                cursorBrush = SolidColor(C.brand),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.widthIn(min = 40.dp, max = 260.dp).focusRequester(focus),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) Text("0", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = C.faint)
                        inner()
                    }
                },
            )
        }
        if (text.isNotEmpty() && Money.isExpression(text)) {
            Text(if (parsed != null) "= ${Money.rs(parsed)}" else "Check the sum", color = if (parsed != null) C.muted else C.loss)
        }
    }
}

@Composable
private fun CategoryGrid(categories: List<Category>, selected: Long, onSelect: (Long) -> Unit, onNew: () -> Unit) {
    AppCard(padding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp)) {
        Text("CATEGORY", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
        val tiles: List<Category?> = categories + listOf(null)
        tiles.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { c ->
                    val on = c != null && c.id == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(TileShape)
                            .clickable { if (c == null) onNew() else onSelect(c.id) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (c == null) CategoryIcon(Icons.Filled.Add, "green", size = 54.dp)
                        else CategoryIcon(CatIcons.of(c.icon), c.color, size = 54.dp, selected = on)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            c?.name ?: "New", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = C.ink, textAlign = TextAlign.Center,
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun UdhaarPart(
    people: List<com.jebkhata.app.domain.Person>,
    personId: Long,
    lockedPerson: Boolean,
    onPerson: (Long) -> Unit,
    onNewPerson: () -> Unit,
    kind: UdhaarKind,
    onKind: (UdhaarKind) -> Unit,
    personName: String?,
    currentNet: Long,
) {
    Segmented(
        listOf("I gave · Diye", "I got · Liye"),
        selected = if (kind == UdhaarKind.GAVE) 0 else 1,
        onSelect = { onKind(if (it == 0) UdhaarKind.GAVE else UdhaarKind.GOT) },
    )
    Spacer(Modifier.height(16.dp))
    AppCard(padding = PaddingValues(vertical = 14.dp)) {
        Text("WHO", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 18.dp, bottom = 8.dp))
        if (lockedPerson) {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(personName ?: "?")
                Spacer(Modifier.width(12.dp))
                Text(personName ?: "", fontSize = 17.sp, fontWeight = FontWeight.Medium)
            }
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    PersonChip("New", selected = false, isNew = true, onClick = onNewPerson)
                }
                items(people, key = { it.id }) { p ->
                    PersonChip(p.name, selected = p.id == personId, onClick = { onPerson(p.id) })
                }
            }
        }
        if (personName != null) {
            val text = when {
                currentNet > 0 -> "$personName owes you ${Money.rs(currentNet)} now."
                currentNet < 0 -> "You owe $personName ${Money.rs(-currentNet)} now."
                else -> "Nothing open with $personName now."
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp))
        }
    }
    Text(
        "Udhaar is not spending. Giving lowers your spendable money until it comes back.",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
    )
}

@Composable
private fun PersonChip(name: String, selected: Boolean, onClick: () -> Unit, isNew: Boolean = false) {
    Column(
        Modifier.clip(TileShape).clickable(onClick = onClick).padding(6.dp).width(64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isNew) CategoryIcon(Icons.Filled.Add, "green", size = 48.dp)
        else Avatar(name, bg = if (selected) C.brand else C.chip, fg = if (selected) androidx.compose.ui.graphics.Color.White else C.ink, size = 48.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = C.ink,
        )
    }
}

@Composable
private fun NoteRow(label: String, value: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 16.sp, color = C.muted)
        Spacer(Modifier.width(16.dp))
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(120)) },
            singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp, color = C.ink, textAlign = TextAlign.End),
            cursorBrush = SolidColor(C.brand),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) Text("Add a ${label.lowercase()}", fontSize = 16.sp, color = C.faint)
                    inner()
                }
            },
        )
    }
}
