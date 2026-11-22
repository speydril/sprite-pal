package app.spritepal.stage

import app.spritepal.stage.Ink.Companion.derive
import app.spritepal.stage.Ink.Companion.glow
import app.spritepal.stage.Ink.Companion.halo
import app.spritepal.stage.Ink.Companion.lit
import app.spritepal.stage.Ink.Companion.mix
import app.spritepal.stage.Shapes.Tufts

/** Additional habitats built from independent palettes and stacks of scenery. */
internal object TypeScenes {
    private val scenes by lazy { mapOf(
        // Fern hollow: a dense canopy above layered moss, with fireflies at night.
        Biome.TYPE_BUG to scene(0x567c74, 0xc6cb92, 0x586a39, 0x9ca65a, Tufts.FOREST,
            terrain(Shapes.crowns(6f, 10f, 12f, 0.24f, 0.36f, 1, false, 0f, 111), 0x829464, 0.48f),
            terrain(Shapes.crowns(12f, 17f, 42f, 0.10f, 0.19f, 0, true, 0.03f, 114, lobes = true), 0x547353),
            terrain(Shapes.rolling(0.065f, 0.02f, 0.11f, 1f, 0.01f, 0.23f, 0f), 0x44563e),
            ambient = AmbientKind.FIREFLIES,
        ),
        // Twilight gorge: a shadowed ravine and a thin line of distant trees.
        Biome.TYPE_DARK to scene(0x34314f, 0x967893, 0x413948, 0x9d8a99, Tufts.PEBBLES,
            terrain(Shapes.peaks(0.19f, 0.43f, 55f, 0.6f, 1.1f, 3f, 0f, 121), 0x625474, 0.38f),
            terrain(Shapes.peaks(0.22f, 0.55f, 92f, 0.36f, 0.66f, 4f, 0f, 123, from = 0.55f, to = 1.18f), 0x423a55),
            terrain(Shapes.pines(7f, 16f, 13f, snow = false, seed = 129), 0x302b3d),
        ),
        // Citadel: sharp ridges and weathered towers on a high plateau.
        Biome.TYPE_DRAGON to scene(0x5a5c9a, 0xd6b995, 0x756273, 0xbd99a0, Tufts.PEBBLES,
            terrain(Shapes.peaks(0.22f, 0.49f, 61f, 0.63f, 1.2f, 3f, 0.2f, 132), 0x867c9a, 0.44f),
            terrain(Shapes.mesas(0.13f, 0.26f, 83f, 13f, 43f, seed = 135), 0x746477, 0.26f),
            terrain(structures(TOWER, 84, 2, 14), 0x514854),
            ambient = AmbientKind.BIRD,
        ),
        // Storm field: dark banks behind a row of pylons and power lines.
        Biome.TYPE_ELECTRIC to scene(0x595e82, 0xe3ce9a, 0x5f664b, 0xb0a85d, Tufts.GRASS,
            terrain(Shapes.crowns(8f, 15f, 15f, 0.21f, 0.31f, 1, false, 0f, 140), 0x767b90, 0.29f),
            terrain(Shapes.rolling(0.12f, 0.035f, 0.038f, 1f, 0.016f, 0.11f, 2f), 0x7f8665, 0.38f),
            terrain(structures(PYLON, 56, 2, 17), 0x4d5459),
        ),
        // Moon garden: petals drifting above a silver grove.
        Biome.TYPE_FAIRY to scene(0x9d81b2, 0xf4d0de, 0x8b7292, 0xf1afd0, Tufts.FLOWERS,
            terrain(Shapes.rolling(0.15f, 0.04f, 0.052f, 1f, 0.025f, 0.13f, 0f), 0xac9cb4, 0.55f),
            terrain(Shapes.crowns(9f, 15f, 54f, 0.14f, 0.19f, 0, true, 0.05f, 152, lobes = true), 0xd7a9c5),
            terrain(Shapes.rolling(0.05f, 0.012f, 0.097f, 0f, 0.01f, 0.17f, 1f), 0x8d93a8),
            ambient = AmbientKind.PETALS,
        ),
        // Training courtyard: stepped stone platforms against a dry hillside.
        Biome.TYPE_FIGHTING to scene(0x9a7473, 0xe5c19d, 0x9a6852, 0xd19b69, Tufts.PEBBLES,
            terrain(Shapes.peaks(0.13f, 0.31f, 57f, 0.45f, 0.87f, 2f, 0f, 160), 0xad866e, 0.50f),
            terrain(structures(GATE, 98, 2, 0), 0x785345),
            terrain(structures(TERRACE, 54, 2, 31), 0xa77b60),
        ),
        // Cinder flats: a crater above black scree and red seams.
        Biome.TYPE_FIRE to scene(0x755364, 0xe49d66, 0x5f393b, 0xbf6948, Tufts.ASH,
            terrain(Shapes.peaks(0.08f, 0.20f, 33f, 0.5f, 1.1f, 2f, 0f, 171), 0x866260, 0.39f),
            LayerSpec(
                Shapes.volcano(0.31f, 0.47f, 0.82f, 9, 174),
                arrayOf(null, lit(0x634648), lit(0x4b353d), lit(0x80606a), null, null, null,
                    glow(0xe56c3f), glow(0xffad56), halo(0xea7751, 0.22f), mix(0x756171, 0.29f)),
                haze = 0.13f,
            ),
            terrain(Shapes.dunes(0.045f, 0.016f, 65f, 0.008f, 34f, 176), 0x49343a),
            ambient = AmbientKind.EMBERS,
        ),
        // Wind shelf: cloud banks curl around a high grassy ridge.
        Biome.TYPE_FLYING to scene(0x639cca, 0xd2e3ec, 0x728b88, 0xafbea0, Tufts.GRASS,
            terrain(Shapes.crowns(6f, 15f, 24f, 0.27f, 0.38f, 1, false, 0f, 181), 0xdceaf2, 0.12f),
            terrain(Shapes.peaks(0.12f, 0.31f, 40f, 0.58f, 1.2f, 2f, 0.22f, 184), 0x8198b8, 0.49f),
            terrain(Shapes.crowns(5f, 12f, 17f, 0.09f, 0.16f, 1, false, 0f, 186), 0xc4d7e7, 0.26f),
            terrain(Shapes.rolling(0.036f, 0.019f, 0.11f, 0f, 0.01f, 0.28f, 2f), 0x7c9b91),
            ambient = AmbientKind.DRIFT_CLOUDS,
        ),
        // Lantern fen: shadowed reeds, broken gates and pale lights.
        Biome.TYPE_GHOST to scene(0x494370, 0xaaa5a9, 0x51485b, 0x9f89af, Tufts.FOREST,
            terrain(Shapes.pines(24f, 38f, 28f, snow = false, seed = 192), 0x574f70, 0.48f),
            terrain(Shapes.rolling(0.09f, 0.027f, 0.04f, 0f, 0.017f, 0.16f, 2f), 0x60566e, 0.18f),
            terrain(structures(GATE, 85, 1, 26), 0x3e374e),
            ambient = AmbientKind.FIREFLIES,
        ),
        // Hill terraces: spring foliage above the zig-zag ridges of a green valley.
        Biome.TYPE_GRASS to scene(0x6a9a98, 0xd3dec0, 0x688050, 0xa9c177, Tufts.GRASS,
            terrain(Shapes.rolling(0.23f, 0.07f, 0.038f, 1f, 0.017f, 0.14f, 0f), 0x859b71, 0.38f),
            terrain(Shapes.crowns(4f, 7f, 12f, 0.08f, 0.16f, 1, true, 0f, 201), 0x739257, 0.26f),
            terrain(Shapes.dunes(0.075f, 0.027f, 63f, 0.016f, 30f, 204), 0x628551),
        ),
        // Clay badlands: terracotta mesas, strata and scrub.
        Biome.TYPE_GROUND to scene(0x9d8875, 0xf1c898, 0x986d51, 0xdfac71, Tufts.PEBBLES,
            terrain(Shapes.mesas(0.19f, 0.37f, 77f, 15f, 39f, seed = 211), 0xb47e68, 0.43f),
            terrain(Shapes.dunes(0.11f, 0.035f, 82f, 0.012f, 37f, 213), 0xc79c73, 0.15f),
            terrain(Shapes.cacti(71f, 6f, 12f, seed = 216), 0x6b7c53),
        ),
        // Glacier: pale peaks over a wall of blue ice and drifting snow.
        Biome.TYPE_ICE to scene(0x7299b9, 0xd9edf1, 0x99bdd2, 0xe5f7f5, Tufts.SNOW,
            terrain(Shapes.peaks(0.19f, 0.44f, 65f, 0.62f, 1.28f, 2f, 0.32f, 222), 0x9aaec6, 0.42f),
            terrain(Shapes.mesas(0.10f, 0.19f, 54f, 16f, 38f, seed = 225), 0x78a3bc, 0.15f),
            terrain(Shapes.spires(0.05f, 0.12f, 28f, seed = 227), 0xb6d2dc),
            ambient = AmbientKind.SNOWFALL,
        ),
        // Orchard: rounded fruit trees and green hills in open country.
        Biome.TYPE_NORMAL to scene(0x7398ba, 0xd9dac1, 0x918960, 0xc7bc77, Tufts.GRASS,
            terrain(Shapes.rolling(0.17f, 0.042f, 0.039f, 0f, 0.019f, 0.09f, 1f), 0x9cab8b, 0.42f),
            terrain(Shapes.crowns(6f, 9f, 41f, 0.07f, 0.09f, 0, true, 0.11f, 232), 0x7e9555),
            terrain(Shapes.rolling(0.048f, 0.016f, 0.086f, 3f, 0.007f, 0.17f, 4f), 0x8d9b5a),
        ),
        // Spore marsh: oily shallows and a muted layer of low growth.
        Biome.TYPE_POISON to scene(0x766585, 0xc5ad93, 0x625270, 0xb69d6c, Tufts.ASH,
            terrain(Shapes.crowns(8f, 11f, 21f, 0.06f, 0.10f, 0, true, 0.05f, 242, lobes = true), 0x735f78, 0.22f),
            water(Shapes.sea(0.105f, 244), 0x646253),
            terrain(Shapes.spires(0.03f, 0.075f, 26f, seed = 246), 0x736d59),
        ),
        // Astral basin: a still sky over violet pillars and luminous crystals.
        Biome.TYPE_PSYCHIC to scene(0x60508c, 0xc7a1bd, 0x6e5793, 0xb799cc, Tufts.PEBBLES,
            terrain(Shapes.peaks(0.15f, 0.35f, 62f, 0.6f, 1.1f, 3f, 0f, 252), 0x9075a3, 0.40f),
            terrain(Shapes.pillars(floatArrayOf(0.15f, 0.78f), 9f, 254), 0x6a578a, 0.15f),
            crystals(Shapes.crystals(78f, 8, 13, 256), 0xaf8fdf, 0xeac8fa),
            ambient = AmbientKind.GLINTS,
        ),
        // Quarry: layered slate walls and isolated stacks of rock.
        Biome.TYPE_ROCK to scene(0x747c84, 0xd0c7b9, 0x7a7069, 0xb8a898, Tufts.PEBBLES,
            terrain(Shapes.mesas(0.2f, 0.48f, 111f, 27f, 62f, seed = 261), 0x958e85, 0.36f),
            terrain(Shapes.peaks(0.08f, 0.15f, 23f, 0.58f, 1.01f, 2f, 0f, 264), 0x847870, 0.16f),
            terrain(Shapes.spires(0.05f, 0.29f, 42f, seed = 267), 0x70655f),
        ),
        // Foundry: silhouettes of gantries and stacks above a blue-grey platform.
        Biome.TYPE_STEEL to scene(0x687b92, 0xbfccd4, 0x5c6874, 0x9eaeb8, Tufts.PEBBLES,
            terrain(Shapes.rolling(0.155f, 0.022f, 0.05f, 0f, 0.014f, 0.14f, 2f), 0x7f8a98, 0.44f),
            terrain(structures(FOUNDRY, 86, 2, 11), 0x657481, 0.14f),
            terrain(structures(GANTRY, 121, 2, 42), 0x4c606c),
        ),
        // Tidepool: offshore rocks and open water behind a low shell bank.
        Biome.TYPE_WATER to scene(0x5294ab, 0xbfe4dc, 0x6e9a92, 0xb3d3bb, Tufts.SHELLS,
            terrain(Shapes.mesas(0.057f, 0.13f, 55f, 8f, 18f, seed = 282, lift = 0.17f), 0x719293, 0.28f),
            water(Shapes.sea(0.22f, 284), 0x477e93),
            ambient = AmbientKind.SURF,
            glitterLayer = 1,
        ),
    ) }

