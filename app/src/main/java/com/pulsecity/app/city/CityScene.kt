package com.pulsecity.app.city

import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySky
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.WallpaperStyle
import com.pulsecity.app.data.WeatherCondition
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal data class SceneInput(
    val snapshot: CitySnapshot? = null,
    val watched: Set<String> = emptySet(),
    val districtBuildings: List<CityBuilding> = emptyList(),
    val theme: WallpaperStyle = WallpaperStyle.Market,
    val weather: LocalWeather? = null,
    val reduceMotion: Boolean = false,
    val zoneId: ZoneId? = null,
)

internal data class Rgb(val r: Float, val g: Float, val b: Float) {
    constructor(hex: Int) : this(
        ((hex shr 16) and 255) / 255f,
        ((hex shr 8) and 255) / 255f,
        (hex and 255) / 255f,
    )

    fun intensity(scale: Float) = Rgb(r * scale, g * scale, b * scale)
}

internal data class PickTarget(
    val token: String,
    val pool: String,
    val x: Float,
    val z: Float,
    val halfWidth: Float,
    val halfDepth: Float,
    val height: Float,
    val paneY: Float,
    val roofLightY: Float?,
)

internal data class CityGeometry(
    val blocks: FloatArray,
    val buildings: FloatArray,
    val beacons: FloatArray,
    val sparks: FloatArray,
    val picks: List<PickTarget>,
    val atmosphere: CityAtmosphere,
    val credit: MarketSource?,
    val activity: List<BuildingSignal>,
)

internal fun CitySky.marketSignal(): Float? = when (source) {
    "fear-greed" -> fearGreed?.takeIf { it in 0..100 }?.let { (it - 50f) / 50f }
    "market-change" -> marketChange24h?.takeIf(Double::isFinite)?.div(5.0)?.coerceIn(-1.0, 1.0)?.toFloat()
    else -> null
}

internal enum class SceneTheme(val shaderId: Float, val artwork: String? = null) {
    Market(0f), Harbor(1f), Blueprint(2f), Night(3f), Neon(4f),
    Aurora(5f, "artwork/aurora.webp"), Porcelain(6f, "artwork/porcelain.webp"), Eclipse(7f, "artwork/eclipse.webp"),
    Coast(8f, "artwork/coast.webp"), Alpine(9f, "artwork/alpine.webp"),
}

internal enum class SceneWeather(val shaderId: Float) {
    None(0f), Clear(1f), Cloudy(2f), Fog(3f), Rain(4f), Storm(5f), Snow(6f),
}

internal data class CityAtmosphere(
    val theme: SceneTheme,
    val weather: SceneWeather,
    val marketLight: Float,
    val snowCover: Float,
    val fallingSnow: Boolean,
) {
    companion object {
        fun from(input: SceneInput): CityAtmosphere {
            val theme = when (input.theme) {
                WallpaperStyle.Market -> SceneTheme.Market
                WallpaperStyle.Harbor -> SceneTheme.Harbor
                WallpaperStyle.Blueprint -> SceneTheme.Blueprint
                WallpaperStyle.Night -> SceneTheme.Night
                WallpaperStyle.Neon -> SceneTheme.Neon
                WallpaperStyle.Aurora -> SceneTheme.Aurora
                WallpaperStyle.Porcelain -> SceneTheme.Porcelain
                WallpaperStyle.Eclipse -> SceneTheme.Eclipse
                WallpaperStyle.Coast -> SceneTheme.Coast
                WallpaperStyle.Alpine -> SceneTheme.Alpine
            }
            val reported = when (input.weather?.condition) {
                WeatherCondition.CLEAR -> SceneWeather.Clear
                WeatherCondition.CLOUDY -> SceneWeather.Cloudy
                WeatherCondition.FOG -> SceneWeather.Fog
                WeatherCondition.RAIN -> SceneWeather.Rain
                WeatherCondition.STORM -> SceneWeather.Storm
                WeatherCondition.SNOW -> SceneWeather.Snow
                null -> null
            }
            return CityAtmosphere(
                theme = theme,
                weather = reported ?: SceneWeather.None,
                marketLight = input.snapshot?.sky?.marketSignal() ?: 0f,
                snowCover = sqrt(((input.weather?.snowDepthCm ?: 0) / 20f).coerceIn(0f, 1f)),
                fallingSnow = reported == SceneWeather.Snow || (input.weather?.snowfallCm ?: 0.0) > 0.0,
            )
        }
    }
}

