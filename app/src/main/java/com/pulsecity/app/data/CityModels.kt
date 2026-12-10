package com.pulsecity.app.data

import org.json.JSONArray
import org.json.JSONObject

data class CitySnapshot(
    val updatedAt: String,
    val sky: CitySky,
    val buildings: List<CityBuilding>,
    val marketSource: MarketSource? = null,
)

enum class MarketSource(val credit: String, val url: String) {
    CoinGecko("Powered by CoinGecko API", "https://www.coingecko.com/en/api/"),
    GeckoTerminal("Powered by GeckoTerminal", "https://www.geckoterminal.com/"),
    Mixed("CoinGecko API · GeckoTerminal", "https://www.coingecko.com/en/api/");

    companion object {
        internal fun combine(sources: Iterable<MarketSource?>): MarketSource? {
            val known = sources.filterNotNull().distinct()
            return if (known.size > 1) Mixed else known.singleOrNull()
        }

        internal fun parse(value: String?) = when (value) {
            "coingecko" -> CoinGecko
            "geckoterminal" -> GeckoTerminal
            "mixed" -> Mixed
            else -> null
        }
    }
}

data class CitySky(
    val fearGreed: Int?,
    val mood: String,
    val source: String = "unavailable",
    val marketChange24h: Double? = null,
)

data class CityBuilding(
    val id: String,
    val pool: String,
    val token: String,
    val symbol: String,
    val name: String,
    val volume24h: Double?,
    val liquidityUsd: Double?,
    val priceChange24h: Double?,
    val buys1h: Int?,
    val sells1h: Int?,
    val gtScore: Double?,
    val mintAuthority: Boolean?,
    val freezeAuthority: Boolean?,
    val isNew: Boolean,
    val ageHours: Double?,
    val priceUsd: Double? = null,
    val largeBuyUsd: Double? = null,
    val poolCreatedAt: String? = null,
    val largeBuyAt: String? = null,
    val marketSource: MarketSource? = null,
    val volume1h: Double? = null,
    val riskSource: MarketSource? = null,
    val largeBuySource: MarketSource? = null,
)

data class Candle(
    val timestamp: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double?,
)

data class TokenDetail(
    val updatedAt: String,
    val token: CityBuilding,
    val ohlcv: List<Candle>,
    val ohlcvCurrency: String = "usd",
    val isCached: Boolean = false,
    val ohlcvSource: String = if (ohlcv.isEmpty()) "unavailable" else "pool",
    val ohlcvProvider: MarketSource? = null,
)

data class PulseDistrict(
    val tokens: List<String> = emptyList(),
    val signedBy: String? = null,
    val signature: String? = null,
)

data class CitySettings(
    val theme: String = "market",
    val refreshMinutes: Int = 5,
    val chain: String = "solana:devnet",
    val seekerUnlocked: Boolean = false,
    val localWeatherEnabled: Boolean = false,
    val reduceMotion: Boolean = false,
) {
    val effectiveTheme: String
        get() = WallpaperStyle.fromKey(theme).takeIf { it.isAvailable(seekerUnlocked) }?.key ?: WallpaperStyle.Market.key
}

internal enum class WallpaperStyle(
    val key: String,
    val title: String,
    val description: String,
    val requiresSeeker: Boolean = false,
) {
    Market("market", "Market Pulse", "A skyline that follows market sentiment."),
    Harbor("harbor", "Golden Harbor", "Warm light across a coastal twilight."),
    Blueprint("blueprint", "Blueprint", "Cool contours and a luminous grid."),
    Night("night", "Midnight", "A dark skyline with softer highlights."),
    Neon("neon", "Neon Night", "Electric violet illuminates the city at night."),
    Porcelain("porcelain", "Porcelain Dawn", "A cobalt garden on glazed terraces beneath an ink-wash dawn."),
    Coast("coast", "Pacific Coast", "A harbor beside forested cliffs and coastal mist.", requiresSeeker = true),
    Alpine("alpine", "Alpine Lake", "A lakeside city below layered peaks and mountain haze.", requiresSeeker = true),
    Aurora("aurora", "Aurora Fjord", "A northern harbor lit by jade aurora and glacial ice.", requiresSeeker = true),
    Eclipse("eclipse", "Eclipse Atlas", "An obsidian city on bronze terraces under an annular eclipse.", requiresSeeker = true);

    fun isAvailable(seekerUnlocked: Boolean): Boolean = !requiresSeeker || seekerUnlocked

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: Market
    }
}

data class CityRefreshStatus(
    val isRefreshing: Boolean = false,
    val isCached: Boolean = false,
    val error: String? = null,
)

internal val solanaAddress = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")