    fun of(biome: Biome): SceneSpec = scenes.getValue(biome)

    private fun scene(
        skyTop: Int,
        horizon: Int,
        earth: Int,
        light: Int,
        tufts: Tufts,
        vararg scenery: LayerSpec,
        ambient: AmbientKind = AmbientKind.NONE,
        glitterLayer: Int = -1,
    ) = SceneSpec(
        sky = SkyCycle(
            night = palette(tint(skyTop, 0x090e29, 0.83f), tint(horizon, 0x19284b, 0.76f), 0.48f, 0.52f, 0.72f, 1f),
            dawn = palette(tint(skyTop, 0x53537c, 0.57f), tint(horizon, 0xf6ae8b, 0.43f), 0.86f, 0.79f, 0.85f, 0.25f),
            day = palette(skyTop, horizon, 1f, 1f, 1f, 0f),
            dusk = palette(tint(skyTop, 0x392e65, 0.78f), tint(horizon, 0xe38863, 0.55f), 0.88f, 0.71f, 0.75f, 0.2f),
        ),
        openSky = true,
        layers = scenery.toList() + floor(earth, light, tufts),
        ambient = ambient,
        glitterLayer = glitterLayer,
        glitterCodes = intArrayOf(1, 2, 6),
    )

    private fun palette(top: Int, horizon: Int, r: Float, g: Float, b: Float, stars: Float) =
        sky(IntArray(5) { tint(top, horizon, it / 4f) }, r, g, b, stars)

