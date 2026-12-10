package com.pulsecity.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketAlphaTest {
    @Test fun ranksObservableSignalsWithExactWindowsAndEvidence() {
        val buy = pool("buy", 65, 35)
        val sell = pool("sell", 14, 26)
        val turnover = pool("turnover", 30, 30).copy(volume24h = 200_000.0)
        val launch = pool("launch", 55, 5).copy(ageHours = 12.0, isNew = true)
        val surge = pool("surge", 70, 30).copy(volume24h = 100_000.0, volume1h = 10_000.0)

        val signals = marketAlpha(listOf(sell, buy, turnover, launch, surge))

        assertEquals(
            listOf(
                AlphaSignalKind.BuyPressure,
                AlphaSignalKind.VolumeSurge,
                AlphaSignalKind.NewPoolActivity,
                AlphaSignalKind.HighTurnover,
                AlphaSignalKind.SellPressure,
            ),
            signals.map(AlphaSignal::kind),
        )
        assertEquals(100L, signals[0].swapsLastHour)
        assertEquals(0.65, signals[0].buyShare, 0.0001)
        assertEquals(10_000.0 / (90_000.0 / 23), signals[1].hourlyVolumeMultiple ?: 0.0, 0.0001)
        assertEquals(2.0, signals[3].volumeToLiquidity, 0.0001)
    }

    @Test fun ignoresThinUnremarkableOrIncompletePoolRows() {
        val concentrated = pool("qualified", 60, 10)
        val rows = listOf(
            concentrated.copy(liquidityUsd = 49_999.0),
            concentrated.copy(volume24h = 24_999.0),
            concentrated.copy(liquidityUsd = Double.POSITIVE_INFINITY),
            concentrated.copy(liquidityUsd = null),
            concentrated.copy(volume24h = Double.NaN),
            concentrated.copy(buys1h = null),
            concentrated.copy(sells1h = -1),
            pool("tiny-count", 29, 0),
            pool("unremarkable", 30, 30),
            pool("young-low-activity", 25, 25).copy(ageHours = 0.5, isNew = true),
        )

        assertTrue(marketAlpha(rows).isEmpty())
    }

    @Test fun ignoresVolumeSurgeWithoutAFullAndConsistentBaseline() {
        val active = pool("active", 65, 35)
        val rows = listOf(
            active.copy(volume1h = null),
            active.copy(volume1h = 9_999.0),
            active.copy(volume1h = 90_001.0),
            active.copy(volume1h = 100_001.0),
            active.copy(volume1h = Double.POSITIVE_INFINITY),
            active.copy(volume1h = 50_000.0, ageHours = null),
            active.copy(volume1h = 50_000.0, ageHours = 23.9),
        )

        rows.forEach { pool ->
            val signal = marketAlpha(listOf(pool)).single()
            assertNull(signal.hourlyVolumeMultiple)
            assertTrue(signal.kind != AlphaSignalKind.VolumeSurge)
        }
    }

    @Test fun prioritizesDeeperPoolsAndKeepsAShortDiverseList() {
        val pressure = List(10) { i -> pool("buy-$i", 1_000 + i, 10) }
        val deeper = pressure.last().copy(
            id = "deeper", pool = "deeper", liquidityUsd = 110_000.0, buys1h = 1_008,
        )
        val sell = List(3) { i -> pool("sell-$i", 5, 100 + i) }
        val launch = List(3) { i -> pool("launch-$i", 30, 30 + i).copy(ageHours = 1.0) }
        val signals = marketAlpha(pressure + deeper + deeper + sell + launch)

        assertEquals(MAX_ALPHA_SIGNALS, signals.size)
        assertEquals(6, signals.map { it.pool.token }.distinct().size)
        assertEquals(6, signals.map { it.pool.pool }.distinct().size)
        assertEquals(listOf("deeper", "buy-8"), signals.take(2).map { it.pool.pool })
        assertTrue(signals.groupingBy(AlphaSignal::kind).eachCount().values.all { it == MAX_ALPHA_SIGNALS_PER_KIND })
    }

    private fun pool(id: String, buys: Int, sells: Int) = CityBuilding(
        id = id, pool = id, token = "Mint$id", symbol = id, name = "Test Token",
        volume24h = 100_000.0, liquidityUsd = 100_000.0, priceChange24h = 10.0,
        buys1h = buys, sells1h = sells, gtScore = null, mintAuthority = null,
        freezeAuthority = null, isNew = false, ageHours = 72.0,
    )
}
