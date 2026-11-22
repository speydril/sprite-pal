package app.spritepal.stage

import app.spritepal.pet.SpriteInfo

/**
 * The kinds of place a creature can live in. Each one is a full scene: sky tint, far and near
 * scenery, ground, and optionally something moving (snow, embers, waves). Time of day applies
 * to all of them.
 *
 * [id] is what is stored in settings; never rename one.
 */
enum class Biome(val id: String) {
    MEADOW("meadow"),
    FOREST("forest"),
    BEACH("beach"),
    VOLCANO("volcano"),
    DESERT("desert"),
    SNOW("snow"),
    CAVE("cave"),
    MOUNTAIN("mountain"),
    CLOUDS("clouds"),
    BLOSSOM("blossom");

    companion object {
        fun fromId(id: String?): Biome? = entries.firstOrNull { it.id == id }
    }
}

/** Picks the scene that suits a creature, from nothing but how its image looks. */
object Biomes {
    /**
     * Chooses a biome from the sprite's own colours (and whether it is drawn hovering):
     * fiery reds and oranges live by a volcano, blues by the sea, pale icy ones in the snow,
     * purples in a cave, and so on. Outline-dark pixels are ignored, and vivid colours count
     * for more than muted ones. Deterministic: the same image always gets the same biome.
     * Never throws; an empty image gets [Biome.MEADOW].
     */
    fun forSprite(argb: IntArray, info: SpriteInfo): Biome =
        try {
            SpriteColors.classify(argb, info)
        } catch (_: RuntimeException) {
            Biome.MEADOW
        }
}
