package com.pulsecity.app.city

import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.swapsLastHour
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

internal enum class BuildingSignalKind { LargeBuy, Active, NewPool, Gain, Loss }

internal data class BuildingSignal(
    val pool: String,
    val token: String,
    val symbol: String,
    val kind: BuildingSignalKind,
    val label: String,
    val strength: Float,
    val observedAt: String,
    val source: MarketSource?,
)

internal object BuildingActivity {
    private val snapshotMaxAge = Duration.ofMinutes(30)
    private val tradeMaxAge = Duration.ofMinutes(15)
    private val clockTolerance = Duration.ofMinutes(2)
    private const val MIN_BUY = 1_000.0
    private const val MIN_TRADES_PER_HOUR = 25L
    private const val MIN_MOVE_PERCENT = 10.0
    private val newPoolMaxAge = Duration.ofHours(12)

    fun select(
        snapshot: CitySnapshot?, now: Instant = Instant.now(), limit: Int = 5, priorityPools: Set<String> = emptySet(),
    ): List<BuildingSignal> {
        if (snapshot == null || limit <= 0) return emptyList()
        val observedAt = instantOrNull(snapshot.updatedAt) ?: return emptyList()
        if (!isRecent(observedAt, now, snapshotMaxAge)) return emptyList()

        val ranked = snapshot.buildings.flatMap { pool ->
            signalsFor(pool, observedAt, now, pool.marketSource ?: snapshot.marketSource)
        }.sortedWith(compareBy<BuildingSignal> { it.kind.priority }.thenByDescending { it.strength }.thenBy { it.pool })

        // Give each type a chance before filling remaining slots with the most significant signals.
        // A tower always represents an exact pool, so avoid stacking two bubbles on the same tower.
        val usedPools = HashSet<String>()
        val usedKinds = HashSet<BuildingSignalKind>()
        return buildList {
            ranked.firstOrNull { it.pool in priorityPools }?.let { watched ->
                add(watched)
                usedPools.add(watched.pool)
                usedKinds.add(watched.kind)
            }
            for (signal in ranked) {
                if (size == limit) return@buildList
                if (signal.pool !in usedPools && usedKinds.add(signal.kind)) {
                    usedPools.add(signal.pool)
                    add(signal)
                }
            }
            for (signal in ranked) {
                if (size == limit) break
                if (usedPools.add(signal.pool)) add(signal)
            }
        }
    }

    fun forScene(
        snapshot: CitySnapshot, visiblePools: Set<String>, watchedPools: Set<String>, now: Instant = Instant.now(),
    ): List<BuildingSignal> {
        val watchedSnapshot = snapshot.copy(buildings = snapshot.buildings.filter { it.pool in watchedPools })
        val district = select(watchedSnapshot, now, limit = watchedPools.size)
        val districtPools = district.mapTo(HashSet(), BuildingSignal::pool)
        val market = select(snapshot, now).filterNot { it.pool in districtPools }
        return buildList {
            for (index in 0 until maxOf(district.size, market.size)) {
                district.getOrNull(index)?.let(::add)
                market.getOrNull(index)?.takeIf { it.pool in visiblePools }?.let(::add)
            }
        }
    }

    /** Unix milliseconds. A renderer can stop an expired effect without waiting for another snapshot. */
    fun expiresAt(snapshot: CitySnapshot, signal: BuildingSignal): Long {
        val observedAt = instantOrNull(snapshot.updatedAt) ?: return 0L
        val snapshotDeadline = observedAt.plus(snapshotMaxAge)
        val signalDeadline = when (signal.kind) {
            BuildingSignalKind.LargeBuy -> instantOrNull(signal.observedAt)?.plus(tradeMaxAge) ?: return 0L
            BuildingSignalKind.NewPool -> {
                val building = snapshot.buildings.firstOrNull { it.pool == signal.pool } ?: return 0L
                val age = building.ageHours?.takeIf { it in 0.0..newPoolMaxAge.toHours().toDouble() }
                val createdAt = instantOrNull(building.poolCreatedAt)
                    ?: age?.let { observedAt.minusMillis((it * 3_600_000.0).toLong()) }
                    ?: return 0L
                createdAt.plus(newPoolMaxAge)
            }
            BuildingSignalKind.Active, BuildingSignalKind.Gain, BuildingSignalKind.Loss -> snapshotDeadline
        }
        return minOf(snapshotDeadline, signalDeadline).toEpochMilli()
    }