internal fun JSONObject.toCitySnapshot(): CitySnapshot {
    val sky = optJSONObject("sky") ?: JSONObject()
    val provider = MarketSource.parse(text("source"))
    return CitySnapshot(
        updatedAt = getString("updatedAt"),
        sky = CitySky(
            fearGreed = sky.integer("fearGreed")?.takeIf { it <= 100 },
            mood = sky.optString("mood").takeIf { it in setOf("fear", "neutral", "greed") }
                ?: "neutral",
            source = sky.text("source") ?: "unavailable",
            marketChange24h = sky.number("marketChange24h"),
        ),
        buildings = getJSONArray("buildings").toBuildings(40, provider),
        marketSource = provider,
    )
}

internal fun JSONObject.toTokenDetail(): TokenDetail {
    val candles = optJSONArray("ohlcv")?.let { array ->
        (0 until minOf(array.length(), 72)).mapNotNull { index ->
            array.optJSONArray(index)?.toCandle()
        }.distinctBy(Candle::timestamp).sortedBy(Candle::timestamp)
    }.orEmpty()
    val scope = if (candles.isEmpty()) "unavailable" else text("ohlcvSource") ?: "pool"
    return TokenDetail(
        updatedAt = getString("updatedAt"),
        token = getJSONObject("token").toBuilding() ?: error("Token response contains no valid pool"),
        ohlcv = candles,
        ohlcvCurrency = text("ohlcvCurrency") ?: "usd",
        ohlcvSource = scope,
        ohlcvProvider = when (scope) {
            "coin" -> MarketSource.CoinGecko
            "pool" -> MarketSource.parse(text("ohlcvProvider"))?.takeUnless { it == MarketSource.Mixed }
            else -> null
        },
    )
}

internal fun JSONArray.toBuildings(limit: Int, provider: MarketSource? = null): List<CityBuilding> =
    (0 until minOf(length(), limit)).mapNotNull { optJSONObject(it)?.toBuilding(provider) }
        .distinctBy(CityBuilding::id)

private fun JSONObject.toBuilding(provider: MarketSource? = null): CityBuilding? {
    val pool = text("pool")?.takeIf(solanaAddress::matches) ?: return null
    val token = text("token")?.takeIf(solanaAddress::matches) ?: return null
    val symbol = text("symbol")?.take(24) ?: token.take(6)
    val poolSource = MarketSource.parse(text("source"))?.takeUnless { it == MarketSource.Mixed }
        ?: provider?.takeUnless { it == MarketSource.Mixed }
        ?: return null
    val riskSource = MarketSource.parse(text("riskSource"))?.takeUnless { it == MarketSource.Mixed }
    val largeBuySource = MarketSource.parse(text("largeBuySource"))?.takeUnless { it == MarketSource.Mixed }
    return CityBuilding(
        id = text("id") ?: pool,
        pool = pool,
        token = token,
        symbol = symbol,
        name = text("name")?.take(100) ?: symbol,
        volume24h = nonNegative("volume24h"),
        liquidityUsd = nonNegative("liquidityUsd"),
        priceChange24h = number("priceChange24h"),
        buys1h = integer("buys1h"),
        sells1h = integer("sells1h"),
        gtScore = riskSource?.let { nonNegative("gtScore")?.takeIf { score -> score <= 100.0 } },
        mintAuthority = riskSource?.let { opt("mintAuthority") as? Boolean },
        freezeAuthority = riskSource?.let { opt("freezeAuthority") as? Boolean },
        isNew = optBoolean("isNew"),
        ageHours = nonNegative("ageHours"),
        priceUsd = nonNegative("priceUsd"),
        largeBuyUsd = largeBuySource?.let { nonNegative("largeBuyUsd") },
        poolCreatedAt = text("poolCreatedAt"),
        largeBuyAt = largeBuySource?.let { text("largeBuyAt") },
        marketSource = poolSource,
        volume1h = nonNegative("volume1h"),
        riskSource = riskSource,
        largeBuySource = largeBuySource,
    )
}

private fun JSONArray.toCandle(): Candle? {
    val time = optLong(0, -1).takeIf { it > 0 } ?: return null
    val open = candleNumber(1) ?: return null
    val high = candleNumber(2) ?: return null
    val low = candleNumber(3) ?: return null
    val close = candleNumber(4) ?: return null
    return Candle(time, open, high, low, close, candleNumber(5))
}

private fun JSONArray.candleNumber(index: Int): Double? =
    optDouble(index).takeIf { it.isFinite() && it >= 0.0 }

private fun JSONObject.text(name: String): String? =
    (opt(name) as? String)?.trim()?.takeIf(String::isNotEmpty)

private fun JSONObject.number(name: String): Double? = optDouble(name).takeIf(Double::isFinite)

private fun JSONObject.nonNegative(name: String): Double? = number(name)?.takeIf { it >= 0.0 }

private fun JSONObject.integer(name: String): Int? = nonNegative(name)
    ?.takeIf { it <= Int.MAX_VALUE.toDouble() }
    ?.toInt()
