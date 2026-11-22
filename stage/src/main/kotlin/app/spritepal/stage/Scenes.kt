package app.spritepal.stage

import app.spritepal.stage.Ink.Companion.HORIZON
import app.spritepal.stage.Ink.Companion.derive
import app.spritepal.stage.Ink.Companion.glow
import app.spritepal.stage.Ink.Companion.halo
import app.spritepal.stage.Ink.Companion.lit
import app.spritepal.stage.Ink.Companion.mix
import app.spritepal.stage.Shapes.Tufts

/*
 * The original biomes as data. Art direction shared by all of them, so the creature always reads:
 *  - scenery is lower in contrast and saturation than the sprites, and hazes toward the horizon;
 *  - the strip just above the floor (behind the creature's body) is calm: smooth silhouettes,
 *    no fine texture there;
 *  - saturated or glowing colours stay small (lava rivulets, crystals, flowers);
 *  - the ground's first rows are lighter than its body so feet sit on a clear edge.
 */
internal object Scenes {

    fun of(biome: Biome): SceneSpec = when (biome) {
        Biome.MEADOW -> MEADOW
        Biome.FOREST -> FOREST
        Biome.BEACH -> BEACH
        Biome.VOLCANO -> VOLCANO
        Biome.DESERT -> DESERT
        Biome.SNOW -> SNOW
        Biome.CAVE -> CAVE
        Biome.MOUNTAIN -> MOUNTAIN
        Biome.CLOUDS -> CLOUDS
        Biome.BLOSSOM -> BLOSSOM
        else -> TypeScenes.of(biome)
    }

    private fun inks(vararg pairs: Pair<Int, Ink>): Array<Ink?> {
        val n = (pairs.maxOfOrNull { it.first } ?: 0) + 1
        val a = arrayOfNulls<Ink>(n)
        for ((k, v) in pairs) a[k] = v
        return a
    }

    private fun lip(vararg rows: IntArray) = arrayOf(*rows)
    private fun row(a: Int, b: Int = a, percent: Int = 0) = intArrayOf(a, b, percent)

    /** The usual four-row grass-to-soil lip. */
    private val SOIL_LIP = lip(row(1), row(2), row(2, 3, 25), row(3, 4, 50))

    private val SPECKS = mapOf('p' to 6, 's' to 7)

    // ------------------------------------------------------------------------- meadow

