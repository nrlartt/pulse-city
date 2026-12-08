package com.pulsecity.app.city

import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySnapshot
import kotlin.math.abs
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal data class SceneInput(
    val snapshot: CitySnapshot? = null,
    val watched: Set<String> = emptySet(),
    val neonNight: Boolean = false,
    val night: Boolean = false,
    val districtBuildings: List<CityBuilding> = emptyList(),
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
)

internal data class CityGeometry(
    val blocks: FloatArray,
    val buildings: FloatArray,
    val beacons: FloatArray,
    val sparks: FloatArray,
    val picks: List<PickTarget>,
    val sky: Float,
)

internal object CityScene {
    const val BOX_FLOATS = 12
    const val SPARK_FLOATS = 9
    private const val PLAZA_LEVEL = .03f
    private const val GRID = 3.42f

    private data class Site(val x: Float, val z: Float)

    private val sites = (-3..2).flatMap { row ->
        (-3..2).map { column -> Site((column + .5f) * GRID, (row + .5f) * GRID) }
    }.sortedBy { it.x * it.x + it.z * it.z + it.z * .25f }
    private val districtSites = (0..3).flatMap { row ->
        (0..2).map { column -> Site(13.8f + column * 2.45f, -5.6f + row * 2.75f) }
    }
    private val stagingSites = (0..11).map { index ->
        Site(-9.5f + (index % 6) * 3.8f, -13.3f - (index / 6) * 3.2f)
    }