internal object CityScene {
    const val BOX_FLOATS = 12
    const val SPARK_FLOATS = 9
    const val PLATFORM_TOP = -.01f
    const val PLATFORM_MATERIAL = 9f
    private const val PLAZA_LEVEL = .03f
    private const val TOWER_BASE = .14f
    private const val ROOF_LIGHT_OFFSET = .49f
    private const val GRID = 3.42f

    private data class Site(val x: Float, val z: Float)

    private data class PlacedPool(val building: CityBuilding, val site: Site, val watched: Boolean) {
        val construction = ConstructionStage.forLiquidity(building.liquidityUsd).takeIf { building.isNew }
        val hasRiskColor = (construction == null || construction.progress != null) &&
            (building.mintAuthority == true || building.freezeAuthority == true || (building.gtScore ?: 100.0) < 45.0)
    }

    private data class SceneMarket(
        val placed: List<PlacedPool>, val source: MarketSource?, val activity: List<BuildingSignal>,
    )

    private data class Palette(
        val water: Rgb, val island: Rgb, val lot: Rgb, val district: Rgb, val staging: Rgb,
        val shore: Rgb, val road: Rgb, val gain: Rgb, val loss: Rgb, val neutral: Rgb,
    )

    private val marketPalette = Palette(Rgb(0x0b1727), Rgb(0x182338), Rgb(0x222d40), Rgb(0x392e53),
        Rgb(0x2d3340), Rgb(0x40c2d1), Rgb(0x526673), Rgb(0x49e8c5), Rgb(0xfa6a7b), Rgb(0x7b9cab))
    private val harborPalette = Palette(Rgb(0x291b33), Rgb(0x3d2b3c), Rgb(0x59404c), Rgb(0x604362),
        Rgb(0x634b47), Rgb(0xfcc076), Rgb(0xf4ac7d), Rgb(0x7ef4cf), Rgb(0xff7f75), Rgb(0xe9ae81))
    private val blueprintPalette = Palette(Rgb(0x071d38), Rgb(0x0b3056), Rgb(0x154875), Rgb(0x243e72),
        Rgb(0x1e4265), Rgb(0x71dcfb), Rgb(0x46abd6), Rgb(0x6df8e0), Rgb(0xff829d), Rgb(0x87b9e7))
    private val nightPalette = Palette(Rgb(0x091025), Rgb(0x121930), Rgb(0x1a2745), Rgb(0x302953),
        Rgb(0x26334a), Rgb(0x9aa9f2), Rgb(0x53648a), Rgb(0x57d9bd), Rgb(0xee758d), Rgb(0x859bc8))
    private val neonPalette = Palette(Rgb(0x140d30), Rgb(0x251d43), Rgb(0x322754), Rgb(0x4a3169),
        Rgb(0x463850), Rgb(0xa982ff), Rgb(0x7652bd), Rgb(0x52fdd9), Rgb(0xf961aa), Rgb(0xa99cec))
    private val auroraPalette = Palette(Rgb(0x052e38), Rgb(0x173644), Rgb(0x234552), Rgb(0x403b62),
        Rgb(0x2c444e), Rgb(0x74ead4), Rgb(0x4ea7b1), Rgb(0x78f5bd), Rgb(0xff8d9c), Rgb(0x9fc6dc))
    private val porcelainPalette = Palette(Rgb(0x3f678e), Rgb(0xb7c6d2), Rgb(0xd3dbcF), Rgb(0x7d8bb4),
        Rgb(0xa5b5ca), Rgb(0x6995b1), Rgb(0x405d91), Rgb(0x187e70), Rgb(0xb6564b), Rgb(0x466a98))
    private val eclipsePalette = Palette(Rgb(0x491f16), Rgb(0x3a2728), Rgb(0x55423a), Rgb(0x53333d),
        Rgb(0x543a35), Rgb(0xfc9e53), Rgb(0xdfad78), Rgb(0x9ddeac), Rgb(0xff8659), Rgb(0xe1ad75))
    private val coastPalette = Palette(Rgb(0x24494a), Rgb(0x34434a), Rgb(0x59645d), Rgb(0x514c67),
        Rgb(0x505c55), Rgb(0x8bc9be), Rgb(0x93957e), Rgb(0x9cf1bf), Rgb(0xffa387), Rgb(0x97b4ab))
    private val alpinePalette = Palette(Rgb(0x374460), Rgb(0x535469), Rgb(0x777c8e), Rgb(0x585374),
        Rgb(0x6b657c), Rgb(0xa8b8e7), Rgb(0x9a94a5), Rgb(0xb5e5cf), Rgb(0xf596a9), Rgb(0xafc0db))

