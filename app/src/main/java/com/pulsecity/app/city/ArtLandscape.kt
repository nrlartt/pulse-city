package com.pulsecity.app.city

internal data class SceneryBox(
    val x: Float,
    val y: Float,
    val z: Float,
    val width: Float,
    val height: Float,
    val depth: Float,
    val color: Rgb,
    val material: Float = 0f,
)

internal object ArtLandscape {
    private const val WATERLINE = -.76f

    fun scenery(theme: SceneTheme): List<SceneryBox> = when (theme) {
        SceneTheme.Aurora -> auroraFjord
        SceneTheme.Porcelain -> porcelainDawn
        SceneTheme.Eclipse -> eclipseAtlas
        SceneTheme.Coast -> pacificCoast
        SceneTheme.Alpine -> alpineLake
        else -> emptyList()
    }

    private val auroraFjord = buildList {
        // Offset shelves leave a clear inlet towards the towers under the aurora.
        terraces(-20.7f, -8.4f, WATERLINE, 14f, 16.2f,
            listOf(.55f, .92f, 1.10f, 1.24f, .19f),
            listOf(0x1e3556, 0x2d4768, 0x435578, 0x5c6c8b, 0xadc6d9), -.9f, -1.0f)
        terraces(-15.3f, -26.8f, WATERLINE, 23.2f, 13.0f,
            listOf(.54f, 1.52f, 1.24f, 1.5f, .17f),
            listOf(0x244562, 0x304b72, 0x445c82, 0x556c91, 0x9ab7d2), -1.1f, -.75f)
        terraces(9.0f, -24.7f, WATERLINE, 17.2f, 8.5f,
            listOf(.57f, .80f, .94f, .16f),
            listOf(0x1b445f, 0x355875, 0x557b92, 0x9ccfda), 1.35f, -.45f)
        terraces(-20f, 1.7f, WATERLINE, 9.4f, 7.6f,
            listOf(.47f, .36f, .12f), listOf(0x335671, 0x59839b, 0x91b9cb), -.35f, -.2f)

        bridge(-14.25f, 1.8f, 4.55f, 1.24f, 0x426480, 0x73ddd7)
        for ((x, z) in listOf(-21.4f to 7f, -11.5f to 15.1f, 4.1f to 16.1f, 16.2f to 10.8f)) {
            box(x, -.79f, z, 2.1f, .18f, .98f, 0x497a94)
            box(x + .34f, -.67f, z - .11f, .97f, .10f, .53f, 0x80b3c2)
        }
        fir(-18.6f, 2.1f, .17f, .75f, 0x5495a4)
        fir(-20.5f, 2.45f, .17f, .96f, 0x62a2b0)
        fir(-23.4f, .9f, .17f, .85f, 0x4b859e)
    }

    private val porcelainDawn = buildList {
        val glaze = listOf(0x718dac, 0xb8cedb, 0xe1e9e6)
        terraces(-19.5f, -.8f, WATERLINE, 11.5f, 17.4f, listOf(.42f, .31f, .12f), glaze, -.65f, -.54f)
        terraces(-14.3f, -22.5f, WATERLINE, 15.8f, 7.4f, listOf(.50f, .50f, .16f), glaze, -.85f, -.34f)
        terraces(14.0f, -21.7f, WATERLINE, 12.5f, 6.8f, listOf(.48f, .46f, .14f), glaze, -.70f, -.45f)

        pavilion(-18.4f, -.18f, .07f, 1.0f)
        pavilion(-16.6f, -21.6f, .38f, .76f)
        bridge(-15.15f, 4.08f, 5.55f, 1.58f, 0xb5cbd4, 0x426f9a)
        for (post in listOf(-1f, 1f)) {
            box(-18.05f + post * .72f, .63f, 4.08f, .18f, 1.26f, .19f, 0x476e96)
        }
        box(-18.05f, 1.23f, 4.08f, 1.82f, .13f, .26f, 0x9ab5c9)
        box(-18.05f, 1.44f, 4.08f, 2.16f, .14f, .36f, 0x38658f)

        for ((x, z) in listOf(-23.8f to 6.1f, -5.9f to 15.2f, -2.1f to 16.5f, 2.1f to 16.3f)) {
            box(x, -.66f, z, 1.5f, .37f, 1.01f, 0x9fb8cb)
            box(x - .16f, -.43f, z, .94f, .1f, .66f, 0xe1e9e6)
        }
    }

