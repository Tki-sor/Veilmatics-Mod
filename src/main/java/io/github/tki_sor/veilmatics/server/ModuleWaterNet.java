package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.WaterSketch;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/// Optional read on opening the water page. The server takes no coordinates
/// or edits. Weather, dry commissioning and valve rehearsals stay on the desk.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ModuleWaterNet {
    private ModuleWaterNet() {}
    private static final WeakHashMap<ServerPlayer,Integer> LAST = new WeakHashMap<>();

    public record Ask(int sequence, long ticket) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("water_sketch"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::sequence, ByteBufCodecs.VAR_LONG, Ask::ticket, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Reply(int sequence, long ticket, @Nullable WaterSketch chart) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ModuleNet.id("water_routes"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.of(ModuleWaterNet::write, ModuleWaterNet::read);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Ask.TYPE, Ask.CODEC, ModuleWaterNet::receive)
                .playToClient(Reply.TYPE, Reply.CODEC);
    }

    private static void receive(Ask ask, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer actor) || ask.sequence < 0 || ask.ticket <= 0) return;
        var last = LAST.get(actor);
        int age = last == null ? 4 : actor.tickCount - last;
        if (age >= 0 && age < 4) {
            ctx.reply(new Reply(ask.sequence, ask.ticket, null));
            return;
        }
        LAST.put(actor, actor.tickCount);
        var plan = ModuleSession.drawing(actor, ask.ticket);
        ctx.reply(new Reply(ask.sequence, ask.ticket, plan == null ? null : WaterDrawing.compile(plan)));
    }

    private static void write(ByteBuf out, Reply reply) {
        var b = new FriendlyByteBuf(out);
        b.writeVarInt(reply.sequence).writeVarLong(reply.ticket);
        var chart = reply.chart;
        b.writeBoolean(chart != null);
        if (chart == null) return;
        b.writeVarInt(chart.nodes().size());
        for (var n : chart.nodes()) {
            b.writeVarInt(n.slot()).writeEnum(n.kind());
            b.writeByte(n.rest());
            b.writeByte(n.shift());
            b.writeVarInt(n.rating()).writeVarInt(n.floor()).writeVarInt(n.area()).writeVarInt(n.laneId());
        }
        b.writeVarInt(chart.edges().size());
        for (var edge : chart.edges())
            b.writeVarInt(edge.first()).writeVarInt(edge.second()).writeVarInt(edge.face());
    }

    private static int size(FriendlyByteBuf in, int limit) {
        int n = in.readVarInt();
        if (n < 0 || n > limit) throw new IllegalArgumentException("Invalid water survey length");
        return n;
    }

    private static Reply read(ByteBuf in) {
        var b = new FriendlyByteBuf(in);
        int sequence = b.readVarInt();
        long ticket = b.readVarLong();
        if (!b.readBoolean()) return new Reply(sequence, ticket, null);
        int count = size(b, WaterSketch.MAX_NODES);
        var nodes = new ArrayList<WaterSketch.Node>(count);
        for (int i = 0; i < count; i++)
            nodes.add(new WaterSketch.Node(b.readVarInt(), b.readEnum(WaterSketch.Kind.class),
                    b.readUnsignedByte(), b.readUnsignedByte(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readVarInt()));
        int links = size(b, WaterSketch.MAX_EDGES);
        var edges = new ArrayList<WaterSketch.Edge>(links);
        for (int i = 0; i < links; i++)
            edges.add(new WaterSketch.Edge(b.readVarInt(), b.readVarInt(), b.readVarInt()));
        return new Reply(sequence, ticket, new WaterSketch(nodes, edges));
    }
}
