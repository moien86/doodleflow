package com.doodleflow.engine.billing

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Bundle
import android.os.Looper
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.android.vending.billing.IInAppBillingService
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.access.StoreConfig
import com.doodleflow.core.domain.engine.StorePurchase
import com.google.common.truth.Truth.assertThat
import java.security.KeyPairGenerator
import java.security.Signature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Against a stand-in for the Myket app that speaks the same protocol. */
@RunWith(RobolectricTestRunner::class)
class MyketStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val store = MyketStore(context, StoreConfig(Base64.encodeToString(keys.public.encoded, Base64.NO_WRAP)))

    private val owned = ArrayList<Pair<String, String>>()
    private var buyCode = 0
    private var isNewer = true

    private val myket = object : IInAppBillingService.Stub() {
        override fun isBillingSupported(apiVersion: Int, packageName: String, type: String) = if (type == "inapp") 0 else 3
        override fun getSkuDetails(apiVersion: Int, packageName: String, type: String, skusBundle: Bundle) = Bundle().apply {
            val known = skusBundle.getStringArrayList("ITEM_ID_LIST")!!.filter { it == "premium_monthly" }
            putInt("RESPONSE_CODE", 0)
            putStringArrayList("DETAILS_LIST", ArrayList(known.map { """{"productId":"$it","type":"inapp","price":"99,000 Toman"}""" }))
        }
        override fun getBuyIntent(v: Int, packageName: String, sku: String, type: String, payload: String) = page(sku)
        override fun getBuyIntentV2(v: Int, packageName: String, sku: String, type: String, payload: String) = page(sku)
        private fun page(sku: String) = Bundle().apply {
            putInt("RESPONSE_CODE", buyCode)
            putParcelable("BUY_INTENT", Intent("ir.mservices.market.PAY").putExtra("SKU", sku))
        }
        override fun getPurchases(apiVersion: Int, packageName: String, type: String, continuationToken: String?) = Bundle().apply {
            // One per page.
            val page = continuationToken?.toInt() ?: 0
            putLong("RESPONSE_CODE", 0L)
            putStringArrayList("INAPP_PURCHASE_DATA_LIST", ArrayList(owned.drop(page).take(1).map { it.first }))
            putStringArrayList("INAPP_DATA_SIGNATURE_LIST", ArrayList(owned.drop(page).take(1).map { it.second }))
            if (page + 1 < owned.size) putString("INAPP_CONTINUATION_TOKEN", "${page + 1}")
        }
        override fun consumePurchase(apiVersion: Int, packageName: String, purchaseToken: String): Int =
            if (owned.removeAll { JSONObject(it.first).getString("purchaseToken") == purchaseToken }) 0 else 8
        override fun getPurchaseConfig(apiVersion: Int) = Bundle().apply { putBoolean("INTENT_V2_SUPPORT", isNewer) }
    }

    @Before
    fun installMyket() {
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = MyketStore.PACKAGE
                applicationInfo = ApplicationInfo().apply { packageName = MyketStore.PACKAGE }
            },
        )
        shadowOf(context).setComponentNameAndServiceForBindServiceForIntent(
            Intent(MyketStore.SERVICE).setPackage(MyketStore.PACKAGE), ComponentName(MyketStore.PACKAGE, "Billing"), myket,
        )
    }

    private fun receipt(product: String = "premium_monthly", token: String = "t1", app: String = context.packageName, state: Int = 0) =
        """{"orderId":"1","packageName":"$app","productId":"$product","purchaseTime":1700000000000,"purchaseState":$state,"purchaseToken":"$token"}"""

    private fun signed(receipt: String): Pair<String, String> {
        val signature = Signature.getInstance("SHA1withRSA").run { initSign(keys.private); update(receipt.toByteArray()); sign() }
        return receipt to Base64.encodeToString(signature, Base64.NO_WRAP)
    }

    private fun <T> run(work: suspend () -> T): T {
        val result = start(work)
        settle { result.isCompleted }
        return runBlocking { result.await() }
    }

    private fun <T> start(work: suspend () -> T): Deferred<T> =
        CoroutineScope(Dispatchers.Default + kotlinx.coroutines.SupervisorJob()).async { work() }

    private fun settle(condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        error("nothing happened")
    }

    @Test
    fun `offers the plans Myket knows`() {
        assertThat(run { store.offers() }).containsExactly(PlanOffer(PremiumPlan.MONTHLY, "99,000 Toman"))
        assertThat(shadowOf(context).boundServiceConnections).isEmpty()
    }

    @Test
    fun `only finished purchases of this app with Myket's signature count`() {
        owned += signed(receipt())
        owned += signed(receipt("premium_yearly", "t2"))
        owned += signed(receipt(token = "other app", app = "com.other"))
        owned += signed(receipt(token = "refunded", state = 1))
        owned += signed(receipt("coins", "unknown"))
        owned += receipt(token = "forged") to signed(receipt()).second
        owned += receipt(token = "no signature") to "?"
        val purchases = run { store.purchases() }
        assertThat(purchases.map { it.token }).containsExactly("t1", "t2").inOrder()
        assertThat(purchases[0]).isEqualTo(
            StorePurchase(PremiumPlan.MONTHLY, 1_700_000_000_000, "t1", owned[0].first, owned[0].second),
        )
        run { store.consume(purchases[0]) }
        run { store.consume(purchases[0]) }
        assertThat(run { store.purchases() }.map { it.token }).containsExactly("t2")
    }

    /** Buys, answers on Myket's page, and returns what the app gets. */
    private fun buy(resultCode: Int, answer: Intent?): StorePurchase? {
        val purchase = start { store.buy(PremiumPlan.MONTHLY) }
        var request: Intent? = null
        settle { purchase.isCompleted || shadowOf(context).nextStartedActivity?.also { request = it } != null }
        if (request == null) runBlocking { purchase.await() }
        val payment = Robolectric.buildActivity(PaymentActivity::class.java, request).setup().get()
        val page = shadowOf(payment).nextStartedActivityForResult
        assertThat(page.intent.`package`).isEqualTo(MyketStore.PACKAGE)
        assertThat(page.intent.getStringExtra("SKU")).isEqualTo("premium_monthly")
        shadowOf(payment).receiveResult(page.intent, resultCode, answer)
        assertThat(payment.isFinishing).isTrue()
        shadowOf(context).clearNextStartedActivities()
        settle { purchase.isCompleted }
        return runBlocking { purchase.await() }
    }

    private fun paid(signed: Pair<String, String>) = Intent().putExtra("RESPONSE_CODE", 0)
        .putExtra("INAPP_PURCHASE_DATA", signed.first).putExtra("INAPP_DATA_SIGNATURE", signed.second)

    @Test
    fun `a payment comes back signed`() {
        assertThat(buy(Activity.RESULT_OK, paid(signed(receipt())))?.token).isEqualTo("t1")
        isNewer = false
        assertThat(buy(Activity.RESULT_OK, paid(signed(receipt())))?.token).isEqualTo("t1")
    }

    @Test
    fun `going back is not an error, a forged answer is`() {
        assertThat(buy(Activity.RESULT_CANCELED, null)).isNull()
        assertThat(buy(Activity.RESULT_OK, Intent().putExtra("RESPONSE_CODE", 1))).isNull()
        assertThrows(DoodleFlowException.Store::class.java) { buy(Activity.RESULT_OK, paid(receipt() to "AAAA")) }
        // A real receipt, but for something cheaper or older.
        assertThrows(DoodleFlowException.Store::class.java) { buy(Activity.RESULT_OK, paid(signed(receipt("premium_yearly")))) }
    }

    @Test
    fun `what is owned already is not paid again`() {
        buyCode = 7
        owned += signed(receipt())
        assertThat(run { store.buy(PremiumPlan.MONTHLY) }?.token).isEqualTo("t1")
        buyCode = 4
        assertThrows(DoodleFlowException.Store::class.java) { run { store.buy(PremiumPlan.MONTHLY) } }
    }

    @Test
    fun `without Myket the user hears what to do`() {
        shadowOf(context.packageManager).removePackage(MyketStore.PACKAGE)
        val error = assertThrows(DoodleFlowException.Store::class.java) { run { store.offers() } }
        assertThat(error.message).contains("install the Myket app")
        assertThat(MyketStore(context, StoreConfig()).isAvailable).isFalse()
    }
}
