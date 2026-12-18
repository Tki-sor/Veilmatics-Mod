package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock.Stage;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A local survey of the parts the player actually fitted. Heads never admit
/// steam here. The only energy source is their already-committed expansion.
final class ExhaustBank {
    static final int PART_LIMIT = 16;
    private static final Direction[] FACES = Direction.values();
    private static final String KEY = "status.veilmatics.exhaust_turbine.";
    private final ArrayList<BlockPos> fins = new ArrayList<>(2);
    private final ArrayList<BlockPos> chimneys = new ArrayList<>(2);
    private int stackParts;
    private final ArrayList<BlockPos> heads = new ArrayList<>(2);
    @Nullable BlockPos hub;
    private int vents;
    private int casings;
    Stage stage = Stage.COLD;

    private ExhaustBank() {}

    static boolean body(BlockState state) {
        return state.getBlock() instanceof ExhaustTurbineBlock || state.getBlock() instanceof ReturnCasingBlock;
    }

    /// Bare rotor ends share a transverse shaft. A cast return elbow can
    /// collect a bleed port at any angle, including above or below the head.
    static boolean trainPort(BlockState state){
        return state.getBlock() instanceof SteamTrainBlock.Port p && p.role().equals(SteamTrainBlock.EXHAUST)
            &&state.getValue(VoxelPlantBlock.FORMED);
    }
    static boolean direct(BlockState head, BlockState hub, Direction side) {
        if(trainPort(head))return head.getValue(SteamTrainBlock.Port.FACE)==side.getOpposite();
        var front = head.getValue(ImpulseTurbineBlock.FACING);
        return side.getAxis().isHorizontal() && front.getAxis() != side.getAxis()
                && hub.getValue(ExhaustTurbineBlock.FACING) == front;
    }

    static @Nullable ExhaustBank fromHead(ServerLevel level, BlockPos head, Direction front) {
        for (var side : FACES) {
            var p = head.relative(side);
            var next = PowerCableBlock.loaded(level, p);
            if (next == null) continue;
            if (next.getBlock() instanceof ReturnCasingBlock && ReturnCasingBlock.open(next,side.getOpposite())
                    || next.getBlock() instanceof ExhaustTurbineBlock
                    && side.getAxis().isHorizontal() && front.getAxis() != side.getAxis()
                    && next.getValue(ExhaustTurbineBlock.FACING) == front)
                return inspect(level, p);
        }
        return null;
    }

    static @Nullable ExhaustBank fromFin(ServerLevel level, BlockPos fin, Direction inward) {
        for (int i = 0; i < CondensingJacket.MAX_FINS; i++) {
            fin = fin.relative(inward);
            var part = PowerCableBlock.loaded(level, fin);
            if (!FinBankBlock.seated(part, inward))
                return part != null && body(part) && ReturnCasingBlock.open(part,inward.getOpposite())
                        ? inspect(level, fin) : null;
        }
        return null;
    }

    /// The dry survey sees empty space outside the plan. A live survey
    /// must still stop at unloaded chunks and respect redstone cutoffs.
    @FunctionalInterface
    interface Site {
        @Nullable BlockState read(BlockPos pos);
        default boolean active(BlockPos pos) { return true; }
        default boolean open(BlockPos terminal) { return true; }
        default boolean air(BlockPos pos) {
            var state = read(pos);
            return state != null && state.isAir();
        }
    }

    private record Live(ServerLevel level) implements Site {
        @Override public @Nullable BlockState read(BlockPos pos) { return PowerCableBlock.loaded(level, pos); }
        @Override public boolean active(BlockPos pos) { return PowerCableBlock.activePosition(level, pos); }
        @Override public boolean open(BlockPos pos) { return PowerDispatch.terminalOpen(level, pos); }
    }

    static ExhaustBank inspect(ServerLevel level, BlockPos start) {
        return survey(new Live(level), start);
    }

    static ExhaustBank survey(Site site, BlockPos start) {
        var bank = new ExhaustBank();
        bank.stage = bank.trace(site, start);
        return bank;
    }

    java.util.List<BlockPos> rotors() { return java.util.List.copyOf(heads); }