    fun build(input: SceneInput): CityGeometry {
        val blocks = mutableListOf<Float>()
        val buildings = mutableListOf<Float>()
        val beacons = mutableListOf<Float>()
        val sparks = mutableListOf<Float>()
        val picks = mutableListOf<PickTarget>()
        val sky = when {
            input.neonNight -> 3f
            input.night -> 4f
            input.snapshot?.sky?.mood == "fear" -> 1f
            input.snapshot?.sky?.mood == "greed" -> 2f
            else -> 0f
        }
        val coastAccent = if (input.neonNight) Rgb(0x9d76ff) else Rgb(0x40c2d1)
        blocks.box(0f, -.92f, 0f, 280f, .32f, 280f, Rgb(0x0b1727), material = 6f)
        blocks.box(1.1f, -.48f, -1.2f, 27f, .94f, 25.1f, Rgb(0x182338), material = 5f)
        blocks.box(16.1f, -.44f, -1.4f, 8.7f, .84f, 12.3f, Rgb(0x282645), material = 5f)
        blocks.box(.0f, -.43f, -14.65f, 23.5f, .8f, 6.7f, Rgb(0x18283b), material = 5f)
        for (site in sites) {
            blocks.box(site.x, PLAZA_LEVEL, site.z, 2.94f, .15f, 2.94f, Rgb(0x222d40))
            val cornerTint = if (site.x > 0f) coastAccent else Rgb(0x7b9eae)
            for (corner in listOf(-1f, 1f)) {
                blocks.box(site.x + corner * 1.4f, .18f, site.z + 1.4f, .085f, .2f, .085f, cornerTint, material = 2f)
            }
        }
        for (site in districtSites) {
            blocks.box(site.x, PLAZA_LEVEL, site.z, 2.16f, .13f, 2.43f, Rgb(0x392e53))
        }
        for (site in stagingSites) {
            blocks.box(site.x, PLAZA_LEVEL, site.z, 3.17f, .13f, 2.64f, Rgb(0x2d3340))
        }
        for (step in -8..13) {
            blocks.box(step * 1.48f, .012f, .025f, .66f, .025f, .04f, Rgb(0x526673), material = 2f)
        }
        for (step in -7..7) {
            blocks.box(.02f, .013f, step * 1.48f, .04f, .025f, .66f, Rgb(0x526673), material = 2f)
        }
        for (edge in listOf(-1f, 1f)) {
            val z = -1.2f + edge * 12.45f
            blocks.box(1.1f, -.075f, z, 26.8f, .1f, .07f, coastAccent, material = 2f)
            blocks.box(1.1f + edge * 13.37f, -.075f, -1.2f, .07f, .1f, 24.9f, coastAccent, material = 2f)
        }
        for (berth in 0..5) {
            val x = -10f + berth * 3.26f
            blocks.box(x, -.36f, 12.1f, .61f, .34f, 2.4f, Rgb(0x233b52), material = 5f)
            blocks.box(x, -.19f, 13.24f, .61f, .045f, .075f, coastAccent, material = 2f)
        }

        val market = (input.snapshot?.buildings.orEmpty() + input.districtBuildings.filter { it.token in input.watched })
            .distinctBy { it.pool }.sortedWith(compareByDescending<CityBuilding> { it.volume24h ?: 0.0 }.thenBy { it.pool })
        if (market.isEmpty()) {
            // A quiet city can render before the first snapshot. These structures have no token or metrics.
            sites.take(28).forEachIndexed { index, site ->
                val seed = hash(index * 97531 + 6671)
                val height = .75f + seed * seed * (2.4f + 6.7f * (1f - index / 29f))
                val accent = Rgb(if (index % 6 == 1) 0xb08fff else 0x48c1c3).intensity(.44f)
                tower(buildings, blocks, beacons, sparks, site, null, height, 1.18f + seed * .54f, accent, seed, false)
            }
            return geometry(blocks, buildings, beacons, sparks, picks, sky)
        }

        val district = market.filter { it.token in input.watched }.distinctBy { it.token }.take(districtSites.size)
        val districtPools = district.mapTo(HashSet()) { it.pool }
        val ranked = market.filterNot { it.pool in districtPools }
        val volumeMedian = ranked.getOrNull(ranked.size / 2)?.volume24h ?: 0.0
        val staged = ranked.filter { it.isNew && (it.volume24h ?: 0.0) <= max(2_000.0, volumeMedian) }
            .take(stagingSites.size)
        val stagedPools = staged.mapTo(HashSet()) { it.pool }
        val downtown = ranked.filterNot { it.pool in stagedPools }.take(sites.size)
        val spareStaging = ranked.filterNot { it in downtown || it.pool in stagedPools }
        val placed = district.zip(districtSites) + downtown.zip(sites) + (staged + spareStaging).zip(stagingSites)
        for ((building, site) in placed) {
            val watched = building.pool in districtPools
            val seed = hash(building.pool.hashCode())
            val height = (.72 + 8.1 * logarithm(building.volume24h ?: 0.0, 1_000.0, 8_000_000.0)).toFloat()
            val width = (.78 + 1.60 * logarithm(building.liquidityUsd ?: 0.0, 750.0, 750_000.0)).toFloat()
            val change = building.priceChange24h ?: 0.0
            val strength = .42f + .58f * sqrt((abs(change) / 35).coerceIn(0.0, 1.0)).toFloat()
            val accent = when {
                change > 0 -> Rgb(if (input.neonNight) 0x52fdd9 else 0x49e8c5).intensity(strength)
                change < 0 -> Rgb(if (input.neonNight) 0xf961aa else 0xfa6a7b).intensity(strength * .76f)
                else -> Rgb(0x7b9cab).intensity(.62f)
            }
            val maxWidth = if (watched) min(width, 1.94f) else width
            tower(buildings, blocks, beacons, sparks, site, building, height, maxWidth, accent, seed, watched)
            picks += PickTarget(building.token, building.pool, site.x, site.z, maxWidth * .55f, maxWidth * .47f, height + .4f)
        }
        return geometry(blocks, buildings, beacons, sparks, picks, sky)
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
    ) {
        val depth = width * .84f
        val x = site.x
        val z = site.z
        val floor = .14f
        val risky = building?.let {
            it.mintAuthority == true || it.freezeAuthority == true || (it.gtScore ?: 100.0) < 45.0
        } ?: false
        val scaffolding = building?.isNew == true && site.z <= -13f
        val base = if (watched) Rgb(0x8263f1) else accent
        boxes.box(x + .23f, floor - .02f, z + .22f, width + .64f, .022f, depth + .62f, Rgb(0x0d1724))
        boxes.box(x, floor + .025f, z, width + .24f, .13f, depth + .24f, Rgb(0x324257))
        boxes.box(x, floor + .08f, z, width + .21f, .048f, depth + .21f, base, material = 2f)
        if (scaffolding) {
            val metal = Rgb(0xe6b472)
            buildings.box(x, floor + height * .43f, z, width * .63f, height * .86f, depth * .62f, accent, seed, 1f, risky)
            for (side in listOf(-1f, 1f)) {
                for (edge in listOf(-1f, 1f)) {
                    boxes.box(x + side * width * .47f, floor + height * .5f, z + edge * depth * .47f,
                        .06f, height, .06f, metal, seed, 2f, risky)
                }
            }
            for (tier in 1..(height.toInt() + 1)) {
                val y = floor + height * tier / (height.toInt() + 1)
                for (side in listOf(-1f, 1f)) {
                    boxes.box(x, y, z + side * depth * .47f, width, .06f, .06f, metal, seed, 2f, risky)
                    boxes.box(x + side * width * .47f, y, z, .06f, .06f, depth, metal, seed, 2f, risky)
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
            if (height > 3.5f && seed > .46f) {
                beacons.box(x - width * .075f, floor + height + .3f, z, .14f, .62f, .14f, Rgb(0x99bcd2), seed, 2f, risky)
                boxes.box(x - width * .075f, floor + height + .61f, z, .11f, .11f, .11f, accent, seed, 2f, risky)
            }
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
        picks: List<PickTarget>, sky: Float,
    ) = CityGeometry(blocks.toFloatArray(), buildings.toFloatArray(), beacons.toFloatArray(), sparks.toFloatArray(), picks, sky)
}
