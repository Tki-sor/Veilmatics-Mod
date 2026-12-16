package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleService.Result.*;
import static net.minecraft.world.level.block.Block.UPDATE_ALL;
import static net.minecraft.world.level.block.Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ModuleRule.Cost;
import io.github.tki_sor.veilmatics.server.ModuleService.Ask;
import io.github.tki_sor.veilmatics.server.ModuleService.Job;
import io.github.tki_sor.veilmatics.server.ModuleService.Quote;
import io.github.tki_sor.veilmatics.server.ModuleService.Result;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/// A single-use service order on a surveyed worksite, never a stored plan.
/// This object and the inventory snapshots live on the server stack only.
/// No listener, ticker or separate world-history store is installed.
final class ModuleWork {
    private record Change(BlockState before, BlockState after) {}
    private final Map<BlockPos, Change> changes = new LinkedHashMap<>();
    private final Set<BlockPos> edge = new LinkedHashSet<>();
    private final ServerPlayer worker;
    private final ServerLevel world;
    private final BlockPos origin, corner;
    private final ModuleDrawing sheet;
    private final Ask ask;
    private final boolean recover;
    private int fitted;
    private List<ModuleNet.Material> invoice = List.of();

    ModuleWork(ServerPlayer worker, BlockPos origin, ModuleDrawing sheet, Ask ask) {
        this.worker = worker;
        this.world = worker.level();
        this.origin = origin;
        this.sheet = sheet;
        this.ask = ask;
        this.recover = ask.job() == Job.RECOVER;
        corner = origin.offset(sheet.span.x(), sheet.span.y(), sheet.span.z());
    }

    private Quote answer(Result outcome, BlockPos pos) {
        return new Quote(ask.serial(), ask.ticket(), ask.job(), outcome, pos, changes.size(), fitted,
                worker.hasInfiniteMaterials(), invoice);
    }

    private boolean authorised() {
        return worker.level() == world && ModuleSession.available(worker) && world.getServer().isSameThread()
                && !world.captureBlockSnapshots && !world.restoringBlockSnapshots;
    }

    private void recheck() {
        var fresh = ModuleDrawing.capture(worker, origin, corner);
        if (!fresh.parts.equals(sheet.parts) || !fresh.bill.equals(sheet.bill))
            throw new ModuleDrawing.Refused(ModuleIssue.CHANGED, origin);
    }

