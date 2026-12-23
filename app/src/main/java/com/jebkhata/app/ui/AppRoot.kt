package com.jebkhata.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.data.Repository
import com.jebkhata.app.ui.screens.AccountScreen
import com.jebkhata.app.ui.screens.AccountsScreen
import com.jebkhata.app.ui.screens.AddEntryScreen
import com.jebkhata.app.ui.screens.AlertsScreen
import com.jebkhata.app.ui.screens.AuthScreen
import com.jebkhata.app.ui.screens.BudgetsScreen
import com.jebkhata.app.ui.screens.CategoriesScreen
import com.jebkhata.app.ui.screens.HomeScreen
import com.jebkhata.app.ui.screens.JoinScreen
import com.jebkhata.app.ui.screens.LinkingScreen
import com.jebkhata.app.ui.screens.LockScreen
import com.jebkhata.app.ui.screens.MoreScreen
import com.jebkhata.app.ui.screens.ProfileSetupScreen
import com.jebkhata.app.ui.screens.PersonScreen
import com.jebkhata.app.ui.screens.SearchScreen
import com.jebkhata.app.ui.screens.StatementScreen
import com.jebkhata.app.ui.screens.StatsScreen
import com.jebkhata.app.ui.screens.UdhaarScreen
import com.jebkhata.app.ui.theme.C
import com.jebkhata.app.ui.theme.JebKhataTheme
import kotlinx.coroutines.delay

@Composable
fun AppRoot(
    repo: Repository,
    locked: Boolean,
    onUnlocked: () -> Unit,
    /** True when a phone notification was tapped: open the alert list. */
    showAlerts: Boolean = false,
    onAlertsShown: () -> Unit = {},
) {
    JebKhataTheme {
        val nav = remember { Navigator() }
        val loaded by repo.loaded.collectAsState()
        val setupDone by repo.setupDone.collectAsState()
        val owner by repo.owner.collectAsState()
        val cloud = repo.cloud
        val user = cloud?.user?.collectAsState()?.value
        // Signed out: start again from Home next time, with nothing left open.
        LaunchedEffect(user == null) { if (user == null) nav.reset() }
        CompositionLocalProvider(LocalRepo provides repo, LocalNav provides nav) {
            Box(Modifier.fillMaxSize().background(C.bg)) {
                when {
                    !loaded -> Unit
                    // With accounts on: sign up or log in first, then the account is linked, then the profile.
                    cloud != null && user == null -> AuthScreen(cloud)
                    cloud != null && user != null && user.uid != owner -> LinkingScreen()
                    !setupDone -> ProfileSetupScreen()
                    locked -> LockScreen(onUnlocked = onUnlocked)
                    else -> {
                        BackHandler(enabled = nav.canGoBack) { nav.back() }
                        // An invite link waits until the user is signed in, set up and past the PIN.
                        val invite by repo.pendingInvite.collectAsState()
                        LaunchedEffect(invite) {
                            invite?.let {
                                nav.go(Screen.Join(it))
                                repo.setPendingInvite(null)
                            }
                        }
                        LaunchedEffect(showAlerts) {
                            if (showAlerts) {
                                if (nav.current != Screen.Alerts) nav.go(Screen.Alerts)
                                onAlertsShown()
                            }
                        }
                        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                            AnimatedContent(
                                targetState = nav.current,
                                transitionSpec = {
                                    // Opening a screen slides it in from the right; going back slides the other way.
                                    val dir = if (nav.forward) 1 else -1
                                    (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { w -> dir * w / 5 } + fadeIn(tween(220)))
                                        .togetherWith(slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { w -> -dir * w / 10 } + fadeOut(tween(160)))
                                },
                                label = "screens",
                            ) { s ->
                                when (s) {
                                    Screen.Main -> MainTabs(nav)
                                    is Screen.AddEntry -> AddEntryScreen(s)
                                    is Screen.PersonPage -> PersonScreen(s.personId)
                                    is Screen.Statement -> StatementScreen(s.personId)
                                    Screen.Search -> SearchScreen()
                                    Screen.Categories -> CategoriesScreen()
                                    Screen.Accounts -> AccountsScreen()
                                    Screen.Account -> AccountScreen(onBack = { nav.back() })
                                    Screen.Alerts -> AlertsScreen()
                                    is Screen.Join -> JoinScreen(s.code)
                                }
                            }
                        }
                    }
                }
                ErrorBar(repo, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** Shows a short message when a save fails, then hides it. */
@Composable
private fun ErrorBar(repo: Repository, modifier: Modifier) {
    val error by repo.error.collectAsState()
    val msg = error ?: return
    LaunchedEffect(msg) {
        delay(3500)
        repo.clearError()
    }
    Snackbar(modifier.navigationBarsPadding().padding(16.dp)) { Text(msg, color = Color.White) }
}

@Composable
private fun MainTabs(nav: Navigator) {
    Column(Modifier.fillMaxSize()) {
        Crossfade(nav.tab, Modifier.weight(1f).fillMaxWidth(), animationSpec = tween(180), label = "tabs") { tab ->
            when (tab) {
                Tab.HOME -> HomeScreen()
                Tab.UDHAAR -> UdhaarScreen()
                Tab.STATS -> StatsScreen()
                Tab.BUDGETS -> BudgetsScreen()
                Tab.MORE -> MoreScreen()
            }
        }
        BottomBar(nav.tab) { nav.tab = it }
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Surface(color = C.card) {
        Column {
            HorizontalDivider(color = C.line)
            Row(Modifier.fillMaxWidth().height(68.dp)) {
                Tab.entries.forEach { tab ->
                    val on = tab == selected
                    val icon = when (tab) {
                        Tab.HOME -> if (on) Icons.Filled.Home else Icons.Outlined.Home
                        Tab.UDHAAR -> if (on) Icons.Filled.People else Icons.Outlined.PeopleOutline
                        Tab.STATS -> if (on) Icons.Filled.PieChart else Icons.Outlined.PieChart
                        Tab.BUDGETS -> if (on) Icons.Filled.AccountBalanceWallet else Icons.Outlined.AccountBalanceWallet
                        Tab.MORE -> if (on) Icons.Filled.MoreHoriz else Icons.Outlined.MoreHoriz
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .selectable(selected = on, role = Role.Tab, onClick = { onSelect(tab) })
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (on) C.brandSoft else Color.Transparent)
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            Icon(icon, contentDescription = null, tint = if (on) C.brand else C.muted, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tab.label, fontSize = 13.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) C.brand else C.muted,
                        )
                    }
                }
            }
        }
    }
}
