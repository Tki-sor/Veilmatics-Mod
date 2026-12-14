package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import io.github.tki_sor.veilmatics.server.FrontierSession;
import java.nio.file.Files;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Util;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;

final class FrontierLoadingScreen extends Screen {
    private final FrontierCreateScreen form;
    private final LevelSettings settings;
    private final WorldOptions options;
    private final boolean frontier;
    private final boolean industrial;
    private final FrontierPreparation preparation;
    private final long clicked = Util.getMillis();
    private boolean painted;
    private boolean started;
    private boolean cancelled;
    private boolean failed;

    FrontierLoadingScreen(FrontierCreateScreen form) {
        this(form, null, null, null, false, false);
    }

    FrontierLoadingScreen(FrontierCreateScreen form, FrontierPreparation preparation, LevelSettings settings, WorldOptions options, boolean frontier, boolean industrial) {
        super(Component.translatable("selectWorld.data_read"));
        this.form = form;
        this.preparation = preparation;
        if (preparation != null) LogUtils.getLogger().info("Frontier timings: create clicked, ready={}", preparation.ready());
        this.settings = settings;
        this.options = options;
        this.frontier = frontier;
        this.industrial = industrial;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(width / 2 - 60, height / 2 + 22, 120, 20).build());
    }

    @Override
    public void onClose() {
        cancelled = true;
        minecraft.gui.setScreen(form);
    }

    @Override
    public void tick() {
        if (!painted || started || cancelled || minecraft.gui.screen() != this) return;
        if (preparation == null) {
            // Vanilla opens its own repository. Let the discarded form finish applying static tags first.
            if (!FrontierPreparation.idle()) return;
            started = true;
            try {
                CreateWorldScreen.openFresh(minecraft, () -> minecraft.gui.setScreen(form));
            } catch (Exception failure) {
                fail(failure);
            }
            return;
        }
        var ready = preparation.poll(minecraft);
        if (ready == null || !ready.isDone()) return;
        started = true;
        try {
            var prepared = ready.join();
            var selected = prepared.select(settings, options, industrial);
            LogUtils.getLogger().info("Frontier timings: from click to world setup {} ms", Util.getMillis() - clicked);
            var source = minecraft.getLevelSource();
            var folder = source.getBaseDir();
            String id = FileUtil.findAvailableName(folder, settings.levelName(), "");
            Files.createDirectory(folder.resolve(id));
            var access = source.validateAndCreateAccess(id);
            try {
                if (frontier) FrontierSession.prepare(options, industrial);
                minecraft.createWorldOpenFlows().createLevelFromExistingSettings(access, prepared.resources(),
                        selected.registries(), selected.world(), Optional.empty());
                LogUtils.getLogger().info("Frontier timings: from click to server ready {} ms", Util.getMillis() - clicked);
            } catch (Exception failure) {
                FrontierSession.discard(options);
                access.safeClose();
                throw failure;
            }
        } catch (Exception failure) {
            fail(failure);
        }
    }

    private void fail(Throwable error) {
        failed = true;
        if (minecraft.gui.screen() != this && minecraft.getSingleplayerServer() == null) minecraft.gui.setScreen(this);
        LogUtils.getLogger().error("Could not create world", error);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        painted = true;
        FrontierSkin.background(g, width, height);
        int x = width / 2, y = height / 2;
        g.centeredText(font, failed ? Component.translatable("frontier.veilmatics.failed") :
                preparation != null && preparation.ready() ? Component.translatable("frontier.veilmatics.starting") : title,
                x, y - 18, failed ? 0xffffac89 : 0xffcbffea);
        g.fill(x - 80, y, x + 80, y + 2, 0xff365653);
        int offset = (int) (66 * Math.sin(Util.getMillis() / 350.0));
        if (!failed) g.fill(x + offset - 14, y, x + offset + 14, y + 2, 0xff75e5c3);
    }
}
