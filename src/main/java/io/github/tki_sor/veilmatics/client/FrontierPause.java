package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.reporting.DraftIconButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Rearrange existing controls only. All callbacks, permission checks and report state stay with Minecraft. */
public record FrontierPause(int x, int y, int height, int header, int titleWidth, int iconsY, int iconSpan) {
    private static final Identifier MARK = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/wordmark.png");
    private static final int WIDTH = 228;
    private static final int INNER = WIDTH - 24;

    public static FrontierPause arrange(PauseScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (!screen.showsPauseMenu() || mc.isDemo()) return null;
        List<AbstractWidget> actions = new ArrayList<>();
        List<AbstractWidget> icons = new ArrayList<>();
        StringWidget title = null;
        DraftIconButton leave = null;
        for (var child : screen.children()) {
            if (child instanceof StringWidget text) title = text;
            else if (child instanceof DraftIconButton exit) leave = exit;
            else if (child instanceof SpriteIconButton icon) icons.add(icon);
            else if (child instanceof AbstractWidget action) actions.add(action);
        }
        // Vanilla adds the optional server dialog before Options and World Options.
        // Fall back to the original layout if another mod replaced the menu.
        int n = actions.size();
        if (title == null || leave == null || n < 5 || n > 6 || icons.isEmpty()
                || !actions.get(0).getMessage().equals(Component.translatable("menu.returnToGame"))
                || !actions.get(n - 2).getMessage().equals(Component.translatable("menu.options"))
                || !actions.get(n - 1).getMessage().equals(Component.translatable("options.worldOptions.button"))) return null;
        int span = icons.stream().mapToInt(AbstractWidget::getWidth).sum() + (icons.size() - 1) * 8;
        if (span > INNER) return null;
        int rows = n + 1;
        boolean tall = screen.height >= 300;
        int step = tall ? 27 : 23;
        int header = tall ? 62 : 29;
        int height = header + (rows - 1) * step + 30;
        if (screen.height < height + 32 || screen.width < WIDTH + 8) return null;
        int x = screen.width >= 480 ? screen.width / 10 : (screen.width - WIDTH) / 2;
        int y = Math.max(31, (screen.height - height) / 2);
        int left = x + 12;
        int row = y + header;
        title.setPosition(x + (WIDTH - title.getWidth()) / 2, row - 19);
        title.setMessage(screen.getTitle().copy().withColor(0xffd092));
        place(actions.get(0), left, row, INNER, 0);
        var settings = actions.get(n - 2);
        settings.setMessage(Component.translatable("tabs.veilmatics.settings"));
        place(settings, left, row += step, INNER, 1);
        place(actions.get(n - 1), left, row += step, INNER, 2);
        place(actions.get(1), left, row += step, 99, 3);
        place(actions.get(2), left + 105, row, 99, 4);
        if (n == 6) place(actions.get(3), left, row += step, INNER, 5);
        int iconLeft = x + (WIDTH - span) / 2;
        int iconsY = row + step;
        int tab = 6;
        for (var icon : icons) {
            place(icon, iconLeft, iconsY, icon.getWidth(), tab++);
            iconLeft += icon.getWidth() + 8;
        }
        place(leave, left, iconsY + step, INNER, tab);
        return new FrontierPause(x, y, height, header, title.getWidth(), iconsY, span);
    }

    private static void place(AbstractWidget widget, int x, int y, int width, int tab) {
        widget.setPosition(x, y);
        widget.setWidth(width);
        widget.setTabOrderGroup(tab);
    }

    public void draw(GuiGraphicsExtractor g) {
        int right = x + WIDTH, bottom = y + height, center = x + WIDTH / 2;
        g.fill(x + 3, y + 4, right + 3, bottom + 4, 0x50020b10);
        g.fill(x, y, right, bottom, 0xff38636a);
        g.fillGradient(x + 1, y + 1, right - 1, bottom - 1, 0xff102a35, 0xff07151f);
        g.fill(x, y, right, y + 1, 0xffc39057);
        for (int side : new int[]{x, right - 3}) {
            g.fill(side, y, side + 3, y + 3, 0xffffd28a);
            g.fill(side, bottom - 3, side + 3, bottom, 0xff579688);
        }
        if (header >= 60) {
            g.blit(GuiPipeline.TEXTURED, MARK, center - 89, y + 11, 0, 0, 178, 24, 178, 24);
        }
        rules(g, y + header - 15, titleWidth / 2 + 10, 0xff976f48);
        rules(g, iconsY + 10, iconSpan / 2 + 10, 0xff356163);
    }

    private void rules(GuiGraphicsExtractor g, int line, int gap, int color) {
        if (gap >= INNER / 2) return;
        g.fill(x + 12, line, x + WIDTH / 2 - gap, line + 1, color);
        g.fill(x + WIDTH / 2 + gap, line, x + WIDTH - 12, line + 1, color);
    }
}
