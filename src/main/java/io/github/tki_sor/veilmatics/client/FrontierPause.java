package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.reporting.DraftIconButton;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Keep Minecraft's actions, narration, permissions and draft report state. */
public record FrontierPause(int center, int header, int height, Component title) {
    private static final int WIDTH = FrontierPauseLayout.WIDTH;
    private static final int TEXT_SCALE = FrontierPauseLayout.TEXT_SCALE;
    private static final int ICON_GAP = 12;
    private static final int PAPER = 0xfff7ebd1;
    private static final int AMBER = 0xffffaa54;

    public static FrontierPause arrange(PauseScreen screen, Consumer<AbstractWidget> remove) {
        Minecraft mc = Minecraft.getInstance();
        if (!screen.showsPauseMenu() || mc.isDemo()) return null;
        List<AbstractWidget> actions = new ArrayList<>();
        List<AbstractWidget> icons = new ArrayList<>();
        List<AbstractWidget> omitted = new ArrayList<>();
        StringWidget title = null;
        DraftIconButton leave = null;
        for (var child : screen.children()) {
            if (child instanceof StringWidget text && text.getMessage().equals(screen.getTitle())) title = text;
            else if (child instanceof DraftIconButton exit) leave = exit;
            else if (child instanceof SpriteIconButton icon) {
                if (omit(icon)) omitted.add(icon);
                else icons.add(icon);
            } else if (child instanceof Button.Plain action) actions.add(action);
            else return null;
        }
        // A server dialog may precede Options. Don't rearrange an unfamiliar menu.
        int n = actions.size();
        if (title == null || leave == null || n < 5 || n > 6 || icons.isEmpty()
                || !leave.getMessage().equals(CommonComponents.disconnectButtonLabel(mc.isLocalServer()))
                || !actions.get(0).getMessage().equals(Component.translatable("menu.returnToGame"))
                || !actions.get(1).getMessage().equals(Component.translatable("gui.advancements"))
                || !actions.get(2).getMessage().equals(Component.translatable("gui.stats"))
                || !actions.get(n - 2).getMessage().equals(Component.translatable("menu.options"))
                || !actions.get(n - 1).getMessage().equals(Component.translatable("options.worldOptions.button"))) return null;
        int span = icons.stream().mapToInt(AbstractWidget::getWidth).sum() + (icons.size() - 1) * ICON_GAP;
        int iconHeight = icons.stream().mapToInt(AbstractWidget::getHeight).max().orElse(0);
        var layout = FrontierPauseLayout.fit(screen.width, screen.height, n + 1, span, iconHeight);
        if (layout == null) return null;
        int center = layout.center();
        // Remove listeners as well as renderables before Minecraft picks the initial focus.
        omitted.forEach(remove);
        title.setVisible(false);
        var settings = actions.get(n - 2);
        settings.setMessage(Component.translatable("tabs.veilmatics.settings"));
        actions.getLast().setMessage(Component.translatable("options.worldOptions.title"));
        if (mc.isLocalServer()) leave.setMessage(Component.translatable("pause.veilmatics.save"));
        var choices = new ArrayList<>(List.of(actions.getFirst(), settings, actions.getLast(), actions.get(1), actions.get(2), leave));
        int widest = choices.stream().mapToInt(w -> mc.font.width(w.getMessage())).max().orElse(0);
        int indent = Math.min(WIDTH / 2 - 26, widest * TEXT_SCALE / 2);
        // A custom server title must not dictate the font size of the local actions.
        if (n == 6) choices.add(5, actions.get(3));
        for (int i = 0; i < choices.size(); i++) {
            AbstractWidget action = choices.get(i);
            place(action, layout.left(), layout.rowY(i), WIDTH, i);
            action.setHeight(layout.rowHeight());
            // Very long server titles keep the original scrolling label.
            if (mc.font.width(action.getMessage()) * TEXT_SCALE <= WIDTH / 2 + indent - 6) {
                FrontierSkin.paint(action, (g, w) -> choice(g, w, center - indent));
            }
        }
        int iconLeft = center - span / 2;
        int tab = choices.size();
        for (var icon : icons) {
            place(icon, iconLeft, layout.iconY(), icon.getWidth(), tab++);
            FrontierSkin.back(icon, FrontierTitle::tool);
            iconLeft += icon.getWidth() + ICON_GAP;
        }
        return new FrontierPause(center, layout.header(), screen.height, screen.getTitle());
    }

    private static boolean omit(SpriteIconButton icon) {
        // Inactive buttons use a styled copy. Match the translation key, preserving vanilla's LAN and server checks.
        if (icon.getClass() != SpriteIconButton.class
                || !(icon.getMessage().getContents() instanceof TranslatableContents label)) return false;
        return switch (label.getKey()) {
            case "menu.reportBugs", "menu.sendFeedback" -> true;
            case "menu.other_players" -> !icon.active;
            default -> false;
        };
    }

