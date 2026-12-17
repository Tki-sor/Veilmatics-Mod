package io.github.tki_sor.veilmatics.server;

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

/// A single piece ordered by a stock grip. This address lives on its carrier,
/// never in an item component. Count it until the last spur, where the grip's
/// ordinary belt survey picks it up. No warehouse balance or material credit.
final class AssemblyTransit {
    static final String KEY = "assembly_destination", LAST = "assembly_final";
    private static final int REACH = 4 * DemandFeederEntity.REACH + 27;

    // Server thread only. No level, entity, stack or ticket in the values.
    // Nothing to scan each tick, and nothing for a save to reconcile twice.
    private static final Map<ServerLevel, Map<BlockPos, Map<Item, Integer>>> MANIFESTS = new WeakHashMap<>();

    private final BlockPos target;
    private final Item part;
    private ItemStack held;
    // The last belt is visible to the gripper's physical stock survey.
    // Keep its label, but never book it in the upstream manifest as well.
    private final boolean last;
    private boolean listed;

    private AssemblyTransit(BlockPos target, ItemStack held, boolean last) {
        this.last = last;
        this.target = target.immutable();
        this.part = held.getItem();
        this.held = held;
    }

    static Map<Item, Integer> onOrder(ServerLevel level, BlockPos target) {
        var index = MANIFESTS.get(level);
        var entry = index == null ? null : index.get(target);
        return entry == null ? Map.of() : Collections.unmodifiableMap(entry);
    }

    static @Nullable AssemblyTransit send(ServerLevel level, BlockPos pos, ItemStack cargo, BlockPos target,
                                           boolean last) {
        if (!plain(cargo) || !target.closerThan(pos, REACH)) return null;
        var mark = new AssemblyTransit(target, cargo, last);
        mark.resume(level);
        return mark;
    }

    private static boolean plain(ItemStack stack) {
        return stack.getCount() == 1 && stack.isComponentsPatchEmpty();
    }

    boolean carries(ItemStack stack) { return held == stack && stack.is(part) && plain(stack); }

    @Nullable BlockPos destination(ItemStack stack) {
        return (last || listed) && carries(stack) ? target : null;
    }

    /// At the exit table the hub hands over a copy, not a second dispatch.
    @Nullable AssemblyTransit retie(ServerLevel server, ItemStack stack) {
        if (!stack.is(part) || !plain(stack)) {
            release(server);
            return null;
        }
        held = stack;
        return this;
    }

    void resume(ServerLevel level) {
        if (last || listed || !carries(held)) return;
        MANIFESTS.computeIfAbsent(level, k -> new HashMap<>())
                .computeIfAbsent(target, k -> new IdentityHashMap<>()).merge(part, 1, Integer::sum);
        listed = true;
    }

    void release(ServerLevel level) {
        if (!listed) return;
        listed = false;
        var index = MANIFESTS.get(level);
        var entry = index == null ? null : index.get(target);
        if (entry == null) return;
        entry.computeIfPresent(part, (key, n) -> n <= 1 ? null : n - 1);
        if (entry.isEmpty()) index.remove(target);
        if (index.isEmpty()) MANIFESTS.remove(level);
    }

    void save(ValueOutput out, ItemStack stack) {
        if (!carries(stack)) return;
        out.store(KEY, BlockPos.CODEC, target);
        if (last) out.putBoolean(LAST, true);
    }

    static @Nullable AssemblyTransit read(ValueInput in, BlockPos pos, ItemStack stack) {
        if (!plain(stack)) return null;
        var target = in.read(KEY, BlockPos.CODEC).orElse(null);
        return target == null || !target.closerThan(pos, REACH) ? null
                : new AssemblyTransit(target, stack, in.getBooleanOr(LAST, false));
    }
}
