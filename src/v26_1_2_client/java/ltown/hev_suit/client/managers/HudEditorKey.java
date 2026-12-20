package ltown.hev_suit.client.managers;

import com.mojang.blaze3d.platform.InputConstants;
import ltown.hev_suit.client.screen.HudEditScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Key (default H) that opens the HUD drag-and-drop editor. */
public final class HudEditorKey {
    private static final KeyMapping OPEN_EDITOR = KeyMappingHelper.registerKeyMapping(
            new KeyMapping(
                    "key.hev_suit.hud_editor",
                    InputConstants.Type.KEYSYM,
                    GLFW.GLFW_KEY_H,
                    EventManager.CONFIG_CATEGORY
            )
    );

    private HudEditorKey() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_EDITOR.consumeClick()) {
                if (client.screen == null && client.player != null) {
                    client.setScreen(new HudEditScreen(null));
                }
            }
        });
    }
}
