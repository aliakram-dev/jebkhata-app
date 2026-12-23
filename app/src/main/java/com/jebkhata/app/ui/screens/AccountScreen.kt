package com.jebkhata.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jebkhata.app.data.Repository
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.ValueRow
import com.jebkhata.app.ui.theme.C
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** More > Account: who is signed in, whether the data is saved online, sign out and delete account. */
@Composable
fun AccountScreen(onBack: () -> Unit) {
    val repo = LocalRepo.current
    val scope = rememberCoroutineScope()
    val cloud = repo.cloud

    Column(Modifier.fillMaxSize()) {
        BackHeader("Your account", onBack = onBack)
        if (cloud == null) {
            Text(
                "Accounts aren't set up in this version of the app.",
                style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(22.dp),
            )
            return@Column
        }

        val user by cloud.user.collectAsState()
        val waiting by cloud.waiting.collectAsState()
        val lastSaved by cloud.lastSaved.collectAsState()
        val problem by cloud.problem.collectAsState()
        var busy by remember { mutableStateOf<String?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var confirmSignOut by remember { mutableStateOf(false) }
        var notSaved by remember { mutableStateOf(false) }
        var confirmDelete by remember { mutableStateOf(false) }

        fun signOut(force: Boolean) {
            error = null
            busy = "Signing out…"
            scope.launch {
                val result = repo.signOut(force)
                busy = null
                // When it worked, the app shows the sign-up / log-in screen by itself.
                if (result == Repository.SignOutResult.NotSaved) notSaved = true
            }
        }

        val status = problem ?: when {
            waiting -> "Waiting for internet"
            else -> lastSaved?.let(::savedText) ?: "Saved"
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            busy?.let {
                Row(Modifier.fillMaxWidth().padding(6.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = C.brand)
                    Spacer(Modifier.size(12.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
            error?.let { Text(it, color = C.loss, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(6.dp, 8.dp)) }

            SectionLabel("Signed in")
            AppCard {
                ValueRow("Account", user?.email?.ifBlank { null } ?: "Signed in", onClick = null)
                RowDivider()
                ValueRow("Online copy", status, onClick = null, valueColor = if (problem != null) C.loss else C.ink)
            }
            Text(
                "Every change is saved on this phone first, then copied to your account when you're online. " +
                    "On a new phone, sign in with this account to get everything back.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp),
            )

            SectionLabel("Manage")
            AppCard {
                ValueRow("Sign out", "", onClick = if (busy == null) ({ confirmSignOut = true }) else null)
                RowDivider()
                ValueRow("Delete account", "", onClick = if (busy == null) ({ confirmDelete = true }) else null, valueColor = C.loss)
            }
            Spacer(Modifier.height(24.dp))
        }

        if (confirmSignOut) {
            ConfirmDialog(
                title = "Sign out?",
                text = "Your data is saved in your account. This phone will be cleared, and everything comes back when you sign in again.",
                confirm = "Sign out",
                onConfirm = { signOut(force = false) },
                onDismiss = { confirmSignOut = false },
            )
        }
        if (notSaved) {
            AlertDialog(
                onDismissRequest = { notSaved = false },
                title = { Text("Not saved online yet") },
                text = {
                    Text(
                        "Some changes haven't reached your account yet, usually because there's no internet. " +
                            "Connect to the internet and try again.\n\nIf you sign out now, those changes will be lost."
                    )
                },
                confirmButton = { TextButton(onClick = { notSaved = false }) { Text("OK, I'll wait") } },
                dismissButton = {
                    TextButton(onClick = { notSaved = false; signOut(force = true) }) { Text("Sign out anyway", color = C.loss) }
                },
                containerColor = C.card,
            )
        }
        if (confirmDelete) {
            ConfirmDialog(
                title = "Delete your account?",
                text = "This deletes your account, everything saved online and everything on this phone. Friends you're connected with keep their own copy of your shared udhaar. This can't be undone.",
                confirm = "Delete", danger = true,
                onConfirm = {
                    error = null
                    busy = "Deleting…"
                    scope.launch {
                        val message = repo.deleteMyAccount()
                        busy = null
                        if (message != null) error = message
                    }
                },
                onDismiss = { confirmDelete = false },
            )
        }
    }
}

/** "Saved today, 3:40 PM" */
private fun savedText(ms: Long): String {
    val at = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(at)
    val day = at.toLocalDate()
    val today = LocalDate.now()
    val label = when (day) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> Dates.short(day)
    }
    return "Saved $label, $time"
}