    private val eclipseAtlas = buildList {
        val sandstone = listOf(0x462f36, 0x704735, 0x95633f, 0xbd8a50, 0xd7a465)
        terraces(-24.9f, -4.5f, WATERLINE, 20.7f, 19.1f,
            listOf(.58f, .42f, .55f, .65f, .44f), sandstone, -1.1f, -.25f)
        terraces(-12.5f, -25.0f, WATERLINE, 21.0f, 12.0f,
            listOf(.45f, .49f, .72f, .55f, .36f), sandstone, -1.3f, -.72f)
        terraces(15.5f, -24.9f, WATERLINE, 16.0f, 10.4f,
            listOf(.65f, .45f, .54f, .41f, .32f), sandstone, 1.32f, -.47f)

        obelisk(-27.4f, -3.6f, 1.86f, 4.1f)
        obelisk(-15.1f, -26.0f, 1.79f, 5.2f)
        obelisk(16.2f, -24.9f, 1.27f, 4.35f)
        obelisk(19.3f, -24.25f, 1.27f, 3.1f)

        // Shallow reliefs in the foreground leave the token towers and launcher icons unobscured.
        for (ridge in 0..3) {
            val x = -16.6f - ridge * 2.75f
            val z = 10.7f + ridge * 2.4f
            box(x, -.79f, z, 4.0f + ridge * .56f, .27f, 2.2f, 0x784f3b)
            box(x - .22f, -.62f, z + .18f, 2.85f + ridge * .46f, .11f, 1.33f, 0xa26948)
        }
    }

    private val pacificCoast = buildList {
        val basalt = listOf(0x35484d, 0x455458, 0x56636a, 0x455d51, 0x577462)
        terraces(-23f, -6f, WATERLINE, 17f, 17f, listOf(.61f, .72f, .82f, .94f, .18f), basalt, -.84f, -.48f)
        terraces(12.2f, -25.5f, WATERLINE, 17.2f, 9.6f, listOf(.5f, .85f, .96f, .41f, .16f), basalt, .83f, -.52f)
        bridge(-14.65f, 5.2f, 5.2f, 1.4f, 0x66574e, 0x8db1a0)
        for (tree in 0..4) {
            fir(-19f - tree * .58f, -5f + tree * .95f, 2.45f, .65f + tree * .08f, 0x527765)
        }
        box(-15.5f, .06f, 9.4f, 1.65f, 1.55f, 1.2f, 0x52646a)
        box(-15.5f, .94f, 9.4f, .77f, .31f, .76f, 0x655e4b)
        box(-15.5f, 1.16f, 9.4f, .52f, .18f, .52f, 0xe6b27c, material = 2f)
    }

    private val alpineLake = buildList {
        val stone = listOf(0x4a506f, 0x646580, 0x82869d, 0x99a1ab, 0xc5c9cd)
        terraces(-19.2f, -11f, WATERLINE, 13.5f, 18.6f, listOf(.56f, .62f, .76f, .57f, .16f), stone, -.64f, -.87f)
        terraces(11.1f, -25.1f, WATERLINE, 20.4f, 10.3f, listOf(.7f, .66f, .92f, .42f, .17f), stone, 1.22f, -.58f)
        bridge(-13.87f, 1.6f, 4.15f, 1.08f, 0x727284, 0xa8a6ba)
        for (tree in 0..4) {
            fir(-15.45f - tree * .86f, -6.8f + tree * .32f, 1.38f, .61f + tree * .08f, 0x587b78)
        }
        for (i in 0..3) {
            box(-12.8f - i * 1.2f, -.62f, 10f + i * 1.2f, 1.65f, .23f, .67f, 0x666f88)
            box(-12.8f - i * 1.2f, -.47f, 10f + i * 1.2f, 1.16f, .08f, .50f, 0x9d8eaa)
        }
    }

