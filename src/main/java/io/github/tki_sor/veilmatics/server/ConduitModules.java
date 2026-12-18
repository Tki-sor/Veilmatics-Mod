package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;

/// M buys a conduit by the piece, not by the cubic metre. A belt above
/// it is still a normal paid, filterable, upgradeable conveyor.
final class ConduitModules implements ModuleRule {
    private static final FactoryModules BELTS = new FactoryModules();
    private static final Direction[] SIDES = Direction.values();
    private static final int LINE = 10, SUPPLY = 11, DRAW = 12, HOT = 13, WATER = 14, STEAM = 15;

    @Override public boolean matches(BlockState live) {
        return Conduits.is(live);
    }

    @Override public BlockState shell(BlockState live) {
        if (live.getBlock() instanceof SleevedPierBlock) return live.getBlock().defaultBlockState();
        if (live.getBlock() instanceof PlantServiceFrame) return PlantServiceFrame.copyOf(live);
        return live.getBlock() instanceof ConduitBlock ? ModuleRule.keep(live, ConduitBlock.DECK, ConduitBlock.TREAD)
                : BELTS.shell(live).setValue(TransportBlock.UNDER, true);
    }

    @Override public BlockState rotate(BlockState shell, Rotation turn) {
        return shell.getBlock() instanceof ConduitBlock ? shell.rotate(turn) : ModuleRule.turn(shell,turn);
    }
    private static boolean belt(BlockState state) { return state.getValueOrElse(TransportBlock.UNDER, false); }

    @Override public boolean complete(Source s) {
        if (belt(s.live()) && !(BeltLoom.supports(s.live()) && BELTS.complete(s)
                && BeltLoom.clearBelow(s.level(), s.pos()))) return false;
        var parts = Conduits.at(s.level(), s.pos());
        return (!parts.isEmpty() || s.live().getBlock() instanceof PlantServiceFrame) && Conduits.fits(parts, s.live(),
                face -> Conduits.preview(s.level(),s.pos().relative(face)));
    }

    @Override public boolean removable(Source s) {
        if (!complete(s) || belt(s.live()) && !BELTS.removable(s)) return false;
        // A section that still carries a neighbour's service is not scrap.
        var parts = Conduits.at(s.level(), s.pos());
        for (var side : SIDES) {
            var at = s.pos().relative(side);
            if (s.inside(at)) continue;
            if (LoomBrace.faces(PowerCableBlock.loaded(s.level(),at),side)
                    && LoomBrace.grips(s.level(),s.pos(),s.live(),side)) return false;
            for (var part : parts) if (contact(s.level(), at, parts, part, side) != 0) return false;
        }
        return true;
    }

    static int contact(ServerLevel level, BlockPos at, List<LoomPart> here, LoomPart p, Direction side) {
        if (!p.open(side)) return 0;
        var live = PowerCableBlock.loaded(level, at);
        if (live == null || live.isAir()) return 0;
        var adjacent = Conduits.at(level, at);
        if (!adjacent.isEmpty()) {
            int target = LoomLinks.mate(here, adjacent, p, side);
            for (var peer : adjacent) if (peer.id() == target) return LoomDrawing.contact(peer, side);
            // The other layer may itself be a track, never a legacy wire.
            return 0;
        }
        var back = side.getOpposite();
        if (p.kind() == LoomPart.Kind.WATER && (FluidPipeBlock.hasTerminal(live) || live.getBlock() instanceof PenstockBlock)) {
            var port = LoomHydraulics.port(level, at.relative(back), p, side, live, here);
            if (port == null) return 0;
            if (live.getBlock() instanceof PenstockBlock) return SUPPLY;
            if (live.getBlock() instanceof LavaLadleBlock || LoomHydraulics.hotInlet(live,port)) return HOT;
            // A pump with both hoses on one side must not let a drawing
            // exchange the return and delivery ends at an existing station.
            if (live.getBlock() instanceof RelayPumpBlock || live.getBlock() instanceof SteamGeneratorBlock)
                return port == MachinePorts.Role.WATER ? DRAW : SUPPLY;
            if (live.getBlock() instanceof CisternValveBlock) return port == MachinePorts.Role.PRODUCT ? DRAW : SUPPLY;
            if (live.getBlock() instanceof WeirBlock) return port == MachinePorts.Role.PRODUCT ? SUPPLY : WATER;
            return WATER;
        }
        if (p.kind() == LoomPart.Kind.CABLE && PowerCableBlock.paired(level, at, live, back)) {
            if (LoomLinks.terminal(here, side, true, true) == p.id() && p.sends(side)) return DRAW;
            if (LoomLinks.terminal(here, side, true, false) == p.id() && p.accepts(side)) return SUPPLY;
            return 0;
        }
        if (LoomLinks.entry(here, p.kind(), side) != p.id()) return 0;
        return switch (p.kind()) {
            case SIGNAL -> switch (SignalLanes.contact(here,p,side,live)) {
                case 1 -> DRAW; case 2 -> SUPPLY; default -> 0;
            };
            case CABLE -> !PowerCableBlock.connects(level, at, side, live) ? 0
                    : PowerCableBlock.isConductor(live) ? LINE
                    : PowerCableBlock.supplyPort(level, at, live, side) ? SUPPLY : DRAW;
            case WATER -> !FluidPipeBlock.inlet(level, at, live, back) ? 0 : PipeCut.pipe(live)
                    ? LINE : live.getBlock() instanceof LavaLadleBlock ? HOT : WATER;
            case STEAM -> !SteamDuctBlock.socket(level, at, live, back) ? 0
                    : live.getBlock() instanceof SteamDuctBlock ? LINE : STEAM;
        };
    }

