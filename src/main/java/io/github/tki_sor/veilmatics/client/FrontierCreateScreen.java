package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;

public final class FrontierCreateScreen extends Screen {
    private final Runnable close;
    private String name = label("default").getString();
    private String seed = "";
    private enum Preset { INDUSTRIAL, NATURAL, STANDARD }
    private Preset preset = Preset.INDUSTRIAL;
    private GameType mode = GameType.SURVIVAL;
    private Difficulty difficulty = Difficulty.EASY;
    private FrontierPreparation preparation;
    private boolean painted;
    private boolean returning;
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
        left = width / 2 - 144;
        top = height / 2 - 108;
        button(194, 6, 94, label("advanced"), b -> {
            if (!returning) minecraft.gui.setScreen(new FrontierLoadingScreen(this));
        });
        EditBox world = field("name", 43, name);
        EditBox random = field("seed", 79, seed);
        random.setHint(label("random"));
        random.setResponder(value -> seed = value);
        button(0, 105, 288, preset(), b -> {
            preset = switch (preset) {
                case INDUSTRIAL -> Preset.NATURAL;
                case NATURAL -> Preset.STANDARD;
                case STANDARD -> Preset.INDUSTRIAL;
            };
            b.setMessage(preset());
        });
        button(0, 131, 140, modeLabel(), b -> {
            mode = mode == GameType.SURVIVAL ? GameType.CREATIVE : GameType.SURVIVAL;
            b.setMessage(modeLabel());
        });
        button(148, 131, 140, difficultyLabel(), b -> {
            difficulty = Difficulty.values()[(difficulty.ordinal() + 1) % Difficulty.values().length];
            b.setMessage(difficultyLabel());
        });
        button(0, 186, 140, CommonComponents.GUI_BACK, b -> onClose());
        Button create = button(148, 186, 140, label("start"), b -> create());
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

    private EditBox field(String key, int y, String value) {
        EditBox box = new EditBox(font, 288, 20, label(key));
        box.setPosition(left, top + y);
        box.setMaxLength(64);
        box.setValue(value);
        return addRenderableWidget(box);
    }

    private Button button(int x, int y, int w, Component message, Button.OnPress action) {
        return addRenderableWidget(Button.builder(message, action).bounds(left + x, top + y, w, 20).build());
    }

    private void create() {
        if (returning || minecraft.gui.screen() != this || name.isBlank() || minecraft.getSingleplayerServer() != null) return;
        var settings = new LevelSettings(name.strip(), mode, new LevelSettings.DifficultySettings(difficulty, false, false),
                mode == GameType.CREATIVE, WorldDataConfiguration.DEFAULT);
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
        g.centeredText(font, label("returning"), width / 2, height / 2 - 6, 0xffa8edd5);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        painted = true;
        FrontierSkin.background(g, width, height);
        if (returning) return;
        int x = width / 2;
        g.fill(left - 10, top, left + 298, top + 216, 0xe5091b20);
        g.fill(left - 10, top, left + 298, top + 1, 0xff42877b);
        g.fill(x - 32, top, x + 32, top + 2, 0xffffc889);
        g.text(font, title, left, top + 12, 0xffffd49b);
        String status = preparation != null && preparation.ready() ? "ready" : "warming";
        if (preparation != null && preparation.failed()) status = "unavailable";
        g.text(font, label(status),
                left + 75, top + 12, 0xff99cabe);
        g.text(font, label("name"), left, top + 31, 0xff9ddacc);
        g.text(font, label("seed"), left, top + 67, 0xff9ddacc);
        boolean frontier = preset != Preset.STANDARD;
        g.centeredText(font, label(preset == Preset.INDUSTRIAL ? "plains" : frontier ? "camp" : "wild"), x, top + 157, 0xffa8edd5);
        g.centeredText(font, label(frontier ? "rules" : "vanilla"), x, top + 169, 0xffbfcdc9);
    }
}
