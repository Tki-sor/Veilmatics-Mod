package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import io.github.tki_sor.veilmatics.server.DemoSession;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class DemoLaunch {
    private static final String TITLE = "demo.veilmatics.launch";

    private DemoLaunch() {}

    @SubscribeEvent
    public static void menu(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof TitleScreen title) || Minecraft.getInstance().isDemo()) return;
        DemoSession.cancel();
        // Share the existing four-icon row, including at minimum GUI resolution.
        int y = title.height / 4 + 120;
        int center = title.width / 2;
        for (var child : event.getListenersList()) {
            if (child instanceof AbstractWidget icon && icon.getY() == y && icon.getWidth() == 20
                    && icon.getX() >= center - 46 && icon.getX() <= center + 26) {
                icon.setX(icon.getX() + 54);
            }
        }
        event.addListener(Button.builder(Component.translatable(TITLE).withColor(0x91ffe0), b -> launch(title))
                .bounds(center - 100, y, 104, 20)
                .tooltip(Tooltip.create(Component.translatable("demo.veilmatics.new"))).build());
    }

    private static void launch(TitleScreen title) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != title || mc.getSingleplayerServer() != null) return;
        Path directory;
        try {
            directory = Files.createTempDirectory(mc.getLevelSource().getBaseDir(), "Veilmatics-");
        } catch (IOException failure) {
            LogUtils.getLogger().warn("Could not allocate a new workshop", failure);
            SystemToast.onWorldAccessFailure(mc, Component.translatable(TITLE).getString());
            return;
        }
        String id = directory.getFileName().toString();
        String name = Component.translatable(TITLE).getString() + " #" + id.substring(id.length() - 5);
        var settings = new LevelSettings(name, GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                true, WorldDataConfiguration.DEFAULT);
        var options = new WorldOptions(1, false, false);
        DemoSession.prepare(options);
        mc.createWorldOpenFlows().createFreshLevel(id, settings, options,
                registries -> registries.lookupOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
    }

    public static boolean active() {
        return DemoSession.active(Minecraft.getInstance().getSingleplayerServer());
    }

    public static boolean fresh() {
        return DemoSession.fresh(Minecraft.getInstance().getSingleplayerServer());
    }
}
