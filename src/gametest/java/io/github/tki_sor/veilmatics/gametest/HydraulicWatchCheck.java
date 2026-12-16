package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.WaterSweep;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import io.netty.buffer.Unpooled;
import java.util.Set;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.neoforged.neoforge.network.connection.ConnectionType;

/// Compare the two vanilla wire paths, not two calls to the same tag builder.
final class HydraulicWatchCheck {
    private HydraulicWatchCheck() {}

    /// A positive record carries committed mB; an empty packet is an actual dry interval.
    /// Clipped frames must remain distinguishable from both after crossing the wire.
    static void sweep(GameTestHelper test) {
        io.github.tki_sor.veilmatics.server.ProbeReceiptTest.walk(test);
        var origin = test.absolutePos(net.minecraft.core.BlockPos.ZERO);
        int all = FlowReadings.Coverage.ALL;
        long tick = 1L << 34;
        var empty = through(test, WaterSweep.CODEC, new WaterSweep(origin, tick, all, new long[0]));
        test.assertValueEqual(empty.centre(), origin, "probe position");
        test.assertValueEqual(empty.tick(), tick, "observation time");
        test.assertValueEqual(empty.tracked(), all, "fully visible, no deliveries");
        test.assertValueEqual(empty.samples().length, 0, "no fake transfer");
        var samples = new long[] {
                FlowReadings.measured(FlowReadings.address(-16, -2, -1, 5, false), 2000),
                FlowReadings.measured(FlowReadings.address(5, 3, 10, 4, true), 750),
                FlowReadings.measured(FlowReadings.tap(5, 3, 10, false, true), 750),
                FlowReadings.measured(FlowReadings.tap(-7, 1, -16, true, false), 125)
        };
        for (int mask : new int[]{0, all ^ FlowReadings.Coverage.bit(1, -1), all}) {
            var measured = through(test, WaterSweep.CODEC, new WaterSweep(origin, tick, mask, samples));
            test.assertValueEqual(measured.tracked(), mask, "partial instrument coverage");
            test.assertTrue(java.util.Arrays.equals(measured.samples(), samples), "liquid, face and quantity");
        }
    }

    static void same(GameTestHelper test, ProcessBuffer tank, int amount, int floor, int face) {
        var site = tank.getBlockPos();
        var update = through(test, ClientboundBlockEntityDataPacket.STREAM_CODEC, tank.getUpdatePacket());
        var received = update.getTag();
        test.assertValueEqual(update.getPos(), site, "live position");
        test.assertTrue(update.getType() == tank.getType(), "live type");
        test.assertValueEqual(received.getIntOr("process_water", -1), amount, "live water");
        test.assertValueEqual(received.getIntOr("valve_b", 0), floor, "live reserve");
        test.assertValueEqual(received.getIntOr("wet_face", -1), face, "live open face");
        test.assertTrue(Set.of("process_water", "valve_b", "wet_face").containsAll(received.keySet()),
                "no inventory, private state or storage metadata on the wire");

        var chunk = test.getLevel().getChunkAt(site);
        var snapshot = through(test, ClientboundLevelChunkPacketData.STREAM_CODEC,
                new ClientboundLevelChunkPacketData(chunk));
        int[] matches = { 0 };
        snapshot.forEachBlockEntityTag(site.getX() >> 4, site.getZ() >> 4, (pos, type, data) -> {
            if (!pos.equals(site)) return;
            matches[0]++;
            test.assertTrue(type == tank.getType(), "chunk type");
            test.assertValueEqual(data, received, "late chunk and live update disagree");
        });
        test.assertValueEqual(matches[0], 1, "one snapshot at the old observer's tank");
    }

    private static <T> T through(GameTestHelper test, StreamCodec<RegistryFriendlyByteBuf, T> codec, T sent) {
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        try {
            codec.encode(bytes, sent);
            T arrived = codec.decode(bytes);
            test.assertValueEqual(bytes.readableBytes(), 0, "unconsumed payload");
            return arrived;
        } finally {
            bytes.release();
        }
    }
}
