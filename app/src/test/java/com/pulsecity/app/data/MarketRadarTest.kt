package com.pulsecity.app.data

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarketRadarTest {
    @Test fun rankingsExcludeMissingSignalsAndKeepNegativeMoves() {
        val up = pool("up", 42.0, 8, 15)
        val down = pool("down", -91.0, 20, null)
        val missing = pool("missing", null, null, null)

        assertEquals(listOf(down, up), radarPools(listOf(up, down, missing), RadarMode.Movers))
        assertEquals(listOf(up), radarPools(listOf(up, down, missing), RadarMode.Activity))
        assertNull(down.swapsLastHour())
    }

    @Test fun searchPreservesExactPoolIdentityAndDeduplicatesRepeatedRows() {
        val first = pool("one", 3.0, 2, 1)
        val other = first.copy(id = "two", pool = "SecondPool", volume24h = 200.0)
        val rows = listOf(first, other, first)

        assertEquals(listOf(other, first), radarPools(rows, RadarMode.All, "test token"))
        assertEquals(listOf(other), radarPools(rows, RadarMode.All, "SecondPool"))
    }

    @Test fun alphaUsesTheCatalogAndFallsBackToFreshCityDataRatherThanMixingSnapshots() {
        val now = Instant.parse("2026-12-09T12:00:00Z")
        val cityPool = pool("city", 1.0, 40, 5)
        val catalogPool = pool("catalog", 2.0, 5, 40)
        val snapshot = CitySnapshot("2026-12-09T11:59:00Z", CitySky(null, "neutral"), listOf(cityPool))
        val catalog = RadarCatalog(listOf(catalogPool), ready = true, updatedAt = "2026-12-09T11:57:00Z")

        assertEquals(listOf(catalogPool), alphaFeed(snapshot, CityRefreshStatus(), catalog, now)?.pools)
        val fallback = alphaFeed(snapshot, CityRefreshStatus(), catalog.copy(cached = true), now)
        assertEquals(listOf(cityPool), fallback?.pools)
        assertEquals(false, fallback?.saved)
    }

    @Test fun alphaLabelsAgingDataAndHidesExpiredOrUnreliableSnapshots() {
        val now = Instant.parse("2026-12-09T12:00:00Z")
        val catalog = RadarCatalog(listOf(pool("catalog", 2.0, 5, 40)), ready = true)
        val aging = catalog.copy(updatedAt = "2026-12-09T11:50:00Z")

        assertEquals(true, alphaFeed(null, CityRefreshStatus(), aging, now)?.saved)
        for (time in listOf("2026-12-09T11:30:00Z", "2026-12-09T12:03:00Z", "invalid", null)) {
            assertNull(alphaFeed(null, CityRefreshStatus(), catalog.copy(updatedAt = time), now))
        }
    }

    private fun pool(id: String, change: Double?, buys: Int?, sells: Int?) = CityBuilding(
        id = id, pool = id, token = "TokenMint$id", symbol = "TST", name = "Test Token",
        volume24h = 10.0, liquidityUsd = null, priceChange24h = change, buys1h = buys, sells1h = sells,
        gtScore = null, mintAuthority = null, freezeAuthority = null, isNew = false, ageHours = null,
    )
}
