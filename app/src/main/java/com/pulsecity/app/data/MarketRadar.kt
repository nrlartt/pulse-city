package com.pulsecity.app.data

import kotlin.math.abs

internal enum class RadarMode { Movers, Launches, Activity, All }

internal const val MIN_RADAR_QUERY_LENGTH = 2
internal const val MAX_RADAR_QUERY_LENGTH = 80
internal const val MAX_RADAR_POOLS = 120

internal data class RadarCatalog(
    val pools: List<CityBuilding> = emptyList(),
    val source: MarketSource? = null,
    val loading: Boolean = false,
    val error: Boolean = false,
    val ready: Boolean = false,
    val cached: Boolean = false,
    val updatedAt: String? = null,
)

internal fun CityBuilding.swapsLastHour(): Long? {
    val buys = buys1h ?: return null
    val sells = sells1h ?: return null
    return buys.toLong() + sells
}

internal fun radarPools(buildings: List<CityBuilding>, mode: RadarMode, query: String = ""): List<CityBuilding> {
    val volumeOrder = compareByDescending<CityBuilding> { it.volume24h }.thenBy { it.pool }
    // Entries with a missing signal stay visible in All and remain outside that ranked view.
    val ranked = when (mode) {
        RadarMode.Movers -> buildings.filter { it.priceChange24h?.let { change -> change.isFinite() && change != 0.0 } == true }
            .sortedWith(compareByDescending<CityBuilding> { abs(checkNotNull(it.priceChange24h)) }.then(volumeOrder))
        RadarMode.Launches -> buildings.filter { it.isNew && (it.ageHours ?: Double.POSITIVE_INFINITY) in 0.0..48.0 }
            .sortedWith(compareBy<CityBuilding> { it.ageHours }.then(volumeOrder))
        RadarMode.Activity -> buildings.filter { (it.swapsLastHour() ?: 0L) > 0L }
            .sortedWith(compareByDescending<CityBuilding> { it.swapsLastHour() }.then(volumeOrder))
        RadarMode.All -> {
            val term = query.trim()
            buildings.filter {
                term.isEmpty() || it.symbol.contains(term, ignoreCase = true) || it.name.contains(term, ignoreCase = true) ||
                    it.token.contains(term) || it.pool.contains(term)
            }.sortedWith(volumeOrder)
        }
    }
    return ranked.distinctBy(CityBuilding::pool)
}
