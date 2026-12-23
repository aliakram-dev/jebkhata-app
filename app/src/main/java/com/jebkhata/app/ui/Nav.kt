package com.jebkhata.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.jebkhata.app.data.Repository
import com.jebkhata.app.domain.UdhaarKind
import java.time.YearMonth

enum class Tab(val label: String) { HOME("Home"), UDHAAR("Udhaar"), STATS("Stats"), BUDGETS("Budgets"), MORE("More") }

enum class EntryMode { EXPENSE, INCOME, UDHAAR }

/** Every screen that can sit on top of the main tabs. */
sealed interface Screen {
    data object Main : Screen
    data class AddEntry(
        val mode: EntryMode = EntryMode.EXPENSE,
        val txnId: Long = 0,
        val udhaarId: Long = 0,
        val personId: Long = 0,
        val kind: UdhaarKind = UdhaarKind.GAVE,
    ) : Screen
    data class PersonPage(val personId: Long) : Screen
    data class Statement(val personId: Long) : Screen
    data object Search : Screen
    data object Categories : Screen
    data object Accounts : Screen
    data object Account : Screen
    data object Alerts : Screen
    data class Join(val code: String = "") : Screen
}

/**
 * A tiny navigator: a back stack of screens plus the selected bottom tab.
 * Simple on purpose, so it is easy to read and has no extra library.
 */
class Navigator {
    val stack = mutableStateListOf<Screen>(Screen.Main)
    var tab by mutableStateOf(Tab.HOME)
    /** Month shown on Home and Stats, shared so switching tabs keeps it. */
    var month by mutableStateOf(YearMonth.now())
    /** True when the last move opened a screen, false when it went back. Sets the slide direction. */
    var forward by mutableStateOf(true)
        private set

    val current: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1 || tab != Tab.HOME

    fun go(screen: Screen) {
        forward = true
        stack.add(screen)
    }

    fun back() {
        forward = false
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else tab = Tab.HOME
    }

    /** Back to Home with nothing open, like a fresh start. Used after signing out. */
    fun reset() {
        forward = false
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        tab = Tab.HOME
    }

    /** Goes back to the tabs and opens [tab]. */
    fun openTab(tab: Tab) {
        forward = false
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        this.tab = tab
    }
}

val LocalRepo = staticCompositionLocalOf<Repository> { error("Repository not provided") }
val LocalNav = staticCompositionLocalOf<Navigator> { error("Navigator not provided") }
