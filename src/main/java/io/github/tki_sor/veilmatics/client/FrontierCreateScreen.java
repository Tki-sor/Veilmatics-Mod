package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.mixin.WorldCreationCommandsAccess;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.jspecify.annotations.Nullable;

public final class FrontierCreateScreen extends Screen {
    private static final int WIDTH = 268;
    private static final int FIELD = 72;
    private static final int INK = 0xff352622;
    private static final int SEPIA = 0xff6b4434;
    private static final String[] LABELS = {"name", "seed", "type", "game", "level"};
    private static final int COMMANDS_ROW = LABELS.length;
    private static final int NOTES_ROW = COMMANDS_ROW + 1;
    private static final Component COMMANDS = Component.translatable("selectWorld.allowCommands");

    private final Runnable close;
    private String name = label("default").getString();
    private String seed = "";
    private enum Preset { INDUSTRIAL, NATURAL, STANDARD }
    private Preset preset = Preset.INDUSTRIAL;
    private GameType mode = GameType.SURVIVAL;
    private Difficulty difficulty = Difficulty.EASY;
    private @Nullable Boolean commands;
    private Button commandsButton;
    private FrontierPreparation preparation;
    private boolean painted;
    private boolean returning;
    private int step;
    private int left;
    private int top;

    public FrontierCreateScreen(Screen parent) {
        super(label("title"));
        this.close = () -> minecraft.gui.setScreen(parent);
    }

    public FrontierCreateScreen(Runnable close) {
        super(label("title"));
        this.close = close;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("frontier.veilmatics." + key, args);
    }

    @Override
    public void added() {
        returning = false;
        painted = false;
        preparation = new FrontierPreparation();
    }

    @Override
    public void removed() {
        preparation = null;
    }

    @Override
    public void tick() {
        if (returning) {
            if (FrontierPreparation.idle()) close.run();
        } else if (painted && preparation != null) {
            preparation.poll(minecraft);
        }
    }

    @Override
    protected void init() {
        step = Math.clamp((height - 97) / (NOTES_ROW + 1), 20, 31);
        left = Math.min(width / 10 + 18, (width - WIDTH) / 2 + 6);
        top = (height - row(NOTES_ROW) - 63) / 2;
        button(WIDTH - 94, 9, 94, label("advanced"), b -> {
            if (!returning) minecraft.gui.setScreen(new FrontierLoadingScreen(this));
        });
        EditBox world = field("name", 0, name);
        EditBox random = field("seed", 1, seed);
        int hintColor = minecraft.options.highContrast().get() ? 0xcacaca : 0x755842;
        random.setHint(label("random").copy().withStyle(style -> style.withColor(hintColor).withoutShadow()));
        random.setResponder(value -> seed = value);
        Button type = choice(2, preset(), b -> {
            preset = switch (preset) {
                case INDUSTRIAL -> Preset.NATURAL;
                case NATURAL -> Preset.STANDARD;
                case STANDARD -> Preset.INDUSTRIAL;
            };
            b.setMessage(preset());
        });
        FrontierSkin.paint(type, (g, w) -> selector(g, w, preset(), preset.ordinal(), 3));
        Button play = choice(3, modeLabel(), b -> {
            mode = mode == GameType.SURVIVAL ? GameType.CREATIVE : GameType.SURVIVAL;
            b.setMessage(modeLabel());
            commandsButton.setMessage(commandsLabel());
        });
        FrontierSkin.paint(play, (g, w) -> selector(g, w, mode.getShortDisplayName(), mode == GameType.SURVIVAL ? 0 : 1, 2));
        Button level = choice(4, difficultyLabel(), b -> {
            difficulty = Difficulty.values()[(difficulty.ordinal() + 1) % Difficulty.values().length];
            b.setMessage(difficultyLabel());
        });
        FrontierSkin.paint(level, (g, w) -> selector(g, w, difficulty.getDisplayName(), difficulty.ordinal(), 4));
        commandsButton = button(0, row(COMMANDS_ROW), WIDTH, commandsLabel(), b -> {
            commands = !allowCommands();
            b.setMessage(commandsLabel());
        });
        commandsButton.setTooltip(Tooltip.create(Component.translatable("selectWorld.allowCommands.info")));
        FrontierSkin.paint(commandsButton, (g, w) -> selector(g, w, w.getMessage(), allowCommands() ? 1 : 0, 2));
        button(96, row(NOTES_ROW) + 31, 66, CommonComponents.GUI_BACK, b -> onClose());
        Button create = button(168, row(NOTES_ROW) + 31, 100, label("start"), b -> create());
        FrontierSkin.paint(create, FrontierSkin::primary);
        create.active = !name.isBlank();
        world.setResponder(value -> {
            name = value;
            create.active = !value.isBlank();
        });
    }