    private Stage trace(Site site, BlockPos start) {
        var queue = new ArrayList<BlockPos>(8);
        var seen = new LongOpenHashSet(8);
        queue.add(start.immutable());
        seen.add(start.asLong());
        boolean skew = false;
        for (int i = 0; i < queue.size(); i++) {
            var pos = queue.get(i);
            var part = site.read(pos);
            if (part == null || !site.active(pos)) return Stage.COLD;
            boolean wheel = part.getBlock() instanceof ImpulseTurbineBlock || trainPort(part);
            boolean core = part.getBlock() instanceof ExhaustTurbineBlock;
            if (core) {
                if (hub != null) return Stage.SHARED;
                hub = pos;
            } else if (wheel) {
                if (heads.size() == PART_LIMIT) return Stage.LONG;
                heads.add(pos);
            } else if (++casings > PART_LIMIT) return Stage.LONG;
            for (var face : FACES) {
                if (!ReturnCasingBlock.open(part,face)||trainPort(part)&&part.getValue(SteamTrainBlock.Port.FACE)!=face) continue;
                var p = pos.relative(face);
                if (seen.contains(p.asLong())) continue;
                var other = site.read(p);
                if (other == null) return Stage.COLD;
                if (!ReturnCasingBlock.open(other,face.getOpposite())) continue;
                if (other.getBlock() instanceof ImpulseTurbineBlock || trainPort(other)) {
                    if(trainPort(other)&&other.getValue(SteamTrainBlock.Port.FACE)!=face.getOpposite())continue;
                    if (wheel) continue;
                    if (core && !direct(other, part, face)) {
                        skew = true;
                        continue;
                    }
                } else if (other.getBlock() instanceof ExhaustTurbineBlock) {
                    if (core || wheel && !direct(part, other, face.getOpposite())) continue;
                } else if (!(other.getBlock() instanceof ReturnCasingBlock)) {
                    if (!wheel && FinBankBlock.seated(other, face.getOpposite()) && !radiator(site, p, face))
                        return Stage.LONG;
                    DraftStackBlock.Column tower = null;
                    if (!wheel && face == Direction.UP && other.getBlock() instanceof DraftStackBlock)
                        tower = DraftStackBlock.survey(site,p);
                    else if (!wheel && other.getBlock() instanceof DraughtDuctBlock
                            && other.getValue(DraughtDuctBlock.IN)==face.getOpposite())
                        tower = DraftStackBlock.through(site,p,face);
                    if (tower != null) {
                        if (tower.issue() == DraftStackBlock.Issue.UNLOADED) return Stage.COLD;
                        stackParts += tower.sections();
                        if (tower.issue() == DraftStackBlock.Issue.LIMIT || stackParts + fins.size() > PART_LIMIT)
                            return Stage.LONG;
                        if (tower.vents() != 0) chimneys.add(tower.top());
                        vents += tower.vents();
                    }
                    continue;
                }
                seen.add(p.asLong());
                queue.add(p);
            }
        }
        if (hub == null) return Stage.CORE;
        if (!site.open(hub)) return Stage.HELD;
        if (heads.isEmpty()) return skew ? Stage.ALIGN : Stage.LEFT;
        if (fins.isEmpty() && stackParts == 0) return Stage.CAP;
        if (vents == 0) return Stage.BLOCKED;
        return vents < heads.size() ? Stage.HALF : Stage.READY;
    }

    private boolean radiator(Site site, BlockPos p, Direction out) {
        var inward = out.getOpposite();
        for (int j = 0; j < CondensingJacket.MAX_FINS; ++j) {
            if (fins.size() + stackParts == PART_LIMIT) return false;
            fins.add(p);
            vents += FinBankBlock.ducts(p, inward, site::air);
            p = p.relative(out);
            if (!FinBankBlock.seated(site.read(p), inward)) break;
        }
        return true;
    }

    int gainJ() {
        return stage.vents() == 0 ? 0 : ExhaustTurbineBlock.RECOVERED_J * Math.min(vents, heads.size()) / heads.size();
    }

    int ratedW() {
        return stage.vents() == 0 ? 0 : ExhaustTurbineBlock.outputW(heads.size(), vents);
    }

    void warm(ServerLevel level) {
        for (var p : fins) FinBankBlock.warm(level,p);
        for (var p : chimneys) DraftStackBlock.pulse(level,p);
    }

    int code() {
        return stage.ordinal() | heads.size() << 4 | vents << 9;
    }

    int grossW(ServerLevel level) {
        int watts = hub == null ? 0 : PowerCircuit.actualW(level, hub);
        for (var head : heads) watts += PowerCircuit.actualW(level, head);
        return watts;
    }

    PowerWindow.Station meter(ServerLevel level, @Nullable TurbineSurvey meters) {
        var station = PowerCircuit.meter(level);
        if (hub != null) station.include(hub.asLong());
        heads.sort(null);
        for (int i = 0; i < heads.size(); i++) {
            var head = heads.get(i);
            station.include(head.asLong());
            if (meters != null) meters.sample(level, i, head);
        }
        return station;
    }

    int capacityJ() {
        int fitted = switch (stage) {
            case LONG, SHARED, COLD, CORE -> 0;
            default -> casings;
        };
        return ExhaustTurbineBlock.CAPACITY_J + fitted * ExhaustTurbineBlock.POCKET_J;
    }

    int grossNameplate() {
        return heads.size() * Expansion.RATED_W + ratedW();
    }

    Component reading(ServerLevel level) {
        if (hub == null || stage.vents() == 0) return stage.label();
        return Component.translatable(KEY + "bank", heads.size(), vents, EngineeringUnits.power(grossW(level)),
                EngineeringUnits.power(grossNameplate()), EngineeringUnits.energy(EnergyBuffer.storedJ(level, hub,
                level.getBlockState(hub))) + " / " + EngineeringUnits.energy(capacityJ()));
    }
}