    /** The original scene, unchanged: banded sky, two rows of soft hills, grass over soil. */
    private val MEADOW = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x0a0e24, 0x10173a, 0x172150, 0x1f2b60, 0x2a376c), 0.44f, 0.50f, 0.70f, 1f),
            dawn = sky(intArrayOf(0x2a2e62, 0x4d4a86, 0x8a5f92, 0xd47d8a, 0xf6b48a), 0.84f, 0.76f, 0.84f, 0.25f),
            day = sky(intArrayOf(0x3b7bd4, 0x4f8fdc, 0x67a3e4, 0x84b8ea, 0xa8cfee), 1f, 1f, 1f, 0f),
            dusk = sky(intArrayOf(0x1e1f4e, 0x3d2f6e, 0x7a3d78, 0xc85a6a, 0xf09058), 0.88f, 0.70f, 0.72f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.rolling(0.085f, 0.035f, 0.045f, 1.3f, 0.022f, 0.113f, 0.4f),
                inks(1 to lit(0x7aa3b4), 3 to derive(1, HORIZON, 0.35f)), haze = 0.45f,
            ),
            LayerSpec(
                Shapes.rolling(0.040f, 0.018f, 0.071f, 2.1f, 0.010f, 0.19f, 5.0f),
                inks(1 to lit(0x5a9468), 3 to derive(1, 0xffffff, 0.10f)), haze = 0.18f,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "...pp.......p...",
                        "....s......ps...",
                        "................",
                        ".........p......",
                        "..p.....ps......",
                    ),
                    SPECKS, body = 4, deep = 5, tufts = Tufts.GRASS,
                ),
                inks(
                    1 to lit(0x9ad86e), 2 to lit(0x62b04c), 3 to lit(0x438c3c), 4 to lit(0x94704e),
                    5 to lit(0x75563c), 6 to lit(0xb8946a), 7 to lit(0x5e4430),
                ),
                skyline = false,
            ),
        ),
    )

    // ------------------------------------------------------------------------- forest

    /** A clearing in a wood: tall hazy canopy, a row of trees on dark trunks, undergrowth, moss. */
    private val FOREST = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x08121c, 0x0c1a26, 0x112230, 0x172b38, 0x1f3540), 0.40f, 0.50f, 0.58f, 1f),
            dawn = sky(intArrayOf(0x26304e, 0x46507a, 0x7a6f8e, 0xc4908a, 0xe8b894), 0.80f, 0.76f, 0.80f, 0.25f),
            day = sky(intArrayOf(0x4f86b8, 0x6198c2, 0x76aacb, 0x8fbdd2, 0xaccfd6), 0.95f, 1f, 0.95f, 0f),
            dusk = sky(intArrayOf(0x1c2038, 0x3a3458, 0x6e4a66, 0xb06a5e, 0xd89058), 0.82f, 0.70f, 0.66f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.crowns(4f, 7f, 7f, 0.22f, 0.34f, fill = 1, trunk = false, accent = 0f, seed = 11),
                inks(1 to lit(0x6a9488), 2 to lit(0x5c8679), 3 to derive(1, 0xffffff, 0.08f)), haze = 0.55f,
            ),
            LayerSpec(
                Shapes.crowns(9f, 13f, 24f, 0.10f, 0.2f, fill = 0, trunk = true, accent = 0f, seed = 23, lobes = true),
                inks(1 to lit(0x44725a), 2 to lit(0x375f4b), 3 to lit(0x5b8a62), 5 to lit(0x3c3229)), haze = 0.22f,
            ),
            LayerSpec(
                Shapes.crowns(3f, 6f, 6f, 0f, 0.025f, fill = 1, trunk = false, accent = 0f, seed = 29),
                inks(1 to lit(0x3a5e44), 2 to lit(0x30503a), 3 to lit(0x4a7250)), haze = 0.1f,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "..l......d......",
                        ".ld.........l...",
                        "......l....ld...",
                        "...........d....",
                        ".d.....l........",
                    ),
                    mapOf('l' to 6, 'd' to 7), body = 4, deep = 5, tufts = Tufts.FOREST,
                ),
                inks(
                    1 to lit(0x7aa858), 2 to lit(0x58894a), 3 to lit(0x3e6a3c), 4 to lit(0x6a5038),
                    5 to lit(0x503c2c), 6 to lit(0x8e6638), 7 to lit(0x463224), 8 to lit(0xc0604c), 9 to lit(0xe0d6bc),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.FIREFLIES,
    )

    // ------------------------------------------------------------------------- beach

    /** A sandy shore: sea to the horizon with a distant island, sun glitter, washing foam. */
    private val BEACH = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x0a1028, 0x0f1a3c, 0x15244e, 0x1d305e, 0x283e6c), 0.45f, 0.52f, 0.72f, 1f),
            dawn = sky(intArrayOf(0x2c3466, 0x52548e, 0x926a9c, 0xdc8c96, 0xf8c098), 0.86f, 0.78f, 0.84f, 0.25f),
            day = sky(intArrayOf(0x3a86d6, 0x4f98de, 0x68ace6, 0x88c2ec, 0xb0d8f0), 1f, 1f, 1f, 0f),
            dusk = sky(intArrayOf(0x1e2050, 0x40316e, 0x80437a, 0xd06a6c, 0xf6a05e), 0.90f, 0.72f, 0.72f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.peaks(0.04f, 0.085f, 22f, 0.35f, 0.6f, 1.5f, 0f, seed = 5, lift = 0.2f, from = 0.6f, to = 0.88f),
                inks(1 to lit(0x6e8e92), 2 to lit(0x5e7c86), 3 to derive(1, 0xffffff, 0.08f)), haze = 0.55f,
            ),
            LayerSpec(
                Shapes.sea(0.2f, seed = 3),
                inks(
                    1 to lit(0x2f6a8e), 2 to lit(0x37789a), 3 to lit(0x8cbcd0), 4 to lit(0xcfe6ea),
                    6 to lit(0x4690a6), 7 to lit(0x76aec2),
                ),
                haze = 0.12f,
            ),
            LayerSpec(
                Shapes.ground(
                    lip(row(1), row(1, 2, 50), row(2), row(2, 4, 50)),
                    arrayOf(
                        "................",
                        "....p...........",
                        "...........r....",
                        "..r.............",
                        "........p.......",
                        "..............r.",
                    ),
                    mapOf('p' to 6, 'r' to 7), body = 4, deep = 5, tufts = Tufts.SHELLS,
                ),
                inks(
                    1 to lit(0xbea47c), 2 to lit(0xd0b98c), 4 to lit(0xdcc797), 5 to lit(0xcbb385),
                    6 to lit(0xe8d9ae), 7 to lit(0xbaa076), 8 to lit(0xe6bcaa), 9 to lit(0xf4ecdc),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.SURF,
        glitterLayer = 1,
        glitterCodes = intArrayOf(1, 2, 6),
    )

    // ------------------------------------------------------------------------- volcano

    /** Ash-hazed sky, dark ranges, a smoking cone with a glowing crater, basalt underfoot. */
    private val VOLCANO = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x120c14, 0x181018, 0x20141c, 0x2c1a1e, 0x3c2222), 0.50f, 0.42f, 0.46f, 0.7f),
            dawn = sky(intArrayOf(0x2a1e2e, 0x463040, 0x6e4448, 0xa0604c, 0xc88058), 0.82f, 0.70f, 0.68f, 0.2f),
            day = sky(intArrayOf(0x5a5262, 0x6c6270, 0x82747c, 0x9a8684, 0xb29a8c), 0.92f, 0.88f, 0.86f, 0f),
            dusk = sky(intArrayOf(0x1e141e, 0x3a2028, 0x642c30, 0x94402e, 0xb8603a), 0.80f, 0.62f, 0.58f, 0.15f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.peaks(0.10f, 0.22f, 34f, 0.55f, 1.0f, 3f, 0f, seed = 17),
                inks(1 to lit(0x5e5058), 2 to lit(0x4c4048), 3 to derive(1, 0xffffff, 0.06f)), haze = 0.5f,
            ),
            LayerSpec(
                Shapes.volcano(0.7f, 0.44f, 0.95f, 7, seed = 29),
                inks(
                    1 to lit(0x4a3c40), 2 to lit(0x3a2e33), 3 to lit(0x5e4c4e), 7 to glow(0xb84828),
                    8 to glow(0xff9c40), 9 to halo(0xd05030, 0.22f), 10 to mix(0x8a8088, 0.28f),
                ),
                haze = 0.18f,
            ),
            LayerSpec(
                Shapes.rolling(0.035f, 0.012f, 0.09f, 0.7f, 0.008f, 0.23f, 2.0f),
                inks(1 to lit(0x3a3034), 3 to derive(1, 0xffffff, 0.07f)), haze = 0.1f,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "...cc.......s...",
                        ".....c..........",
                        "............c...",
                        ".s..............",
                        "......cc........",
                    ),
                    mapOf('c' to 7, 's' to 6), body = 4, deep = 5, tufts = Tufts.ASH,
                ),
                inks(
                    1 to lit(0x6a5c5c), 2 to lit(0x4e4244), 3 to lit(0x3e3436), 4 to lit(0x45393b),
                    5 to lit(0x362c2e), 6 to lit(0x5e5052), 7 to lit(0x2a2224), 9 to glow(0x9a3c26),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.EMBERS,
    )

    // ------------------------------------------------------------------------- desert

    /** Warm haze, terracotta mesas far off, soft dunes, a few cacti, rippled sand. */
    private val DESERT = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x0e1030, 0x161a42, 0x1e2552, 0x283060, 0x343c6a), 0.50f, 0.50f, 0.70f, 1f),
            dawn = sky(intArrayOf(0x34386a, 0x62568a, 0xa8708a, 0xe69a84, 0xf8c890), 0.90f, 0.80f, 0.80f, 0.25f),
            day = sky(intArrayOf(0x5f8fc8, 0x73a0cf, 0x8cb2d4, 0xadc4d2, 0xd8d6c6), 1f, 0.98f, 0.94f, 0f),
            dusk = sky(intArrayOf(0x2a2050, 0x543468, 0x944870, 0xdc7058, 0xf6a24c), 0.92f, 0.72f, 0.66f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.mesas(0.10f, 0.2f, 70f, 18f, 44f, seed = 7),
                inks(1 to lit(0xb07a60), 2 to lit(0x946250), 3 to lit(0xc89276), 6 to lit(0x9c6a54)), haze = 0.5f,
            ),
            LayerSpec(
                Shapes.dunes(0.055f, 0.022f, 90f, 0.01f, 37f, seed = 13),
                inks(1 to lit(0xd8b080), 2 to lit(0xc09468), 3 to lit(0xe6c494)), haze = 0.12f,
            ),
            LayerSpec(
                Shapes.cacti(95f, 9f, 16f, seed = 19),
                inks(1 to lit(0x6e8a52), 2 to lit(0x566e40), 3 to lit(0x88a466)), haze = 0.1f,
            ),
            LayerSpec(
                Shapes.ground(
                    lip(row(1), row(2), row(2, 3, 25), row(3, 4, 50)),
                    arrayOf(
                        "....................",
                        "..rrr..........hh...",
                        ".....hh.....rrr.....",
                        "....................",
                        "......rrr.......hh..",
                        ".hh.......hh........",
                    ),
                    mapOf('r' to 7, 'h' to 6), body = 4, deep = 5, tufts = Tufts.PEBBLES,
                ),
                inks(
                    1 to lit(0xe2bc84), 2 to lit(0xd4a870), 3 to lit(0xc49862), 4 to lit(0xcc9e66),
                    5 to lit(0xb88a56), 6 to lit(0xdcb27a), 7 to lit(0xb08452),
                ),
                skyline = false,
            ),
        ),
    )

    // ------------------------------------------------------------------------- snow

    /** Snow-capped range, a band of snowy pines, deep snow underfoot, gentle snowfall. */
    private val SNOW = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x0c1430, 0x121c40, 0x18264e, 0x22325e, 0x2e406c), 0.55f, 0.60f, 0.80f, 1f),
            dawn = sky(intArrayOf(0x3a3e70, 0x5e5c8e, 0x9a7c9e, 0xd6a0aa, 0xf0c8b8), 0.88f, 0.84f, 0.90f, 0.25f),
            day = sky(intArrayOf(0x6a8cbc, 0x7c9cc6, 0x92aed0, 0xaac0da, 0xc6d4e4), 0.98f, 1f, 1.04f, 0f),
            dusk = sky(intArrayOf(0x262a5a, 0x463e74, 0x7a5684, 0xb87888, 0xe0a08a), 0.86f, 0.76f, 0.84f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.peaks(0.14f, 0.30f, 40f, 0.6f, 1.0f, 2.5f, 0.35f, seed = 31),
                inks(
                    1 to lit(0x7a88a6), 2 to lit(0x66728e), 3 to lit(0x8a98b4), 4 to lit(0xe6ecf4),
                    5 to lit(0xbcc8dc),
                ),
                haze = 0.45f,
            ),
            LayerSpec(
                Shapes.pines(18f, 34f, 16f, snow = true, seed = 37),
                inks(
                    1 to lit(0x3e5e5a), 2 to lit(0x30504e), 4 to lit(0xe2eaf2), 5 to lit(0xb4c2d4),
                    6 to lit(0x4a3a30),
                ),
                haze = 0.15f,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "..dd.......s....",
                        "................",
                        ".........dd.....",
                        "...s............",
                        "..............d.",
                    ),
                    mapOf('d' to 7, 's' to 6), body = 4, deep = 5, tufts = Tufts.SNOW,
                ),
                inks(
                    1 to lit(0xf0f4f8), 2 to lit(0xe2eaf2), 3 to lit(0xd2deea), 4 to lit(0xdae3ee),
                    5 to lit(0xc8d4e2), 6 to lit(0xfafcff), 7 to lit(0xbccadc),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.SNOWFALL,
    )

    // ------------------------------------------------------------------------- cave

    /** Underground: layered rock wall, pillars, stalactites, stalagmites, glowing crystals. No sky. */
    private val CAVE = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x161b1f, 0x1b2125, 0x21282c, 0x283034, 0x2f383c), 0.72f, 0.74f, 0.82f, 0f),
            dawn = sky(intArrayOf(0x191e22, 0x1f2529, 0x262d31, 0x2e363a, 0x363f43), 0.80f, 0.80f, 0.84f, 0f),
            day = sky(intArrayOf(0x1c2226, 0x232a2f, 0x2b3338, 0x343d42, 0x3d474b), 0.86f, 0.86f, 0.88f, 0f),
            dusk = sky(intArrayOf(0x1b1f23, 0x21272b, 0x282f33, 0x30383c, 0x384144), 0.82f, 0.80f, 0.82f, 0f),
        ),
        openSky = false,
        layers = listOf(
            LayerSpec(
                Shapes.mottle(0f, 1f, 28, seed = 39),
                inks(1 to mix(0x0c1012, 0.15f), 2 to mix(0x8a9aa0, 0.05f)), skyline = false,
            ),
            LayerSpec(
                Shapes.strata(0.1f, 1f, 13, seed = 41),
                inks(1 to mix(0x0c1012, 0.30f), 2 to mix(0x9aaab0, 0.14f)), skyline = false,
            ),
            LayerSpec(
                Shapes.peaks(0.10f, 0.26f, 40f, 0.45f, 0.8f, 3f, 0f, seed = 43),
                inks(1 to lit(0x343d42), 2 to lit(0x2b3337), 3 to lit(0x3f494d)), haze = 0.35f,
            ),
            LayerSpec(
                Shapes.pillars(floatArrayOf(0.14f, 0.86f), 12f, seed = 49),
                inks(1 to lit(0x2f373b), 2 to lit(0x262d31), 3 to lit(0x3c4549)), haze = 0.15f, skyline = false,
            ),
            LayerSpec(
                Shapes.spires(0.06f, 0.2f, 38f, seed = 47),
                inks(1 to lit(0x343b3f), 2 to lit(0x2a3034), 3 to lit(0x444c50)), haze = 0.2f,
            ),
            LayerSpec(
                Shapes.ceiling(0.07f, 0.05f, 0.25f, 14f, seed = 53),
                inks(1 to lit(0x15191c), 2 to lit(0x111417), 3 to lit(0x262c30)), skyline = false,
            ),
            LayerSpec(
                Shapes.crystals(120f, 5, 8, seed = 59, hangFrac = 0.07f),
                inks(7 to glow(0x3aa8a0), 8 to glow(0xa0f0e0), 9 to halo(0x50c8c0, 0.14f), 10 to halo(0x50c8c0, 0.06f)), skyline = false,
            ),
            LayerSpec(
                Shapes.crystals(90f, 6, 11, seed = 61),
                inks(7 to glow(0x3aa8a0), 8 to glow(0xa0f0e0), 9 to halo(0x50c8c0, 0.14f), 10 to halo(0x50c8c0, 0.06f)), skyline = false,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "...pp.......p...",
                        "....s......ps...",
                        "................",
                        ".........p......",
                        "..p.....ps......",
                    ),
                    SPECKS, body = 4, deep = 5, tufts = Tufts.PEBBLES,
                ),
                inks(
                    1 to lit(0x5a524c), 2 to lit(0x4a443f), 3 to lit(0x3e3935), 4 to lit(0x433d39),
                    5 to lit(0x35302d), 6 to lit(0x5e5650), 7 to lit(0x2a2624),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.GLINTS,
    )

    // ------------------------------------------------------------------------- mountain

    /** High country: tall snow-capped peaks, a nearer rocky ridge, scree underfoot. */
    private val MOUNTAIN = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x080e24, 0x0e1638, 0x141f4a, 0x1c2a5a, 0x263668), 0.44f, 0.50f, 0.70f, 1f),
            dawn = sky(intArrayOf(0x2a3064, 0x4c4c88, 0x866494, 0xcc8290, 0xf0b48e), 0.84f, 0.78f, 0.86f, 0.25f),
            day = sky(intArrayOf(0x346ec4, 0x4682cc, 0x5e98d6, 0x7eb0e0, 0xa6c8e8), 1f, 1f, 1f, 0f),
            dusk = sky(intArrayOf(0x1c1e4c, 0x3a306c, 0x743e76, 0xc05c6a, 0xec9058), 0.88f, 0.70f, 0.72f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.peaks(0.16f, 0.44f, 58f, 0.65f, 1.25f, 3f, 0.3f, seed = 67),
                inks(
                    1 to lit(0x8492ac), 2 to lit(0x6c7896), 3 to lit(0x98a6be), 4 to lit(0xeef2f8),
                    5 to lit(0xc2cce0),
                ),
                haze = 0.5f,
            ),
            LayerSpec(
                Shapes.peaks(0.10f, 0.20f, 36f, 0.6f, 1.0f, 3f, 0f, seed = 71),
                inks(1 to lit(0x7a7068), 2 to lit(0x625a54), 3 to lit(0x8c827a)), haze = 0.22f,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "..pps......p....",
                        "...ss.....pss...",
                        "........s.......",
                        ".p.........pps..",
                        ".s.....ps..ss...",
                    ),
                    SPECKS, body = 4, deep = 5, tufts = Tufts.PEBBLES,
                ),
                inks(
                    1 to lit(0x9c948a), 2 to lit(0x8a8278), 3 to lit(0x766e66), 4 to lit(0x7e766c),
                    5 to lit(0x665e56), 6 to lit(0xa8a096), 7 to lit(0x544c46),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.BIRD,
    )

    // ------------------------------------------------------------------------- clouds

    /** Above the clouds: deep clear sky, distant cloud banks, a floor of cloud tops. */
    private val CLOUDS = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x060c26, 0x0c163c, 0x142250, 0x1e3062, 0x2a3e72), 0.50f, 0.55f, 0.78f, 1f),
            dawn = sky(intArrayOf(0x34386e, 0x5c5490, 0xa06e9c, 0xe892a0, 0xffc8a0), 0.92f, 0.84f, 0.90f, 0.25f),
            day = sky(intArrayOf(0x2e72cc, 0x3e84d4, 0x569ade, 0x74b2e6, 0x9ccaee), 1f, 1f, 1f, 0f),
            dusk = sky(intArrayOf(0x222258, 0x463676, 0x864886, 0xd46a7c, 0xf8a068), 0.92f, 0.76f, 0.80f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.crowns(6f, 13f, 14f, 0f, 0.06f, fill = 1, trunk = false, accent = 0f, seed = 73),
                inks(1 to lit(0xd0dcee), 2 to lit(0xb4c2dc), 3 to lit(0xf0f4fa)), haze = 0.5f,
            ),
            LayerSpec(
                Shapes.crowns(5f, 9f, 11f, 0f, 0.02f, fill = 1, trunk = false, accent = 0f, seed = 79),
                inks(1 to lit(0xe4ecf6), 2 to lit(0xc4d0e6), 3 to lit(0xfafcff)), haze = 0.25f,
            ),
            LayerSpec(
                Shapes.ground(
                    SOIL_LIP,
                    arrayOf(
                        "................",
                        "..sss.......ll..",
                        ".s...s.....l..l.",
                        "................",
                        ".....ll...sss...",
                        "....l..l.s...s..",
                    ),
                    mapOf('s' to 7, 'l' to 6), body = 4, deep = 5, tufts = Tufts.CLOUD,
                ),
                inks(
                    1 to lit(0xf6f8fc), 2 to lit(0xe8eef8), 3 to lit(0xd8e0f0), 4 to lit(0xdfe6f4),
                    5 to lit(0xc4cee6), 6 to lit(0xf2f5fb), 7 to lit(0xcad4ea),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.DRIFT_CLOUDS,
    )

    // ------------------------------------------------------------------------- blossom

    /** Spring: soft sky, lilac hills, blossoming trees, a flowery lawn and drifting petals. */
    private val BLOSSOM = SceneSpec(
        sky = SkyCycle(
            night = sky(intArrayOf(0x0e1030, 0x161840, 0x1e2250, 0x282c5e, 0x34386a), 0.50f, 0.50f, 0.72f, 1f),
            dawn = sky(intArrayOf(0x383a72, 0x605894, 0xa478a6, 0xe8a0b0, 0xfcd0bc), 0.90f, 0.82f, 0.88f, 0.25f),
            day = sky(intArrayOf(0x6a96d8, 0x7ea6de, 0x96b8e4, 0xb2cae8, 0xd4dcee), 1f, 1f, 1f, 0f),
            dusk = sky(intArrayOf(0x2a2458, 0x4e3a74, 0x8a5288, 0xd07a8a, 0xf2a874), 0.90f, 0.74f, 0.78f, 0.2f),
        ),
        openSky = true,
        layers = listOf(
            LayerSpec(
                Shapes.rolling(0.07f, 0.03f, 0.04f, 0.6f, 0.018f, 0.11f, 2.2f),
                inks(1 to lit(0x8aa8a4), 3 to derive(1, HORIZON, 0.3f)), haze = 0.45f,
            ),
            LayerSpec(
                Shapes.crowns(4f, 6f, 22f, 0.05f, 0.09f, fill = 0, trunk = true, accent = 0.05f, seed = 81, lobes = true),
                inks(
                    1 to lit(0xe2bccc), 2 to lit(0xc89cb2), 3 to lit(0xf2d6e0), 5 to lit(0x6a5048),
                    6 to lit(0xfff0f4),
                ),
                haze = 0.4f,
            ),
            LayerSpec(
                Shapes.crowns(8f, 12f, 64f, 0.09f, 0.16f, fill = 0, trunk = true, accent = 0.07f, seed = 83, lobes = true),
                inks(
                    1 to lit(0xe2bccc), 2 to lit(0xc89cb2), 3 to lit(0xf2d6e0), 5 to lit(0x6a5048),
                    6 to lit(0xfff0f4),
                ),
                haze = 0.12f,
            ),
            LayerSpec(
                Shapes.ground(
                    lip(row(1), row(2), row(2, 3, 30), row(3, 4, 40)),
                    arrayOf(
                        "........................",
                        "..s................8....",
                        "...........s............",
                        "........................",
                        "......9..........s......",
                        "..............c.........",
                    ),
                    mapOf('c' to 6, 's' to 7, '8' to 8, '9' to 9), body = 4, deep = 5, tufts = Tufts.FLOWERS,
                ),
                inks(
                    1 to lit(0x9ed08a), 2 to lit(0x7cb86c), 3 to lit(0x5e9a56), 4 to lit(0x6aa85e),
                    5 to lit(0x55904c), 6 to lit(0x8cc47a), 7 to lit(0x4c8446), 8 to lit(0xf0b4c8),
                    9 to lit(0xf8f2ee),
                ),
                skyline = false,
            ),
        ),
        ambient = AmbientKind.PETALS,
    )
}
