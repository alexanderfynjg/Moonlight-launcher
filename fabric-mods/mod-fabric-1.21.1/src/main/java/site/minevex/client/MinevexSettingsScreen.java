package site.minevex.client;

import net.minecraft.client.gui.screen.Screen;

/**
 * Backward-compatible name for the old settings screen. The user-facing screen is Minevex Tools.
 */
@Deprecated
public class MinevexSettingsScreen extends MinevexToolsScreen {
    public MinevexSettingsScreen(MinevexHudConfig config, Screen parent) {
        super(config, parent);
    }
}
