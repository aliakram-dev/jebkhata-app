package com.jebkhata.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.data.Cloud
import com.jebkhata.app.data.CloudSync
import com.jebkhata.app.data.GoogleSignIn
import com.jebkhata.app.ui.AppLogo
import com.jebkhata.app.ui.LocalRepo
import com.jebkhata.app.ui.components.PrimaryButton
import com.jebkhata.app.ui.theme.C
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Returns true when [text] looks like an email address. */
internal fun looksLikeEmail(text: String): Boolean {
    val t = text.trim()
    val at = t.indexOf('@')
    return at > 0 && t.indexOf('.', at) > at + 1 && !t.endsWith('.') && ' ' !in t && t.count { it == '@' } == 1
}

/**
 * The first screen: sign up or log in, with Google or with email and password.
 * After it, the app links the account ([LinkingScreen]) and asks for a name ([ProfileSetupScreen]).
 */
@Composable
fun AuthScreen(cloud: Cloud) {
    val repo = LocalRepo.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val setupDone by repo.setupDone.collectAsState()
    val owner by repo.owner.collectAsState()

    var signUp by rememberSaveable { mutableStateOf(true) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    val emailOk = looksLikeEmail(email)
    val passwordOk = password.length >= 6
    val confirmOk = !signUp || confirm == password
    val canSubmit = !busy && emailOk && passwordOk && confirmOk

    fun act(block: suspend () -> Unit) {
        error = null
        info = null
        busy = true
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
                busy = false
            }
        }
    }

    fun switchMode() {
        signUp = !signUp
        error = null
        info = null
        confirm = ""
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(40.dp))
        AppLogo(size = 72.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            if (signUp) "Create your account" else "Welcome back",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag("authTitle"),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (signUp) "Track your spending and udhaar. Your data is saved safely in your account, so a new phone gets it all back."
            else "Sign in to get your spending and udhaar back.",
            style = MaterialTheme.typography.bodyLarge, color = C.muted,
        )
        // Someone updating from a version without accounts: their entries are still here.
        if (setupDone && owner == null) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Your entries on this phone are safe. Sign up or sign in to keep them saved in your account.",
                style = MaterialTheme.typography.bodyMedium, color = C.brand,
            )
        }
        Spacer(Modifier.height(24.dp))

        if (GoogleSignIn.available) {
            OutlinedButton(
                onClick = { act { cloud.signInWithGoogle(GoogleSignIn.idToken(context)) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(if (signUp) "Sign up with Google" else "Sign in with Google", fontSize = 16.sp, color = C.ink)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f), color = C.line)
                Text("or with email", color = C.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 12.dp))
                HorizontalDivider(Modifier.weight(1f), color = C.line)
            }
        }

        OutlinedTextField(
            value = email, onValueChange = { email = it.take(100) }, singleLine = true,
            label = { Text("Email") },
            isError = email.isNotBlank() && !emailOk,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().testTag("email"),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it.take(100) }, singleLine = true,
            label = { Text("Password") },
            supportingText = { if (signUp) Text("At least 6 characters.") },
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { show = !show }) {
                    Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (show) "Hide password" else "Show password")
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (signUp) ImeAction.Next else ImeAction.Done),
            modifier = Modifier.fillMaxWidth().testTag("password"),
        )
        if (signUp) {
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = confirm, onValueChange = { confirm = it.take(100) }, singleLine = true,
                label = { Text("Confirm password") },
                isError = confirm.isNotEmpty() && confirm != password,
                supportingText = { if (confirm.isNotEmpty() && confirm != password) Text("The passwords don't match.") },
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().testTag("confirm"),
            )
        }
        Spacer(Modifier.height(16.dp))

        error?.let { Text(it, color = C.loss, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp)) }
        info?.let { Text(it, color = C.gain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp)) }

        if (busy) {
            Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = C.brand, strokeWidth = 3.dp)
            }
        } else {
            PrimaryButton(
                if (signUp) "Sign up with email" else "Sign in",
                enabled = canSubmit,
                onClick = {
                    val e = email.trim()
                    act { if (signUp) cloud.createAccount(e, password) else cloud.signIn(e, password) }
                },
            )
        }

        if (!signUp) {
            TextButton(
                onClick = {
                    if (!emailOk) {
                        error = "Type your email above first, then tap Forgot password."
                    } else {
                        val e = email.trim()
                        act {
                            cloud.sendPasswordReset(e)
                            info = "We sent a link to $e to set a new password. Check your inbox and spam folder."
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.align(Alignment.End),
            ) { Text("Forgot password?") }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            buildAnnotatedString {
                append(if (signUp) "Already have an account? " else "Don't have an account? ")
                withStyle(SpanStyle(color = C.brand, fontWeight = FontWeight.SemiBold)) { append(if (signUp) "Sign in" else "Sign up") }
            },
            textAlign = TextAlign.Center,
            fontSize = 15.sp,
            color = C.ink,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !busy) { switchMode() }
                .padding(vertical = 14.dp)
                .testTag("switchMode"),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun CenteredNote(text: String, color: Color = C.muted) {
    Text(text, color = color, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
}
