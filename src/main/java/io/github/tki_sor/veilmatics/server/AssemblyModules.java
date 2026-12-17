package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Transfer machining instructions and setpoints, not goods. A docket on
/// the dispatch table is a physical item and stays behind. A drum on the
/// other hand only learned its sequence; a copied drum starts from row one.
final class AssemblyModules implements ModuleRule {
    @Override public boolean matches(BlockState live) {
        return switch (live.getBlock()) {
            case AssemblyGantryBlock head -> true;
            case KitTrussBlock rail -> true;
            case TransferTrayBlock t -> true;
            case PickerArmBlock a -> true;
            case DemandFeederBlock f -> true;
            case StockCarouselBlock arm -> true;
            case DieDrumBlock d -> true;
            case OrderRackBlock rack -> true;
            case PalletFrameBlock rack -> true;
            case PickingBenchBlock bench -> true;
            case CaseRollerBlock roller -> true;
            case BandingBlock band -> true;
            case DispatchTableBlock desk -> true;
            case StockGateBlock gate -> true;
            case StockSensorBlock sensor -> true;
            case WorksCrateBlock crate -> true;
            case TwinOutfeedBlock twin -> true;
            case WeighPanBlock pan -> true;
            default -> false;
        };
    }

    @Override public BlockState shell(BlockState live) {
        if (live.getBlock() instanceof StockSensorBlock) return StockSensorBlock.blueprint(live);
        if (live.getBlock() instanceof PickerArmBlock)
            return ModuleRule.keep(live, PickerArmBlock.FACING, PickerArmBlock.ROTARY);
        // A crate is built closed even when inspected with its lid open.
        if (live.getBlock() instanceof WorksCrateBlock) return ModuleRule.keep(live, BarrelBlock.FACING);
        return ModuleRule.keep(live, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING);
    }

    @Override public List<Cost> extras(BlockState shell, Note note) {
        if (shell.getBlock() instanceof PickerArmBlock && shell.getValue(PickerArmBlock.ROTARY))
            return List.of(new Cost(ContentRegistry.ROTARY_GRIPPER.get()));
        if (shell.getBlock() instanceof StockSensorBlock && shell.getValue(StockSensorBlock.SMART))
            return List.of(new Cost(ContentRegistry.ARCANE_CHIP.get()));
        return List.of();
    }

    static Note dial(Item item, int... values) {
        return new Note(Note.of(values).numbers(), List.of(BuiltInRegistries.ITEM.getKey(item)));
    }

    static Item item(Note note, int index) {
        var name = note.id(index);
        return name == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(name).orElse(Items.AIR);
    }

    static boolean fastGrip(Note note) { return note.number(4) == 1; }

    static int batchSize(Note note) { return note.number(0); }
    static boolean paired(Note note) { return note.number(1) != 0; }

    /// A pending arm is not a licence to take from any container which
    /// happens to abut the new line. Remember only the kind of interface,
    /// never the contents of the neighbour outside the drawing. Tray cells
    /// are local; a hand-trained pocket requires the same relative heading.
    private static final int FREE = 0, BELT = 1, BULK = 2, TRAY = 3, JIG = 8, ALIGN = 13, MACHINE = 18;

    static int reflectHand(int contact) {
        if (contact <= TRAY || contact >= MACHINE) return contact;
        int offset = (contact - TRAY) % 5;
        return offset == 2 ? contact + 2 : offset == 4 ? contact - 2 : contact;
    }

    private static int hand(BlockState state, Direction side, boolean take, int cell) {
        if (state.getBlock() instanceof TransferTrayBlock) {
            int code = TRAY;
            if (state.getBlock() instanceof JigTableBlock) {
                if (take) return FREE;
                code = JIG;
            } else if (state.getBlock() instanceof LocatorTableBlock) {
                if (take) return FREE;
                code = ALIGN;
            }
            if (cell < 0 || !side.getAxis().isHorizontal()) return code;
            var face = state.getValue(TransferTrayBlock.FACE);
            return code + 1 + Math.floorMod(face.get2DDataValue() - side.get2DDataValue(), 4);
        }
        if (WorksCrateBlock.accepts(state) || state.getBlock() instanceof WeighPanBlock
                || state.getBlock() instanceof PalletRackBlock) return BULK;
        if (state.getBlock() instanceof TransportBlock.Belt) {
            boolean fits = take ? TransportBlock.output(state) == side.getOpposite()
                    && ConveyorGeometry.slope(state) != TransportBlock.Slope.UP
                    : side.getAxis().isHorizontal() && ConveyorGeometry.admits(state, side, false, false);
            return fits ? BELT : FREE;
        }
        var type = PortStencil.of(state);
        return !take && type != null ? MACHINE + type.ordinal() : FREE;
    }

    static int link(Source s, Direction side, boolean take, int cell) {
        var p = s.pos().relative(side);
        if (s.inside(p) || !s.level().hasChunkAt(p)) return FREE;
        return hand(s.level().getBlockState(p), side, take, cell);
    }