    @Override public Note read(Source s) {
        var parts = Conduits.at(s.level(), s.pos());
        var masks = new ArrayList<Long>(parts.size());
        for (var p : parts) {
            long mask = 0;
            for (var side : SIDES) {
                var at = s.pos().relative(side);
                if (!s.inside(at)) mask |= (long)contact(s.level(), at, parts, p, side) << (side.ordinal()*6);
            }
            masks.add(mask);
        }
        return new LoomDrawing(parts, masks).note(belt(s.live()) ? BELTS.read(s) : Note.EMPTY);
    }

    @Override public @Nullable Item material(BlockState shell, Note note) {
        if (shell.getBlock() instanceof SleevedPierBlock) return ContentRegistry.PIER_COLUMN_ITEM.get();
        if (shell.getBlock() instanceof PlantServiceFrame) return ContentRegistry.PLANT_SERVICE_FRAME_ITEM.get();
        if (belt(shell)) return ContentRegistry.BELT_ITEM.get();
        return Conduits.deck(shell) ? ConduitBlock.standalone(shell).getBlock().asItem() : null;
    }

    @Override public List<Cost> extras(BlockState shell, Note note) {
        var loom = LoomDrawing.read(note);
        boolean track = belt(shell);
        if ((track && !BeltLoom.supports(shell)) || !Conduits.fits(loom.parts(),shell,null)
                || note.ids().size() > (track ? 1 : 0) || !track && (note.number(0) != 0 || note.number(1) != 0))
            throw new IllegalArgumentException("Invalid conduit bill");
        var bill = new ArrayList<Cost>();
        if (track) bill.addAll(BELTS.extras(shell, note));
        for (var p : loom.parts()) bill.add(new Cost(p.kind().item()));
        return bill;
    }

    @Override public int sockets(BlockState shell, Note note) {
        int open = belt(shell) ? BELTS.sockets(shell, note) : 0;
        for (var p : LoomDrawing.read(note).parts()) open |= p.sides() & ~p.blocked();
        return open;
    }

    static List<LoomPart> preview(Note note, Rotation turn) {
        return LoomDrawing.read(note).turn(turn, Mirror.NONE).parts();
    }

    private static List<LoomPart> adjacent(Site s, BlockPos at) {
        var next = s.planned(at);
        if (next == null) return Conduits.preview(s.level(), at);
        return Conduits.is(next)
                ? preview(s.plannedNote(at), s.rotation()) : List.of();
    }

    /// A proposed carrier already knows the actual individual pipe and
    /// cable going into its block entity. Quote their exact geometric forms.
    static VoxelShape sweptServices(Site s) {
        var lanes=preview(s.note(),s.rotation());
        var shape=Shapes.empty();
        for(var lane:lanes)
            shape=Shapes.or(shape,Conduits.form(lanes,lane,side->adjacent(s,s.pos().relative(side))).outline());
        return shape;
    }

    @Override public ModuleIssue readiness(Site s) {
        if (belt(s.state())) {
            var floor = s.planned(s.pos().below());
            if (floor != null && floor.getBlock() instanceof TransportBlock.Lift
                    || !BeltLoom.clearBelow(s.level(), s.pos())) return ModuleIssue.SUPPORT;
        }
        var parts = preview(s.note(), s.rotation());
        if (!Conduits.fits(parts,s.state(),face -> adjacent(s,s.pos().relative(face))))
            return ModuleIssue.OBSTRUCTED;
        // An offset elbow can be owned by the existing neighbour. A clear
        // drawing is not enough if the new elbow clips its other live lanes.
        for (var side : SIDES) {
            var at = s.pos().relative(side);
            if (s.inside(at)) continue;
            var shell = PowerCableBlock.loaded(s.level(),at);
            if (shell == null || !Conduits.is(shell)) continue;
            var old = Conduits.at(s.level(),at);
            if (!Conduits.fits(old,shell,d -> adjacent(s,at.relative(d)))) return ModuleIssue.OBSTRUCTED;
        }
        for (var p : parts) if (!s.level().isUnobstructed(null,
                Conduits.form(parts, p, d -> adjacent(s, s.pos().relative(d))).outline().move(s.pos())))
            return ModuleIssue.OBSTRUCTED;
        return ModuleIssue.CLEAR;
    }

    /// A matching endpoint remains optional. A new branch on an unbound
    /// pin, a different lateral lane or a supply in place of a load does not.
    static int boundary(Site s, boolean joined) {
        var drawing = LoomDrawing.read(s.note()).turn(s.rotation(), Mirror.NONE);
        int mask = 0;
        for (var face : SIDES) {
            var at = s.pos().relative(face);
            if (s.inside(at)) continue;
            for (int i = 0; i < drawing.parts().size(); ++i) {
                var part = drawing.parts().get(i);
                int pin = contact(s.level(), at, drawing.parts(), part, face);
                if (pin != 0 && (drawing.edge(i, face) == pin) == joined) {
                    mask |= bit(face);
                    break;
                }
            }
        }
        return mask;
    }

    @Override public int conflict(Site s) { return boundary(s, false); }

    @Override public boolean install(Site s) {
        if (!(s.level().getBlockEntity(s.pos()) instanceof ConduitHost host)
                || !host.conduits().parts().isEmpty() || readiness(s) != ModuleIssue.CLEAR
                || conflict(s) != 0 || belt(s.state()) && !BELTS.install(s)) return false;
        var parts = preview(s.note(), s.rotation());
        host.conduits().stage(parts);
        return parts.equals(host.conduits().parts());
    }

    @Override public BlockState place(Site s) {
        return s.state().getBlock() instanceof SleevedPierBlock ? StructureModules.diagram(s) : s.state();
    }

    @Override public void ready(Site s) {
        if (s.level().getBlockEntity(s.pos()) instanceof ConduitHost host) host.conduits().invalidate();
    }
}
