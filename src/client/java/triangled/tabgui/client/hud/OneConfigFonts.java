package triangled.tabgui.client.hud;

import org.jetbrains.annotations.Nullable;
import org.polyfrost.oneconfig.api.hud.v1.Hud;
import org.polyfrost.oneconfig.api.hud.v1.HudFonts;

/** Java, because OneConfig's HudFonts is Kotlin-internal and Java ignores that. */
public final class OneConfigFonts {
  private OneConfigFonts() {}

  // shortcut: HudFonts is internal, so a OneConfig update may rename it; switch to the public API
  // if one appears
  public static @Nullable String nameOf(Hud hud) {
    return HudFonts.INSTANCE.nameOf(hud);
  }
}
