package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import org.jspecify.annotations.Nullable;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class WorkshopReach {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_reach");
    private static final AttributeModifier BONUS = new AttributeModifier(ID, 1, AttributeModifier.Operation.ADD_VALUE);

    // Logical server only, no persistent player data or cross-world bearing.
    private static final WeakHashMap<ServerPlayer, Direction> bearings = new WeakHashMap<>();
    private static Function<Player, @Nullable Direction> preview = player -> null;

    private WorkshopReach() {}

    public static void predict(Function<Player, @Nullable Direction> compass) {
        preview = compass;
    }

    static @Nullable Direction bearing(@Nullable Player player) {
        if (player == null || !player.isAlive() || player.isSleeping()) return null;
        if (player.level().isClientSide()) return preview.apply(player);
        return player instanceof ServerPlayer actor && active(actor) ? bearings.get(actor) : null;
    }

    static boolean active(Player player) {
        var reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        return reach != null && reach.hasModifier(ID);
    }

    /// Same one-byte mode packet, now a closed set: off or one of four
    /// horizontal bearings. No target, hit, block state or position is sent.
    public record Mode(@Nullable Direction bearing) implements CustomPacketPayload {
        public Mode {
            if (bearing != null && !bearing.getAxis().isHorizontal()) throw new IllegalArgumentException("vertical bearing");
        }

        static Mode decode(byte value) {
            return new Mode(value > 0 && value <= 4 ? Direction.from2DDataValue(value - 1) : null);
        }

        byte encode() {
            return bearing == null ? 0 : (byte) (1 + bearing.get2DDataValue());
        }

        private static final Type<Mode> TYPE = new Type<>(ID);

        @Override
        public Type<Mode> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToServer(Mode.TYPE, ByteBufCodecs.BYTE.map(Mode::decode, Mode::encode),
                (mode, context) -> apply(context.player(), mode.bearing()));
    }

    static void apply(Player player, @Nullable Direction bearing) {
        if (!(player instanceof ServerPlayer actor)) return;
        boolean active = bearing != null && player.isAlive() && !player.isSleeping();
        if (active) bearings.put(actor, bearing);
        else bearings.remove(actor);
        update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), active);
        update(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE), active);
    }

    static void update(AttributeInstance attribute, boolean active) {
        if (attribute == null) return;
        if (attribute.hasModifier(ID) == active) return;
        if (active) attribute.addOrUpdateTransientModifier(BONUS);
        else attribute.removeModifier(ID);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        apply(event.getEntity(), null);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        apply(event.getEntity(), null);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        apply(event.getEntity(), null);
    }
}