    private val sites = (-3..2).flatMap { row ->
        (-3..2).map { column -> Site((column + .5f) * GRID, (row + .5f) * GRID) }
    }.sortedBy { it.x * it.x + it.z * it.z + it.z * .25f }
    private val districtSites = (0..3).flatMap { row ->
        (0..2).map { column -> Site(13.8f + column * 2.45f, -5.6f + row * 2.75f) }
    }
    private val stagingSites = (0..11).map { index ->
        Site(-9.5f + (index % 6) * 3.8f, -13.3f - (index / 6) * 3.2f)
    }

    fun credit(input: SceneInput, now: Instant = Instant.now()): MarketSource? = market(input, now).source

    private fun market(input: SceneInput, now: Instant = Instant.now()): SceneMarket {
        val snapshot = input.snapshot
        val feed = snapshot?.buildings.orEmpty()
        val pools = (feed + input.districtBuildings.filter { it.token in input.watched })
            .distinctBy { it.pool }.sortedWith(compareByDescending<CityBuilding> { it.volume24h ?: 0.0 }.thenBy { it.pool })
        val district = pools.filter { it.token in input.watched }.distinctBy { it.token }.take(districtSites.size)
        val districtPools = district.mapTo(HashSet(), CityBuilding::pool)
        val ranked = pools.filterNot { it.pool in districtPools }
        val volumeMedian = ranked.getOrNull(ranked.size / 2)?.volume24h ?: 0.0
        val staged = ranked.filter { it.isNew && (it.volume24h ?: 0.0) <= max(2_000.0, volumeMedian) }
            .take(stagingSites.size)
        val stagedPools = staged.mapTo(HashSet(), CityBuilding::pool)
        val downtown = ranked.filterNot { it.pool in stagedPools }.take(sites.size)
        val spareStaging = ranked.filterNot { it in downtown || it.pool in stagedPools }
        val placed = district.zip(districtSites) { pool, site -> PlacedPool(pool, site, true) } +
            downtown.zip(sites) { pool, site -> PlacedPool(pool, site, false) } +
            (staged + spareStaging).zip(stagingSites) { pool, site -> PlacedPool(pool, site, false) }
        val activity = if (snapshot == null || input.reduceMotion) emptyList() else {
            val visiblePools = placed.mapTo(HashSet()) { it.building.pool }
            BuildingActivity.forScene(snapshot, visiblePools, districtPools, now)
        }
        val feedPools = feed.mapTo(HashSet(), CityBuilding::pool)
        val source = MarketSource.combine(buildList {
            for (lot in placed) {
                val pool = lot.building
                val provider = pool.marketSource ?: snapshot?.marketSource.takeIf { pool.pool in feedPools }
                add(provider)
                if (lot.hasRiskColor) add(pool.riskSource ?: provider)
                if ((pool.largeBuyUsd ?: 0.0) > 0.0) add(pool.largeBuySource)
            }
            if (snapshot?.sky?.marketSignal() != null) add(MarketSource.CoinGecko)
            addAll(activity.map(BuildingSignal::source))
        })
        return SceneMarket(placed, source, activity)
    }

