@file:OptIn(ExperimentalOneConfigUiApi::class)

package triangled.tabgui.client

import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigDestination
import org.polyfrost.oneconfig.api.ui.v1.page.OneConfigPages
import org.polyfrost.oneconfig.internal.ui.api.ConfigData
import org.polyfrost.oneconfig.internal.ui.api.ConfigRegistry

/**
 * The mods whose settings TabGUI can open, as OneConfig's mods page lists them: a mod's OneConfig
 * page when it has one, otherwise its Mod Menu screen (OneConfig skips the Mod Menu one for mods
 * with both). Mods with neither are not listed, nor are HUDs.
 */
// shortcut: OneConfig's only list of mods with settings, deduped across OneConfig and Mod Menu, is
// internal;
// switch if it exposes one publicly
object ModConfigs {
    /**
     * Changes whenever OneConfig's list of configs does; it keeps registering them after startup.
     */
    val revision: Int
        get() = ConfigRegistry.revision

    fun ids(): List<String> =
        ConfigRegistry.configs
            .filter(ConfigRegistry::shouldShowModCard)
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.toString() })
            .map { it.id }
            .distinct()

    fun title(id: String): String? = find(id)?.title?.toString()

    fun open(id: String) {
        val config = find(id) ?: return
        // Mod Menu screens open through their card's action; OneConfig pages have none and open by
        // id
        config.onOpen?.invoke()
            ?: OneConfigUI.open(OneConfigDestination.ModConfig(OneConfigPages.modConfig(id)))
    }

    private fun find(id: String): ConfigData? =
        ConfigRegistry.findById(id)?.takeIf(ConfigRegistry::shouldShowModCard)
}
