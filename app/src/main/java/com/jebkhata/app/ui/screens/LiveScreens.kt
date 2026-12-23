package com.jebkhata.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.data.Repository
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.domain.Invite
import com.jebkhata.app.domain.Live
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.StatementBuilder
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import com.jebkhata.app.share.Sharer
import com.jebkhata.app.ui.LocalNav
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.Screen
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.Avatar
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.EmptyNote
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.theme.C
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Small green "Live" label next to a connected person's name. */
@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(C.gainBg).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text("Live", fontSize = 12.sp, color = C.gain, fontWeight = FontWeight.SemiBold)
    }
}

/** Asks once for permission to show phone notifications (needed since Android 13). Saying no changes nothing else. */
@Composable
private fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** On a person's page: connect live, waiting for them to join, or connected. */
@Composable
fun LiveCard(person: Person) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val askNotifications = rememberNotificationAsk()
    var explain by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun share() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val result = repo.invite(person.id)
            busy = false
            when (result) {
                is Repository.InviteResult.Failed -> error = result.message
                is Repository.InviteResult.Ready ->
                    Sharer.sendMessage(context, StatementBuilder.whatsAppNumber(person.phone), Live.inviteText(person.name, result.code))
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    AppCard(padding = PaddingValues(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 8.dp)) {
        val (title, text) = when {
            person.khataLive -> "Live with ${person.name}" to "You both see the same udhaar. New entries show up for both of you."
            person.khataId != null -> "Waiting for ${person.name} to join" to "Send the link again if they didn't get it. It works once and expires in ${Live.INVITE_DAYS} days."
            else -> "Connect live with ${person.name}" to "You both see the same udhaar, and get told when the other adds something."
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.ink, modifier = Modifier.weight(1f, fill = false))
            if (person.khataLive) LiveBadge(Modifier.padding(start = 8.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp, end = 10.dp))
        error?.let { Text(it, color = C.loss, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, end = 10.dp)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp, color = C.brand)
            when {
                person.khataLive -> TextButton(onClick = { confirmStop = true }) { Text("Stop sharing", color = C.muted) }
                person.khataId != null -> {
                    TextButton(onClick = { repo.stopLive(person.id) }, enabled = !busy) { Text("Cancel invite", color = C.muted) }
                    TextButton(onClick = { share() }, enabled = !busy) { Text("Send link again") }
                }
                else -> TextButton(onClick = { explain = true }, enabled = !busy) { Text("Connect") }
            }
        }
    }

    if (explain) {
        ConfirmDialog(
            title = "Connect with ${person.name}?",
            text = "WhatsApp opens with a link for ${person.name}. When they join, they see all your udhaar entries with them, " +
                "including the reasons, and you see theirs. Your income, spending and other friends stay private.\n\n" +
                "Send the link only to ${person.name}: the first person to open it joins.",
            confirm = "Share link",
            onConfirm = { askNotifications(); share() },
            onDismiss = { explain = false },
        )
    }
    if (confirmStop) {
        ConfirmDialog(
            title = "Stop sharing with ${person.name}?",
            text = "You both keep every entry so far, but new entries won't reach the other person any more.",
            confirm = "Stop sharing", danger = true,
            onConfirm = { repo.stopLive(person.id) },
            onDismiss = { confirmStop = false },
        )
    }
}

/** An entry the other person added. It can't be edited here, only marked as not correct. */
@Composable
fun TheirEntryDialog(entry: UdhaarEntry, name: String, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (entry.kind == UdhaarKind.GOT) "$name gave you ${Money.rs(entry.amount)}" else "$name got ${Money.rs(entry.amount)} from you") },
        text = {
            Text(
                listOf(Dates.full(entry.date), entry.reason).filter { it.isNotBlank() }.joinToString(" · ") +
                    "\n\n$name added this, so only they can change or delete it." +
                    if (entry.disputed) " You marked it as not correct." else " If something is wrong, mark it and they'll be told.",
            )
        },
        confirmButton = {
            TextButton(onClick = { repo.setDisputed(entry.id, !entry.disputed); onDismiss() }) {
                if (entry.disputed) Text("It's correct") else Text("Not correct", color = C.loss)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = C.card,
    )
}