    private static void place(AbstractWidget widget, int x, int y, int width, int tab) {
        widget.setPosition(x, y);
        widget.setWidth(width);
        widget.setTabOrderGroup(tab);
    }

    public void draw(GuiGraphicsExtractor g) {
        var font = Minecraft.getInstance().font;
        int edge = center + WIDTH / 2;
        g.fill(0, 0, edge, height, 0xa41c171a);
        for (int i = 0; i < 24; i++) {
            g.fill(edge + 4 * i, 0, edge + 4 * (i + 1), height, (157 - 6 * i) << 24 | 0x1c171a);
        }
        lamp(g, center, header - 17);
        // Crop only an unusually long translation; do not change its logical font size.
        String label = font.plainSubstrByWidth(title.getString(), (WIDTH - 12) / TEXT_SCALE);
        g.pose().pushMatrix();
        g.pose().translate(center - TEXT_SCALE * font.width(label) / 2, header);
        g.pose().scale(TEXT_SCALE, TEXT_SCALE);
        g.text(font, label, 0, 0, AMBER, false);
        g.pose().popMatrix();
    }

    private static void choice(GuiGraphicsExtractor g, AbstractWidget widget, int text) {
        int x = text - 17;
        int y = widget.getY() + widget.getHeight() / 2;
        boolean lit = widget.active && widget.isHighlighted();
        // A brass stop extends into a handle when selected.
        g.fill(x - 3, y - 2, x + 3, y + 2, 0xff21191b);
        g.fill(x - 2, y - 3, x + 2, y + 3, 0xff21191b);
        g.fill(x - 2, y - 2, x + 2, y + 2, lit ? 0xffbb7546 : 0xff755844);
        g.fill(x - 2, y - 2, x + 1, y - 1, lit ? PAPER : 0xffb18b64);
        if (lit) {
            g.fill(x - 1, y - 2, x + 7, y + 1, 0xffe2b77d);
            g.fill(x + 4, y - 4, x + 10, y + 3, 0xff7a3c22);
            g.fill(x + 4, y - 4, x + 9, y + 1, AMBER);
            g.fill(x + 5, y - 4, x + 8, y - 3, PAPER);
        }
        g.pose().pushMatrix();
        g.pose().translate(text + (lit ? 3 : 0), y - 4 * TEXT_SCALE);
        g.pose().scale(TEXT_SCALE, TEXT_SCALE);
        g.text(Minecraft.getInstance().font, widget.getMessage(), 0, 0, !widget.active ? 0xffa29686 : lit ? AMBER : PAPER);
        g.pose().popMatrix();
    }

    private static void lamp(GuiGraphicsExtractor g, int x, int y) {
        // The cord reaches the ceiling. The flared hood casts a pool of light on the lettering.
        int unit = FrontierPauseLayout.LAMP_UNIT;
        for (int i = 0; i < 16; i++) {
            int radius = 23 + i * 5;
            int line = y + i * (unit + 1);
            g.fill(x - radius, line, x + radius, line + unit + 1, (48 - i * 3) << 24 | 0xff9b44);
        }
        g.fill(x - unit, 0, x + unit, y - 7 * unit, 0xff120f12);
        g.fill(x, 0, x + 1, y - 7 * unit, 0xff473939);
        g.fill(x - 4 * unit, y - 10 * unit, x + 4 * unit, y - 4 * unit, 0xff181519);
        g.fill(x - 3 * unit, y - 10 * unit + 1, x + 3 * unit - 1, y - 5 * unit, 0xff654637);
        g.fill(x - 2 * unit, y - 10 * unit + 1, x - unit, y - 5 * unit, 0xffba8052);
        for (int i = 0; i < 5; i++) {
            int radius = (10 + 3 * i) * unit / 2, row = y - (6 - i) * unit - 1;
            g.fill(x - radius, row, x + radius, row + unit, 0xff211c20);
            g.fill(x - radius + unit, row, x + radius / 2, row + unit, 0xff584239);
            g.fill(x - radius + 2 * unit, row, x - radius / 2, row + 1, 0xff966446);
        }
        g.fill(x - 12 * unit, y - unit - 1, x + 12 * unit, y + 1, 0xff21191b);
        g.fill(x - 11 * unit, y, x + 11 * unit, y + unit, 0xffd16a34);
        g.fill(x - 9 * unit, y, x + 9 * unit, y + unit, AMBER);
        g.fill(x - 4 * unit, y, x + 4 * unit, y + 2 * unit + 1, 0xffffda83);
        g.fill(x - 3 * unit, y + 1, x + 3 * unit, y + unit + 1, 0xfffff2ca);
    }
}