    private fun signalsFor(
        pool: CityBuilding,
        observedAt: Instant,
        now: Instant,
        source: MarketSource?,
    ): List<BuildingSignal> = buildList {
        fun signal(kind: BuildingSignalKind, label: String, strength: Float, timestamp: Instant = observedAt) {
            val provider = if (kind == BuildingSignalKind.LargeBuy) pool.largeBuySource ?: source else source
            add(BuildingSignal(pool.pool, pool.token, pool.symbol, kind, label, strength, timestamp.toString(), provider))
        }

        val buy = pool.largeBuyUsd
        val buyAt = instantOrNull(pool.largeBuyAt)
        if (buy != null && buy.isFinite() && buy >= MIN_BUY && buyAt != null &&
            isRecent(buyAt, now, tradeMaxAge) && buyAt <= observedAt.plus(clockTolerance)
        ) {
            signal(BuildingSignalKind.LargeBuy, "${usd(buy)} buy", intensity(buy, MIN_BUY, 100_000.0), buyAt)
        }

        val trades = pool.swapsLastHour()
        if (trades != null && trades >= MIN_TRADES_PER_HOUR) {
            signal(BuildingSignalKind.Active, "${count(trades)} swaps · 1h",
                intensity(trades.toDouble(), MIN_TRADES_PER_HOUR.toDouble(), 2_000.0))
        }

        val createdAt = instantOrNull(pool.poolCreatedAt)
        val ageHours = if (createdAt != null) {
            Duration.between(createdAt, now).seconds / 3_600.0
        } else pool.ageHours?.plus(Duration.between(observedAt, now).seconds.coerceAtLeast(0) / 3_600.0)
        if (pool.isNew && ageHours != null && ageHours in 0.0..newPoolMaxAge.toHours().toDouble()) {
            val age = when {
                ageHours < 1.0 / 60.0 -> "<1m"
                ageHours < 1.0 -> "${(ageHours * 60.0).roundToInt().coerceAtMost(59)}m"
                else -> "${ageHours.toInt()}h"
            }
            signal(BuildingSignalKind.NewPool, "New pool · $age", (1.0 - ageHours / 24.0).toFloat(), createdAt ?: observedAt)
        }

        val change = pool.priceChange24h
        if (change != null && change.isFinite() && abs(change) >= MIN_MOVE_PERCENT) {
            val kind = if (change > 0) BuildingSignalKind.Gain else BuildingSignalKind.Loss
            val percentage = if (abs(change) < 1_000.0) String.format(Locale.US, "%+.1f%%", change)
                else "${if (change > 0) "+" else "−"}${compact(abs(change))}%"
            signal(kind, "$percentage · 24h", intensity(abs(change), MIN_MOVE_PERCENT, 100.0))
        }
    }

    private fun isRecent(timestamp: Instant, now: Instant, maxAge: Duration): Boolean =
        timestamp >= now.minus(maxAge) && timestamp <= now.plus(clockTolerance)

    private fun instantOrNull(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }

    private fun intensity(value: Double, threshold: Double, full: Double): Float =
        (0.45 + 0.55 * (ln(value / threshold) / ln(full / threshold)).coerceIn(0.0, 1.0)).toFloat()

    private fun usd(value: Double): String = "$${compact(value)}"

    private fun count(value: Long): String = if (value < 1_000) value.toString() else compact(value.toDouble())

    private fun compact(value: Double): String {
        if (value >= 1_000_000_000_000) return String.format(Locale.US, "%.1e", value)
        val (scale, suffix) = when {
            value >= 1_000_000_000 -> 1_000_000_000.0 to "B"
            value >= 1_000_000 -> 1_000_000.0 to "M"
            value >= 1_000 -> 1_000.0 to "K"
            else -> 1.0 to ""
        }
        return String.format(Locale.US, "%.1f", value / scale).removeSuffix(".0") + suffix
    }

    private val BuildingSignalKind.priority: Int
        get() = when (this) {
            BuildingSignalKind.LargeBuy -> 0
            BuildingSignalKind.NewPool -> 1
            BuildingSignalKind.Gain, BuildingSignalKind.Loss -> 2
            BuildingSignalKind.Active -> 3
        }
}
