package gg.floyd.features

import com.google.gson.JsonParser
import gg.floyd.features.impl.render.LegacyClickGUIModule
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * scripts/verify-runtime-scaffold.py checks a running client against
 * scripts/runtime-scaffold-contract.json; this keeps its catalog equal to the one this checkout compiles.
 */
class RuntimeModuleCatalogContractTest {
    @Test
    fun `the runtime verifier's module catalog is the compiled one`() {
        val contract = JsonParser.parseString(File("scripts/runtime-scaffold-contract.json").readText())
            .asJsonObject.getAsJsonArray("categories").map { category ->
                val entry = category.asJsonObject
                entry.get("name").asString to entry.getAsJsonArray("modules").map { module ->
                    module.asJsonObject.get("name").asString to module.asJsonObject.get("visibleInGui").asBoolean
                }
            }
        val compiled = Category.categories.values.map { category ->
            category.name to ModuleCatalog.modules.filter { it.category === category }.map { module ->
                // The contract describes the public build, whose legacy GUI module is "Floyd GUI".
                (if (module === LegacyClickGUIModule) PUBLIC_LEGACY_GUI_NAME else module.name) to module.visibleInGui
            }
        }

        assertEquals(compiled, contract)
    }

    private companion object {
        const val PUBLIC_LEGACY_GUI_NAME = "Floyd GUI"
    }
}
