package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import io.github.tki_sor.veilmatics.server.DemoSession;
import io.github.tki_sor.veilmatics.server.ValleyGenerator;
import io.github.tki_sor.veilmatics.server.ValleySession;
import io.github.tki_sor.veilmatics.server.ValleyTerrain;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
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
        ValleySession.cancel();
        Button create = Button.builder(Component.translatable("selectWorld.create"),
                button -> Minecraft.getInstance().gui.setScreen(new FrontierCreateScreen(title))).build();
        Button workshop = Button.builder(Component.translatable(TITLE),
                b -> Minecraft.getInstance().gui.setScreen(new FrontierWorkshops(title)))
                .tooltip(Tooltip.create(Component.translatable("demo.veilmatics.new"))).build();
        FrontierTitle.layout(title).arrange(event, create, workshop);
    }

    static void launch(Screen chooser, boolean valley) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != chooser || mc.getSingleplayerServer() != null) return;
        Path directory;
        try {
            directory = Files.createTempDirectory(mc.getLevelSource().getBaseDir(), "Veilmatics-");
        } catch (IOException failure) {
            LogUtils.getLogger().warn("Could not allocate a new workshop", failure);
            SystemToast.onWorldAccessFailure(mc, Component.translatable(TITLE).getString());
            return;
        }
        String id = directory.getFileName().toString();
        String name = Component.translatable(valley ? "demo.veilmatics.valley.title" : TITLE).getString() + " #" + id.substring(id.length() - 5);
        var settings = new LevelSettings(name, GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                true, WorldDataConfiguration.DEFAULT);
        var options = new WorldOptions(valley ? ValleyTerrain.SEED : 1, false, false);
        if (valley) ValleySession.prepare(options);
        else DemoSession.prepare(options);
        mc.createWorldOpenFlows().createFreshLevel(id, settings, options, registries -> {
            var dimensions = registries.lookupOrThrow(Registries.WORLD_PRESET)
                    .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
            return valley ? dimensions.replaceOverworldGenerator(registries,
                    new ValleyGenerator(registries.lookupOrThrow(Registries.BIOME))) : dimensions;
        }, chooser);
    }

    public static boolean active() {
        return DemoSession.active(Minecraft.getInstance().getSingleplayerServer());
    }

    public static boolean fresh() {
        return DemoSession.fresh(Minecraft.getInstance().getSingleplayerServer());
    }
}
