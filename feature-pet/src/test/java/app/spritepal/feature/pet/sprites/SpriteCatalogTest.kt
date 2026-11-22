package app.spritepal.feature.pet.sprites

import org.junit.Assert.assertEquals
import org.junit.Test

class SpriteCatalogTest {
    @Test
    fun readsOptionalNamesAndOrderedTypes() {
        val entries = SpriteCatalog.parse(
            """{"sprites":[
                {"id":"0641-incarnate","v":3,"label":"Stormy","labelDe":"Sturm","types":["flying","electric"]},
                {"id":"0001","v":1},
                {"id":"0002","v":1,"label":null,"labelDe":"  ","types":["",null,"grass"]},
                {"id":"0003","v":1,"labelDe":"Blatt","types":null}
            ]}"""
        )

        assertEquals(listOf(
            SpriteEntry("0641-incarnate", 3, "Stormy", "Sturm", listOf("flying", "electric")),
            SpriteEntry("0001", 1),
            SpriteEntry("0002", 1, types = listOf("grass")),
            SpriteEntry("0003", 1, labelDe = "Blatt"),
        ), entries)
    }
}
