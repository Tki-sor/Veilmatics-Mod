package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;

/** The visible face of a control. Vanilla still owns its value and input bounds. */
public final class FrontierControls {
    private static final int INK = 0xff130f11;
    private static final int IVORY = 0xfff7ebd1;
    private static final int BRASS = 0xffffbe79;
    private static final int LIT = 0xffffe3a0;
    private static final int MUTED = 0xffa29a90;
    private static final int DULL = 0xff695d54;

    private FrontierControls() {}

    /** Returns true when the label has also been drawn. */
    public static boolean button(GuiGraphicsExtractor g, AbstractWidget w) {
        if (w instanceof CycleButton<?> cycle && w.getWidth() >= 64 && w.getHeight() >= 16) {
            var pair = OptionText.read(w.getMessage());
            if (pair != null) {
                cycle(g, cycle, pair);
                return true;
            }
        }
        if (w.getClass() == Button.Plain.class) {
            String key = w.getMessage().getContents() instanceof TranslatableContents t ? t.getKey() : "";
            switch (key) {
                case "options.online", "options.skinCustomisation", "options.language", "options.chat",
                     "options.resourcepack", "options.telemetry", "options.credits_and_attribution",
                     "options.mouse_settings", "controls.keybinds", "options.controls", "options.font",
                     "options.accessibility.link", "options.online.xboxSettings" -> link(g, w);
                case "gui.done", "selectWorld.create" -> action(g, w, true);
                default -> action(g, w, false);
            }
            return true;
        }
        keycap(g, w, false);
        return false;
    }

    static void action(GuiGraphicsExtractor g, AbstractWidget w, boolean primary) {
        keycap(g, w, primary);
        int y = w.getY() + (w.getHeight() - 9) / 2 + (FrontierSkin.pressed(w) ? 1 : 0);
        text(g, w, w.getMessage(), w.getX() + 3, w.getRight() - 3, y, 0, w.isHighlighted() ? 0xfffff5df : IVORY);
    }

    // A raised key with a worn upper lip. The travel fits inside the hit area.
    private static void keycap(GuiGraphicsExtractor g, AbstractWidget w, boolean primary) {
        boolean down = FrontierSkin.pressed(w), hot = w.isHighlighted();
        int x = w.getX(), y = w.getY(), r = w.getRight(), b = w.getBottom();
        int top = y + (down ? 2 : 0);
        int face = !w.active ? 0xff322e2d : down ? 0xff563928
                : primary ? hot ? 0xffa3542b : 0xff824123 : hot ? 0xff644834 : 0xff453d39;
        int rim = !w.active ? 0xff48423c : down ? 0xff895938
                : primary ? hot ? 0xffffc788 : 0xffda8950 : hot ? 0xffda935b : 0xff796956;
        g.fill(x + 1, y + 1, r - 1, b, INK);
        g.fill(x, top + 1, r, b - 2, face);
        g.fill(x + 1, top, r - 1, top + 1, rim);
        g.fill(x + 1, b - 2, r - 1, b - 1, down ? INK : primary && w.active ? 0xff482316 : 0xff282224);
        focus(g, w);
    }

    static void link(GuiGraphicsExtractor g, AbstractWidget w) {
        int offset = FrontierSkin.pressed(w) ? 1 : 0;
        int x = w.getX(), y = w.getY() + offset, r = w.getRight(), b = w.getBottom();
        boolean hot = w.active && w.isHighlighted();
        g.fill(x, y, r, b - 1, hot ? 0xff60452f : w.active ? 0xff423932 : 0xff302d2c);
        g.fill(x, y, r, y + 1, hot ? 0xffbc7849 : 0xff635348);
        g.fill(x, b - 1, r, b, INK);
        int mid = y + w.getHeight() / 2;
        text(g, w, w.getMessage(), x + 6, r - 17, mid - 4, -1, hot ? LIT : IVORY);
        int tip = r - (hot ? 6 : 8), color = !w.active ? DULL : hot ? LIT : BRASS;
        g.fill(tip - 5, mid - 1, tip, mid + 1, color);
        for (int i = 0; i < 3; i++) g.fill(tip - 1 + i, mid - 3 + i, tip + i, mid + 3 - i, color);
        focus(g, w);
    }

