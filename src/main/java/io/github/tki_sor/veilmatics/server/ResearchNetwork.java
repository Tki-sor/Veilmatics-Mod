package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.ResearchView.Book;
import io.github.tki_sor.veilmatics.research.ResearchView.Meter;
import io.github.tki_sor.veilmatics.research.ResearchView.Status;
import io.github.tki_sor.veilmatics.research.ResearchView.Supply;
import io.netty.buffer.ByteBuf;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/// Only the choice of project crosses from client to server. The revision
/// covers control changes, not every sample, so a busy line cannot starve input.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ResearchNetwork {
    private ResearchNetwork() {}
    private static final Map<ServerPlayer, Integer> LAST = new WeakHashMap<>();
    public enum Action { START, PAUSE, RESUME, ENQUEUE, REMOVE, PLAN, CLEAR, EARLIER, LATER, PROMOTE, DEFER }

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    public record Open(String project) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(id("research_open"));
        @Override public Type<Open> type() { return TYPE; }
    }

    static void open(ServerPlayer player, ResearchLedger ledger) {
        var project = ledger.tech();
        PacketDistributor.sendToPlayer(player, new Open(project == null ? "" : project.id()));
    }

    public record Selection(long revision, int action, String project) implements CustomPacketPayload {
        static final Type<Selection> TYPE = new Type<>(id("research_select"));
        static final StreamCodec<ByteBuf, Selection> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Selection::revision, ByteBufCodecs.VAR_INT, Selection::action,
                ByteBufCodecs.stringUtf8(96), Selection::project, Selection::new);
        @Override public Type<Selection> type() { return TYPE; }
    }

    private static final StreamCodec<ByteBuf, Supply> SUPPLY = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Supply::active, ByteBufCodecs.VAR_INT, Supply::stocked,
            ByteBufCodecs.VAR_INT, Supply::scheduled, Supply::new);

    private static final StreamCodec<ByteBuf, List<Supply>> SUPPLIES = SUPPLY.apply(ByteBufCodecs.list(256));

    private static final StreamCodec<ByteBuf, Meter> METER = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(i -> Status.values()[i], Status::ordinal), Meter::status,
            ByteBufCodecs.VAR_INT, Meter::stations, ByteBufCodecs.VAR_INT, Meter::busy,
            ByteBufCodecs.VAR_LONG, Meter::watts, ByteBufCodecs.VAR_LONG, Meter::inFlightJ,
            ByteBufCodecs.VAR_INT, Meter::waiting, ByteBufCodecs.VAR_INT, Meter::offline,
            ByteBufCodecs.VAR_INT, Meter::held, ByteBufCodecs.VAR_LONG, Meter::demandW,
            SUPPLIES, Meter::supply, ByteBufCodecs.VAR_LONG, Meter::ratedW,
            ByteBufCodecs.VAR_INT, Meter::lastSlideTicks, ByteBufCodecs.VAR_LONG, Meter::idleCreditJ, Meter::new);

    public record Snapshot(long revision, Book book, Meter meter) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(id("research_book"));
        static final StreamCodec<ByteBuf, Snapshot> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Snapshot::revision, ByteBufCodecs.fromCodec(Book.CODEC,
                        () -> NbtAccounter.create(2_097_152L)), Snapshot::book, METER, Snapshot::meter, Snapshot::new);
        @Override public Type<Snapshot> type() { return TYPE; }
        public ResearchView view() { return new ResearchView(revision, book, meter); }
    }

    public record Reading(long revision, Meter meter, Map<String, BigInteger> totals) implements CustomPacketPayload {
        public Reading { totals = Map.copyOf(totals); }
        public static final Type<Reading> TYPE = new Type<>(id("research_reading"));
        static final StreamCodec<ByteBuf, Reading> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Reading::revision, METER, Reading::meter,
                ByteBufCodecs.fromCodec(Book.COUNTS, () -> NbtAccounter.create(65_536L)), Reading::totals, Reading::new);
        @Override public Type<Reading> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("6").playToServer(Selection.TYPE, Selection.CODEC, ResearchNetwork::receive)
                .playToClient(Open.TYPE, ByteBufCodecs.stringUtf8(96).map(Open::new, Open::project))
                .playToClient(Snapshot.TYPE, Snapshot.CODEC).playToClient(Reading.TYPE, Reading.CODEC);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var ledger = ResearchLedger.get(player.level());
        ledger.migrate(player);
        PacketDistributor.sendToPlayer(player, ledger.snapshot(player.level()));
    }

    private static void receive(Selection request, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) return;
        int tick = player.level().getServer().getTickCount();
        var previous = LAST.put(player, tick);
        if (previous != null && previous == tick) return;
        var actions = Action.values();
        if (request.action < 0 || request.action >= actions.length) return;
        var level = player.level();
        var ledger = ResearchLedger.get(level);
        if (!ledger.select(request.revision, actions[request.action], request.project)) {
            ctx.reply(ledger.snapshot(level));
            return;
        }
        ledger.publish(level);
    }

    static void share(ServerLevel level, CustomPacketPayload packet) {
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (!player.hasDisconnected()) PacketDistributor.sendToPlayer(player, packet);
        }
    }

    @SubscribeEvent public static void finish(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level == level.getServer().overworld()
                && level.getGameTime() % 10 == 0 && !level.getServer().getPlayerList().getPlayers().isEmpty())
            ResearchLedger.get(level).publish(level);
    }
}
