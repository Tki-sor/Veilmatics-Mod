package io.github.tki_sor.veilmatics.server;

import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.minecraft.network.chat.Component;

/// Only the menu's single-use WorldOptions identity can start construction.
/// The generator by itself, a matching seed or an old save cannot authorize it.
@EventBusSubscriber(modid = "veilmatics")
public final class ValleySession {
    private static final AtomicReference<WorldOptions> PENDING = new AtomicReference<>();

    private record Arrival(ServerPlayer player, long expires) {}
    private static volatile Arrival welcome;

    private ValleySession() {}

    public static void prepare(WorldOptions options) {
        PENDING.set(options);
    }

    public static void cancel() {
        PENDING.set(null);
    }

    public static boolean active(MinecraftServer server) {
        return server != null && server.overworld() != null
                && server.overworld().getChunkSource().getGenerator() instanceof ValleyGenerator;
    }

    @SubscribeEvent
    public static void spawn(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD
                || !(level.getChunkSource().getGenerator() instanceof ValleyGenerator)) return;
        event.getSettings().setSpawn(LevelData.RespawnData.of(Level.OVERWORLD, ValleyWorks.BASE.above(), -153, 19));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var server = player.level().getServer();
        if (server.isDedicatedServer() || !server.isSingleplayerOwner(player.nameAndId())
                || player.level() != server.overworld() || !active(server)
                || !PENDING.compareAndSet(server.getWorldGenSettings().options(), null)) return;

        server.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
        // Leave time and weather enabled: sunset stows the mirrors, rainfall fills the towers.
        server.clockManager().setTotalTicks(server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK)
                .getOrThrow(WorldClocks.OVERWORLD), 3900);
        // First stage the owner in the centre, so both banks and all four
        // rain towers enter simulation even at a small simulation radius.
        var start = ValleyWorks.BASE.above();
        player.teleportTo(player.level(), start.getX() + .5, start.getY(), start.getZ() + .5,
                java.util.Set.of(), -153, 19, true);
        welcome = new Arrival(player, player.level().getGameTime() + 400);
    }

    @SubscribeEvent
    public static void open(LevelTickEvent.Post event) {
        var arrival = welcome;
        if (arrival == null || !(event.getLevel() instanceof ServerLevel level)
                || level.dimension() != Level.OVERWORLD) return;
        var player = arrival.player;
        if (player.isRemoved() || player.level() != level) {
            welcome = null;
            return;
        }
        if (!ValleyWorks.ready(level)) {
            if (level.getGameTime() < arrival.expires) return;
            welcome = null;
            player.sendSystemMessage(Component.translatable("demo.veilmatics.valley.late"));
            return;
        }
        // Consume before the first write. Never retry or restock a partial yard.
        welcome = null;
        try {
            if (!ValleyWorks.welcome(player))
                player.sendSystemMessage(Component.translatable("demo.veilmatics.valley.closed"));
        } catch (IllegalStateException failed) {
            // A capability provided by another mod can still reject an operation.
            // Never tear down the integrated server, replay a partial supply order
            // or erase what the player can inspect and repair.
            com.mojang.logging.LogUtils.getLogger().error("Could not finish the valley handover", failed);
            player.sendSystemMessage(Component.translatable("demo.veilmatics.valley.interrupted"));
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        var arrival = welcome;
        if (arrival != null && arrival.player.level().getServer() == event.getServer()) welcome = null;
        PENDING.compareAndSet(event.getServer().getWorldGenSettings().options(), null);
    }
}
