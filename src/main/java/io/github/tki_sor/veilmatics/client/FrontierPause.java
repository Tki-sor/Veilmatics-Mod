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
public record FrontierPause(int center, int header, int width, int height, Component title, List<Label> labels) {
    public record Label(Component message, int x, int y, boolean enabled) {}
    private static final int WIDTH = FrontierPauseLayout.WIDTH;
    private static final float TEXT_SCALE = FrontierPauseLayout.TEXT_SCALE;
    private static final int ICON_GAP = 10;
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
        int indent = Math.min(WIDTH / 2 - 20, Math.round(widest * TEXT_SCALE / 2));
        // A custom server title must not dictate the font size of the local actions.
        if (n == 6) choices.add(5, actions.get(3));
        var labels = new ArrayList<Label>();
        for (int i = 0; i < choices.size(); i++) {
            AbstractWidget action = choices.get(i);
            place(action, layout.left(), layout.rowY(i), WIDTH, i);
            action.setHeight(layout.rowHeight());
            // Very long server titles keep the original scrolling label.
            if (mc.font.width(action.getMessage()) * TEXT_SCALE <= WIDTH / 2 + indent - 8) {
                var label = new Label(action.getMessage(), center - indent, action.getY() + action.getHeight() / 2, action.active);
                labels.add(label);
                FrontierSkin.paint(action, (g, w) -> {
                    boolean lit = w.active && w.isHighlighted();
                    if (lit) PauseLight.select(label.y());
                    choice(g, label, w.active, lit);
                });
            }
        }
        int iconLeft = center - span / 2;
        int tab = choices.size();
        for (var icon : icons) {
            place(icon, iconLeft, layout.iconY(), icon.getWidth(), tab++);
            // The centered badge and its underline are animated together.
            FrontierSkin.back(icon, (g, w) -> {});
            iconLeft += icon.getWidth() + ICON_GAP;
        }
        return new FrontierPause(center, layout.header(), screen.width, screen.height, screen.getTitle(), List.copyOf(labels));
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
        PauseLight.remember(this);
        panel(g);
    }

    void afterglow(GuiGraphicsExtractor g, int lit) {
        panel(g);
        for (var label : labels) choice(g, label, label.enabled(), lit == label.y());
    }

    private static int ink(int color) {
        return MenuTravel.ink(color, PauseLight.light());
    }

    private void panel(GuiGraphicsExtractor g) {
        if (PauseLight.light() < .02f) return;
        var font = Minecraft.getInstance().font;
        int edge = center + WIDTH / 2;
        g.fill(0, 0, edge, height, ink(0xa41c171a));
        for (int i = 0; i < 24; i++) {
            g.fill(edge + 3 * i, 0, edge + 3 * (i + 1), height, ink((157 - 6 * i) << 24 | 0x1c171a));
        }
        int offset = MenuTravel.lift(PauseLight.light());
        lamp(g, center, header - 12 + offset);
        // Crop only an unusually long translation; do not change its logical font size.
        String label = font.plainSubstrByWidth(title.getString(), (int) ((WIDTH - 12) / TEXT_SCALE));
        g.pose().pushMatrix();
        g.pose().translate(center - TEXT_SCALE * font.width(label) / 2, header + offset);
        g.pose().scale(TEXT_SCALE, TEXT_SCALE);
        g.text(font, label, 0, 0, ink(AMBER), false);
        g.pose().popMatrix();
    }

    private static void choice(GuiGraphicsExtractor g, Label label, boolean active, boolean lit) {
        if (PauseLight.light() < .02f) return;
        int text = label.x();
        int y = label.y() + MenuTravel.lift(PauseLight.light());
        stop(g, text - 14, y, lit);
        g.pose().pushMatrix();
        g.pose().translate(text + (lit ? 3 : 0), y - 4 * TEXT_SCALE);
        g.pose().scale(TEXT_SCALE, TEXT_SCALE);
        g.text(Minecraft.getInstance().font, label.message(), 0, 0, ink(!active ? 0xffa29686 : lit ? AMBER : PAPER));
        g.pose().popMatrix();
    }

    private static void stop(GuiGraphicsExtractor g, int x, int y, boolean lit) {
        // A brass stop extends into a handle when selected.
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.75f);
        g.fill(-3, -2, 3, 2, ink(0xff21191b));
        g.fill(-2, -3, 2, 3, ink(0xff21191b));
        g.fill(-2, -2, 2, 2, ink(lit ? 0xffbb7546 : 0xff755844));
        g.fill(-2, -2, 1, -1, ink(lit ? PAPER : 0xffb18b64));
        if (lit) {
            g.fill(-1, -2, 7, 1, ink(0xffe2b77d));
            g.fill(4, -4, 10, 3, ink(0xff7a3c22));
            g.fill(4, -4, 9, 1, ink(AMBER));
            g.fill(5, -4, 8, -3, ink(PAPER));
        }
        g.pose().popMatrix();
    }

    private static void lamp(GuiGraphicsExtractor g, int x, int y) {
        // The cord reaches the ceiling; the hood and cone use the same fixed artwork scale.
        float scale = FrontierPauseLayout.LAMP_SCALE;
        int unit = 2;
        int cord = Math.round(unit * scale), cordEnd = y - Math.round(7 * unit * scale);
        g.fill(x - cord, 0, x + cord, cordEnd, ink(0xff120f12));
        g.fill(x, 0, x + 1, cordEnd, ink(0xff473939));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        for (int i = 0; i < 16; i++) {
            int radius = 23 + i * 5;
            int line = i * (unit + 1);
            g.fill(-radius, line, radius, line + unit + 1, ink((48 - i * 3) << 24 | 0xff9b44));
        }
        g.fill(-4 * unit, -10 * unit, 4 * unit, -4 * unit, ink(0xff181519));
        g.fill(-3 * unit, -10 * unit + 1, 3 * unit - 1, -5 * unit, ink(0xff654637));
        g.fill(-2 * unit, -10 * unit + 1, -unit, -5 * unit, ink(0xffba8052));
        for (int i = 0; i < 5; i++) {
            int radius = (10 + 3 * i) * unit / 2, row = -(6 - i) * unit - 1;
            g.fill(-radius, row, radius, row + unit, ink(0xff211c20));
            g.fill(-radius + unit, row, radius / 2, row + unit, ink(0xff584239));
            g.fill(-radius + 2 * unit, row, -radius / 2, row + 1, ink(0xff966446));
        }
        g.fill(-12 * unit, -unit - 1, 12 * unit, 1, ink(0xff21191b));
        g.fill(-11 * unit, 0, 11 * unit, unit, ink(0xffd16a34));
        g.fill(-9 * unit, 0, 9 * unit, unit, ink(AMBER));
        g.fill(-4 * unit, 0, 4 * unit, 2 * unit + 1, ink(0xffffda83));
        g.fill(-3 * unit, 1, 3 * unit, unit + 1, ink(0xfffff2ca));
        g.pose().popMatrix();
    }
}
