package com.pulsecity.app.data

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

    private fun pool(id: String, change: Double?, buys: Int?, sells: Int?) = CityBuilding(
        id = id, pool = id, token = "TokenMint$id", symbol = "TST", name = "Test Token",
        volume24h = 10.0, liquidityUsd = null, priceChange24h = change, buys1h = buys, sells1h = sells,
        gtScore = null, mintAuthority = null, freezeAuthority = null, isNew = false, ageHours = null,
    )
}