    private fun MutableList<SceneryBox>.terraces(
        x: Float, z: Float, base: Float, width: Float, depth: Float,
        heights: List<Float>, colors: List<Int>, shiftX: Float, shiftZ: Float,
    ) {
        var floor = base - .02f
        for ((index, height) in heights.withIndex()) {
            val horizontalScale = 1f - index * .15f
            box(x + index * shiftX, floor + height / 2f, z + index * shiftZ,
                width * horizontalScale, height, depth * horizontalScale, colors[index])
            floor += height
        }
    }

    private fun MutableList<SceneryBox>.bridge(
        x: Float, z: Float, length: Float, width: Float, deck: Int, rail: Int,
    ) {
        box(x, -.08f, z, length, .21f, width, deck)
        for (side in listOf(-1f, 1f)) {
            val edge = z + side * width * .46f
            box(x, .24f, edge, length, .061f, .069f, rail)
            for (step in -1..1) {
                box(x + step * length * .43f, .14f, edge, .079f, .28f, .079f, deck)
            }
        }
        for (side in listOf(-1f, 1f)) box(x + side * length * .31f, -.48f, z, .21f, .7f, width * .68f, deck)
    }

    private fun MutableList<SceneryBox>.fir(x: Float, z: Float, base: Float, size: Float, green: Int) {
        box(x, base + size * .21f, z, size * .12f, size * .42f, size * .12f, 0x334156)
        box(x, base + size * .50f, z, size * .78f, size * .28f, size * .71f, green)
        box(x, base + size * .74f, z, size * .53f, size * .27f, size * .51f, green)
        box(x, base + size * .98f, z, size * .29f, size * .22f, size * .27f, 0x87adb9)
    }

    private fun MutableList<SceneryBox>.pavilion(x: Float, z: Float, base: Float, scale: Float) {
        box(x, base + .14f * scale, z, 2.7f * scale, .28f * scale, 2.38f * scale, 0xbbcbd5)
        for (tier in 0..2) {
            val size = scale * (1f - tier * .22f)
            val floor = base + (.28f + tier * .82f) * scale
            box(x, floor + .31f * scale, z, 1.34f * size, .67f * scale, 1.14f * size, 0xe3e0cb)
            box(x, floor + .69f * scale, z, 2.36f * size, .15f * scale, 2.10f * size, 0x46729a)
            box(x, floor + .80f * scale, z, 1.9f * size, .10f * scale, 1.63f * size, 0x6f99b4)
        }
        box(x, base + 2.99f * scale, z, .13f * scale, .55f * scale, .13f * scale, 0xa27b55)
    }

    private fun MutableList<SceneryBox>.obelisk(x: Float, z: Float, base: Float, height: Float) {
        val column = .22f * height
        box(x, base + .14f, z, column * 1.58f, .28f, column * 1.31f, 0x8b5b42)
        box(x, base + .27f + height * .39f, z, column, height * .78f, column * .84f, 0x382630)
        box(x, base + .27f + height * .84f, z, column * .73f, height * .12f, column * .66f, 0x51404a)
        box(x, base + .27f + height * .94f, z, column * .46f, height * .08f, column * .43f, 0x6a4a45)
        box(x, base + .28f + height * .24f, z, column * 1.056f, .083f, column * .90f, 0xd99b52, material = 2f)
    }

    private fun MutableList<SceneryBox>.box(
        x: Float, y: Float, z: Float, width: Float, height: Float, depth: Float,
        color: Int, material: Float = 0f,
    ) {
        add(SceneryBox(x, y, z, width, height, depth, Rgb(color), material))
    }
}
