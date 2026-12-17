package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jspecify.annotations.Nullable;

/// Public examples of what the station just put on the train, not an
/// inventory viewer. No names, components, addresses, slots or counts
/// cross the network. An ordinary chest cart never acquires an attachment.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record WagonLoad(Item first, Item second) {
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Veilmatics.MOD_ID);
    private static final java.util.function.Supplier<AttachmentType<WagonLoad>> VIEW =
            TYPES.register("wagon_load", () -> AttachmentType.builder(() -> new WagonLoad(Items.AIR, Items.AIR))
                    .sync(StreamCodec.composite(ITEM, WagonLoad::first, ITEM, WagonLoad::second, WagonLoad::new))
                    .build());

    public static void register(IEventBus bus) { TYPES.register(bus); }

    public static @Nullable WagonLoad visible(MinecartChest cart) {
        return cart.hasData(VIEW) ? cart.getData(VIEW) : null;
    }

    /// A claim certifies only the exact slot written by the dock. A hopper
    /// or a player removing it does not grant a view of its replacement.
    private record Claim(BlockPos dock, int slot, Item item, long seated) {
        boolean valid(ServerLevel level, MinecartChest cart) {
            if (!(TransportBlockEntity.present(level, dock) instanceof ShuttleDockEntity)) return false;
            var stack = cart.getItem(slot);
            return stack.is(item) && stack.isComponentsPatchEmpty();
        }
    }

    private static final class Rack {
        @Nullable Claim a, b;

        // Merging into a stack should not unseat it. Two separate slots
        // may carry identical tanks, but one slot never certifies two loads.
        void retain(Claim next, ServerLevel level, MinecartChest cart) {
            if (a != null && a.slot() == next.slot()) a = continued(a, next, level, cart);
            else if (b != null && b.slot() == next.slot()) b = continued(b, next, level, cart);
            else {
                // Prefer distinct goods over another sample of one kind.
                if (a == null || a.item() != next.item() || b == null) b = a;
                a = next;
            }
        }

        private static Claim continued(Claim prior, Claim next, ServerLevel level, MinecartChest cart) {
            return prior.dock().equals(next.dock()) && prior.valid(level, cart) ? prior : next;
        }

        boolean publish(ServerLevel level, MinecartChest cart, long now) {
            if (!eligible(cart)) { a = b = null; }
            if (a != null && !a.valid(level, cart)) a = null;
            if (b != null && !b.valid(level, cart)) b = null;
            if (a == null) { a = b; b = null; }
            var first = a != null && a.seated() <= now ? a.item() : Items.AIR;
            var second = b != null && b.seated() <= now ? b.item() : Items.AIR;
            if (first == Items.AIR) { first = second; second = Items.AIR; }
            var prior = visible(cart);
            if (first == Items.AIR) {
                if (prior != null) cart.removeData(VIEW);
            } else if (prior == null || prior.first() != first || prior.second() != second) {
                cart.setData(VIEW, new WagonLoad(first, second));
            }
            return a != null;
        }
    }

    private static boolean eligible(MinecartChest cart) {
        return cart.getClass() == MinecartChest.class && cart.isAlive() && !cart.isInvisible()
                && cart.getContainerLootTable() == null && cart.getDisplayBlockState().is(Blocks.CHEST);
    }

    private static final Map<ServerLevel, Map<UUID, Rack>> ACTIVE = new WeakHashMap<>();

    static void aboard(ServerLevel level, BlockPos stop, MinecartChest cart, int slot, Item item) {
        if (!eligible(cart)) return;
        var rack = ACTIVE.computeIfAbsent(level, k -> new HashMap<>())
                .computeIfAbsent(cart.getUUID(), k -> new Rack());
        long now = level.getGameTime();
        rack.retain(new Claim(stop.immutable(), slot, item, now + 3 * RailBill.PERIOD / 5), level, cart);
        rack.publish(level, cart, now);
    }

    static void taken(ServerLevel level, MinecartChest cart) {
        var cars = ACTIVE.get(level);
        if (cars == null) return;
        var rack = cars.get(cart.getUUID());
        if (rack != null && !rack.publish(level, cart, level.getGameTime())) cars.remove(cart.getUUID());
    }

    /// No network clock or global entity scan. Check up to two certified
    /// slots on active carts; only a changed pair of public IDs is synced.
    @SubscribeEvent
    public static void check(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var cars = ACTIVE.get(level);
        if (cars == null) return;
        long now = level.getGameTime();
        if ((now & 1) != 0) return;
        var it = cars.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (!(level.getEntity(entry.getKey()) instanceof MinecartChest car)
                    || !entry.getValue().publish(level, car, now)) it.remove();
        }
        if (cars.isEmpty()) ACTIVE.remove(level);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof MinecartChest cart)) return;
        var cars = ACTIVE.get(level);
        if (cars != null) cars.remove(cart.getUUID());
        if (cart.hasData(VIEW)) cart.removeData(VIEW);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
    }
}
