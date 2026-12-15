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
                .bounds(width / 2 - 48, height - 33, 96, 20).build());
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
                CreateWorldScreen.openFresh(minecraft, () -> {
                    if (minecraft.gui.screen() instanceof CreateWorldScreen advanced) {
                        form.copyCommandsFrom(advanced.getUiState());
                    }
                    minecraft.gui.setScreen(form);
                });
                if (minecraft.gui.screen() instanceof CreateWorldScreen advanced) {
                    form.applyCommandsTo(advanced.getUiState());
                }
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
        FrontierSkin.skyline(g, width, height);
        int rail = height - 68;
        g.fillGradient(0, rail - 44, width, rail, 0x001e1a1f, 0xad1e1a1f);
        g.fill(0, rail, width, height, 0xff1e1a1f);
        g.fill(0, rail, width, rail + 1, 0xffc88c55);
        g.fill(0, rail + 3, width, rail + 4, 0xff503b35);

        // Loop while the loader is busy. Panorama speed zero keeps the wagons parked.
        double speed = minecraft.options.panoramaSpeed().get();
        int progress = failed ? 0 : (int) ((Util.getMillis() - clicked) * speed / 10);
        int front = (width / 2 + 40 + progress) % (width + 100);
        for (int i = 0; i < 3; i++) trolley(g, front - 32 * i, rail, i == 0);

        g.centeredText(font, failed ? Component.translatable("frontier.veilmatics.failed") :
                preparation != null && preparation.ready() ? Component.translatable("frontier.veilmatics.starting") : title,
                width / 2, rail + 14, failed ? 0xffffa471 : 0xfff7ebd1);
    }

    private static void trolley(GuiGraphicsExtractor g, int x, int y, boolean first) {
        g.fill(x - 16, y - 6, x + 16, y - 4, 0xff161216);
        for (int wheel = x - 8; wheel <= x + 8; wheel += 16) {
            g.fill(wheel - 3, y - 5, wheel + 3, y - 1, 0xff151319);
            g.fill(wheel - 2, y - 6, wheel + 2, y, 0xff151319);
            g.fill(wheel - 1, y - 4, wheel + 1, y - 2, 0xff987558);
        }
        g.fill(x - 12, y - 16, x + 12, y - 6, 0xff211d22);
        g.fill(x - 14, y - 17, x + 14, y - 13, 0xff151217);
        g.fill(x - 9, y - 19, x + 10, y - 16, 0xffc06433);
        g.fill(x - 4, y - 21, x + 7, y - 17, 0xffffae57);
        g.fill(x - 8, y - 19, x + 3, y - 17, 0xffffe5a3);
        g.fill(x - 10, y - 13, x + 10, y - 8, 0xff714031);
        g.fill(x - 2, y - 14, x + 1, y - 6, 0xff211d22);
        if (first) g.fill(x + 11, y - 12, x + 14, y - 9, 0xffffe6a1);
    }
}
