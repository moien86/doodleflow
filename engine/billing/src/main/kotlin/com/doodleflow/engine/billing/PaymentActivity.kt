package com.doodleflow.engine.billing

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.os.Parcelable
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

/** Invisible. Opens Myket's payment page, because only an activity can receive its answer. */
class PaymentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recreated while the payment page is open: its answer still comes to onActivityResult.
        if (savedInstanceState != null) return
        try {
            when (val page = IntentCompat.getParcelableExtra(intent, PAGE, Parcelable::class.java)) {
                is PendingIntent -> startIntentSenderForResult(page.intentSender, REQUEST, null, 0, 0, 0)
                // Never leaves for another app than Myket.
                is Intent -> startActivityForResult(
                    Intent(page).setPackage(MyketStore.PACKAGE).putExtra("SDK_VERSION", PROTOCOL_VERSION),
                    REQUEST,
                )
                else -> finishWith(RESULT_FAILED, null)
            }
        } catch (_: ActivityNotFoundException) {
            finishWith(RESULT_FAILED, null)
        } catch (_: IntentSender.SendIntentException) {
            finishWith(RESULT_FAILED, null)
        } catch (_: SecurityException) {
            finishWith(RESULT_FAILED, null)
        }
    }

    @Deprecated("The replacement needs an androidx activity, which this invisible one does not have to be")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST) finishWith(resultCode, data?.extras)
    }

    private fun finishWith(resultCode: Int, data: Bundle?) {
        waiting?.complete(resultCode to (data ?: Bundle.EMPTY))
        waiting = null
        finish()
    }

    internal companion object {
        const val RESULT_FAILED = RESULT_FIRST_USER
        private const val PAGE = "page"
        private const val REQUEST = 1

        /** Of Myket's own library whose behaviour this follows. */
        private const val PROTOCOL_VERSION = 6

        /** Nobody waits when the process died meanwhile; the purchase is then found at the next start. */
        @Volatile private var waiting: CompletableDeferred<Pair<Int, Bundle>>? = null

        /** Result code and data. A payment that was still open counts as cancelled. */
        fun expectAnswer(): Deferred<Pair<Int, Bundle>> {
            waiting?.complete(RESULT_CANCELED to Bundle.EMPTY)
            return CompletableDeferred<Pair<Int, Bundle>>().also { waiting = it }
        }

        fun intent(context: Context, page: Parcelable): Intent =
            Intent(context, PaymentActivity::class.java)
                .putExtra(PAGE, page)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