    fun build(input: SceneInput): CityGeometry {
        val blocks = mutableListOf<Float>()
        val buildings = mutableListOf<Float>()
        val beacons = mutableListOf<Float>()
        val sparks = mutableListOf<Float>()
        val picks = mutableListOf<PickTarget>()
        val market = market(input)
        val atmosphere = CityAtmosphere.from(input)
        val palette = when (atmosphere.theme) {
            SceneTheme.Market -> marketPalette
            SceneTheme.Harbor -> harborPalette
            SceneTheme.Blueprint -> blueprintPalette
            SceneTheme.Night -> nightPalette
            SceneTheme.Neon -> neonPalette
            SceneTheme.Aurora -> auroraPalette
            SceneTheme.Porcelain -> porcelainPalette
            SceneTheme.Eclipse -> eclipsePalette
            SceneTheme.Coast -> coastPalette
            SceneTheme.Alpine -> alpinePalette
        }
        val coastAccent = palette.shore
        blocks.box(0f, -.92f, 0f, 280f, .32f, 280f, palette.water, material = 6f)
        blocks.box(1.1f, PLATFORM_TOP - .47f, -1.2f, 27f, .94f, 25.1f, palette.island, material = PLATFORM_MATERIAL)
        blocks.box(16.1f, -.44f, -1.4f, 8.7f, .84f, 12.3f, palette.district.intensity(.80f), material = 5f)
        blocks.box(.0f, -.43f, -14.65f, 23.5f, .8f, 6.7f, palette.staging.intensity(.65f), material = 5f)
        for (feature in ArtLandscape.scenery(atmosphere.theme)) {
            blocks.box(feature.x, feature.y, feature.z, feature.width, feature.height, feature.depth, feature.color,
                material = feature.material)
        }
        for (site in sites) {
            blocks.box(site.x, PLAZA_LEVEL, site.z, 2.94f, .15f, 2.94f, palette.lot, material = 7f)
            val cornerTint = if (site.x > 0f) coastAccent else palette.neutral
            for (corner in listOf(-1f, 1f)) {
                blocks.box(site.x + corner * 1.4f, .18f, site.z + 1.4f, .085f, .2f, .085f, cornerTint, material = 2f)
            }
        }
        for (site in districtSites) {
            blocks.box(site.x, PLAZA_LEVEL, site.z, 2.16f, .13f, 2.43f, palette.district, material = 7f)
        }
        for (site in stagingSites) {
            blocks.box(site.x, PLAZA_LEVEL, site.z, 3.17f, .13f, 2.64f, palette.staging, material = 7f)
        }
        for (step in -8..13) {
            blocks.box(step * 1.48f, .012f, .025f, .66f, .025f, .04f, palette.road, material = 2f)
        }
        for (step in -7..7) {
            blocks.box(.02f, .013f, step * 1.48f, .04f, .025f, .66f, palette.road, material = 2f)
        }
        for (edge in listOf(-1f, 1f)) {
            val z = -1.2f + edge * 12.45f
            blocks.box(1.1f, -.075f, z, 26.8f, .1f, .07f, coastAccent, material = 2f)
            blocks.box(1.1f + edge * 13.37f, -.075f, -1.2f, .07f, .1f, 24.9f, coastAccent, material = 2f)
        }
        for (berth in 0..5) {
            val x = -10f + berth * 3.26f
            blocks.box(x, -.36f, 12.1f, .61f, .34f, 2.4f, palette.lot.intensity(1.15f), material = 5f)
            blocks.box(x, -.19f, 13.24f, .61f, .045f, .075f, coastAccent, material = 2f)
        }
        if (atmosphere.theme == SceneTheme.Harbor) addHarborLights(blocks, palette)

        if (market.placed.isEmpty()) {
            // A quiet city can render before the first snapshot. These structures have no token or metrics.
            sites.take(28).forEachIndexed { index, site ->
                val seed = hash(index * 97531 + 6671)
                val height = .75f + seed * seed * (2.4f + 6.7f * (1f - index / 29f))
                val accent = (if (index % 6 == 1) palette.neutral else palette.gain).intensity(.44f)
                tower(buildings, blocks, beacons, sparks, site, null, height, 1.18f + seed * .54f, accent, seed, false, null, false)
            }
            return geometry(blocks, buildings, beacons, sparks, picks, atmosphere, market)
        }

        for (lot in market.placed) {
            val (building, site, watched) = lot
            val seed = hash(building.pool.hashCode())
            val height = (.72 + 8.1 * logarithm(building.volume24h ?: 0.0, 1_000.0, 8_000_000.0)).toFloat()
            val width = (.78 + 1.60 * logarithm(building.liquidityUsd ?: 0.0, 750.0, 750_000.0)).toFloat()
            val change = building.priceChange24h ?: 0.0
            val strength = .42f + .58f * sqrt((abs(change) / 35).coerceIn(0.0, 1.0)).toFloat()
            val accent = when {
                change > 0 -> palette.gain.intensity(strength)
                change < 0 -> palette.loss.intensity(strength * .76f)
                else -> palette.neutral.intensity(.62f)
            }
            val maxWidth = if (watched) min(width, 1.94f) else width
            val construction = lot.construction
            tower(buildings, blocks, beacons, sparks, site, building, height, maxWidth, accent, seed, watched, construction, lot.hasRiskColor)
            val coreFraction = if (construction == null) 1f else construction.progress ?: 0f
            val roofLightY = (TOWER_BASE + height + ROOF_LIGHT_OFFSET).takeIf { watched }
            picks += PickTarget(building.token, building.pool, site.x, site.z, maxWidth * .55f, maxWidth * .47f,
                roofLightY?.plus(.18f) ?: height + .4f, TOWER_BASE + height * coreFraction * .68f, roofLightY)
        }
        return geometry(blocks, buildings, beacons, sparks, picks, atmosphere, market)
    }

