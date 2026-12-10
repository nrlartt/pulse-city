package com.pulsecity.app.city

import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySky
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.MarketSource
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CitySceneCreditTest {
    private val now = Instant.parse("2026-12-08T17:00:00Z")

    @Test fun creditsOnlyPoolsPlacedInTheScene() {
        val publicPools = (1..48).map { pool("public-$it", MarketSource.GeckoTerminal, 10_000.0 + it) }
        val excluded = pool("excluded", MarketSource.CoinGecko, 1.0)
        val district = pool("district", MarketSource.CoinGecko)
        val input = SceneInput(snapshot(publicPools + excluded, MarketSource.Mixed), districtBuildings = listOf(district))

        assertEquals(MarketSource.GeckoTerminal, CityScene.credit(input, now))
        assertEquals(MarketSource.Mixed, CityScene.credit(input.copy(watched = setOf(district.token)), now))
    }

    @Test fun cachedDistrictExtrasUseTheirOwnProvider() {
        val district = pool("district", MarketSource.CoinGecko)
        val input = SceneInput(snapshot(emptyList(), MarketSource.GeckoTerminal), setOf(district.token), listOf(district))

        assertEquals(MarketSource.CoinGecko, CityScene.credit(input, now))
        assertNull(CityScene.credit(input.copy(districtBuildings = listOf(district.copy(marketSource = null))), now))
    }

    @Test fun creditsSentimentAndRiskColorOnlyWhenRendered() {
        val primary = pool("risky", MarketSource.GeckoTerminal).copy(riskSource = MarketSource.CoinGecko, gtScore = 10.0)
        val input = SceneInput(snapshot(listOf(primary), MarketSource.GeckoTerminal))
        assertEquals(MarketSource.Mixed, CityScene.credit(input, now))

        val unfinished = primary.copy(isNew = true, liquidityUsd = null)
        val unfinishedSnapshot = snapshot(listOf(unfinished), MarketSource.GeckoTerminal)
        assertEquals(MarketSource.GeckoTerminal, CityScene.credit(input.copy(snapshot = unfinishedSnapshot), now))

        val sentiment = unfinishedSnapshot.copy(sky = CitySky(30, "fear", "fear-greed"))
        assertEquals(MarketSource.Mixed, CityScene.credit(input.copy(snapshot = sentiment), now))
    }

    @Test fun creditsLargeBuyParticlesEvenWithMotionReduced() {
        val pool = pool("buy", MarketSource.GeckoTerminal).copy(largeBuyUsd = 3000.0, largeBuySource = MarketSource.CoinGecko)
        val input = SceneInput(snapshot(listOf(pool), MarketSource.GeckoTerminal), reduceMotion = true)
        assertEquals(MarketSource.Mixed, CityScene.credit(input, now))
    }

    private fun snapshot(pools: List<CityBuilding>, source: MarketSource) =
        CitySnapshot(now.toString(), CitySky(null, "neutral"), pools, source)

    private fun pool(id: String, source: MarketSource, volume: Double = 0.0) = CityBuilding(
        id, id, "token-$id", "TKN", "Token", volume, 2_000.0, null, null, null,
        null, null, null, false, null, marketSource = source,
    )
}
