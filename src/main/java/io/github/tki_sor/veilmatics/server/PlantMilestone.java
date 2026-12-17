package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// Shared engineering records. Machines report accepted outputs, never inventory sightings
/// or recipe previews. Nothing here gates crafting; another line can finish its job first.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public enum PlantMilestone {
    MINE(0), CRUSHED(1), WASHED(2), INGOT(3), STEEL(4), SILICA(5),
    BEARING(6), CIRCUIT(7), MACHINERY(8), BELTS(9), CABLE(10), PIPE(11),
    TURBINE(12), MERGE(13), REPLICATED(14), FREIGHT(15), WATER(16), ETCHED(17), PRESSED(18), STEAM(19), CAST(20), CASING(21), STEELWORKS(22),
    HOIST(23), SORTED(24), RESEARCH(25);

    // Fixed save bits, independent of presentation order.
    private final long mask;

    PlantMilestone(int slot) { mask = 1L << slot; }

    public boolean done(long records) { return (records & mask) != 0; }

    private static final class RecordBook extends SavedData {
        private static final SavedDataType<RecordBook> TYPE = new SavedDataType<>(
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "plant_record"),
                () -> new RecordBook(0), Codec.LONG.fieldOf("completed").codec()
                        .xmap(RecordBook::new, book -> book.records));

        private long records;

        private RecordBook(long records) { this.records = records; }
    }

    public record Snapshot(long records) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "plant_record"));
        @Override public Type<Snapshot> type() { return TYPE; }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Snapshot.TYPE,
                StreamCodec.composite(ByteBufCodecs.VAR_LONG, Snapshot::records, Snapshot::new));
    }

    public static long records(ServerLevel level) {
        var book = level.getServer().overworld().getDataStorage().get(RecordBook.TYPE);
        return book == null ? 0L : book.records;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // Keep earned trial results from older campaigns. Placing a generator, for
            // instance, was enough for an old survey but does not prove it ran.
            long past = FrontierOrders.plantHistory(player);
            if (past != 0 && add(player.level(), past)) share(player.level());
            else PacketDistributor.sendToPlayer(player, new Snapshot(records(player.level())));
        }
    }

    /// The only broadcast is the first time a project succeeds in this world.
    public void earn(ServerLevel level) {
        if (add(level, mask)) share(level);
    }

    long include(long records) { return records | mask; }

    private static boolean add(ServerLevel level, long flags) {
        var book = level.getServer().overworld().getDataStorage().computeIfAbsent(RecordBook.TYPE);
        if ((book.records & flags) == flags) return false;
        book.records |= flags;
        book.setDirty();
        return true;
    }

    private static void share(ServerLevel level) {
        var update = new Snapshot(records(level));
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (!player.hasDisconnected()) PacketDistributor.sendToPlayer(player, update);
        }
    }
}
