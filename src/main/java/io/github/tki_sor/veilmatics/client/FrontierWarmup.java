package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Util;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

/** First title only. Decode private registries without binding tags, components or reload listeners. */
@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class FrontierWarmup {
    record Inputs(CloseableResourceManager manager, WorldDataConfiguration config, List<Registry.PendingTags<?>> tags,
                  LayeredRegistryAccess<RegistryLayer> layers, WorldDimensions dimensions) {}

    private static int ticks;
    private static boolean firstFrame = true;
    private static Object initialOverlay;
    private static long expires;
    private static boolean attempted;
    private static CompletableFuture<Inputs> pending;

    private FrontierWarmup() {}

    @SubscribeEvent
    public static void idle(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isGameLoadFinished()) return;
        // Minecraft finishes loading before the startup logo has finished fading.
        // Use that idle time, but never overlap a subsequent resource reload.
        if (firstFrame) {
            initialOverlay = mc.gui.overlay();
            firstFrame = false;
        }
        if (mc.gui.overlay() != initialOverlay) initialOverlay = null;
        if (pending != null && Util.getMillis() >= expires) discard();
        if (mc.gui.overlay() != initialOverlay || mc.level != null || mc.getSingleplayerServer() != null) {
            discard();
            return;
        }
        if (attempted || !(mc.gui.screen() instanceof TitleScreen) || mc.isDemo() || ++ticks < 6) return;
        attempted = true;
        try {
            long start = Util.getMillis();
            expires = start + 90_000L;
            // NeoForge mod pack discovery mutates DataPackConfig.DEFAULT and must stay on the client thread.
            var pair = FrontierPreparation.config(mc).packConfig().createResourceManager();
            var manager = pair.getSecond();
            var worker = Util.backgroundExecutor();
            pending = CompletableFuture.supplyAsync(() -> decode(manager, pair.getFirst()), worker)
                    .thenCompose(operation -> operation)
                    .whenComplete((inputs, failure) -> {
                        if (failure != null) manager.close();
                        LogUtils.getLogger().info("Frontier timings: title registries in {} ms, success={}",
                                Util.getMillis() - start, failure == null);
                    });
            LogUtils.getLogger().info("Frontier timings: title repository in {} ms", Util.getMillis() - start);
        } catch (Exception failure) {
            LogUtils.getLogger().warn("Title warmup unavailable, will use regular world loader", failure);
        }
    }

    private static CompletableFuture<Inputs> decode(CloseableResourceManager manager, WorldDataConfiguration config) {
        // Keep NeoForge's pending tags in both registry passes, as in WorldLoader.load.
        var worker = Util.backgroundExecutor();
        var layers = RegistryLayer.createRegistryAccess();
        var tags = TagLoader.loadTagsForExistingRegistries(manager, layers.getLayer(RegistryLayer.STATIC));
        var lookups = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), tags);
        return RegistryDataLoader.load(manager, lookups, RegistryDataLoader.WORLD_REGISTRIES, worker, tags)
                .thenComposeAsync(world -> {
                    List<HolderLookup.RegistryLookup<?>> all = Stream.concat(lookups.stream(), world.listRegistries()).toList();
                    return RegistryDataLoader.load(manager, all, RegistryDataLoader.DIMENSION_REGISTRIES, worker, tags)
                            .thenApplyAsync(dimensions -> new Inputs(manager, config, tags,
                                    layers.replaceFrom(RegistryLayer.WORLD, world, dimensions),
                                    WorldPresets.createNormalWorldDimensions(HolderLookup.Provider.create(all.stream()))), worker);
                }, worker);
    }

    @SubscribeEvent
    public static void opening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof FrontierCreateScreen)
                && !(event.getNewScreen() instanceof FrontierLoadingScreen)) discard();
    }

    static CompletableFuture<Inputs> take() {
        var result = pending;
        pending = null;
        return result != null && !result.isCompletedExceptionally() ? result : null;
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        var previous = take();
        if (previous != null) previous.thenAccept(inputs -> inputs.manager().close());
    }

    private static void discard() {
        var previous = take();
        if (previous != null) previous.thenAcceptAsync(inputs -> inputs.manager().close(), Util.backgroundExecutor());
    }
}
