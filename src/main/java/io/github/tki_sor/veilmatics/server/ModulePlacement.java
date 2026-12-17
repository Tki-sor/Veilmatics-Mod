package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.server.ModuleRule.Site;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jspecify.annotations.Nullable;

/// A short-lived, server-thread evaluation at one proposed site. The rule
/// sees the whole drawing (including neighbours not placed yet) during
/// both passes. A preview keeps no chunk tickets and never writes a block.
final class ModulePlacement implements ModuleRule.Draft {
    record Mark(BlockPos pos, BlockState state, ModuleIssue issue, int pending, int joined, int conflict) {}
    private record Member(Part part, Site site) {}

    private final ServerPlayer worker;
    private final ServerLevel level;
    private final Map<BlockPos, Member> members = new LinkedHashMap<>();
    final List<Mark> marks;
    final ModuleDrawing drawing;
    final ModuleStock stock;
    final BlockPos pin;
    ModuleIssue issue = CLEAR;
    BlockPos problem;
    private final List<Site> servicePlan;
    private final Map<BlockPos,Integer> shorts;
    private boolean closed;

    ModulePlacement(ServerPlayer worker, ModuleDrawing drawing, BlockPos pin, Rotation turn) {
        this(worker, drawing, pin, turn, false);
    }

    ModulePlacement(ServerPlayer worker, ModuleDrawing drawing, BlockPos pin, Rotation turn, boolean cases) {
        this.drawing = drawing;
        this.worker = worker;
        this.level = worker.level();
        this.problem = this.pin = pin.immutable();
        if (!ModuleDrawing.nearby(worker, pin)) throw new Refused(RANGE, pin);
        if (!authorised()) throw new Refused(PROTECTED, pin);
        for (var part : drawing.parts) {
            var p = pin.offset(part.offset().rotate(turn));
            if (!ModuleDrawing.nearby(worker, p)) throw new Refused(RANGE, p);
            if (!level.isInWorldBounds(p) || !level.hasChunksAt(p.offset(-1,0,-1), p.offset(1,0,1)))
                throw new Refused(UNLOADED, p);
            if (!ModuleDrawing.accessible(worker, p)) throw new Refused(PROTECTED, p);
            var shell = part.rule().rotate(part.shape(), turn);
            if (shell.getBlock() != part.shape().getBlock()) throw new Refused(UNKNOWN, p);
            var site = new Site(level, p, shell, part.note(), turn, part.turnedPorts(shell, turn), this);
            if (members.putIfAbsent(p, new Member(part, site)) != null) throw new Refused(OBSTRUCTED, p);
        }
        // Compute all collars against the same raw set, not against a mix of
        // half-fitted parts. In particular, liquid caps must be order independent.
        var fitted = new ArrayList<Member>();
        for (var member : members.values()) {
            var site = member.site;
            var state = member.part.rule().place(site);
            if (state.getBlock() != site.state().getBlock()) throw new Refused(UNKNOWN, site.pos());
            if (state != site.state()) fitted.add(new Member(member.part,
                    new Site(level, site.pos(), state, site.note(), turn, site.ports(), this)));
        }
        for (var member : fitted) members.put(member.site.pos(), member);

        servicePlan = members.values().stream().anyMatch(m -> m.part.rule() instanceof ConduitModules)
                ? members.values().stream().map(Member::site).toList() : List.of();
        shorts = LoomBridge.conflicts(level,servicePlan);
        stock = new ModuleStock(worker, drawing.bill, cases);
        var checked = new ArrayList<Mark>(members.size());
        if (stock.missing > 0) issue = STOCK;
        var datum = new ModuleDatum(worker);
        for (var member : members.values()) {
            var mark = inspect(member, datum);
            checked.add(mark);
            if (mark.issue.ordinal() > issue.ordinal()) {
                issue = mark.issue;
                problem = mark.pos;
            }
        }
        marks = List.copyOf(checked);
    }

    private boolean authorised() {
        return worker.level() == level && worker.isAlive() && worker.mayBuild()
                && !worker.isSpectator() && !worker.isSleeping() && worker.containerMenu == worker.inventoryMenu;
    }

    @Override public @Nullable BlockState planned(BlockPos p) {
        var cell = members.get(p);
        return cell == null ? null : cell.site.state();
    }

    @Override public @Nullable MachinePorts plannedPorts(BlockPos p) {
        var cell = members.get(p);
        return cell == null ? null : cell.site.ports();
    }

    @Override public Note plannedNote(BlockPos p) {
        var cell = members.get(p);
        return cell == null ? Note.EMPTY : cell.site.note();
    }

    /// Keep descriptive joints out of the installation state and the price
    /// stamp. Rebuilding a neighbouring fence does not spend or change a part.
    BlockState outline(Mark mark) {
        return StructureModules.braced(mark.state)
                ? StructureModules.diagram(members.get(mark.pos).site) : mark.state;
    }