    private fun tint(a: Int, b: Int, amount: Float) = lerpColor(rgb(a), rgb(b), amount) and 0xffffff

    private fun terrain(shape: Shaper, color: Int, haze: Float = 0.06f) = LayerSpec(
        shape,
        arrayOf(null, lit(color), derive(1, 0x222238, 0.27f), derive(1, 0xffffff, 0.17f),
            lit(tint(color, 0xe7f1f2, 0.68f)), lit(tint(color, 0xd1dce8, 0.47f)),
            lit(tint(color, 0x382b31, 0.17f))),
        haze,
    )

    private fun water(shape: Shaper, color: Int) = LayerSpec(
        shape,
        arrayOf(null, lit(color), derive(1, 0xc5dfeb, 0.13f), derive(1, 0xc5dfeb, 0.44f),
            lit(0xd7eee7), null, derive(1, 0xb0d0cc, 0.27f), derive(1, 0xd3ebe3, 0.55f)),
        haze = 0.15f,
    )

    private fun crystals(shape: Shaper, color: Int, light: Int) = LayerSpec(
        shape,
        arrayOf(null, null, null, null, null, null, null, glow(color), glow(light),
            halo(color, 0.13f), halo(color, 0.06f)),
        skyline = false,
    )

    private fun floor(earth: Int, light: Int, tufts: Tufts) = LayerSpec(
        Shapes.ground(
            arrayOf(intArrayOf(1, 1, 0), intArrayOf(2, 2, 0), intArrayOf(2, 3, 40), intArrayOf(3, 4, 50)),
            arrayOf(".................", "..p..........s...", ".........pp......", "....s............", ".......p.......s."),
            mapOf('p' to 6, 's' to 7), body = 4, deep = 5, tufts = tufts,
        ),
        arrayOf(null, lit(light), lit(tint(light, earth, 0.37f)), lit(tint(light, earth, 0.72f)),
            lit(earth), lit(tint(earth, 0x282135, 0.21f)), lit(tint(earth, light, 0.36f)),
            lit(tint(earth, 0x282135, 0.32f)), lit(light), lit(tint(light, 0xfaf4e8, 0.40f))),
        skyline = false,
    )