    private static int check(Site s, Direction side, boolean take, int cell, int expected) {
        var p = s.pos().relative(side);
        if (s.inside(p)) return 0;
        if (!s.level().hasChunkAt(p)) return ModuleRule.bit(side);
        int kind = hand(s.level().getBlockState(p), side, take, cell);
        return kind == FREE || kind == expected ? 0 : ModuleRule.bit(side);
    }

    @Override public int conflict(Site s) {
        if (s.ports() == null) return 0;
        if (s.state().getBlock() instanceof LocatorTableBlock || s.state().getBlock() instanceof JigTableBlock) {
            boolean upstream = s.state().getBlock() instanceof LocatorTableBlock;
            var side = s.ports().side(upstream ? MachinePorts.Role.PRODUCT : MachinePorts.Role.FEED);
            var other = s.pos().relative(side);
            if (s.inside(other)) {
                if (!upstream || s.planned(other) == null || !(s.planned(other).getBlock() instanceof JigTableBlock))
                    return 0;
                var peer = s.plannedPorts(other);
                return peer != null && peer.side(MachinePorts.Role.FEED) == side.getOpposite() ? 0 : ModuleRule.bit(side);
            }
            if (!s.level().hasChunkAt(other)) return ModuleRule.bit(side);
            var state = s.level().getBlockState(other);
            if (upstream && state.getBlock() instanceof JigTableBlock)
                return s.note().number(0) == 1 && MachinePorts.resolve(s.level(), other, state)
                        .side(MachinePorts.Role.FEED) == side.getOpposite() ? 0 : ModuleRule.bit(side);
            if (!upstream && state.getBlock() instanceof LocatorTableBlock
                    && MachinePorts.resolve(s.level(), other, state).side(MachinePorts.Role.PRODUCT) == side.getOpposite())
                return ModuleRule.bit(side);
            return 0;
        }
        if (!(s.state().getBlock() instanceof PickerArmBlock)) return 0;
        var in = s.ports().side(MachinePorts.Role.FEED);
        var out = s.ports().side(MachinePorts.Role.PRODUCT);
        if (in == out) return ModuleRule.bit(in);
        var n = s.note();
        return check(s, in, true, n.number(0, -1), n.number(2))
                | check(s, out, false, n.number(1, -1), n.number(3));
    }

    @Override public Note read(Source s) {
        return switch (s.level().getBlockEntity(s.pos())) {
            case PickerArmEntity arm -> arm.blueprint(s);
            case JigTableEntity jig -> {
                var bed = LocatorTableEntity.aheadOf(s.level(), jig);
                yield jig.blueprint(s, bed != null && s.inside(bed.getBlockPos()));
            }
            case LocatorTableEntity bed -> {
                var ports = MachinePorts.resolve(s.level(), s.pos(), s.live());
                var p = s.pos().relative(ports.side(MachinePorts.Role.PRODUCT));
                boolean external = !s.inside(p) && s.level().hasChunkAt(p)
                        && s.level().getBlockEntity(p) instanceof JigTableEntity jig
                        && LocatorTableEntity.aheadOf(s.level(), jig) == bed;
                yield Note.of(external ? 1 : 0);
            }
            case DieDrumEntity drum -> drum.blueprint(s);
            case DemandFeederEntity head -> Note.of(head.pitch());
            case PalletRackEntity bay -> bay.isLocked() ? Note.EMPTY : dial(bay.tag());
            case StackerEntity fork -> dial(fork.sample(), fork.batch(), fork.sampleBand());
            case PickingEntity desk -> dial(desk.target(), desk.requested());
            case TwinOutfeedEntity twin -> Note.of(twin.coupled() ? 1 : 0);
            case WeighPanEntity pan -> Note.of(pan.limit());
            case StockGateEntity gate -> dial(gate.sample(), gate.dialReserve(), gate.lot());
            case BandingEntity band -> dial(band.sample(), band.lot());
            case null, default -> Note.EMPTY;
        };
    }

    @Override public boolean complete(Source s) {
        if (s.live().getBlock() instanceof AssemblyGantryBlock) return s.inside(s.pos().below());
        // Never infer or accidentally reset another player's concealed controls.
        return switch (s.level().getBlockEntity(s.pos())) {
            case TransferTrayEntity tray -> !tray.isLocked();
            case PalletRackEntity bay -> !bay.isLocked();
            case null -> !s.live().hasBlockEntity();
            default -> true;
        };
    }

    @Override public boolean removable(Source source) {
        return AssemblyRecovery.permitted(source);
    }

