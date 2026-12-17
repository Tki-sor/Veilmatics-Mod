package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;

/// Read the authoritative contents, not their last public silhouettes.
/// This is the extra opt-in for a machine *after* normal removal checks.
/// A loaded slide, partly paid stroke, reserve or outstanding order is not
/// part of a shell's price. None may disappear when a group is packed up.
final class AssemblyRecovery {
    private static final Direction[] SIDES = Direction.values();

    private AssemblyRecovery() {}

    static boolean still(long now, long began, int duration) {
        return began < 0 || now >= began && now - began >= duration;
    }

    static boolean permitted(Source source) {
        var level = source.level();
        var pos = source.pos();
        var state = source.live();
        if (!level.hasChunkAt(pos) || level.getBlockState(pos) != state) return false;
        if (state.getBlock() instanceof KitTrussBlock && !(state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock)) return true;
        if (state.getBlock() instanceof AssemblyGantryBlock) return source.inside(pos.below());
        if (state.getBlock() instanceof LocatorTableBlock && !source.inside(pos.above())
                && level.getBlockState(pos.above()).getBlock() instanceof AssemblyGantryBlock) return false;
        if (state.getBlock() instanceof StockSensorBlock)
            return !state.getValue(StockSensorBlock.SMART) && !state.getValue(StockSensorBlock.POWERED);
        if (state.getBlock() instanceof WorksCrateBlock) return FactoryModules.plainBarrel(source);
        var be = level.getBlockEntity(pos);
        if (be == null || be.isRemoved() || be.getBlockState() != state || !be.components().isEmpty()) return false;
        long now = level.getGameTime();
        return switch (be) {
            case PreassemblyHeadEntity head -> head.stowed(now);
            case AssemblyOutfeedEntity end -> end.stowed();
            case JigTableEntity table -> empty(table) && table.stowed(now)
                    && mate(source, false) && apron(source, false) && noOutsideDrum(source, table);
            case LocatorTableEntity bed -> empty(bed) && bed.stowed(now) && mate(source, true);
            case TransferTrayEntity tray -> tray.getClass() == TransferTrayEntity.class && empty(tray)
                    && FactoryModules.clearHoist(source);
            case TwinOutfeedEntity twin -> twin.stowed() && apron(source, true);
            case PickerArmEntity arm -> arm.stowed(now);
            case DemandFeederEntity feeder -> feeder.stowed(now) && pairedFeeder(source, false);
            case StockCarouselEntity wheel -> wheel.stowed(now) && pairedFeeder(source, true);
            case OrderRackEntity files -> files.isEmpty() && FactoryModules.clearHoist(source);
            case DieDrumEntity drum -> drum.stowed(now);
            case WeighPanEntity pan -> pan.isEmpty() && pan.limit() == WeighPanEntity.DEFAULT
                    && FactoryModules.clearHoist(source);
            case PalletRackEntity rack -> empty(rack) && rack(source, true) && FactoryModules.clearHoist(source);
            case StackerEntity fork -> fork.stowed(now) && rack(source, false);
            case PickingEntity bench -> bench.stowed(now);
            case CaseRollerEntity roller -> roller.stowed(now);
            case BandingEntity band -> band.stowed(now);
            case DispatchTableEntity desk -> desk.stowed(now);
            case StockGateEntity gate -> gate.pending() == 0 && still(now, gate.lastDispatch(), 10);
            default -> false;
        };
    }

    private static boolean empty(BaseContainerBlockEntity box) {
        return !box.isLocked() && !box.hasCustomName() && box.isEmpty();
    }

    /// The solo die remains recoverable. Only a mutually linked pair
    /// forms a single unit, regardless of rotation or vertical offsets.
    private static boolean mate(Source source, boolean locator) {
        var ports = MachinePorts.resolve(source.level(), source.pos(), source.live());
        var direction = ports.side(locator ? Role.PRODUCT : Role.FEED);
        var next = source.pos().relative(direction);
        if (source.inside(next)) return true;
        if (!source.level().hasChunkAt(next)) return false;
        var other = source.level().getBlockState(next);
        boolean peer = locator ? other.getBlock() instanceof JigTableBlock
                : other.getBlock() instanceof LocatorTableBlock;
        return !peer || MachinePorts.resolve(source.level(), next, other)
                .side(locator ? Role.FEED : Role.PRODUCT) != direction.getOpposite();
    }

    private static boolean apron(Source source, boolean wing) {
        var ports = MachinePorts.resolve(source.level(), source.pos(), source.live());
        var side = ports.side(wing ? Role.FEED : Role.PRODUCT);
        var next = source.pos().relative(side);
        if (source.inside(next)) return true;
        if (!source.level().hasChunkAt(next)) return false;
        var neighbor = source.level().getBlockState(next);
        boolean counterpart = wing ? neighbor.getBlock() instanceof JigTableBlock
                : neighbor.getBlock() instanceof TwinOutfeedBlock;
        return !counterpart || MachinePorts.resolve(source.level(), next, neighbor)
                .side(wing ? Role.PRODUCT : Role.FEED) != side.getOpposite();
    }

    private static boolean noOutsideDrum(Source source, JigTableEntity table) {
        for (var side : SIDES) {
            var p = source.pos().relative(side);
            if (source.inside(p)) continue;
            if (!source.level().hasChunkAt(p)) return false;
            if (source.level().getBlockState(p).getBlock() instanceof DieDrumBlock
                    && source.level().getBlockEntity(p) instanceof DieDrumEntity drum
                    && drum.controls(table)) return false;
        }
        return true;
    }

    private static boolean pairedFeeder(Source source, boolean wheel) {
        var facing = source.live().getValue(wheel ? StockCarouselBlock.FACING : DemandFeederBlock.FACING);
        var next = source.pos().relative(wheel ? facing : facing.getOpposite());
        if (source.inside(next)) return true;
        if (!source.level().hasChunkAt(next)) return false;
        var state = source.level().getBlockState(next);
        if (wheel) return !(state.getBlock() instanceof DemandFeederBlock)
                || state.getValue(DemandFeederBlock.FACING) != facing;
        return !(state.getBlock() instanceof StockCarouselBlock)
                || state.getValue(StockCarouselBlock.FACING) != facing;
    }

    /// Neighbour checks are constant-time; the caller visits every
    /// selected tier. Never leave the top half of a mast suspended.
    private static boolean rack(Source source, boolean shelf) {
        var up = source.pos().above();
        var down = source.pos().below();
        if (!source.inside(up) && source.level().getBlockState(up).getBlock() instanceof PalletRackBlock) return false;
        return !shelf || source.inside(down)
                || !(source.level().getBlockState(down).getBlock() instanceof PalletFrameBlock);
    }
}