    /** Repeating hand-drawn silhouettes, enlarged in whole world pixels. */
    private fun structures(rows: List<String>, spacing: Int, scale: Int, offset: Int) = Shaper { map ->
        for (x in map.xFrom until map.xTo) {
            val col = Math.floorMod(x - offset, spacing) / scale
            for ((row, pixelRow) in rows.withIndex()) {
                val code = pixelRow.getOrNull(col)?.digitToIntOrNull() ?: continue
                val y = map.floorY - (rows.size - row) * scale
                map.column(x, y, y + scale, code)
            }
        }
    }

    private val TOWER = listOf(
        "3.3.3", "31112", ".312.", ".312.", ".3.2.", ".312.", ".312.", "33122", "31122",
    )
    private val PYLON = listOf(
        "......3", ".....312", "..333312222", "...3.312.2", "....33122", ".....3.2",
        "....3.1.2", "...3..1..2", "..3...1...2", ".33..111..22",
    )
    private val GATE = listOf(
        "...333333333...", "..31111111112..", ".3311122111222.", "..312.....312..",
        "..312.....312..", "..312.....312..", ".3112.....3112.", ".3112.....3112.",
    )
    private val TERRACE = listOf("........33333", ".....33311112", "...3311111112", "3331111111112")
    private val FOUNDRY = listOf(
        ".....33.....33", ".....12.....12", ".....12.....12", ".....12.....12", "..333122333312",
        ".3111112111112", ".311.1121.1112", ".3111112111112", ".3111112111112",
    )
    private val GANTRY = listOf(
        "3333333333333333", "3121212121212122", "..12..........12", "..12..........12",
        "..12..........12", "..12..........12", "..12..........12", ".3112........3112",
    )
}
