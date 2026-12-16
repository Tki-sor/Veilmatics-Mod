package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// A private receipt for one stake selected by a player. The client never
/// submits endpoints or clearance claims; placement remains a pair of clicks.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record RopeSurvey(BlockPos start, boolean active) implements CustomPacketPayload {
    public static final int LIFETIME = 90 * 20;
    public static final Type<RopeSurvey> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "rope_survey"));

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, StreamCodec.composite(
                BlockPos.STREAM_CODEC, RopeSurvey::start, ByteBufCodecs.BOOL, RopeSurvey::active, RopeSurvey::new));
    }

    static void send(Player player, BlockPos position, boolean active) {
        if (player instanceof ServerPlayer worker && !(worker instanceof net.neoforged.neoforge.common.util.FakePlayer))
            PacketDistributor.sendToPlayer(worker, new RopeSurvey(position.immutable(), active));
    }

    @Override public Type<RopeSurvey> type() { return TYPE; }
}
