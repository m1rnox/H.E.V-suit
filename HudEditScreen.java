package ltown.hev_suit.client.screen;

import ltown.hev_suit.client.managers.HudLayoutManager;
import ltown.hev_suit.client.managers.SettingsManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * Drag-and-drop editor for HEV HUD elements. Left-drag an element to move it, right-click it to
 * put it back to its default spot. Positions are saved when the screen closes.
 */
public class HudEditScreen extends Screen {
    private final Screen parent;
    private String dragging = null;
    private double grabX, grabY;     // mouse position when the drag started
    private int startDx, startDy;    // element offset when the drag started

    public HudEditScreen(Screen parent) {
        super(Component.literal("HEV HUD — перемещение"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        HudLayoutManager.editing = true;
        int bw = 120;
        this.addRenderableWidget(Button.builder(Component.literal("Сбросить всё"), b -> HudLayoutManager.resetAll())
                .bounds(this.width / 2 - bw - 4, this.height / 2 + 20, bw, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Готово"), b -> this.onClose())
                .bounds(this.width / 2 + 4, this.height / 2 + 20, bw, 20).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // no blur / dark background: the HUD has to stay visible
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int primary = SettingsManager.hudPrimaryColor;
        String hovered = dragging != null ? dragging : elementAt(mouseX, mouseY);
        for (Map.Entry<String, int[]> e : HudLayoutManager.allBounds().entrySet()) {
            int[] b = e.getValue();
            boolean hot = e.getKey().equals(hovered);
            int border = hot ? 0xFFFFFFFF : (0xAA000000 | (primary & 0x00FFFFFF));
            if (hot) g.fill(b[0] - 2, b[1] - 2, b[2] + 2, b[3] + 2, 0x30FFFFFF);
            g.fill(b[0] - 2, b[1] - 2, b[2] + 2, b[1] - 1, border);
            g.fill(b[0] - 2, b[3] + 1, b[2] + 2, b[3] + 2, border);
            g.fill(b[0] - 2, b[1] - 1, b[0] - 1, b[3] + 1, border);
            g.fill(b[2] + 1, b[1] - 1, b[2] + 2, b[3] + 1, border);
            String name = HudLayoutManager.displayName(e.getKey());
            int ty = b[1] - 12 < 0 ? b[3] + 4 : b[1] - 12;
            g.text(this.font, name, b[0], ty, hot ? 0xFFFFFFFF : 0xFFDDDDDD, true);
        }

        g.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 30, primary);
        g.centeredText(this.font, Component.literal("ЛКМ — перетащить элемент, ПКМ — вернуть на место"), this.width / 2, this.height / 2 - 16, 0xFFFFFFFF);
        g.centeredText(this.font, Component.literal("Esc / Готово — сохранить"), this.width / 2, this.height / 2 - 4, 0xFFAAAAAA);

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private String elementAt(double mx, double my) {
        String found = null;
        int bestArea = Integer.MAX_VALUE;
        for (Map.Entry<String, int[]> e : HudLayoutManager.allBounds().entrySet()) {
            int[] b = e.getValue();
            if (mx >= b[0] - 2 && mx <= b[2] + 2 && my >= b[1] - 2 && my <= b[3] + 2) {
                int area = (b[2] - b[0]) * (b[3] - b[1]);
                if (area < bestArea) { bestArea = area; found = e.getKey(); }
            }
        }
        return found;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        String id = elementAt(event.x(), event.y());
        if (id == null) return false;
        if (event.button() == 1) {
            HudLayoutManager.reset(id);
            return true;
        }
        if (event.button() == 0) {
            dragging = id;
            grabX = event.x();
            grabY = event.y();
            startDx = HudLayoutManager.dx(id, this.width);
            startDy = HudLayoutManager.dy(id, this.height);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging != null) {
            int nx = startDx + (int) Math.round(event.x() - grabX);
            int ny = startDy + (int) Math.round(event.y() - grabY);
            HudLayoutManager.setOffsetPx(dragging, nx, ny, this.width, this.height);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void removed() {
        HudLayoutManager.editing = false;
        HudLayoutManager.save();
        super.removed();
    }

    @Override
    public void onClose() {
        HudLayoutManager.editing = false;
        HudLayoutManager.save();
        if (this.minecraft != null) this.minecraft.setScreen(this.parent);
    }
}
