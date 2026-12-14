package io.github.tki_sor.veilmatics.client;

import com.mojang.logging.LogUtils;
import io.github.tki_sor.veilmatics.server.FrontierSession;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Overlap first terrain generation with local login. The normal player spawn finder
 * still checks the loaded terrain, fluids and player clearance before entry. */
@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class FrontierSpawn {
    private static volatile MinecraftServer entering;
    private static long start;
    private static boolean floorQueued;

    public static void meshing() {
        if (!floorQueued) {
            floorQueued = true;
            LogUtils.getLogger().info("Frontier timings: floor submitted {} ms after server start", Util.getMillis() - start);
        }
    }

    private FrontierSpawn() {}

    public static boolean loading(MinecraftServer server) {
        return server != null && entering == server && Util.getMillis() - start < 10000;
    }

    @SubscribeEvent
    public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
        if (entering != null) LogUtils.getLogger().info("Frontier timings: client login {} ms after server start", Util.getMillis() - start);
    }

    @SubscribeEvent
    public static void release(ClientTickEvent.Post event) {
        if (entering == null) return;
        var mc = Minecraft.getInstance();
        var server = entering;
        if (server != null && mc.getSingleplayerServer() == server &&
                (!loading(server) || mc.player != null && mc.gui.screen() == null)) {
            LogUtils.getLogger().info("Frontier timings: expanding terrain {} ms after server start", Util.getMillis() - start);
            entering = null;
            server.execute(() -> server.overworld().getChunkSource().setViewDistance(server.getPlayerList().getViewDistance()));
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        if (entering == event.getServer()) entering = null;
    }

    public static int radius(ServerLevel level, int original) {
        var server = level.getServer();
        return level.dimension() == Level.OVERWORLD && FrontierSession.fresh(server) ? 2 : original;
    }

    @SubscribeEvent
    public static void prepare(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || !FrontierSession.fresh(level.getServer())
                || FrontierSession.industrial(level.getServer())) return;
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        var origin = generator.getOrigin(source.randomState());
        var center = origin.getWorldPosition().offset(8, 0, 8);
        int y = generator.getFirstFreeHeight(center.getX(), center.getZ(), Heightmap.Types.WORLD_SURFACE_WG,
                level, source.randomState());
        if (y <= level.getMinY() || y > level.getMaxY() - 2) return;
        event.getSettings().setSpawn(LevelData.RespawnData.of(Level.OVERWORLD, center.atY(y), 0, 0));
        event.setCanceled(true);
    }

    // IntegratedServer flushes every scheduled chunk before ServerStartedEvent.
    // Scheduling later keeps that first save intact and overlaps work with login.
    @SubscribeEvent
    public static void preload(ServerStartedEvent event) {
        var server = event.getServer();
        if (!FrontierSession.fresh(server)) return;
        start = Util.getMillis();
        floorQueued = false;
        entering = server;
        // The client must see the final view distance from login onward. A change
        // invalidates even the meshes it has just compiled. Limit only server tickets.
        server.getPlayerList().setViewDistance(Math.max(2, Minecraft.getInstance().options.renderDistance().get()));
        server.getPlayerList().setSimulationDistance(2);
        var level = server.overworld();
        level.getChunkSource().setViewDistance(2);
        var center = ChunkPos.containing(level.getRespawnData().pos());
        level.getChunkSource().addTicketAndLoadWithRadius(TicketType.PLAYER_SPAWN, center, radius(level, 3))
                .thenRun(() -> LogUtils.getLogger().info("Frontier timings: initial terrain {} ms after server start", Util.getMillis() - start));
    }
}
