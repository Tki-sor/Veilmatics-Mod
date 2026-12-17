package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A parcel ordered by a stock grip. This address lives on its carrier,
/// never in an item component. Count it until the last spur, where the grip's
/// ordinary belt survey picks it up. No warehouse balance or material credit.
final class AssemblyTransit {
    static final String KEY = "assembly_destination", LAST = "assembly_final";
    private static final int REACH = RopeDispatch.REACH;

    // Server thread only. No level, entity, stack or ticket in the values.
    // Nothing to scan each tick, and nothing for a save to reconcile twice.
    private static final Map<ServerLevel, Map<BlockPos, Map<Item, Integer>>> MANIFESTS = new WeakHashMap<>();

    private final BlockPos target;
    private final Item part;
    private ItemStack held;
    // Splitting a stack changes it in place. Keep the number registered
    // before the handover so that no units can be orphaned in the ledger.
    private int units;
    // The last belt is visible to the gripper's physical stock survey.
    // Keep its label, but never book it in the upstream manifest as well.
    private final boolean last;
    private final boolean machine;
    private boolean listed;

    private AssemblyTransit(BlockPos target, ItemStack held, boolean last, boolean machine) {
        this.machine = machine;
        this.last = last;
        this.target = target.immutable();
        this.part = held.getItem();
        this.held = held;
        this.units = held.getCount();
    }

    static Map<Item, Integer> onOrder(ServerLevel level, BlockPos target) {
        var index = MANIFESTS.get(level);
        var entry = index == null ? null : index.get(target);
        return entry == null ? Map.of() : Collections.unmodifiableMap(entry);
    }

    static @Nullable AssemblyTransit send(ServerLevel level, BlockPos pos, ItemStack cargo, BlockPos target,
                                           boolean last) {
        return send(level,pos,cargo,target,last,false);
    }

    static @Nullable AssemblyTransit send(ServerLevel level, BlockPos pos, ItemStack cargo, BlockPos target, boolean last, boolean machine) {
        if (!plain(cargo) || !target.closerThan(pos, REACH)) return null;
        var mark = new AssemblyTransit(target, cargo, last,machine);
        mark.resume(level);
        return mark;
    }

    private static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() <= Math.min(RopeSpan.BATCH, stack.getMaxStackSize())
                && stack.isComponentsPatchEmpty();
    }

    boolean forShop(ItemStack stack,BlockPos mouth){return machine && mouth.equals(destination(stack));}

    boolean carries(ItemStack stack) { return held == stack && stack.getCount() == units && stack.is(part) && plain(stack); }

    @Nullable BlockPos destination(ItemStack stack) {
        return (last || listed) && carries(stack) ? target : null;
    }

    /// At the exit table the hub hands over a copy, not a second dispatch.
    @Nullable AssemblyTransit retie(ServerLevel server, ItemStack stack) {
        if (!stack.is(part) || !plain(stack) || stack.getCount() > units) {
            release(server);
            return null;
        }
        if (units != stack.getCount()) release(server);
        held = stack;
        units = stack.getCount();
        resume(server);
        return this;
    }

    /// A gate may have less room than when a gondola left. Split the
    /// existing address, leaving the manifest total unchanged.
    @Nullable AssemblyTransit remainder(ItemStack rest) {
        if (rest.isEmpty() || !rest.is(part) || rest.getCount() >= units) return null;
        var retained = new AssemblyTransit(target, rest, false,machine);
        retained.listed = listed;
        units -= retained.units;
        return retained;
    }

    void resume(ServerLevel level) {
        if (last || listed || !carries(held)) return;
        MANIFESTS.computeIfAbsent(level, k -> new HashMap<>())
                .computeIfAbsent(target, k -> new IdentityHashMap<>()).merge(part, units, Integer::sum);
        listed = true;
    }

    void release(ServerLevel level) {
        if (!listed) return;
        listed = false;
        var index = MANIFESTS.get(level);
        var entry = index == null ? null : index.get(target);
        if (entry == null) return;
        entry.computeIfPresent(part, (key, n) -> n <= units ? null : n - units);
        if (entry.isEmpty()) index.remove(target);
        if (index.isEmpty()) MANIFESTS.remove(level);
    }

    void save(ValueOutput out, ItemStack stack) {
        if (!carries(stack)) return;
        out.store(KEY, BlockPos.CODEC, target);
        if (last) out.putBoolean(LAST, true);
        if (machine) out.putBoolean("shop_delivery",true);
    }

    static @Nullable AssemblyTransit read(ValueInput in, BlockPos pos, ItemStack stack) {
        if (!plain(stack)) return null;
        var target = in.read(KEY, BlockPos.CODEC).orElse(null);
        return target == null || !target.closerThan(pos, REACH) ? null
                : new AssemblyTransit(target, stack, in.getBooleanOr(LAST, false),in.getBooleanOr("shop_delivery",false));
    }
}
