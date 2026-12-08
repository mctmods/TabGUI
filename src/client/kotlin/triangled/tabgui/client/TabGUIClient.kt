package triangled.tabgui.client

import net.fabricmc.api.ClientModInitializer
import org.polyfrost.oneconfig.api.hud.v1.HudManager

object TabGUIClient : ClientModInitializer {
    /** Single-instance HUD: OneConfig uses this object itself as the live HUD. */
    val hud = TabGuiHud()

    override fun onInitializeClient() {
        TabGuiConfig.preload()
        TabGui.init()
        HudManager.register(hud)
    }
}
