package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.network.codec.ByteBufCodecs;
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

    private WorkshopReach() {}

    static boolean active(Player player) {
        var reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        return reach != null && reach.hasModifier(ID);
    }

    public record Mode(boolean enabled) implements CustomPacketPayload {
        private static final Type<Mode> TYPE = new Type<>(ID);

        @Override
        public Type<Mode> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Mode.TYPE, ByteBufCodecs.BOOL.map(Mode::new, Mode::enabled),
                (mode, context) -> apply(context.player(), mode.enabled()));
    }

    private static void apply(Player player, boolean enabled) {
        if (!(player instanceof ServerPlayer)) return;
        boolean active = enabled && player.isAlive() && !player.isSleeping();
        update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), active);
        update(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE), active);
    }

    static void update(AttributeInstance attribute, boolean active) {
        if (attribute == null) return;
        if (active) attribute.addOrUpdateTransientModifier(BONUS);
        else attribute.removeModifier(ID);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        apply(event.getEntity(), false);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        apply(event.getEntity(), false);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        apply(event.getEntity(), false);
    }
}
