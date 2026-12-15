package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.server.ProcessBuffer;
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
