package com.pulsecity.app.data

internal const val ALPHA_MIN_LIQUIDITY_USD = 50_000.0
internal const val ALPHA_MIN_VOLUME_24H_USD = 25_000.0
internal const val ALPHA_MIN_SWAPS_1H = 30L
internal const val ALPHA_MIN_SIDE_SHARE = 0.65
internal const val ALPHA_MIN_VOLUME_TO_LIQUIDITY = 2.0
internal const val ALPHA_MIN_VOLUME_1H_USD = 10_000.0
internal const val ALPHA_MIN_PREVIOUS_23H_VOLUME_USD = 10_000.0
internal const val ALPHA_MIN_HOURLY_VOLUME_MULTIPLE = 2.5
internal const val ALPHA_MAX_NEW_POOL_AGE_HOURS = 24.0
internal const val ALPHA_MIN_NEW_POOL_SWAPS_1H = 60L
internal const val MAX_ALPHA_SIGNALS = 6
internal const val MAX_ALPHA_SIGNALS_PER_KIND = 2

internal enum class AlphaSignalKind { BuyPressure, SellPressure, VolumeSurge, HighTurnover, NewPoolActivity }

internal data class AlphaSignal(
    val pool: CityBuilding,
    val kind: AlphaSignalKind,
    val swapsLastHour: Long,
    val buyShare: Double,
    val volumeToLiquidity: Double,
    val hourlyVolumeMultiple: Double?,
)

private val activityOrder = compareByDescending<AlphaSignal> { it.swapsLastHour }
    .thenByDescending { it.pool.liquidityUsd }
    .thenBy { it.pool.pool }

internal fun marketAlpha(buildings: List<CityBuilding>): List<AlphaSignal> =
    buildings.mapNotNull(CityBuilding::toAlphaSignal)
        .sortedWith(compareByDescending<AlphaSignal> { it.pool.liquidityUsd }.then(activityOrder))
        .distinctBy { it.pool.pool }
        .distinctBy { it.pool.token }
        .groupBy(AlphaSignal::kind)
        .values
        .flatMap { it.sortedWith(activityOrder).take(MAX_ALPHA_SIGNALS_PER_KIND) }
        .sortedWith(activityOrder)
        .take(MAX_ALPHA_SIGNALS)

private fun CityBuilding.toAlphaSignal(): AlphaSignal? {
    val liquidity = liquidityUsd?.takeIf { it.isFinite() && it >= ALPHA_MIN_LIQUIDITY_USD } ?: return null
    val volume = volume24h?.takeIf { it.isFinite() && it >= ALPHA_MIN_VOLUME_24H_USD } ?: return null
    val buys = buys1h?.takeIf { it >= 0 } ?: return null
    val sells = sells1h?.takeIf { it >= 0 } ?: return null
    val swaps = buys.toLong() + sells
    if (swaps < ALPHA_MIN_SWAPS_1H) return null
    val buyShare = buys.toDouble() / swaps
    val sellShare = sells.toDouble() / swaps
    val volumeToLiquidity = volume / liquidity
    val hourlyVolumeMultiple = hourlyVolumeMultiple(volume)
    val age = ageHours ?: Double.POSITIVE_INFINITY
    val kind = when {
        age in 0.0..ALPHA_MAX_NEW_POOL_AGE_HOURS && swaps >= ALPHA_MIN_NEW_POOL_SWAPS_1H ->
            AlphaSignalKind.NewPoolActivity
        hourlyVolumeMultiple != null && hourlyVolumeMultiple >= ALPHA_MIN_HOURLY_VOLUME_MULTIPLE ->
            AlphaSignalKind.VolumeSurge
        buyShare >= ALPHA_MIN_SIDE_SHARE -> AlphaSignalKind.BuyPressure
        sellShare >= ALPHA_MIN_SIDE_SHARE -> AlphaSignalKind.SellPressure
        volumeToLiquidity >= ALPHA_MIN_VOLUME_TO_LIQUIDITY -> AlphaSignalKind.HighTurnover
        else -> return null
    }
    return AlphaSignal(this, kind, swaps, buyShare, volumeToLiquidity, hourlyVolumeMultiple)
}

private fun CityBuilding.hourlyVolumeMultiple(dailyVolume: Double): Double? {
    val age = ageHours?.takeIf(Double::isFinite) ?: return null
    if (age < 24.0) return null
    val latestHour = volume1h?.takeIf { it.isFinite() && it >= ALPHA_MIN_VOLUME_1H_USD } ?: return null
    val previousHours = dailyVolume - latestHour
    if (previousHours < ALPHA_MIN_PREVIOUS_23H_VOLUME_USD) return null
    return (latestHour / (previousHours / 23)).takeIf(Double::isFinite)
}
