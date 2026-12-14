package io.github.tki_sor.veilmatics.server;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@EventBusSubscriber(modid = "veilmatics")
public final class FrontierSession {
    private record Pending(WorldOptions options, boolean industrial) {}
    private static final AtomicReference<Pending> pending = new AtomicReference<>();
    private static volatile MinecraftServer current;

    private FrontierSession() {}

    public static void prepare(WorldOptions options, boolean industrial) {
        pending.set(new Pending(options, industrial));
    }

    public static void discard(WorldOptions options) {
        pending.updateAndGet(p -> p != null && p.options() == options ? null : p);
    }

    private static Pending request(MinecraftServer server) {
        var p = pending.get();
        return p != null && server != null && !server.isDedicatedServer()
                && p.options() == server.getWorldGenSettings().options() ? p : null;
    }

    public static boolean pending(WorldOptions options) {
        var p = pending.get();
        return p != null && p.options() == options;
    }

    public static boolean fresh(MinecraftServer server) {
        return request(server) != null;
    }

    public static boolean industrial(MinecraftServer server) {
        var p = request(server);
        return p != null && p.industrial();
    }

    @SubscribeEvent
    public static void spawn(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (!(level.getChunkSource().getGenerator() instanceof IndustrialGenerator)) return;
        var position = IndustrialGenerator.spawn(level.getSeed());
        event.getSettings().setSpawn(LevelData.RespawnData.of(Level.OVERWORLD, position, 0, 0));
        event.setCanceled(true);
    }

    public static boolean active(MinecraftServer server) {
        return server != null && current == server;
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.level().getServer();
        if (server.isDedicatedServer() || active(server) || !server.isSingleplayerOwner(player.nameAndId())) return;
        var marker = server.getWorldPath(LevelResource.ROOT).resolve("veilmatics-frontier-v1");
        // Identity is lost on deserialization. Neither a copied marker nor matching seeds can trigger a build.
        var p = request(server);
        if (p == null || !pending.compareAndSet(p, null)) {
            if (Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) current = server;
            return;
        }
        current = server;
        GameRules rules = server.getGameRules();
        rules.set(GameRules.KEEP_INVENTORY, true, server);
        rules.set(GameRules.MOB_GRIEFING, false, server);
        rules.set(GameRules.WATER_SOURCE_CONVERSION, false, server);
        FrontierCamp.build(player);
        try {
            Files.createFile(marker);
        } catch (IOException failure) {
            LogUtils.getLogger().warn("Frontier tracking unavailable on reload", failure);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        if (active(event.getServer())) current = null;
        discard(event.getServer().getWorldGenSettings().options());
    }
}
