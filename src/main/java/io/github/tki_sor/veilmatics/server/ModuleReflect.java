package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Reflect in the drawing's local YZ plane before the regular quarter turn.
/// Work entirely from the server's receipt: no inventory or live BE is queried.
/// The signed span keeps cell keys and the player's selected reference stable.
final class ModuleReflect {
    private static final Mirror FLIP = Mirror.FRONT_BACK;

    private ModuleReflect() {}

    static ModuleDrawing of(ModuleDrawing plan, BlockPos pin) {
        if (plan.parts.stream().noneMatch(p -> p.rule() instanceof ConduitModules
                || p.shape().getBlock() instanceof ReturnCasingBlock
                || p.shape().getBlock() instanceof RecoverySluiceBlock))
            throw new Refused(ModuleIssue.REFLECT,pin);
        var parts = new ArrayList<Part>(plan.parts.size());
        var box = plan.span;
        try {
            for (var p : plan.parts) {
                var d = p.offset();
                var state = shell(p.shape());
                if (p.rule().shell(state) != state || shell(state) != p.shape())
                    throw new Refused(ModuleIssue.REFLECT,pin);
                var ports = p.ports();
                if (ports != null && ports.type() != null) {
                    var front = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH);
                    var panel = new MachinePorts(ports.type(),front,0);
                    for (var role : ports.type().roles()) panel = panel.with(role, FLIP.mirror(ports.side(role)));
                    if (!panel.valid()) throw new Refused(ModuleIssue.REFLECT,pin);
                    ports = panel;
                }
                parts.add(new Part(new BlockPos(-d.getX(),d.getY(),d.getZ()),p.rule(),state,note(p),ports,
                        mask(p.open()),mask(p.links())));
            }
            var result = new ModuleDrawing(new ModuleSpan(-box.x(),box.y(),box.z()),parts);
            if (!result.bill.equals(plan.bill)) throw new Refused(ModuleIssue.REFLECT,pin);
            return result;
        } catch (IllegalArgumentException | ArithmeticException bad) {
            throw new Refused(ModuleIssue.REFLECT,pin);
        }
    }

    private static BlockState shell(BlockState state) {
        var b = state.getBlock();
        // Handed fittings carry more than an ordinary Direction property.
        if (b instanceof MergeGateBlock || b instanceof SpurArmBlock || b instanceof ShaftForkBlock
                || b instanceof ShaftElbowBlock || b instanceof PowerDisconnectBlock
                || b instanceof SupplyYokeBlock || b instanceof FluidPipeBlock
                || b instanceof ShuttleValveBlock || b instanceof CastingDiverterBlock
                || b instanceof RecoverySluiceBlock)
            return state.mirror(FLIP);
        return ModuleRule.orient(state,FLIP::mirror);
    }

    private static int mask(int old) {
        int e = ModuleRule.bit(Direction.EAST), w = ModuleRule.bit(Direction.WEST);
        return old & ~(e|w) | ((old & e) == 0 ? 0 : w) | ((old & w) == 0 ? 0 : e);
    }

    private static Note note(Part p) {
        var n = p.note();
        if (p.rule() instanceof ConduitModules)
            return LoomDrawing.read(n).turn(Rotation.NONE,FLIP).note(n);
        if (n.numbers().isEmpty()) return n;
        var b = p.shape().getBlock();
        var a = new ArrayList<>(n.numbers());
        if (PipeCut.pipe(p.shape()) || b instanceof PenstockBlock || b instanceof SteamDuctBlock || b instanceof ReturnCasingBlock
                || PowerCableBlock.isConductor(p.shape()) || b instanceof CraneRailBlock || p.rule() instanceof KilnModules)
            a.replaceAll(ModuleReflect::mask);
        else if (b instanceof BridgeCraneBlock) a.set(1,mask(a.get(1)));
        else if (b instanceof RopewayStationBlock) a.set(3,mask(a.get(3)));
        else if (b instanceof TransportBlock.Splitter) {
            int ports = a.get(1);
            a.set(1,(ports & SplitIndex.FRONT) | ((ports & SplitIndex.LEFT) << 1) | ((ports & SplitIndex.RIGHT) >> 1));
        } else if (b instanceof PickerArmBlock) {
            for (int i = 0; i < 2; i++) {
                int cell = a.get(i);
                if (cell >= 0) a.set(i,cell + 2 - 2*(cell%3));
                a.set(i+2,AssemblyModules.reflectHand(a.get(i+2)));
            }
        } else return n;
        return new Note(a,n.ids());
    }
}
