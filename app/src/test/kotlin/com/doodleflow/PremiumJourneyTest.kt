package com.doodleflow

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.util.Base64
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.android.vending.billing.IInAppBillingService
import java.io.File
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The release app against a stand-in for Myket: locked, bought, open. Needs a build that sells Premium and the private
 * key that belongs to its public key, so it only runs through `scripts/test_premium.sh`.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class PremiumJourneyTest {
    private val privateKey: String? = System.getenv("DOODLEFLOW_TEST_PRIVATE_KEY")
    private var receipt: String? = null

    private val myket = object : IInAppBillingService.Stub() {
        override fun isBillingSupported(apiVersion: Int, packageName: String, type: String) = 0
        override fun getSkuDetails(apiVersion: Int, packageName: String, type: String, skusBundle: Bundle) = Bundle().apply {
            putStringArrayList(
                "DETAILS_LIST",
                arrayListOf(
                    """{"productId":"premium_monthly","price":"99,000 Toman"}""",
                    """{"productId":"premium_yearly","price":"790,000 Toman"}""",
                ),
            )
        }
        override fun getBuyIntent(v: Int, app: String, sku: String, type: String, payload: String) = Bundle()
        override fun getBuyIntentV2(v: Int, app: String, sku: String, type: String, payload: String) = Bundle()
        override fun getPurchases(v: Int, app: String, type: String, continuationToken: String?) = Bundle().apply {
            putStringArrayList("INAPP_PURCHASE_DATA_LIST", ArrayList(listOfNotNull(receipt)))
            putStringArrayList("INAPP_DATA_SIGNATURE_LIST", ArrayList(listOfNotNull(receipt?.let(::sign))))
        }
        override fun consumePurchase(v: Int, app: String, purchaseToken: String) = 0
        override fun getPurchaseConfig(apiVersion: Int) = Bundle()
    }

    private fun sign(text: String): String {
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.decode(privateKey, Base64.DEFAULT)))
        val signature = Signature.getInstance("SHA1withRSA").run { initSign(key); update(text.toByteArray()); sign() }
        return Base64.encodeToString(signature, Base64.NO_WRAP)
    }

    private val installMyket = object : ExternalResource() {
        override fun before() {
            assumeTrue(!BuildConfig.UNLIMITED_TOKENS && BuildConfig.MYKET_PUBLIC_KEY.isNotEmpty() && privateKey != null)
            val context = ApplicationProvider.getApplicationContext<Application>()
            val name = "ir.mservices.market"
            shadowOf(context.packageManager).installPackage(
                PackageInfo().apply {
                    packageName = name
                    applicationInfo = ApplicationInfo().apply { packageName = name }
                },
            )
            shadowOf(context).setComponentNameAndServiceForBindServiceForIntent(
                Intent("$name.InAppBillingService.BIND").setPackage(name), ComponentName(name, "Billing"), myket,
            )
        }
    }
    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(installMyket).around(rule)

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), timeoutMillis = 15_000)

    private fun capture(name: String) {
        Thread.sleep(300)
        val directory = File("build/screens").apply { mkdirs() }
        val image = rule.runOnIdle {
            val view = rule.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aLockedTemplateOpensAfterThePayment() {
        waitFor("Featured Templates")
        waitFor("250")
        rule.mainClock.advanceTimeBy(3_000)
        rule.onAllNodesWithText("Explore").onFirst().performClick()
        waitFor("Search templates…")
        rule.onNodeWithText("Search templates…").performTextInput("Marry")
        waitFor("Marry Me")
        rule.onNodeWithText("Marry Me").performClick()
        waitFor("Unlock with Premium")
        capture("editor-locked")
        rule.onNodeWithText("Unlock with Premium").performClick()
        waitFor("790,000 Toman")
        capture("premium")
        rule.onNodeWithText("365 days").performClick()

        // Paid: from now on Myket lists the purchase.
        receipt = """{"packageName":"com.doodleflow","productId":"premium_yearly","purchaseTime":${System.currentTimeMillis()},"purchaseState":0,"purchaseToken":"t"}"""
        rule.onNodeWithText("Get Premium").performClick()
        waitFor("Premium is active")
        waitFor("It does not renew by itself")
        capture("premium-active")
        rule.onNodeWithContentDescription("Back").performClick()
        waitFor("Generate Drawing")
        rule.onNodeWithText("Generate Drawing").performClick()
        waitFor("Draw on a Canvas")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onAllNodesWithText("Settings").onFirst().performClick()
        waitFor("Your Premium")
        waitFor("∞")
        capture("settings-premium")
        rule.onNodeWithText("View Tokens").performClick()
        waitFor("Unlimited. Draw as much as you like.")
        rule.onNodeWithText("Welcome tokens").assertExists()
        rule.onNodeWithText("Drawing").assertDoesNotExist()
    }
}
