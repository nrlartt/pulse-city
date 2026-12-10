package com.pulsecity.app.data

import java.time.Duration
import java.time.Instant

internal data class AlphaFeed(
    val pools: List<CityBuilding>,
    val source: MarketSource?,
    val observedAt: Instant,
    val saved: Boolean,
)

internal fun alphaFeed(
    snapshot: CitySnapshot?,
    refresh: CityRefreshStatus,
    catalog: RadarCatalog,
    now: Instant,
): AlphaFeed? {
    val market = alphaFeed(catalog.pools, catalog.source, catalog.updatedAt, catalog.cached, now)
    val city = snapshot?.let {
        alphaFeed(it.buildings, it.marketSource, it.updatedAt, refresh.isCached, now)
    }
    return market?.takeUnless(AlphaFeed::saved)
        ?: city?.takeUnless(AlphaFeed::saved)
        ?: listOfNotNull(market, city).maxByOrNull(AlphaFeed::observedAt)
}

private fun alphaFeed(
    pools: List<CityBuilding>,
    source: MarketSource?,
    timestamp: String?,
    cached: Boolean,
    now: Instant,
): AlphaFeed? {
    if (pools.isEmpty() || timestamp == null) return null
    val observedAt = runCatching { Instant.parse(timestamp) }.getOrNull() ?: return null
    val age = Duration.between(observedAt, now)
    if (age < Duration.ofMinutes(-2) || age >= Duration.ofMinutes(30)) return null
    return AlphaFeed(pools, source, observedAt, saved = cached || age >= Duration.ofMinutes(10))
}