    private Component preset() {
        return label(switch (preset) {
            case INDUSTRIAL -> "industrial";
            case NATURAL -> "natural";
            case STANDARD -> "standard";
        });
    }

    private Component modeLabel() {
        return label("mode", mode.getShortDisplayName());
    }

    private Component difficultyLabel() {
        return label("difficulty", difficulty.getDisplayName());
    }

    private boolean allowCommands() {
        return commands != null ? commands : mode == GameType.CREATIVE;
    }

    private Component commandsLabel() {
        return CommonComponents.optionStatus(COMMANDS, allowCommands());
    }

    void applyCommandsTo(WorldCreationUiState state) {
        if (commands != null) state.setAllowCommands(commands);
    }

    void copyCommandsFrom(WorldCreationUiState state) {
        commands = ((WorldCreationCommandsAccess) state).veilmatics$explicitCommandsChoice();
    }

    private int row(int index) {
        return 16 + (index + 1) * step;
    }

    private Button choice(int index, Component message, Button.OnPress action) {
        return button(FIELD, row(index), WIDTH - FIELD, message, action);
    }

    private EditBox field(String key, int index, String value) {
        EditBox box = new EditBox(font, WIDTH - FIELD, 20, label(key));
        box.setPosition(left + FIELD, top + row(index));
        box.setMaxLength(64);
        box.setValue(value);
        // Use the vanilla field padding, cursor positions, IME and selection inversion.
        if (!minecraft.options.highContrast().get()) {
            box.setTextShadow(false);
            box.setTextColor(INK);
            FrontierSkin.back(box, FrontierCreateScreen::line);
        }
        return addRenderableWidget(box);
    }

    private Button button(int x, int y, int w, Component message, Button.OnPress action) {
        return addRenderableWidget(Button.builder(message, action).bounds(left + x, top + y, w, 20).build());
    }

    private void create() {
        if (returning || minecraft.gui.screen() != this || name.isBlank() || minecraft.getSingleplayerServer() != null) return;
        var settings = new LevelSettings(name.strip(), mode, new LevelSettings.DifficultySettings(difficulty, false, false),
                allowCommands(), WorldDataConfiguration.DEFAULT);
        boolean industrial = preset == Preset.INDUSTRIAL;
        long selected = WorldOptions.parseSeed(seed).orElseGet(WorldOptions::randomSeed);
        minecraft.gui.setScreen(new FrontierLoadingScreen(this, preparation, settings, new WorldOptions(selected, !industrial, false),
                preset != Preset.STANDARD, industrial));
    }

    @Override
    public void onClose() {
        // The final loader stage applies global registry tags. Keep rendering until it
        // drains so a different save can never receive a late update from this form.
        if (FrontierPreparation.idle()) close.run();
        else returning = true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        if (!returning) {
            super.extractRenderState(g);
            return;
        }
        g.centeredText(font, label("returning"), width / 2, height / 2 - 6, 0xfff7ebd1);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        painted = true;
        if (returning) {
            FrontierSkin.background(g, width, height);
            return;
        }
        FrontierSkin.skyline(g, width, height);
        int bottom = top + row(NOTES_ROW) + 51;
        paper(g, left - 23, top, left + WIDTH + 13, bottom + 12);
        int scale = font.width(title) <= 80 ? 2 : 1;
        g.pose().pushMatrix();
        g.pose().translate(left, top + 19 - scale * 4);
        g.pose().scale(scale, scale);
        g.text(font, title, 0, 0, INK, false);
        g.pose().popMatrix();

        for (int i = 0; i < LABELS.length; i++) {
            g.text(font, label(LABELS[i]), left, top + row(i) + 6, SEPIA, false);
        }
        boolean frontier = preset != Preset.STANDARD;
        int note = top + row(NOTES_ROW) + 2;
        g.text(font, label(preset == Preset.INDUSTRIAL ? "plains" : frontier ? "camp" : "wild"), left, note, INK, false);
        g.text(font, label(frontier ? "rules" : "vanilla"), left, note + 12, INK, false);

        boolean ready = preparation != null && preparation.ready();
        boolean failed = preparation != null && preparation.failed();
        int color = failed ? 0xff912d20 : ready ? 0xff305542 : SEPIA;
        Component status = label(failed ? "unavailable" : ready ? "ready" : "warming");
        g.text(font, status, left, bottom - 14, color, false);
    }

