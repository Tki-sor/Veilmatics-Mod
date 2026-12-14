package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import io.github.tki_sor.veilmatics.server.IndustrialGenerator;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.util.Util;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.neoforge.resource.ResourcePackLoader;

/** One form owns one load. Nothing here knows the save path, name, seed, or player settings. */
final class FrontierPreparation {
    // Avoid simultaneous static tag reloads when a user backs out and opens another form.
    // Only the completion signal outlives the form, never its registries or data.
    private static CompletableFuture<Void> draining = CompletableFuture.completedFuture(null);
    private CompletableFuture<Prepared> result;

    private record Terrain(WorldDimensions dimensions, WorldDataConfiguration config) {}

    record Selected(LayeredRegistryAccess<RegistryLayer> registries, LevelDataAndDimensions.WorldDataAndGenSettings world) {}

    record Prepared(ReloadableServerResources resources, LayeredRegistryAccess<RegistryLayer> registries, Terrain terrain) {
        Selected select(LevelSettings settings, WorldOptions options, boolean industrial) {
            // As in CreateWorldScreen, bake only once the user has committed the seed and preset.
            var dimensions = terrain.dimensions();
            if (industrial) {
                var lookup = registries.compositeAccess();
                var generator = IndustrialGenerator.create(lookup.lookupOrThrow(Registries.BIOME), options.seed());
                dimensions = dimensions.replaceOverworldGenerator(lookup, generator);
            }
            var baked = dimensions.bake(registries.getLayer(RegistryLayer.DIMENSIONS).lookupOrThrow(Registries.LEVEL_STEM));
            var layers = registries.replaceFrom(RegistryLayer.DIMENSIONS, baked.dimensionsRegistryAccess());
            var data = new PrimaryLevelData(settings.withDataConfiguration(terrain.config()),
                    baked.specialWorldProperty(), baked.lifecycle());
            var world = new LevelDataAndDimensions.WorldDataAndGenSettings(data, new WorldGenSettings(options, dimensions));
            return new Selected(layers, world);
        }
    }

    static boolean idle() {
        return draining.isDone();
    }

    boolean failed() {
        return result != null && result.isCompletedExceptionally();
    }

    boolean ready() {
        return result != null && result.isDone() && !result.isCompletedExceptionally();
    }

    static WorldLoader.InitConfig config(Minecraft minecraft) {
        var packs = new PackRepository(new ServerPacksSource(minecraft.directoryValidator()));
        ResourcePackLoader.populatePackRepository(packs, PackType.SERVER_DATA, false);
        return new WorldLoader.InitConfig(new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true),
                Commands.CommandSelection.INTEGRATED, LevelBasedPermissionSet.GAMEMASTER);
    }

    private static CompletableFuture<Prepared> finish(FrontierWarmup.Inputs inputs, Minecraft minecraft) {
        var manager = inputs.manager();
        try {
            return ReloadableServerResources.loadResources(manager, inputs.layers(), inputs.tags(),
                    inputs.config().enabledFeatures(), Commands.CommandSelection.INTEGRATED,
                    LevelBasedPermissionSet.GAMEMASTER, Util.backgroundExecutor(), minecraft)
                    .thenApplyAsync(resources -> {
                        resources.updateComponentsAndStaticRegistryTags();
                        return new Prepared(resources, inputs.layers(), new Terrain(inputs.dimensions(), inputs.config()));
                    }, minecraft).whenComplete((value, error) -> manager.close());
        } catch (Exception failure) {
            manager.close();
            return CompletableFuture.failedFuture(failure);
        }
    }

    CompletableFuture<Prepared> poll(Minecraft minecraft) {
        if (result != null || !draining.isDone()) return result;
        long start = Util.getMillis();
        try {
            var warm = FrontierWarmup.take();
            result = warm != null ? warm.thenComposeAsync(input -> finish(input, minecraft), Util.backgroundExecutor())
                    : WorldLoader.load(config(minecraft), context -> {
                var dimensions = WorldPresets.createNormalWorldDimensions(context.datapackWorldRegistries());
                return new WorldLoader.DataLoadOutput<>(new Terrain(dimensions, context.dataConfiguration()),
                        context.datapackDimensions());
            }, (manager, resources, registries, terrain) -> {
                // Match CreateWorldScreen. The final world opens its own resource manager.
                manager.close();
                return new Prepared(resources, registries, terrain);
            }, Util.backgroundExecutor(), minecraft);
        } catch (Exception error) {
            result = CompletableFuture.failedFuture(error);
        }
        LogUtils.getLogger().info("Frontier timings: initiating pack load took {} ms", Util.getMillis() - start);
        draining = result.handle((prepared, error) -> {
            LogUtils.getLogger().info("Frontier timings: data packs finished in {} ms, success={}", Util.getMillis() - start, error == null);
            return null;
        });
        return result;
    }
}
