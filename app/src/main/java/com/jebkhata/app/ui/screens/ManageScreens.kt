package com.jebkhata.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.CatIcons
import com.jebkhata.app.ui.components.CategoryDialog
import com.jebkhata.app.ui.components.CategoryIcon
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.Segmented
import com.jebkhata.app.ui.components.TextInputDialog
import com.jebkhata.app.ui.components.ValueRow

/** Add, rename, recolour or delete categories. A category with entries can't be deleted. */
@Composable
fun CategoriesScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val data by repo.data.collectAsState()
    var income by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    val type = if (income) TxnType.INCOME else TxnType.EXPENSE
    val list = data.categories.filter { it.type == type && !it.isSystem }.sortedBy { it.sortOrder }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Categories", onBack = { nav.back() }) {
            IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add category") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Segmented(listOf("Expense", "Income"), selected = if (income) 1 else 0, onSelect = { income = it == 1 })
            Spacer(Modifier.height(14.dp))
            AppCard {
                list.forEachIndexed { i, c ->
                    if (i > 0) RowDivider(start = 76.dp)
                    EntryRow(
                        icon = { CategoryIcon(CatIcons.of(c.icon), c.color) },
                        title = c.name,
                        subtitle = if (c.type == TxnType.EXPENSE) c.budget?.let { "Budget ${Money.rs(it)} a month" } ?: "No budget" else "",
                        amount = "", amountColor = com.jebkhata.app.ui.theme.C.ink,
                        onClick = { editing = c },
                    )
                }
            }
            Text(
                "Tap a category to change its name, icon or colour.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (adding) {
        CategoryDialog(null, type, onSave = { repo.saveCategory(it) }, onDelete = null, onDismiss = { adding = false })
    }
    editing?.let { c ->
        CategoryDialog(
            c, c.type,
            onSave = { repo.saveCategory(it) },
            onDelete = {
                if (repo.canDeleteCategory(c.id)) repo.deleteCategory(c.id)
                else Toast.makeText(context, "${c.name} has entries, so it can't be deleted. Rename it instead.", Toast.LENGTH_LONG).show()
            },
            onDismiss = { editing = null },
        )
    }
}

/** Where money sits: Cash, Bank, JazzCash, Easypaisa, or any the user adds. */
@Composable
fun AccountsScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Account?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Accounts", onBack = { nav.back() }) {
            IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add account") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            AppCard {
                data.accounts.forEachIndexed { i, a ->
                    if (i > 0) RowDivider()
                    ValueRow(a.name, "", onClick = { editing = a })
                }
            }
            SectionLabel("")
            Text(
                "Accounts only label where money came from or went. Balances are not tracked per account.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }

    if (adding) {
        TextInputDialog("New account", "Name", "", onSave = { repo.saveAccount(Account(0, it)) }, onDismiss = { adding = false })
    }
    editing?.let { a ->
        TextInputDialog(
            "Rename account", "Name", a.name,
            // An empty name means "delete", which is confirmed first.
            onSave = { if (it.isBlank()) deleting = a else repo.saveAccount(a.copy(name = it)) },
            onDismiss = { editing = null },
            helper = if (data.accounts.size > 1) "To delete it, clear the name and save." else null,
            allowEmpty = data.accounts.size > 1,
        )
    }
    deleting?.let { a ->
        ConfirmDialog(
            "Delete ${a.name}?", "Entries stay, they just won't show an account.", "Delete",
            onConfirm = { repo.deleteAccount(a.id) }, onDismiss = { deleting = null }, danger = true,
        )
    }
}
