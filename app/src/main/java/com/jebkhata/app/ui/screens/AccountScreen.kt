package com.jebkhata.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.data.CloudSync
import com.jebkhata.app.data.GoogleSignIn
import com.jebkhata.app.data.Repository
import com.jebkhata.app.domain.Dates
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.AppCard
import com.jebkhata.app.ui.components.BackHeader
import com.jebkhata.app.ui.components.ConfirmDialog
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.components.RowDivider
import com.jebkhata.app.ui.components.SectionLabel
import com.jebkhata.app.ui.components.ValueRow
import com.jebkhata.app.ui.theme.C
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Sign in, create an account, and see whether the data is saved online.
 * [onRestored] runs when data came down from the account (for example on a new phone).
 */
@Composable
fun AccountScreen(onBack: () -> Unit, onRestored: () -> Unit) {
    val repo = LocalRepo.current
    val context = LocalContext.current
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
        val linked by cloud.linked.collectAsState()
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf<String?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var info by remember { mutableStateOf<String?>(null) }
        var needChoice by remember { mutableStateOf(false) }

        fun handle(result: Repository.LinkResult) {
            when (result) {
                is Repository.LinkResult.Linked ->
                    if (result.restored) {
                        Toast.makeText(context, "Your data is back on this phone.", Toast.LENGTH_LONG).show()
                        onRestored()
                    } else {
                        info = "Signed in. Your data is now saved online too."
                    }
                Repository.LinkResult.NeedsChoice -> needChoice = true
                is Repository.LinkResult.Failed -> error = result.message
            }
        }

        /** Runs [block] with a "working" message, and turns any failure into a plain message. */
        fun act(working: String, block: suspend () -> Unit) {
            error = null
            info = null
            busy = working
            scope.launch {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GoogleSignIn.Cancelled) {
                    // The user closed the Google picker. Nothing to show.
                } catch (e: GoogleSignIn.Problem) {
                    error = e.message
                } catch (e: Exception) {
                    error = CloudSync.friendlyMessage(e)
                } finally {
                    busy = null
                }
            }
        }

        /** Signs in with [signIn], then links this phone's data to the account. */
        fun signInThen(signIn: suspend () -> Unit) = act("Signing in…") {
            signIn()
            busy = "Getting your data ready…"
            handle(repo.linkAfterSignIn())
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            busy?.let { Working(it) }
            error?.let { Note(it, C.loss) }
            info?.let { Note(it, C.gain) }

            val u = user
            when {
                u == null -> SignInForm(
                    enabled = busy == null,
                    onGoogle = { signInThen { cloud.signInWithGoogle(GoogleSignIn.idToken(context)) } },
                    onEmail = { email, password, create ->
                        signInThen { if (create) cloud.createAccount(email, password) else cloud.signIn(email, password) }
                    },
                    onForgot = { email ->
                        act("Sending…") {
                            cloud.sendPasswordReset(email)
                            info = "We sent a link to $email to set a new password. Check your inbox and spam folder."
                        }
                    },
                    onMissingEmail = { error = "Type your email first, then tap Forgot password." },
                )
                !linked -> NotConnected(
                    email = u.email,
                    enabled = busy == null,
                    onConnect = { act("Getting your data ready…") { handle(repo.linkAfterSignIn()) } },
                    onSignOut = { repo.signOut() },
                )
                else -> Connected(
                    cloud = cloud,
                    email = u.email,
                    enabled = busy == null,
                    onSignOut = { repo.signOut() },
                    onDelete = {
                        act("Deleting…") {
                            info = cloud.deleteAccount() ?: "Your account and your online data are deleted. Your data on this phone stays."
                        }
                    },
                )
            }
            Spacer(Modifier.height(24.dp))
        }

        if (needChoice) {
            AlertDialog(
                onDismissRequest = { needChoice = false },
                title = { Text("Which data should we keep?") },
                text = {
                    Text(
                        "This phone and your account both have entries. Pick one to keep.\n\n" +
                            "Keep online data: this phone's entries are replaced by the ones saved in your account.\n\n" +
                            "Keep this phone's data: the online copy is replaced by what's on this phone."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        needChoice = false
                        act("Getting your data…") { handle(repo.resolveLink(keepOnline = true)) }
                    }) { Text("Keep online data") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        needChoice = false
                        act("Saving online…") { handle(repo.resolveLink(keepOnline = false)) }
                    }) { Text("Keep this phone's data") }
                },
                containerColor = C.card,
            )
        }
    }
}

