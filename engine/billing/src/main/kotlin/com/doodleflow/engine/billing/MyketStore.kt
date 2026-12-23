package com.doodleflow.engine.billing

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.os.Parcelable
import android.os.RemoteException
import android.util.Base64
import androidx.core.os.BundleCompat
import com.android.vending.billing.IInAppBillingService
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.access.StoreConfig
import com.doodleflow.core.domain.engine.PremiumStore
import com.doodleflow.core.domain.engine.StorePurchase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject

/**
 * Sells the plans in Myket. Speaks the billing protocol that Myket's own library uses, so the app does not depend on
 * that library's repository, which cannot be reached from everywhere.
 */
@Singleton
class MyketStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val config: StoreConfig,
) : PremiumStore {
    override val isAvailable: Boolean get() = config.publicKey.isNotEmpty()

    override suspend fun offers(): List<PlanOffer> = connected { service ->
        val ids = Bundle().apply { putStringArrayList("ITEM_ID_LIST", ArrayList(PremiumPlan.entries.map { it.productId })) }
        val answer = service.getSkuDetails(API_VERSION, context.packageName, TYPE, ids).checked()
        val prices = answer.getStringArrayList("DETAILS_LIST").orEmpty().map(::JSONObject)
            .associate { it.getString("productId") to it.getString("price") }
        PremiumPlan.entries.mapNotNull { plan -> prices[plan.productId]?.let { PlanOffer(plan, it) } }
    }

    override suspend fun purchases(): List<StorePurchase> = connected(::owned)

    override suspend fun consume(purchase: StorePurchase) = connected { service ->
        val code = service.consumePurchase(API_VERSION, context.packageName, purchase.token)
        if (code != OK && code != NOT_OWNED) throw problem(code)
    }

    override suspend fun buy(plan: PremiumPlan): StorePurchase? {
        val page = connected { service ->
            val isNewer = service.getPurchaseConfig(API_VERSION)?.getBoolean("INTENT_V2_SUPPORT") == true
            val answer = if (isNewer) {
                service.getBuyIntentV2(API_VERSION, context.packageName, plan.productId, TYPE, "")
            } else {
                service.getBuyIntent(API_VERSION, context.packageName, plan.productId, TYPE, "")
            }
            when (val code = answer.code()) {
                OK -> BundleCompat.getParcelable(answer, "BUY_INTENT", Parcelable::class.java) ?: throw problem(ERROR)
                ALREADY_OWNED -> null
                CANCELLED -> return@connected Cancelled
                else -> throw problem(code)
            }
        }
        if (page === Cancelled) return null
        // Bought before, for example on another phone.
        if (page == null) return purchases().firstOrNull { it.plan == plan } ?: throw problem(ERROR)
        return pay(plan, page as Parcelable)
    }

    private suspend fun pay(plan: PremiumPlan, page: Parcelable): StorePurchase? {
        val answer = PaymentActivity.expectAnswer()
        context.startActivity(PaymentActivity.intent(context, page))
        val (result, data) = answer.await()
        val code = data.code()
        if (result == Activity.RESULT_CANCELED || code == CANCELLED) return null
        if (result != Activity.RESULT_OK || code != OK) throw problem(code)
        val purchase = genuine(data.getString("INAPP_PURCHASE_DATA"), data.getString("INAPP_DATA_SIGNATURE"))
        return purchase?.takeIf { it.plan == plan }
            ?: throw DoodleFlowException.Store("Myket's answer could not be verified. If you paid, open this page again.")
    }

    private fun owned(service: IInAppBillingService): List<StorePurchase> {
        val purchases = ArrayList<StorePurchase>()
        var next: String? = null
        do {
            val answer = service.getPurchases(API_VERSION, context.packageName, TYPE, next).checked()
            val receipts = answer.getStringArrayList("INAPP_PURCHASE_DATA_LIST").orEmpty()
            val signatures = answer.getStringArrayList("INAPP_DATA_SIGNATURE_LIST").orEmpty()
            receipts.zip(signatures).mapNotNullTo(purchases) { (receipt, signature) -> genuine(receipt, signature) }
            next = answer.getString("INAPP_CONTINUATION_TOKEN")
        } while (!next.isNullOrEmpty())
        return purchases
    }

    /** Null unless Myket signed [receipt] and it is a finished payment for one of the plans of this app. */
    private fun genuine(receipt: String?, signature: String?): StorePurchase? {
        if (receipt == null || signature == null || !isSigned(receipt, signature)) return null
        val fields = JSONObject(receipt)
        val plan = PremiumPlan.entries.firstOrNull { it.productId == fields.optString("productId") } ?: return null
        if (fields.optString("packageName") != context.packageName || fields.optInt("purchaseState") != 0) return null
        return StorePurchase(
            plan = plan,
            purchasedAtMillis = fields.getLong("purchaseTime"),
            token = fields.optString("purchaseToken").ifEmpty { fields.getString("token") },
            receipt = receipt,
            signature = signature,
        )
    }

    private fun isSigned(receipt: String, signature: String): Boolean = try {
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(config.publicKey, Base64.DEFAULT)))
        // The algorithm is part of the protocol.
        Signature.getInstance("SHA1withRSA").run {
            initVerify(key)
            update(receipt.toByteArray())
            verify(Base64.decode(signature, Base64.DEFAULT))
        }
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    /** Binds to Myket for one piece of work, off the main thread. */
    private suspend fun <T> connected(work: (IInAppBillingService) -> T): T {
        if (!isInstalled()) throw DoodleFlowException.Store("Please install the Myket app and sign in there first.")
        var connection: ServiceConnection? = null
        try {
            val binder = withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine<IBinder?> { waiting ->
                    val attempt = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName, service: IBinder) {
                            if (waiting.isActive) waiting.resume(service)
                        }
                        override fun onNullBinding(name: ComponentName) {
                            if (waiting.isActive) waiting.resume(null)
                        }
                        override fun onServiceDisconnected(name: ComponentName) = Unit
                    }
                    connection = attempt
                    val isBinding = try {
                        context.bindService(Intent(SERVICE).setPackage(PACKAGE), attempt, Context.BIND_AUTO_CREATE)
                    } catch (_: SecurityException) {
                        false
                    }
                    if (!isBinding && waiting.isActive) waiting.resume(null)
                }
            } ?: throw problem(UNAVAILABLE)
            return withContext(Dispatchers.IO) {
                try {
                    val service = IInAppBillingService.Stub.asInterface(binder)
                    val code = service.isBillingSupported(API_VERSION, context.packageName, TYPE)
                    if (code != OK) throw problem(code)
                    work(service)
                } catch (error: RemoteException) {
                    throw DoodleFlowException.Store(NO_ANSWER, error)
                } catch (error: JSONException) {
                    throw DoodleFlowException.Store(NO_ANSWER, error)
                }
            }
        } finally {
            connection?.let(context::unbindService)
        }
    }

    private fun isInstalled(): Boolean = try {
        context.packageManager.getApplicationInfo(PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun Bundle?.checked(): Bundle {
        val code = this.code()
        if (this == null || code != OK) throw problem(code)
        return this
    }

    /** Some versions send the code as an Int, some as a Long, and some leave it out when all is well. */
    private fun Bundle?.code(): Int {
        if (this == null) return ERROR
        @Suppress("DEPRECATION")
        return when (val value = get("RESPONSE_CODE")) {
            null -> OK
            is Number -> value.toInt()
            else -> ERROR
        }
    }

    private fun problem(code: Int) = DoodleFlowException.Store(
        when (code) {
            UNAVAILABLE -> "Myket cannot take payments at the moment. Open Myket, check that you are signed in, and try again."
            ITEM_UNAVAILABLE -> "This plan is not available in Myket at the moment."
            else -> NO_ANSWER
        },
    )

    private object Cancelled

    internal companion object {
        const val PACKAGE = "ir.mservices.market"
        const val SERVICE = "ir.mservices.market.InAppBillingService.BIND"
        private const val API_VERSION = 3
        private const val TYPE = "inapp"
        private const val CONNECT_TIMEOUT_MILLIS = 10_000L
        private const val NO_ANSWER = "Myket did not answer as expected. Please try again."

        private const val OK = 0
        private const val CANCELLED = 1
        private const val UNAVAILABLE = 3
        private const val ITEM_UNAVAILABLE = 4
        private const val ERROR = 6
        private const val ALREADY_OWNED = 7
        private const val NOT_OWNED = 8
    }
}
