package com.pulsecity.app.city

import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySky
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.MarketSource
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildingActivityTest {
    private val now = Instant.parse("2026-12-08T17:00:00Z")

    @Test fun givesDistinctExactPoolsAndCitesTheirSource() {
        val buy = pool("same-token-a").copy(
            largeBuyUsd = 24_600.0,
            largeBuyAt = "2026-12-08T16:58:00Z",
            buys1h = 50,
            sells1h = 37,
            marketSource = MarketSource.CoinGecko,
        )
        val launched = pool("same-token-b").copy(isNew = true, poolCreatedAt = "2026-12-08T14:00:00Z")
        val gain = pool("gain").copy(priceChange24h = 18.45)
        val loss = pool("loss").copy(priceChange24h = -22.0)
        val active = pool("active").copy(buys1h = 200, sells1h = 228)

        val signals = BuildingActivity.select(snapshot(active, gain, buy, launched, loss), now)

        assertEquals(listOf("same-token-a", "same-token-b", "loss", "gain", "active"), signals.map { it.pool })
        assertEquals(signals, BuildingActivity.select(snapshot(loss, launched, buy, gain, active), now))
        assertEquals("$24.6K buy", signals.first().label)
        assertEquals("2026-12-08T16:58:00Z", signals.first().observedAt)
        assertEquals(MarketSource.CoinGecko, signals.first().source)
        assertEquals("New pool · 3h", signals[1].label)
        assertEquals(MarketSource.GeckoTerminal, signals[1].source)
        assertEquals("428 swaps · 1h", signals.last().label)
        assertTrue(signals.all { it.strength in 0.0f..1.0f })
    }

    @Test fun filtersIncompleteAndExpiredObservations() {
        val incomplete = pool("incomplete").copy(
            buys1h = 400,
            isNew = true,
            largeBuyUsd = 50_000.0,
            priceChange24h = Double.NaN,
        )
        val old = pool("old").copy(
            isNew = true,
            ageHours = 13.0,
            largeBuyUsd = 50_000.0,
            largeBuyAt = "2026-12-08T16:44:00Z",
            priceChange24h = 1.0,
        )
        assertTrue(BuildingActivity.select(snapshot(incomplete, old), now).isEmpty())

        val volatilePool = pool("volatile").copy(priceChange24h = 75.0)
        assertTrue(BuildingActivity.select(snapshot(volatilePool), now.plusSeconds(1_801)).isEmpty())
        assertTrue(BuildingActivity.select(snapshot(volatilePool).copy(updatedAt = "missing"), now).isEmpty())
        assertTrue(BuildingActivity.select(snapshot(volatilePool), now, limit = 0).isEmpty())
    }

    @Test fun creditsTradeProviderIndependentlyFromPoolProvider() {
        val buy = pool("buy").copy(
            largeBuyUsd = 4_000.0,
            largeBuyAt = now.minusSeconds(25).toString(),
            largeBuySource = MarketSource.CoinGecko,
            marketSource = MarketSource.GeckoTerminal,
        )
        val gain = pool("gain").copy(priceChange24h = 15.0, marketSource = MarketSource.GeckoTerminal)
        val signals = BuildingActivity.forScene(snapshot(buy, gain), setOf("buy", "gain"), emptySet(), now)

        assertEquals(listOf(MarketSource.CoinGecko, MarketSource.GeckoTerminal), signals.map { it.source })
        assertEquals(listOf("gain"), BuildingActivity.forScene(snapshot(buy, gain), setOf("gain"), emptySet(), now).map { it.pool })
    }

    @Test fun animationExpiresAtTheOldestRelevantDeadline() {
        val buy = pool("buy").copy(largeBuyUsd = 24_600.0, largeBuyAt = now.minusSeconds(870).toString())
        val launch = pool("launch").copy(isNew = true, ageHours = 11.75)
        val activity = pool("activity").copy(buys1h = 50, sells1h = 25)
        val snapshot = snapshot(buy, launch, activity)
        val byKind = BuildingActivity.select(snapshot, now).associateBy { it.kind }

        assertEquals(now.plusSeconds(30).toEpochMilli(), BuildingActivity.expiresAt(snapshot, byKind.getValue(BuildingSignalKind.LargeBuy)))
        assertEquals(now.plusSeconds(900).toEpochMilli(), BuildingActivity.expiresAt(snapshot, byKind.getValue(BuildingSignalKind.NewPool)))
        assertEquals(now.plusSeconds(1_800).toEpochMilli(), BuildingActivity.expiresAt(snapshot, byKind.getValue(BuildingSignalKind.Active)))
    }

    @Test fun givesPriorityOnlyToTheWatchedExactPoolWhenItHasAnObservation() {
        val publicMove = pool("public").copy(priceChange24h = 98.0)
        val watchedMove = pool("watched").copy(priceChange24h = 24.0)
        val quietWatch = pool("quiet").copy(priceChange24h = 1.0)
        val signals = BuildingActivity.select(snapshot(publicMove, watchedMove, quietWatch), now, 2, setOf("watched", "quiet"))

        assertEquals(listOf("watched", "public"), signals.map { it.pool })
        assertEquals("public", BuildingActivity.select(snapshot(publicMove, quietWatch), now, 1, setOf("quiet")).single().pool)
    }

    private fun snapshot(vararg buildings: CityBuilding) = CitySnapshot(
        now.toString(), CitySky(null, "neutral"), buildings.toList(), MarketSource.GeckoTerminal,
    )

    private fun pool(address: String) = CityBuilding(
        id = address, pool = address, token = "same-token", symbol = "TKN", name = "Token",
        volume24h = null, liquidityUsd = null, priceChange24h = null, buys1h = null, sells1h = null,
        gtScore = null, mintAuthority = null, freezeAuthority = null, isNew = false, ageHours = null,
    )
}