    @Override public boolean valid(Site s) {
        if (s.state().getBlock() instanceof KitTrussBlock) return s.note().equals(Note.EMPTY);
        if (s.state().getBlock() instanceof AssemblyGantryBlock)
            return s.note().equals(Note.EMPTY) && AssemblyGantryBlock.fits(s.state(), s.planned(s.pos().below()));
        for (var id : s.note().ids()) if (BuiltInRegistries.ITEM.getOptional(id).isEmpty()) return false;
        if (s.state().getBlock() instanceof OrderRackBlock) return s.note().equals(Note.EMPTY);
        if (s.state().getBlock() instanceof DieDrumBlock) return DieDrumEntity.fitsPlan(s);
        if (s.state().getBlock() instanceof JigTableBlock && !s.note().ids().isEmpty()
                && Manufacturing.missing(s.level(), item(s.note(), 0)) != null) return false;
        if (s.state().getBlock() instanceof TwinOutfeedBlock)
            return s.note().ids().isEmpty() && s.note().numbers().size() == 1
                    && (s.note().number(0) == 0 || s.note().number(0) == 1);
        if (s.state().getBlock() instanceof WeighPanBlock)
            return s.note().ids().isEmpty() && s.note().numbers().size() == 1
                    && s.note().number(0) >= 1 && s.note().number(0) <= WeighPanEntity.MAX;
        if (s.state().getBlock() instanceof PalletRackBlock) {
            var base = s.planned(s.pos().below());
            if (base != null && base.getBlock() instanceof PalletFrameBlock
                    && base.getValue(PalletFrameBlock.FACE) != s.state().getValue(PalletFrameBlock.FACE)) return false;
        }
        return true;
    }

    @Override public int sockets(BlockState shell, Note note) {
        var block = shell.getBlock();
        if (block instanceof StockSensorBlock) return ModuleRule.bit(shell.getValue(StockSensorBlock.FACING));
        if (block instanceof StockGateBlock) return ModuleRule.bit(shell.getValue(StockGateBlock.SOURCE));
        if (block instanceof OrderRackBlock) return ModuleRule.bit(shell.getValue(OrderRackBlock.FACING));
        if (block instanceof DieDrumBlock) return ModuleRule.bit(shell.getValue(DieDrumBlock.FACING));
        if (block instanceof DispatchTableBlock) return ModuleRule.bit(shell.getValue(DispatchTableBlock.FACING));
        if (block instanceof DemandFeederBlock || block instanceof BandingBlock) {
            Direction dir = shell.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return ModuleRule.bit(dir) | ModuleRule.bit(dir.getOpposite());
        }
        if (block instanceof StockCarouselBlock) return ModuleRule.bit(shell.getValue(StockCarouselBlock.FACING));
        if (block instanceof StackerBlock) return ModuleRule.bit(Direction.UP);
        return 0;
    }

    @Override public boolean install(Site s) {
        var note = s.note();
        var filter = item(note, 0);
        return switch (s.level().getBlockEntity(s.pos())) {
            case PickerArmEntity arm -> arm.installGrip(filter, note.number(0, -1), note.number(1, -1));
            case JigTableEntity jig -> jig.installDie(s.level(), note);
            case LocatorTableEntity bed -> bed.isEmpty() && bed.charge() == 0;
            case DieDrumEntity drum -> drum.installRoll(s);
            case DemandFeederEntity head -> head.installPitch(note.number(0));
            case PalletRackEntity bay -> bay.label(s.level(), filter);
            case StackerEntity fork -> fork.installRequest(filter, note.number(0), note.number(1));
            case PickingEntity desk -> desk.installSample(filter, note.number(0));
            case TwinOutfeedEntity twin -> twin.install(note.number(0) == 1);
            case WeighPanEntity pan -> pan.isEmpty() && pan.setLimit(note.number(0));
            case StockGateEntity gate -> gate.installStop(filter, note.number(0), note.number(1));
            case BandingEntity band -> band.installJaw(filter, note.number(0));
            case null -> !s.state().hasBlockEntity();
            default -> note.equals(Note.EMPTY);
        };
    }

    @Override public void ready(Site s) {
        var level = s.level();
        var pos = s.pos();
        if (s.state().getBlock() instanceof KitTrussBlock || s.state().getBlock() instanceof AssemblyGantryBlock) {
            var current = level.getBlockState(pos);
            if (!current.is(s.state().getBlock())) return;
            var joined = KitTrussBlock.frame(level, pos, current);
            KitTrussBlock.SHAPE.changed(level, pos);
            if (joined != current) level.setBlock(pos, joined, Block.UPDATE_CLIENTS);
            return;
        }
        var be = level.getBlockEntity(pos);
        if (be == null || s.note().equals(Note.EMPTY)) return;
        if (be instanceof PickingEntity desk) desk.inspectSite(level);
        if (be instanceof DieDrumEntity drum) drum.wake(level, DieDrumEntity.TURN);
        if (be instanceof StockGateEntity gate) gate.refresh(level, true);
        level.blockEntityChanged(pos);
        level.sendBlockUpdated(pos, s.state(), s.state(), Block.UPDATE_CLIENTS);
    }
}