    private Mark inspect(Member member, ModuleDatum datum) {
        var site = member.site;
        var p = site.pos();
        var rule = member.part.rule();
        var state = site.state();
        int external = ModuleRule.turn(member.part.open(), site.rotation());
        if (!free(p, state)) return new Mark(p, state, OBSTRUCTED, external, 0, 0);
        var fault = rule.readiness(site);
        if (fault != CLEAR) return new Mark(p, state, fault, external, 0, 0);
        int blocked = rule.conflict(site) | shorts.getOrDefault(p,0);
        if (!(rule instanceof WaterModules)) blocked |= WaterModules.terminalConflict(site);
        if (!(rule instanceof PowerModules)) blocked |= PowerModules.terminalConflict(site);
        blocked |= ModuleLinks.conflict(site, ModuleRule.turn(member.part.links(), site.rotation()));
        int joined = ModuleLinks.joined(site, external & ~blocked);
        if (rule instanceof RepeaterModule) joined |= RepeaterModule.joined(site, external & ~blocked);
        if (rule instanceof ConduitModules) joined |= ConduitModules.boundary(site, true) & external & ~blocked;
        var problem = blocked != 0 ? CROSSED : datum.reaches(p) ? CLEAR : RANGE;
        return new Mark(p, state, problem, external & ~(joined | blocked), joined, blocked & 63);
    }

    private boolean free(BlockPos p, BlockState state) {
        if (!level.isEmptyBlock(p) || level.getBlockEntity(p) != null
                || !level.isUnobstructed(state, p, CollisionContext.empty())) return false;
        // The upper half of a ramp is air to the block grid but occupied
        // by moving cargo. Reserve it in both directions, at quote *and*
        // commit, just as a hand-drawn belt does in BeltLayout.
        if (ConveyorGeometry.raisedEnd(level.getBlockState(p.below())) != null) return false;
        if (ConveyorGeometry.raisedEnd(state) == null) return true;
        var head = p.above();
        return !members.containsKey(head) && level.isInWorldBounds(head) && level.isEmptyBlock(head);
    }

    /// A successful preview is not a reservation. The network handler
    /// constructs a fresh survey before entering this one-shot transaction.
    void build() {
        if (issue != CLEAR) throw new Refused(issue, problem);
        if (closed || !authorised() || !level.getServer().isSameThread()
                || level.captureBlockSnapshots || level.restoringBlockSnapshots) throw new Refused(REFUSED, pin);
        closed = true;
        var before = new ArrayList<BlockSnapshot>(members.size());
        boolean paid = false;
        var datum = new ModuleDatum(worker);
        try {
            for (var m : members.values()) {
                var site = m.site;
                var p = site.pos();
                if (!datum.permitted(p) || !free(p, site.state()))
                    throw new Refused(CHANGED, p);
                if (!ModuleStage.write(level, before, p, site.state()))
                    throw new Refused(REFUSED, p);
            }
            // Only now can a crane sign or a tower collar really test its seat.
            for (var m : members.values()) {
                var site = m.site;
                if (level.getBlockState(site.pos()) != site.state()
                        || !site.state().canSurvive(level, site.pos())) throw new Refused(SUPPORT, site.pos());
            }
            boolean denied = before.size() == 1 ? EventHooks.onBlockPlace(worker, before.getFirst(), Direction.UP)
                    : EventHooks.onMultiBlockPlace(worker, List.copyOf(before), Direction.UP);
            if (denied || !authorised()) throw new Refused(REFUSED, pin);
            var disputed = LoomBridge.conflicts(level,servicePlan);
            if (!disputed.isEmpty()) throw new Refused(CROSSED,disputed.keySet().iterator().next());
            datum = new ModuleDatum(worker);
            for (var m : members.values()) {
                var site = m.site;
                if (!datum.permitted(site.pos()) || level.getBlockState(site.pos()) != site.state()
                        || site.ports() != null && !site.ports().stage(level, site.pos(), site.state()))
                    throw new Refused(CHANGED, site.pos());
            }
            for (var m : members.values()) {
                if (!m.part.rule().install(m.site)) throw new Refused(REFUSED, m.site.pos());
            }
            for (var m : members.values()) {
                if (!level.getBlockState(m.site.pos()).is(m.site.state().getBlock()))
                    throw new Refused(CHANGED, m.site.pos());
            }
            if (!authorised() || !stock.pay(worker)) throw new Refused(CHANGED, pin);
            paid = true;
        } finally {
            if (!paid) rollback(before);
        }
        // No machine's onPlace, live network or neighbour callback runs
        // against an incomplete / unpaid line.
        for (var prior : before) {
            var p = prior.getPos();
            level.getBlockState(p).onPlace(level, p, prior.getState(), false);
        }
        for (var m : members.values()) m.part.rule().ready(m.site);
        for (var prior : before) {
            var p = prior.getPos();
            level.markAndNotifyBlock(p, level.getChunkAt(p), prior.getState(), level.getBlockState(p),
                    Block.UPDATE_ALL, Block.UPDATE_LIMIT);
        }
    }

    private void rollback(List<BlockSnapshot> snapshots) {
        level.restoringBlockSnapshots = true;
        try {
            for (var prior : snapshots.reversed()) {
                MachinePorts.removed(level, prior.getPos());
                ModuleStage.restore(level, prior);
            }
        } finally {
            level.restoringBlockSnapshots = false;
        }
    }
}