@Composable
private fun Working(text: String) {
    Row(Modifier.fillMaxWidth().padding(6.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = C.brand)
        Spacer(Modifier.size(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Note(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, color = color, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(6.dp, 8.dp))
}

@Composable
private fun Explain(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp))
}

private fun looksLikeEmail(text: String): Boolean {
    val t = text.trim()
    val at = t.indexOf('@')
    return at > 0 && t.indexOf('.', at) > at + 1 && !t.endsWith('.') && ' ' !in t
}

@Composable
private fun SignInForm(
    enabled: Boolean,
    onGoogle: () -> Unit,
    onEmail: (email: String, password: String, create: Boolean) -> Unit,
    onForgot: (email: String) -> Unit,
    onMissingEmail: () -> Unit,
) {
    var create by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val canSubmit = enabled && looksLikeEmail(email) && password.length >= 6

    Text(
        "Sign in to keep a copy of your data online. If you change or lose your phone, sign in again and your history comes back.",
        style = MaterialTheme.typography.bodyLarge, color = C.muted, modifier = Modifier.padding(6.dp, 8.dp),
    )
    Spacer(Modifier.height(12.dp))

    if (GoogleSignIn.available) {
        OutlinedButton(
            onClick = onGoogle, enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp),
        ) { Text("Continue with Google", fontSize = 16.sp, color = C.ink) }
        Text(
            "or with email",
            style = MaterialTheme.typography.bodyMedium, color = C.muted,
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }

    OutlinedTextField(
        value = email, onValueChange = { email = it.take(100) }, singleLine = true,
        label = { Text("Email") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = password, onValueChange = { password = it.take(100) }, singleLine = true,
        label = { Text("Password") },
        supportingText = { if (create) Text("At least 6 characters.") },
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { show = !show }) {
                Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "Hide password" else "Show password")
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(16.dp))
    PrimaryButton(if (create) "Create account" else "Sign in", enabled = canSubmit, onClick = { onEmail(email.trim(), password, create) })

    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { create = !create }, enabled = enabled) {
            Text(if (create) "I have an account" else "Create an account")
        }
        if (!create) {
            TextButton(
                onClick = { if (looksLikeEmail(email)) onForgot(email.trim()) else onMissingEmail() },
                enabled = enabled,
            ) { Text("Forgot password?") }
        }
    }
}

@Composable
private fun NotConnected(email: String, enabled: Boolean, onConnect: () -> Unit, onSignOut: () -> Unit) {
    SectionLabel("Signed in")
    AppCard { ValueRow("Account", email.ifBlank { "Signed in" }, onClick = null) }
    Explain("This phone isn't connected to your account yet, so changes aren't saved online.")
    Spacer(Modifier.height(16.dp))
    PrimaryButton("Connect this phone", enabled = enabled, onClick = onConnect)
    TextButton(onClick = onSignOut, enabled = enabled, modifier = Modifier.padding(top = 8.dp)) { Text("Sign out") }
}

@Composable
private fun Connected(cloud: CloudSync, email: String, enabled: Boolean, onSignOut: () -> Unit, onDelete: () -> Unit) {
    val waiting by cloud.waiting.collectAsState()
    val lastSaved by cloud.lastSaved.collectAsState()
    val problem by cloud.problem.collectAsState()
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val status = problem ?: when {
        waiting -> "Waiting for internet"
        else -> lastSaved?.let(::savedText) ?: "Saved"
    }

    SectionLabel("Signed in")
    AppCard {
        ValueRow("Account", email.ifBlank { "Signed in" }, onClick = null)
        RowDivider()
        ValueRow("Online copy", status, onClick = null, valueColor = if (problem != null) C.loss else C.ink)
    }
    Explain(
        "Every change is saved on this phone first, then copied to your account when you're online. " +
            "On a new phone, sign in with this account to get everything back."
    )

    SectionLabel("Manage")
    AppCard {
        ValueRow("Sign out", "", onClick = if (enabled) ({ confirmSignOut = true }) else null)
        RowDivider()
        ValueRow("Delete account", "", onClick = if (enabled) ({ confirmDelete = true }) else null)
    }

    if (confirmSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            text = (if (waiting) "Some changes haven't reached the internet yet, so they won't be saved online.\n\n" else "") +
                "Your data stays on this phone, but new changes won't be saved online until you sign in again.",
            confirm = "Sign out",
            onConfirm = onSignOut,
            onDismiss = { confirmSignOut = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete your account?",
            text = "This deletes your account and everything saved online. Your data on this phone stays. This can't be undone.",
            confirm = "Delete", danger = true,
            onConfirm = onDelete,
            onDismiss = { confirmDelete = false },
        )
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
