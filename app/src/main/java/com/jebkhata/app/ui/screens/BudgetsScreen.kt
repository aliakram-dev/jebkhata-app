package com.jebkhata.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BudgetDialog
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.StatBox
import com.jebkhata.app.ui.theme.C
import java.time.YearMonth

/**
 * Budgets tab. The design shows budgets only inside Stats, so this tab is a plain list:
 * a monthly limit per category, set by tapping it. Budgets repeat every month.
 */
@Composable
fun BudgetsScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    val month = YearMonth.now()
    val stats = remember(data) { Ledger.monthStats(data, month) }
    var budgetFor by remember { mutableStateOf<Category?>(null) }

    val spentByCat = stats.byCategory.associate { it.category.id to it.spent }
    val rows = data.categories
        .filter { it.type == TxnType.EXPENSE && !it.isSystem }
        .sortedBy { it.sortOrder }
        .map { Ledger.CategorySpend(it, spentByCat[it.id] ?: 0, it.budget) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text("Budgets", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 6.dp, top = 20.dp, bottom = 12.dp))
        AppCard(padding = PaddingValues(16.dp)) {
            Text("${Dates.month(month)} so far", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox("Monthly budget", Money.rs(stats.budgetTotal), C.spentBg, C.ink, Modifier.weight(1f), labelColor = C.muted)
                val left = stats.leftToSpend
                StatBox(
                    if (left >= 0) "Left to spend" else "Over budget",
                    Money.rs(kotlin.math.abs(left)),
                    if (left >= 0) C.gainBg else C.lossBg,
                    if (left >= 0) C.gain else C.loss,
                    Modifier.weight(1f),
                )
            }
        }
        SectionLabel("TAP A CATEGORY TO SET ITS LIMIT")
        AppCard {
            rows.forEachIndexed { i, row ->
                if (i > 0) RowDivider()
                CategoryBudgetRow(row, onSetBudget = { budgetFor = row.category })
            }
        }
        TextButton(onClick = { nav.go(Screen.Categories) }, modifier = Modifier.padding(top = 6.dp)) {
            Text("Add or edit categories", color = C.brand)
        }
        Text(
            "Budgets are only a guide. Udhaar never counts against them.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(24.dp))
    }

    budgetFor?.let { c ->
        BudgetDialog(c, onSave = { repo.setBudget(c, it) }, onDismiss = { budgetFor = null })
    }
}
