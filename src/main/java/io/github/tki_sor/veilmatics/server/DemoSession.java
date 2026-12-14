package io.github.tki_sor.veilmatics.server;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

@EventBusSubscriber(modid = "veilmatics")
public final class DemoSession {
    private static final AtomicReference<WorldOptions> pending = new AtomicReference<>();
    private record Session(MinecraftServer server, boolean fresh) {}
    private static volatile Session session;

    private DemoSession() {}

    public static void prepare(WorldOptions options) {
        pending.set(options);
    }

    public static void cancel() {
        pending.set(null);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.level().getServer();
        if (server.isDedicatedServer() || !server.isSingleplayerOwner(player.nameAndId()) || active(server)) return;
        Path marker = server.getWorldPath(LevelResource.ROOT).resolve("veilmatics-demo-v1");
        // Only createFreshLevel passes the very same options object into WorldGenSettings.
        // Deserializing a save (even a copy with identical settings) cannot grant a build.
        boolean fresh = pending.compareAndSet(server.getWorldGenSettings().options(), null);
        if (fresh) {
            GameRules rules = server.getGameRules();
            rules.set(GameRules.SPAWN_MOBS, false, server);
            rules.set(GameRules.ADVANCE_WEATHER, false, server);
            server.clockManager().setTotalTicks(server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK)
                    .getOrThrow(WorldClocks.OVERWORLD), 6000);
            rules.set(GameRules.ADVANCE_TIME, false, server);
            session = new Session(server, true);
            DemoWorkshop.build(player);
            try {
                Files.createFile(marker);
            } catch (IOException failure) {
                LogUtils.getLogger().warn("Workshop guidance unavailable on reload", failure);
            }
        } else if (Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
            session = new Session(server, false);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        if (active(event.getServer())) session = null;
    }

    public static boolean active(MinecraftServer server) {
        Session current = session;
        return current != null && current.server() == server;
    }

    public static boolean fresh(MinecraftServer server) {
        Session current = session;
        return current != null && current.fresh() && current.server() == server;
    }
}
