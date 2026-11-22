package app.spritepal.feature.pet.view

import app.spritepal.feature.pet.PetConfig
import app.spritepal.stage.Biome
import app.spritepal.stage.StageStyle

/**
 * The stage look for a [PetConfig.background] setting: "black" -> plain black; a known
 * `Biome.id` -> that biome; "auto" or an id this build does not know -> [autoBiome], the biome
 * picked for the current creature (null while no sprite is loaded yet: the stage default). Pure.
 */
fun stageStyleFor(background: String, autoBiome: Biome?): StageStyle = when (background) {
    PetConfig.BACKGROUND_BLACK -> StageStyle(black = true)
    else -> {
        val chosen = if (background == PetConfig.BACKGROUND_AUTO) null else Biome.fromId(background)
        val biome = chosen ?: autoBiome
        if (biome == null) StageStyle() else StageStyle(biome = biome)
    }
}