    private static void focus(GuiGraphicsExtractor g, AbstractWidget w) {
        if (w.active && w.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            g.outline(w.getX(), w.getY(), w.getWidth(), w.getHeight(), LIT);
        }
    }

    private static void row(GuiGraphicsExtractor g, AbstractWidget w, boolean down) {
        if (w.active && (down || w.isHighlighted())) {
            g.fill(w.getX(), w.getY(), w.getRight(), w.getBottom(), down ? 0xff36281f : 0xff514032);
        }
    }

    private static void cycle(GuiGraphicsExtractor g, CycleButton<?> w, OptionText pair) {
        boolean down = FrontierSkin.pressed(w);
        row(g, w, down);
        int mid = w.getY() + w.getHeight() / 2 + (down ? 1 : 0);
        int right = w.getRight() - 4;
        if (w.getValue() instanceof Boolean on && (pair.value.equals(CommonComponents.OPTION_ON)
                || pair.value.equals(CommonComponents.OPTION_OFF))) {
            rocker(g, w, right, mid, on);
            pair.draw(g, w, mid - 4, right - 26, on ? LIT : 0xffc1b6aa);
        } else {
            // Scroll or Shift-click to cycle in the other direction.
            int color = !w.active ? DULL : w.isHighlighted() ? LIT : 0xffca9661;
            for (int i = 0; i < 3; i++) {
                g.fill(right - 5 + i, mid - 2 - i, right - i, mid - 1 - i, color);
                g.fill(right - 5 + i, mid + 1 + i, right - i, mid + 2 + i, color);
            }
            pair.draw(g, w, mid - 4, right - 10, BRASS);
        }
        focus(g, w);
    }

    private static void rocker(GuiGraphicsExtractor g, AbstractWidget w, int r, int y, boolean on) {
        int x = r - 21, knob = on ? r - 9 : x + 1;
        g.fill(x, y - 5, r, y + 5, INK);
        g.fill(x, y + 5, r, y + 6, 0xff655444);
        g.fill(x + 1, y - 3, r - 1, y + 3, !w.active ? 0xff3d3938 : on ? 0xff367263 : 0xff4c4540);
        if (on && w.active) g.fill(x + 5, y - 2, x + 6, y + 2, 0xffa2ecc2);
        int cap = !w.active ? DULL : w.isHighlighted() ? LIT : on ? 0xffedc485 : 0xffb6a799;
        g.fill(knob - 1, y - 4, knob + 9, y + 5, INK);
        g.fill(knob, y - 4, knob + 8, y + 3, cap);
        g.fill(knob, y - 4, knob + 8, y - 3, w.active ? IVORY : MUTED);
        g.fill(knob, y + 3, knob + 8, y + 4, on ? 0xff966033 : DULL);
        g.fill(knob + 3, y - 2, knob + 4, y + 2, 0x69564234);
        g.fill(knob + 5, y - 2, knob + 6, y + 2, 0x69564234);
    }

    public static void slider(GuiGraphicsExtractor g, AbstractWidget w, double value, boolean adjustable, boolean dragging) {
        boolean editing = w.active && (dragging || (adjustable && w.isFocused()
                && Minecraft.getInstance().getLastInputType().isKeyboard()));
        boolean hot = w.active && (editing || w.isHighlighted());
        row(g, w, editing);
        int x = w.getX(), r = w.getRight(), y = w.getBottom() - 5;
        int labelY = w.getY() + (w.getHeight() - 16) / 2;
        OptionText pair = OptionText.read(w.getMessage());
        if (pair != null) pair.draw(g, w, labelY, r - 4, hot ? LIT : BRASS);
        else text(g, w, w.getMessage(), x + 4, r - 4, labelY, -1, IVORY);

        // Keep both end stops and rounding identical to AbstractSliderButton.
        int handle = x + (int) (Math.clamp(value, 0.0, 1.0) * (w.getWidth() - 8));
        g.fill(x + 3, y - 2, r - 3, y + 2, INK);
        g.fill(x + 3, y + 2, r - 3, y + 3, 0xff665447);
        g.fill(x + 4, y - 1, r - 4, y + 1, 0xff413735);
        g.fill(x + 4, y - 1, handle + 4, y + 1, !w.active ? DULL : hot ? 0xffffb35a : 0xffd18340);
        g.fill(handle, y - 3, handle + 8, y + 4, INK);
        g.fill(handle + 1, y - 3, handle + 7, y + 3, !w.active ? DULL : editing ? 0xffff9f43 : 0xffca965f);
        g.fill(handle + 1, y - 3, handle + 7, y - 1, !w.active ? MUTED : hot ? 0xfffff0c3 : 0xffffd899);
        g.fill(handle + 1, y + 2, handle + 7, y + 3, 0xff754428);
        g.fill(handle + 3, y - 2, handle + 5, y + 2, w.active ? 0xff82502d : INK);
        focus(g, w);
    }