    private fun addHarborLights(blocks: MutableList<Float>, palette: Palette) {
        for (lamp in 0..7) {
            val x = -10.85f + lamp * 3.35f
            blocks.box(x, .41f, 10.98f, .065f, .85f, .065f, Rgb(0x9f7481), material = 2f)
            blocks.box(x, .87f, 10.98f, .16f, .11f, .18f, palette.shore, material = 2f)
            blocks.box(x, .945f, 10.98f, .21f, .045f, .23f, Rgb(0x8d6975), material = 2f)
        }
        for (marker in 0..5) {
            val x = -11f + marker * 4.15f
            val z = 15.8f + (marker % 2) * .72f
            blocks.box(x, -.68f, z, .27f, .25f, .27f, palette.island, material = 2f)
            blocks.box(x, -.52f, z, .12f, .08f, .12f, palette.shore, material = 2f)
        }
    }

    private fun tower(
        buildings: MutableList<Float>,
        boxes: MutableList<Float>,
        beacons: MutableList<Float>,
        sparks: MutableList<Float>,
        site: Site,
        building: CityBuilding?,
        height: Float,
        width: Float,
        accent: Rgb,
        seed: Float,
        watched: Boolean,
        construction: ConstructionStage?,
        risky: Boolean,
    ) {
        val depth = width * .84f
        val x = site.x
        val z = site.z
        val floor = TOWER_BASE
        val base = if (watched) Rgb(0x8263f1) else accent
        boxes.box(x + .23f, floor - .02f, z + .22f, width + .64f, .022f, depth + .62f, Rgb(0x0d1724))
        boxes.box(x, floor + .025f, z, width + .24f, .13f, depth + .24f, Rgb(0x324257))
        boxes.box(x, floor + .08f, z, width + .21f, .048f, depth + .21f, base, material = 2f)
        if (construction != null) {
            val metal = if (construction.progress == null) Rgb(0x627384) else Rgb(0xbc9668)
            val progressY = floor + height * (construction.progress ?: 0f)
            construction.progress?.let { fraction ->
                val core = height * fraction
                buildings.box(x, floor + core / 2f, z, width * .79f, core, depth * .79f, accent, seed, 1f, risky)
                boxes.box(x, progressY, z, width * .84f, .085f, depth * .84f, Rgb(0xd1a46d), material = 2f)
            }
            for (side in listOf(-1f, 1f)) {
                for (edge in listOf(-1f, 1f)) {
                    boxes.box(x + side * width * .47f, floor + height * .5f, z + edge * depth * .47f,
                        .085f, height, .085f, metal, seed, 2f)
                }
            }
            for (tier in ConstructionStage.entries) {
                val fraction = tier.progress ?: continue
                val y = floor + height * fraction
                val installed = tier.completedBands <= construction.completedBands
                val border = if (installed) Rgb(0xf4bf76) else metal.intensity(.73f)
                val thickness = if (installed) .095f else .048f
                for (side in listOf(-1f, 1f)) {
                    boxes.box(x, y, z + side * depth * .47f, width, thickness, thickness, border, seed, 2f)
                    boxes.box(x + side * width * .47f, y, z, thickness, thickness, depth, border, seed, 2f)
                }
            }
        } else {
            val lowerHeight = height * if (seed > .37f) .78f else .94f
            val crownHeight = height - lowerHeight
            buildings.box(x, floor + lowerHeight / 2f, z, width, lowerHeight, depth, accent, seed, 1f, risky)
            if (seed > .37f) {
                buildings.box(x - width * .075f, floor + lowerHeight + crownHeight / 2f, z,
                    width * .69f, crownHeight, depth * .73f, accent, seed, 1f, risky)
                boxes.box(x - width * .075f, floor + height, z, width * .72f, .105f, depth * .76f, base, seed, 2f, risky)
            } else {
                boxes.box(x, floor + lowerHeight, z, width + .045f, .1f, depth + .045f, base, seed, 2f, risky)
                boxes.box(x, floor + lowerHeight + crownHeight / 2f, z, width * .42f, crownHeight,
                    depth * .43f, accent, seed, 1f, risky)
            }
            if (!watched && height > 3.5f && seed > .46f) {
                beacons.box(x - width * .075f, floor + height + .3f, z, .14f, .62f, .14f, Rgb(0x99bcd2), seed, 2f, risky)
                boxes.box(x - width * .075f, floor + height + .61f, z, .11f, .11f, .11f, accent, seed, 2f, risky)
            }
        }
        if (watched) {
            val roof = floor + height
            if (construction != null) {
                val brace = Rgb(0x796d98)
                for (side in listOf(-1f, 1f)) {
                    boxes.box(x, roof, z + side * depth * .47f, width, .07f, .07f, brace, material = 2f)
                    boxes.box(x + width * .47f * side, roof, z, .07f, .07f, depth, brace, material = 2f)
                }
                boxes.box(x, roof, z, .12f, .07f, depth, brace, material = 2f)
            }
            boxes.box(x, roof + .02f, z, width * .38f, .08f, depth * .38f, base, material = 2f)
            boxes.box(x, roof + .22f, z, .13f, .46f, .13f, Rgb(0x746892), material = 2f)
            boxes.box(x, roof + ROOF_LIGHT_OFFSET, z, .37f, .22f, .37f, Rgb(0xb3a2f9), material = 8f)
        }
        val activity = (building?.buys1h?.toLong() ?: 0L) + (building?.sells1h?.toLong() ?: 0L)
        val activityEmbers = if (activity > 0) (1 + ln1p(activity.toDouble()) * .55).toInt().coerceAtMost(6) else 0
        for (index in 0 until activityEmbers) {
            val particleColor = if (index % 2 == 0 && (building?.sells1h ?: 0) > (building?.buys1h ?: 0)) {
                Rgb(0xf1838d)
            } else accent
            sparks.spark(x, floor + height, z, particleColor, seed + index * .376f, width, 0f)
        }
        if ((building?.largeBuyUsd ?: 0.0) > 0.0) {
            sparks.spark(x, floor + height + .15f, z, Rgb(0xc7fff5), seed, width, 1f)
        }
    }