/** Bell with a dot when something new came in. */
@Composable
fun AlertsBell() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    if (repo.cloud == null) return
    val alerts by repo.alerts.collectAsState()
    val unseen = alerts.count { !it.seen }
    IconButton(onClick = { nav.go(Screen.Alerts) }) {
        Box {
            Icon(Icons.Outlined.Notifications, if (unseen == 0) "Alerts" else "Alerts, $unseen new", tint = C.ink)
            if (unseen > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(10.dp).clip(CircleShape).background(C.loss))
        }
    }
}

/** What connected friends added, changed or removed. */
@Composable
fun AlertsScreen() {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val alerts by repo.alerts.collectAsState()
    val data by repo.data.collectAsState()
    // Seen once the user leaves, so new ones still stand out while the list is open.
    DisposableEffect(Unit) { onDispose { repo.markAlertsSeen() } }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Alerts", onBack = { nav.back() })
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                AppCard {
                    if (alerts.isEmpty()) {
                        EmptyNote("Nothing yet. When a friend you're connected with adds an udhaar entry, you'll see it here.")
                    }
                    alerts.forEachIndexed { i, a ->
                        if (i > 0) RowDivider(start = 40.dp)
                        val person = a.personId?.let { data.person(it) }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = person != null) { person?.let { nav.go(Screen.PersonPage(it.id)) } }
                                .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(if (a.seen) C.line else C.brand))
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(a.text, fontSize = 16.sp, color = C.ink, fontWeight = if (a.seen) FontWeight.Normal else FontWeight.Medium)
                                val day = Instant.ofEpochMilli(a.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
                                Text(if (day == LocalDate.now()) "Today" else Dates.short(day), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Joining a friend's khata, from a link or by typing the code. */
@Composable
fun JoinScreen(code: String) {
    val repo = LocalRepo.current
    val nav = LocalNav.current
    val data by repo.data.collectAsState()
    val scope = rememberCoroutineScope()
    val askNotifications = rememberNotificationAsk()
    var text by rememberSaveable { mutableStateOf(code) }
    var invite by remember { mutableStateOf<Invite?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run(step: suspend () -> Repository.JoinResult) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val result = step()
            busy = false
            when (result) {
                is Repository.JoinResult.Found -> invite = result.invite
                is Repository.JoinResult.Failed -> error = result.message
                is Repository.JoinResult.Joined -> {
                    nav.back()
                    nav.go(Screen.PersonPage(result.personId))
                }
            }
        }
    }

    LaunchedEffect(Unit) { if (code.isNotBlank()) run { repo.findInvite(code) } }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Join a friend", onBack = { nav.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            val found = invite
            if (found == null) {
                AppCard(padding = PaddingValues(18.dp)) {
                    Text("Enter the code from your friend's message, or paste the link.", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = text, onValueChange = { text = it; error = null }, label = { Text("Code or link") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth().testTag("inviteCode"),
                    )
                }
            } else {
                val name = found.fromName.ifBlank { "Your friend" }
                AppCard(padding = PaddingValues(20.dp)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(name, size = 64.dp, bg = C.brandSoft, fg = C.brand)
                        Spacer(Modifier.height(12.dp))
                        Text("$name wants to share udhaar with you", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "You'll both see the udhaar between you two, and get told when the other adds something. " +
                            "Your income, spending and other friends stay private.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (data.people.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "$name is added as a new person with their entries. If you already keep udhaar with them yourself, " +
                                "delete your old copy afterwards so nothing counts twice.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            error?.let { Text(it, color = C.loss, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)) }
        }
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val found = invite
            if (found == null) {
                PrimaryButton(if (busy) "Checking…" else "Continue", onClick = { run { repo.findInvite(text) } }, enabled = !busy && text.isNotBlank())
            } else {
                PrimaryButton(if (busy) "Joining…" else "Accept", onClick = { askNotifications(); run { repo.acceptInvite(found) } }, enabled = !busy)
                TextButton(onClick = { nav.back() }, enabled = !busy) { Text("Not now", color = C.muted) }
            }
        }
    }
}
