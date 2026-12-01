package net.thunderbird.android.e2e

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import app.k9mail.feature.launcher.FeatureLauncherActivity
import app.k9mail.feature.launcher.FeatureLauncherTarget
import com.fsck.k9.ui.R
import com.fsck.k9.ui.settings.SettingsActivity
import net.thunderbird.app.common.MainActivity
import org.hamcrest.Matcher
import org.hamcrest.Matchers.containsString
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fluxos de ponta a ponta do APK debug: conta no GreenMail, caixa de entrada, leitura, resposta, resumo com a IA
 * falsa e Configurações > Diagnóstico. Roda só no CI, dentro de um emulador (ver `.github/workflows/fork-e2e.yml`).
 */
@RunWith(AndroidJUnit4::class)
class MandAiE2eTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val scenarios = mutableListOf<ActivityScenario<*>>()

    @Before
    fun setUp() {
        ensureE2eAccount()
        skipStartupDialogs(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        scenarios.forEach { scenario -> runCatching { scenario.close() } }
        scenarios.clear()
    }

    @Test
    fun inboxShowsSeededMessage() {
        launchApp()

        assertNotNull(
            "The seeded message should be visible in the inbox",
            device.findObject(By.textContains(E2eEnvironment.SUBJECT)),
        )
    }

    @Test
    fun openMessageShowsHeaderActions() {
        launchApp()
        openFirstMessage()

        waitForView(withId(R.id.menu_primary_action))
    }

    @Test
    fun replyAndSend() {
        launchApp()
        openFirstMessage()
        waitForView(withId(R.id.menu_primary_action))

        onView(withId(R.id.menu_primary_action)).perform(click())
        waitForView(withId(R.id.message_content))
        onView(withId(R.id.message_content)).perform(scrollTo(), replaceText(E2eEnvironment.REPLY_BODY))
        onView(withId(R.id.message_content)).check(matches(withText(E2eEnvironment.REPLY_BODY)))
        onView(withId(R.id.subject)).check(matches(withText(containsString("MandAI"))))

        clickSend()
        dumpUi("after-send")
        confirmSendReviewIfShown()

        // "Desfazer envio" (flag undo_send, ligada no debug) segura o SMTP por 10 s.
        // O passo check_reply.py do workflow confirma a entrega no GreenMail.
        Thread.sleep(20_000)
    }

    @Test
    fun summarizeWithFakeAi() {
        configureFakeAi()
        launchApp()
        openFirstMessage()

        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithTag(TAG_SUMMARIZE).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(TAG_SUMMARIZE).performClick()

        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText(E2eEnvironment.AI_CONSENT_ACCEPT).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(E2eEnvironment.AI_CONSENT_ACCEPT).performClick()

        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithTag(TAG_SUMMARY).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(TAG_SUMMARY, useUnmergedTree = true)
            .assertTextContains(E2eEnvironment.AI_SUMMARY_MARKER, substring = true)
    }

    @Test
    fun settingsOpensDiagnostics() {
        val scenario = ActivityScenario.launch(SettingsActivity::class.java)
        scenarios += scenario

        val generalSettings = device.wait(Until.findObject(By.text("General settings")), 30_000)
        assertNotNull("The General settings entry should be visible", generalSettings)
        generalSettings.click()

        device.wait(Until.hasObject(By.text("Diagnostics")), 10_000)
        runCatching {
            UiScrollable(UiSelector().scrollable(true).instance(0))
                .setMaxSearchSwipes(10)
                .scrollIntoView(UiSelector().text("Diagnostics"))
        }
        val diagnosticsItem = device.wait(Until.findObject(By.text("Diagnostics")), 10_000)
        assertNotNull("The Diagnostics settings entry should be visible", diagnosticsItem)
        diagnosticsItem.click()

        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithText("Diagnostics").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun launchApp() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenarios += scenario

        assertNotNull(
            "The inbox should show the seeded message",
            device.wait(Until.findObject(By.textContains(E2eEnvironment.SUBJECT)), 90_000),
        )
    }

    private fun openFirstMessage() {
        val item = device.wait(Until.findObject(By.textContains(E2eEnvironment.SUBJECT)), 30_000)
        assertNotNull("The inbox should show the seeded message", item)
        item.click()
        device.waitForIdle()
    }

    private fun configureFakeAi() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = FeatureLauncherActivity.getIntent(context, FeatureLauncherTarget.AiSettings)
        val scenario = ActivityScenario.launch<FeatureLauncherActivity>(intent)
        scenarios += scenario

        composeRule.waitUntil(30_000) {
            composeRule.onAllNodesWithTag(TAG_BASE_URL).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(TAG_BASE_URL)))
            .performScrollTo()
            .performTextReplacement(E2eEnvironment.AI_BASE_URL)
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(TAG_MODEL)))
            .performScrollTo()
            .performTextReplacement(E2eEnvironment.AI_MODEL)
        composeRule.onNodeWithTag(TAG_API_KEY)
            .performScrollTo()
            .performTextReplacement(E2eEnvironment.AI_API_KEY)
        composeRule.onNode(isToggleable() and hasAnyAncestor(hasTestTag(TAG_ENABLED))).performClick()
        composeRule.onNodeWithTag(TAG_SAVE).performScrollTo().performClick()

        composeRule.waitUntil(15_000) {
            composeRule.onAllNodesWithText("Settings saved").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun confirmSendReviewIfShown() {
        val review = device.wait(Until.findObject(By.text("Review before sending")), 3_000)
        val noReply = device.wait(Until.findObject(By.text("Nobody reads this address")), 1_000)
        Log.i(TAG, "dialogs after send: review=${review != null}, noReply=${noReply != null}")
        if (review != null || noReply != null) {
            val sendAnyway = checkNotNull(device.wait(Until.findObject(By.text("Send anyway")), 3_000)) {
                "The review dialog should offer Send anyway"
            }
            sendAnyway.click()
        }
    }

    private fun dumpUi(name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = context.getExternalFilesDir("e2e") ?: return
        directory.mkdirs()
        runCatching {
            FileOutputStream(File(directory, "$name.xml")).use { output ->
                device.dumpWindowHierarchy(output)
            }
        }
    }

    private fun clickSend() {
        val isVisible = runCatching {
            onView(withId(R.id.send)).check(matches(isDisplayed()))
            true
        }.getOrDefault(false)
        if (!isVisible) {
            device.findObject(By.desc("More options"))?.click()
        }
        waitForView(withId(R.id.send))
        onView(withId(R.id.send)).perform(click())
    }

    private fun waitForView(matcher: Matcher<View>, timeoutMillis: Long = 30_000) {
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < deadline) {
            val isReady = try {
                onView(matcher).check(matches(isDisplayed()))
                true
            } catch (expected: RuntimeException) {
                // The activity is still loading; try again.
                false
            } catch (expected: AssertionError) {
                false
            }
            if (isReady) return
            Thread.sleep(500)
        }
        onView(matcher).check(matches(isDisplayed()))
    }

    private companion object {
        const val TAG = "MandAiE2e"
        const val TAG_BASE_URL = "AiSettingsBaseUrl"
        const val TAG_MODEL = "AiSettingsModel"
        const val TAG_API_KEY = "AiSettingsApiKey"
        const val TAG_ENABLED = "AiSettingsEnabled"
        const val TAG_SAVE = "AiSettingsSave"
        const val TAG_SUMMARIZE = "AiSummarySummarize"
        const val TAG_SUMMARY = "AiSummarySummary"
    }
}