    // Use translated components and the native format arguments, including
    // styled values. Unknown formats stay intact and scroll as one line.
    private record OptionText(Component name, Component value) {
        static OptionText read(Component message) {
            if (!(message.getContents() instanceof TranslatableContents t) || !message.getSiblings().isEmpty()) return null;
            Object[] args = t.getArgs();
            if (t.getKey().equals("options.chat.delay") || t.getKey().equals("options.chat.delay_none")) {
                return duration("tabs.veilmatics.chatDelay", args);
            }
            if (t.getKey().equals("options.chunkFade.seconds") || t.getKey().equals("options.chunkFade.none")) {
                return duration("options.chunkFade", args);
            }
            if (args.length == 0 || !(args[0] instanceof Component name)) return null;
            Component value = switch (t.getKey()) {
                case "options.generic_value" -> args.length == 2 && args[1] instanceof Component c ? c : null;
                case "options.percent_value" -> args.length == 2 ? Component.translatable("loading.progress", args[1]) : null;
                case "options.pixel_value" -> args.length == 2 ? Component.literal(args[1] + "px") : null;
                case "options.off.composed" -> CommonComponents.OPTION_OFF;
                case "options.on.composed" -> CommonComponents.OPTION_ON;
                default -> null;
            };
            return value == null ? null : new OptionText(name, value);
        }

        private static OptionText duration(String label, Object[] args) {
            return new OptionText(Component.translatable(label), args.length == 0 ? Component.translatable("gui.none")
                    : Component.translatable("tabs.veilmatics.seconds", args[0]));
        }

        void draw(GuiGraphicsExtractor g, AbstractWidget w, int y, int right, int color) {
            int left = w.getX() + 4;
            int valueWidth = Math.min(Minecraft.getInstance().font.width(value), (right - left) * 2 / 3);
            int split = right - valueWidth;
            text(g, w, name, left, split - 4, y, -1, IVORY);
            text(g, w, value, split, right, y, 1, color);
        }
    }

    private static void text(GuiGraphicsExtractor g, AbstractWidget w, Component message, int left, int right, int y,
                             int align, int color) {
        var font = Minecraft.getInstance().font;
        int width = font.width(message);
        if (!w.active) color = MUTED;
        else if (w.getLabelTextColor() != 0xffffffff) color = w.getLabelTextColor();
        if (width > right - left && !w.isHighlighted() && w.active) {
            int available = right - left - font.width(CommonComponents.ELLIPSIS);
            if (available < 0) return;
            var shortText = FormattedText.composite(font.substrByWidth(message, available), CommonComponents.ELLIPSIS);
            g.text(font, Language.getInstance().getVisualOrder(shortText), left, y, color);
        } else if (width > right - left) {
            g.textRendererForWidget(w, GuiGraphicsExtractor.HoveredTextEffects.NONE)
                    .acceptScrollingWithDefaultCenter(Component.empty().withColor(color).append(message),
                            left, right, y - 2, y + 9);
        } else {
            int x = align < 0 ? left : align > 0 ? right - width : (left + right - width) / 2;
            g.text(font, message, x, y, color);
        }
    }
}