    Quote evaluate() {
        if (!authorised()) return answer(DENIED, origin);
        recheck();
        var included = new LinkedHashSet<BlockPos>();
        for (var part : sheet.parts) included.add(origin.offset(part.offset()));
        var additions = new LinkedHashMap<Item, Integer>();
        var access = new ModuleDatum(worker);
        for (var part : sheet.parts) {
            var pos = origin.offset(part.offset());
            var state = world.getBlockState(pos);
            var block = state.getBlock();
            if (!recover && !(block instanceof TransportBlock.Belt || block instanceof TransportBlock.Splitter
                    || block instanceof MechanicalPressBlock)) continue;
            var drive = block instanceof MechanicalPressBlock ? MechanicalPressBlock.UPGRADED : TransportBlock.UPGRADED;
            if (!recover && state.getValue(drive)) {
                fitted++;
                continue;
            }
            if (!ModuleDrawing.nearby(worker, pos) || !access.permitted(pos)
                    || !world.hasChunksAt(pos.offset(-2,0,-2), pos.offset(2,0,2))) return answer(RANGE, pos);
            if (state.getDestroySpeed(world, pos) < 0 || worker.blockActionRestricted(world, pos, worker.gameMode()))
                return answer(DENIED, pos);
            if (recover) {
                var src = new ModuleRule.Source(world, pos, state, part.ports(), included::contains);
                if (!state.getFluidState().isEmpty() || !part.rule().removable(src)) return answer(BUSY, pos);
                for (var side : Direction.values()) {
                    var other = pos.relative(side);
                    if (!included.contains(other)) edge.add(other);
                }
                changes.put(pos, new Change(state, Blocks.AIR.defaultBlockState()));
            } else {
                if (block instanceof MechanicalPressBlock) {
                    if (state.getValue(MechanicalPressBlock.PROGRESS) != PressRule.EMPTY) return answer(BUSY, pos);
                    additions.merge(ContentRegistry.MOON_STEEL.get(), 1, Integer::sum);
                } else {
                    // As on a single belt, an in-flight item retains its entry time.
                    if (!(TransportBlockEntity.present(world,pos) instanceof TransportBlockEntity tray)
                            || tray.getBlockState() != state || tray.loadedTray() != state.getValue(TransportBlock.OCCUPIED)
                            || block instanceof TransportBlock.Splitter && tray.loadedTray()) return answer(BUSY, pos);
                    additions.merge(ContentRegistry.MOON_DRIVE.get(), 1, Integer::sum);
                }
                changes.put(pos, new Change(state, state.setValue(drive, true)));
            }
        }

        if (changes.isEmpty()) return answer(FINISHED, origin);
        if (recover) {
            var area = new AABB(origin).minmax(new AABB(corner)).inflate(2);
            var occupants = world.getEntities((net.minecraft.world.entity.Entity)null, area, entity -> entity instanceof LivingEntity
                    || entity instanceof BlockAttachedEntity);
            for (var pos : changes.keySet()) {
                var space = new AABB(pos);
                if (worker.getBoundingBox().intersects(space.inflate(0,.025,0))) return answer(ATTACHED, pos);
                for (var entity : occupants) {
                    var contact = entity instanceof BlockAttachedEntity ? space.inflate(.05) : space.inflate(0,.025,0);
                    if (entity.getBoundingBox().intersects(contact)) return answer(ATTACHED, pos);
                }
                if (edge.contains(pos.above()) && world.getBlockState(pos.above()).getBlock() instanceof FallingBlock)
                    return answer(ATTACHED, pos);
            }
        }

        var bill = recover ? sheet.bill : additions.entrySet().stream()
                .map(row -> new Cost(row.getKey(), row.getValue())).toList();
        var stock = new ModuleStock(worker, bill);
        invoice = stock.rows.stream().map(row -> new ModuleNet.Material(
                Item.getId(row.item()), row.needed(), row.held())).toList();
        var returns = recover ? new ModuleRefund(worker, bill) : null;
        if (returns == null ? stock.missing > 0 : !returns.fits())
            return answer(recover ? NO_ROOM : SHORT, origin);
        if (ask.accept() == 0) return answer(READY, origin);

        if (recover) {
            // Ask every protection handler while it can still see the intact
            // line. A listener can affect *other* cells, so survey again.
            for (var entry : changes.entrySet()) {
                var pos = entry.getKey();
                if (!authorised() || CommonHooks.fireBlockBreak(world, worker.gameMode(), worker, pos,
                        entry.getValue().before).isCanceled()) return answer(DENIED, pos);
            }
            if (!authorised()) return answer(DENIED, origin);
            recheck();
            access = new ModuleDatum(worker);
            for (var part : sheet.parts) {
                var p = origin.offset(part.offset());
                var state = world.getBlockState(p);
                if (state != changes.get(p).before || !access.permitted(p)
                        || !part.rule().removable(new ModuleRule.Source(world, p, state, part.ports(), included::contains)))
                    return answer(CHANGED, p);
            }
        }
        var previous = new ArrayList<BlockSnapshot>(changes.size());
        boolean committed = false;
        try {
            for (var entry : changes.entrySet()) {
                var pos = entry.getKey();
                if (world.getBlockState(pos) != entry.getValue().before) return answer(CHANGED,pos);
                previous.add(BlockSnapshot.create(world.dimension(),world,pos,UPDATE_ALL));
                if (!world.setBlock(pos,entry.getValue().after,UPDATE_SKIP_ALL_SIDEEFFECTS)) return answer(DENIED,pos);
            }
            if (recover) {
                // Check the complete negative space before any neighbour update,
                // inventory refund, stateful port removal or item drop.
                for (var pos : edge) {
                    var adjacent = world.getBlockState(pos);
                    if (!adjacent.isAir() && !adjacent.canSurvive(world,pos)) return answer(ATTACHED,pos);
                }
            } else {
                boolean refused = previous.size() == 1 ? EventHooks.onBlockPlace(worker, previous.getFirst(), Direction.UP)
                        : EventHooks.onMultiBlockPlace(worker, List.copyOf(previous), Direction.UP);
                if (refused) return answer(DENIED,origin);
            }
            if (!authorised()) return answer(DENIED,origin);
            for (var entry : changes.entrySet())
                if (world.getBlockState(entry.getKey()) != entry.getValue().after
                        || !ModuleDrawing.accessible(worker, entry.getKey())) return answer(CHANGED,entry.getKey());
            if (returns == null ? !stock.pay(worker) : !returns.deliver(worker)) return answer(CHANGED,origin);
            committed = true;
        } finally {
            if (!committed) {
                world.restoringBlockSnapshots = true;
                try {
                    for (var prior : previous.reversed())
                        prior.restore(UPDATE_SKIP_ALL_SIDEEFFECTS | Block.UPDATE_CLIENTS);
                } finally {
                    world.restoringBlockSnapshots = false;
                }
            }
        }
        boolean plates = false, belts = false;
        for (var prior : previous) {
            var pos = prior.getPos();
            var state = prior.getState();
            if (recover) {
                MachinePorts.removed(world, pos);
                state.affectNeighborsAfterRemoval(world, pos, false);
            } else {
                if (state.getBlock() instanceof MechanicalPressBlock) plates = true;
                if (state.getBlock() instanceof TransportBlock.Belt) belts = true;
            }
            world.markAndNotifyBlock(pos, world.getChunkAt(pos), state, world.getBlockState(pos),
                    recover ? UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE, Block.UPDATE_LIMIT);
        }
        if (plates) FrontierOrders.upgrade(world);
        if (belts) FrontierOrders.installDrive(world);
        return answer(DONE, origin);
    }
}
