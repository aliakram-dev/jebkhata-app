package com.jebkhata.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jebkhata.app.data.FakeCloud
import com.jebkhata.app.data.GoogleSignIn
import com.jebkhata.app.data.Repository
import com.jebkhata.app.ui.screens.looksLikeEmail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The real screens on a simulated phone, with a fake Firebase: first launch, sign up, profile, sign out. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
class FirstLaunchScreenTest {
    @get:Rule val compose = createComposeRule()

    private val cloud = FakeCloud()
    private val repo = Repository(ApplicationProvider.getApplicationContext(), cloud, Dispatchers.Unconfined, Dispatchers.Unconfined)

    private fun start() = compose.setContent { AppRoot(repo, locked = false, onUnlocked = {}) }

    private fun signUpWithEmail(email: String) {
        compose.onNodeWithTag("email").performTextInput(email)
        compose.onNodeWithTag("password").performTextInput("secret1")
        compose.onNodeWithTag("confirm").performTextInput("secret1")
        compose.onNodeWithText("Sign up with email").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun firstScreenOffersGoogleAndEmail() {
        start()
        compose.onNodeWithText("Create your account").performScrollTo().assertIsDisplayed()
        if (GoogleSignIn.available) compose.onNodeWithText("Sign up with Google").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("email").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("password").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sign up with email").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Already have an account? Sign in").performScrollTo().assertIsDisplayed()

        // Switch to signing in.
        compose.onNodeWithTag("switchMode").performScrollTo().performClick()
        compose.onNodeWithText("Welcome back").performScrollTo().assertIsDisplayed()
        if (GoogleSignIn.available) compose.onNodeWithText("Sign in with Google").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Forgot password?").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Don't have an account? Sign up").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signUpButtonWaitsForMatchingPasswords() {
        start()
        compose.onNodeWithTag("email").performTextInput("a@test.com")
        compose.onNodeWithTag("password").performTextInput("secret1")
        compose.onNodeWithTag("confirm").performTextInput("secret2")
        compose.onNodeWithText("Sign up with email").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("The passwords don't match.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signUpThenProfileThenHome_thenSignOutAndAnotherAccountStartsEmpty() {
        start()
        signUpWithEmail("a@test.com")

        // Profile: name and optional money.
        compose.onNodeWithText("Set up your profile").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Start using JebKhata").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("name").performTextInput("Ali")
        compose.onNodeWithTag("money").performTextInput("200")
        compose.onNodeWithText("Start using JebKhata").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Spendable this month").assertIsDisplayed()
        assertEquals(listOf(200L), repo.data.value.txns.map { it.amount })
        assertEquals(listOf(200L), cloud.online.getValue(cloud.uidOf("a@test.com")).first.txns.map { it.amount })

        // Sign out: back to the first screen, phone cleared.
        runBlocking { repo.signOut() }
        compose.waitForIdle()
        compose.onNodeWithText("Create your account").performScrollTo().assertIsDisplayed()
        assertTrue(repo.data.value.txns.isEmpty())

        // Another account: empty profile, no Rs 200 anywhere.
        signUpWithEmail("b@test.com")
        compose.onNodeWithText("Set up your profile").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("money").performScrollTo().assertIsDisplayed()
        assertTrue(repo.data.value.txns.isEmpty())
        assertTrue(cloud.online.getValue(cloud.uidOf("b@test.com")).first.txns.isEmpty())
        assertEquals("", repo.prefs.userName)
    }

    @Test
    fun signingBackInSkipsTheProfileAndShowsTheData() {
        start()
        signUpWithEmail("a@test.com")
        compose.onNodeWithTag("name").performTextInput("Ali")
        compose.onNodeWithTag("money").performTextInput("200")
        compose.onNodeWithText("Start using JebKhata").performScrollTo().performClick()
        compose.waitForIdle()
        runBlocking { repo.signOut() }
        compose.waitForIdle()

        compose.onNodeWithTag("switchMode").performScrollTo().performClick()
        compose.onNodeWithTag("email").performTextInput("a@test.com")
        compose.onNodeWithTag("password").performTextInput("secret1")
        compose.onNodeWithText("Sign in").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Spendable this month").assertIsDisplayed()
        assertEquals(listOf(200L), repo.data.value.txns.map { it.amount })
        assertEquals("Ali", repo.prefs.userName)
    }

    @Test
    fun wrongPasswordShowsAMessageAndStaysOnTheScreen() {
        cloud.accounts["a@test.com"] = cloud.uidOf("a@test.com") to "secret1"
        start()
        compose.onNodeWithTag("switchMode").performScrollTo().performClick()
        compose.onNodeWithTag("email").performTextInput("a@test.com")
        compose.onNodeWithTag("password").performTextInput("wrong12")
        compose.onNodeWithText("Sign in").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Welcome back").performScrollTo().assertIsDisplayed()
        assertEquals(null, cloud.user.value)
    }

    @Test
    fun emailCheck() {
        assertTrue(looksLikeEmail("ali@gmail.com"))
        assertTrue(looksLikeEmail(" ali.k@mail.co.in "))
        assertFalse(looksLikeEmail("ali@gmail"))
        assertFalse(looksLikeEmail("ali gmail.com"))
        assertFalse(looksLikeEmail("@gmail.com"))
        assertFalse(looksLikeEmail("ali@@gmail.com"))
        assertFalse(looksLikeEmail("ali@gmail."))
    }
}
