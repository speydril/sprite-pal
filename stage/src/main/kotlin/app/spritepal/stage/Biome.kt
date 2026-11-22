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
    BLOSSOM("blossom"),
    TYPE_BUG("type-bug"),
    TYPE_DARK("type-dark"),
    TYPE_DRAGON("type-dragon"),
    TYPE_ELECTRIC("type-electric"),
    TYPE_FAIRY("type-fairy"),
    TYPE_FIGHTING("type-fighting"),
    TYPE_FIRE("type-fire"),
    TYPE_FLYING("type-flying"),
    TYPE_GHOST("type-ghost"),
    TYPE_GRASS("type-grass"),
    TYPE_GROUND("type-ground"),
    TYPE_ICE("type-ice"),
    TYPE_NORMAL("type-normal"),
    TYPE_POISON("type-poison"),
    TYPE_PSYCHIC("type-psychic"),
    TYPE_ROCK("type-rock"),
    TYPE_STEEL("type-steel"),
    TYPE_WATER("type-water");

    val creatureType: String?
        get() = id.takeIf { it.startsWith(TYPE_PREFIX) }?.removePrefix(TYPE_PREFIX)

    companion object {
        private const val TYPE_PREFIX = "type-"

        fun forCreatureType(type: String?): Biome? = type?.let { fromId(TYPE_PREFIX + it) }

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
