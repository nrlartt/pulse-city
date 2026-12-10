package com.pulsecity.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.pulsecity.app.MainActivity
import com.pulsecity.app.R
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CityRefreshWorker
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.CityStore
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.solanaAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class PulseWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        val response = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = CityStore.get(app)
                val snapshot = withTimeoutOrNull(2_000L) { store.cachedSnapshot() }
                manager.updateAppWidget(widgetIds, views(app, snapshot))
                if (snapshot == null) {
                    val request = OneTimeWorkRequestBuilder<CityRefreshWorker>()
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build()
                    WorkManager.getInstance(app).enqueueUniqueWork(INITIAL_REFRESH, ExistingWorkPolicy.KEEP, request)
                }
            } catch (failure: RuntimeException) {
                Log.w(TAG, "Cannot update the market widget", failure)
            } finally {
                response.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(INITIAL_REFRESH)
    }

    companion object {
        const val ACTION_OPEN_RADAR = "com.pulsecity.app.action.OPEN_RADAR"
        private const val TAG = "PulseWidget"
        private const val INITIAL_REFRESH = "pulse-city-widget-first-snapshot"
        private val gain = 0xff70e6c4.toInt()
        private val loss = 0xffff9e97.toInt()
        private val neutral = 0xffadc4ce.toInt()
        private val volumeComparator = compareByDescending<CityBuilding> { it.volume24h ?: -1.0 }.thenBy { it.pool }

        /** Launcher's confirmation dialog for adding the native widget. */
        fun requestPin(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, PulseWidgetProvider::class.java)
            return runCatching {
                manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(component, null, null)
            }.getOrDefault(false)
        }

        /** Paint the same snapshot that CityStore published to City, Radar, and the wallpaper. */
        internal fun publish(context: Context, snapshot: CitySnapshot) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, PulseWidgetProvider::class.java))
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, snapshot))
            }.onFailure { Log.w(TAG, "Cannot publish city data to the market widget", it) }
        }

        private fun views(context: Context, snapshot: CitySnapshot?): RemoteViews {
            val pools = snapshot?.buildings.orEmpty()
            val observedPools = pools.filter { it.priceChange24h?.isFinite() == true }
            val leadingPool = pools.asSequence()
                .filter { (it.volume24h ?: 0.0) > 0.0 && solanaAddress.matches(it.token) && solanaAddress.matches(it.pool) }
                .minWithOrNull(volumeComparator)
            val radar = activity(
                context, requestCode = 1,
                Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_RADAR).openAppTask(),
            )
            val token = leadingPool?.let { pool ->
                val uri = Uri.Builder().scheme("pulsecity").authority("token")
                    .appendPath(pool.token).appendQueryParameter("pool", pool.pool).build()
                activity(context, requestCode = 2, Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java).openAppTask())
            } ?: radar
            val source = creditSource(snapshot?.marketSource, observedPools, leadingPool)
            return RemoteViews(context.packageName, R.layout.pulse_widget).apply {
                setOnClickPendingIntent(R.id.pulse_widget_radar, radar)
                setOnClickPendingIntent(R.id.pulse_widget_pool, token)
                setCredits(context, source)
                val time = snapshot?.let { observedAt(it.updatedAt) }.orEmpty()
                setTextViewText(R.id.pulse_widget_time, time)
                setViewVisibility(R.id.pulse_widget_footer, if (source != null || time.isNotEmpty()) View.VISIBLE else View.GONE)
                val rising = observedPools.count { (it.priceChange24h ?: 0.0) > 0.0 }
                val falling = observedPools.count { (it.priceChange24h ?: 0.0) < 0.0 }
                setTextViewText(R.id.pulse_widget_breadth, context.getString(R.string.pulse_widget_breadth, rising, falling))
                setContentDescription(R.id.pulse_widget_breadth, context.getString(R.string.pulse_widget_breadth_description, rising, falling))
                setViewVisibility(R.id.pulse_widget_breadth, if (observedPools.isEmpty()) View.GONE else View.VISIBLE)

                val poolDetails = if (leadingPool == null) View.GONE else View.VISIBLE
                setViewVisibility(R.id.pulse_widget_pool_label, poolDetails)
                setViewVisibility(R.id.pulse_widget_change, poolDetails)
                if (leadingPool == null) {
                    setTextViewText(R.id.pulse_widget_symbol, context.getString(R.string.pulse_widget_no_pool))
                } else {
                    val change = leadingPool.priceChange24h
                    setTextViewText(R.id.pulse_widget_symbol, leadingPool.symbol)
                    setTextViewText(
                        R.id.pulse_widget_change,
                        change?.let { String.format(Locale.getDefault(), "%+.2f%%", it) } ?: context.getString(R.string.pulse_widget_empty),
                    )
                    setTextColor(R.id.pulse_widget_change, marketColor(change))
                }
            }
        }

        internal fun creditSource(
            snapshotSource: MarketSource?, observedPools: List<CityBuilding>, leadingPool: CityBuilding?,
        ): MarketSource? = MarketSource.combine(buildList {
            addAll(observedPools.map { it.marketSource ?: snapshotSource })
            if (leadingPool != null) add(leadingPool.marketSource ?: snapshotSource)
        })

        private fun RemoteViews.setCredits(context: Context, source: MarketSource?) {
            val mixed = source == MarketSource.Mixed
            setViewVisibility(R.id.pulse_widget_credit_separator, if (mixed) View.VISIBLE else View.GONE)
            setCredit(context, R.id.pulse_widget_credit_coin, MarketSource.CoinGecko, source, requestCode = 3,
                if (mixed) R.string.pulse_widget_credit_coin_short else R.string.pulse_widget_credit_coin)
            setCredit(context, R.id.pulse_widget_credit_gt, MarketSource.GeckoTerminal, source, requestCode = 4,
                if (mixed) R.string.pulse_widget_credit_gt_short else R.string.pulse_widget_credit_gt)
        }

        private fun RemoteViews.setCredit(
            context: Context, view: Int, provider: MarketSource, source: MarketSource?, requestCode: Int, label: Int,
        ) {
            val visible = source == provider || source == MarketSource.Mixed
            setViewVisibility(view, if (visible) View.VISIBLE else View.GONE)
            if (!visible) return
            setTextViewText(view, context.getString(label))
            setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_SP, if (source == MarketSource.Mixed) 10f else 11f)
            setOnClickPendingIntent(view, activity(context, requestCode, Intent(Intent.ACTION_VIEW, Uri.parse(provider.url))))
        }

        private fun observedAt(updatedAt: String): String = runCatching {
            val now = ZonedDateTime.now()
            val observed = Instant.parse(updatedAt).atZone(ZoneId.systemDefault())
            val pattern = if (observed.toLocalDate() == now.toLocalDate()) "HH:mm" else "MMM d"
            observed.format(DateTimeFormatter.ofPattern(pattern))
        }.getOrDefault("")

        private fun marketColor(change: Double?) = when {
            change == null || change == 0.0 -> neutral
            change > 0.0 -> gain
            else -> loss
        }

        private fun activity(context: Context, requestCode: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        private fun Intent.openAppTask(): Intent = addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