    private static void line(GuiGraphicsExtractor g, AbstractWidget field) {
        int x = field.getX(), y = field.getY(), r = field.getRight(), b = field.getBottom();
        boolean focus = field.isFocused();
        g.fill(x, y, r, b, focus ? 0xffffedc3 : 0xfff3e3c0);
        g.fill(x, y, r, y + 1, 0xffc9af83);
        g.fill(x, b - 1, r, b, field.isHovered() ? SEPIA : 0xffa78360);
        if (focus) {
            g.outline(x, y, field.getWidth(), field.getHeight(), INK);
            g.fill(x + 1, b - 2, r - 1, b - 1, 0xffab4a23);
        }
    }

    private void selector(GuiGraphicsExtractor g, AbstractWidget button, Component value, int index, int count) {
        int x = button.getX(), y = button.getY(), right = x + button.getWidth();
        boolean hot = button.active && button.isHighlighted();
        int ink = hot ? 0xfff7ebd1 : INK;
        if (hot) g.fill(x, y, right, y + 20, 0xff623f2f);
        else g.fill(x, y + 18, right, y + 19, 0xffab906e);
        g.text(font, value, x + 5, y + 6, ink, false);
        // The stop on the rule follows the selected setting.
        int start = right - 25 - 8 * (count - 1);
        g.fill(start, y + 9, right - 24, y + 10, hot ? 0xffd7bd8d : 0xff896949);
        for (int i = 0; i < count; i++) {
            int tick = start + i * 8;
            g.fill(tick, y + 7, tick + 1, y + 12, ink);
        }
        int stop = start + index * 8;
        g.fill(stop - 2, y + 5, stop + 3, y + 14, INK);
        g.fill(stop - 1, y + 5, stop + 2, y + 12, hot ? 0xffffba62 : 0xffbc5930);
        g.fill(stop - 1, y + 6, stop + 2, y + 7, 0xffffda9d);
        for (int i = 0; i < 4; i++) {
            g.fill(right - 11 + i, y + 6 + i, right - 9 + i, y + 13 - i, ink);
        }
    }

    private static void paper(GuiGraphicsExtractor g, int x, int y, int r, int b) {
        g.fill(x + 4, y + 5, r + 5, b + 5, 0x800e0b10);
        g.fill(x - 2, y + 2, r + 2, b + 3, 0xff785238);
        g.fill(x, y, r, b, 0xffe4d2ab);
        g.fill(x, y, x + 13, b, 0xffc6ad86);
        g.fill(x + 13, y, x + 14, b, 0xffa78360);
        g.fill(x + 15, y, x + 16, b, 0xfff4ddb1);
        g.fill(x + 22, y + 34, r - 12, y + 35, 0xff815241);
        g.fill(x + 22, b - 38, r - 12, b - 37, 0xffb09a75);
        // Paired loops punched through the spine of the ledger.
        for (int i = 0; i < 4; i++) {
            int loop = y + 19 + i * (b - y - 46) / 3;
            for (int dy = 0; dy <= 7; dy += 7) {
                int row = loop + dy;
                g.fill(x + 5, row - 1, x + 10, row + 4, 0xff704b38);
                g.fill(x - 5, row, x + 9, row + 4, 0xff42312b);
                g.fill(x - 4, row, x + 8, row + 2, 0xffbb895d);
                g.fill(x - 2, row, x + 4, row + 1, 0xffffdf9f);
            }
        }
        for (int i = 0; i < 11; i++) {
            g.fill(r - 11 + i, b - 1 - i, r, b - i, 0xff997553);
            g.fill(r - 12, b - 2 - i, r - 11 + i, b - 1 - i, 0xffffe6b5);
        }
    }
}