    private fun MutableList<Float>.box(
        x: Float, y: Float, z: Float, w: Float, h: Float, d: Float,
        color: Rgb, seed: Float = 0f, material: Float = 0f, risky: Boolean = false,
    ) {
        add(x); add(y); add(z); add(material)
        add(w); add(h); add(d); add(seed)
        add(color.r); add(color.g); add(color.b); add(if (risky) 1f else 0f)
    }

    private fun MutableList<Float>.spark(
        x: Float, y: Float, z: Float, color: Rgb, seed: Float, spread: Float, isFlare: Float,
    ) {
        add(x); add(y); add(z); add(seed)
        add(color.r); add(color.g); add(color.b)
        add(spread); add(isFlare)
    }

    private fun logarithm(value: Double, unit: Double, high: Double) =
        (ln1p(value.coerceAtLeast(0.0) / unit) / ln1p(high / unit)).coerceIn(0.0, 1.0)

    private fun hash(value: Int): Float {
        val mixed = (value xor (value ushr 16)) * 0x45d9f3b
        return ((mixed xor (mixed ushr 16)) and 0x7fff) / 32767f
    }

    private fun geometry(
        blocks: List<Float>, buildings: List<Float>, beacons: List<Float>, sparks: List<Float>,
        picks: List<PickTarget>, atmosphere: CityAtmosphere, market: SceneMarket,
    ) = CityGeometry(blocks.toFloatArray(), buildings.toFloatArray(), beacons.toFloatArray(), sparks.toFloatArray(),
        picks, atmosphere, market.source, market.activity)
}
