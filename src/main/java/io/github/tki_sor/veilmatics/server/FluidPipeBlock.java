package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// An empty pipe is just a static, six-ended glass model. Flow is announced by committed deliveries.
public final class FluidPipeBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    static final Direction[] SIDES = Direction.values();

    /// Hydraulic connectivity, distinct from the visible sockets. A closed
    /// valve can still wear a collar; a crossover only counts the entered lane.
    public static int passage(BlockState state, @Nullable Direction from) {
        if (state.getBlock() instanceof SaddlePipeBlock) return SaddlePipeBlock.passage(from);
        if (state.getBlock() instanceof ShuttleValveBlock) return ShuttleValveBlock.passage(state);
        return state.getBlock() instanceof FluidPipeBlock ? state.getValue(JOINT).mask() : 0;
    }

    public enum Joint implements StringRepresentable {
        AUTO(63), SEALED(0), ALONG_X(Direction.EAST, Direction.WEST), ALONG_Y(Direction.DOWN, Direction.UP),
        ALONG_Z(Direction.NORTH, Direction.SOUTH), SKIP_WEST(Direction.WEST), SKIP_EAST(Direction.EAST),
        SKIP_NORTH(Direction.NORTH), SKIP_SOUTH(Direction.SOUTH), SKIP_UP(Direction.UP), SKIP_DOWN(Direction.DOWN);
        private final int mask;
        Joint(int mask) { this.mask = mask; }
        Joint(Direction axis, Direction opposite) { this(bit(axis) | bit(opposite)); }
        Joint(Direction cap) { this(63 ^ bit(cap)); }
        private static int bit(Direction side) { return 1 << side.ordinal(); }
        public int mask() { return mask; }
        public boolean passes(Direction side) { return (mask & bit(side)) != 0; }
        private static Joint find(int mask) {
            for (Joint joint : values()) if (joint.mask == mask) return joint;
            return AUTO;
        }
        Joint turn(UnaryOperator<Direction> turn) {
            int next = 0;
            for (Direction side : SIDES) if (passes(side)) next |= bit(turn.apply(side));
            return find(next);
        }
        Joint change(Direction side) {
            var stop = find(63 ^ bit(side));
            var through = find(bit(side) | bit(side.getOpposite()));
            if (this == stop) return through;
            if (this == through) return SEALED;
            return this == SEALED ? AUTO : stop;
        }
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    /// A continuous piece of glass uses a single quad on each side, not a collar at every block boundary.
    public static final BooleanProperty SPAN = BooleanProperty.create("span");
    public static final EnumProperty<Joint> JOINT = EnumProperty.create("joint", Joint.class);
    public FluidPipeBlock(BlockBehaviour.Properties properties) {
        super(4.0F, properties);
        var isolated = defaultBlockState().setValue(JOINT, Joint.AUTO).setValue(SPAN, false);
        for (var side : SIDES) isolated = isolated.setValue(PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(isolated.setValue(RailSleeper.PLATED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST, JOINT, SPAN, RailSleeper.PLATED);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return RailSleeper.shape(state, super.getShape(state, level, pos, context));
    }

    @Override protected boolean propagatesSkylightDown(BlockState state) {
        return !state.getValue(RailSleeper.PLATED) && super.propagatesSkylightDown(state);
    }

    static boolean inlet(Level level, BlockPos pos, BlockState state, Direction face) {
        var block = state.getBlock();
        if (Conduits.is(state)) return LoomLinks.entry(Conduits.at(level, pos), LoomPart.Kind.WATER, face) > 0;
        if (block instanceof FluidPipeBlock) return state.getValue(JOINT).passes(face);
        if (block instanceof SaddlePipeBlock) return face.getAxis().isHorizontal();
        if (block instanceof ShuttleValveBlock) return (ShuttleValveBlock.sockets(state) & (1 << face.ordinal())) != 0;
        if (block instanceof FoundryTuyere && level instanceof ServerLevel server)
            return FoundryTuyere.owner(server,pos,face) != null;
        if (block instanceof BlastStoveBlock.Jacket && level instanceof ServerLevel server)
            return BlastStoveBlock.Jacket.coolant(server,pos,face) != null;
        return hasTerminal(state) && terminal(state, face, MachinePorts.resolve(level, pos, state));
    }

    static boolean sealed(Block block) {
        return block instanceof RiserGlassBlock || block instanceof CisternBlock;
    }

    public static boolean hasTerminal(BlockState state) {
        if(state.getBlock() instanceof AqueductBlock)return true;
        var block = state.getBlock();
        return MillwheelBlock.Face.wet(state) || block instanceof EtchingPart.Settler || block instanceof EnginePumpBlock || block instanceof EtchingPart.Port etch && etch.role().equals(EtchingPart.WATER) || block instanceof WellGalleryBlock || block instanceof DamPlant.Intake || block instanceof CoastalStillBlock.Port || block instanceof FoundryTuyere || block instanceof WaterworksBlock.Port || block instanceof SteamCondenserBlock.Drain || block instanceof SteamTrainBlock.ReturnTap || block instanceof WeirBlock || block instanceof HeadRunnerBlock || block instanceof RelayPumpBlock
                || block instanceof RiverPumpBlock || block instanceof LavaLadleBlock || block instanceof RefluxStillBlock
                || block instanceof BucketDockBlock || block instanceof CisternValveBlock || block instanceof BlastStoveBlock.Jacket
                || !sealed(block) && block instanceof ProcessBuffer.Host host && host.tankCapacity() > 0;
    }

    /// Share the server's face predicate with previews that actually know
    /// the authoritative assignment. Do not assume default ports at a distance.
    public static boolean terminal(BlockState state, Direction face, MachinePorts ports) {
        if(state.getBlock() instanceof LunarSpring.Bowl)return state.getValue(VoxelPlantBlock.FORMED)
                && state.getValue(LunarSpring.FACING)==face && !VoxelPlantBlock.joined(state,face);
        if(state.getBlock() instanceof AqueductBlock)return face!=Direction.DOWN;
        var block = state.getBlock();
        if (block instanceof CoastalStillBlock.Port) return state.getValue(CoastalStillBlock.Port.MODE)==1 && state.getValue(CoastalStillBlock.Port.FACING)==face;
        if (block instanceof WellGalleryBlock) return state.getValue(WellGalleryBlock.FACING)==face && state.getValue(VoxelPlantBlock.FORMED) && !VoxelPlantBlock.joined(state,face);
        if(MillwheelBlock.Face.wet(state))return state.getValue(VoxelPlantBlock.FORMED)&&state.getValue(MillwheelBlock.Face.FACING)==face;
        if (block instanceof EnginePumpBlock) return state.getValue(VoxelPlantBlock.FORMED) && EnginePumpBlock.valve(state,face);
        if (block instanceof EtchingPart.Settler)
            return state.getValue(VoxelPlantBlock.FORMED) && state.getValue(EtchingPart.Port.FACING)==face && !VoxelPlantBlock.joined(state,face);
        if (block instanceof EtchingPart.Port etching)
            return state.getValue(VoxelPlantBlock.FORMED) && etching.acceptsWater(state,face) && !VoxelPlantBlock.joined(state,face);
        if (block instanceof FoundryTuyere) return state.getValue(VoxelPlantBlock.FORMED) && !VoxelPlantBlock.joined(state,face);
        if (block instanceof BlastStoveBlock.Jacket) return state.getValue(BlastStoveBlock.FACING) == face;
        if (block instanceof CisternValveBlock) return state.getValue(CisternValveBlock.FACING) == face;
        if(block instanceof DamPlant.Intake)return state.getValue(DamPlant.Intake.FACING)==face;
        if (block instanceof WaterworksBlock.Port) return state.getValue(WaterworksBlock.Port.FACING)==face;
        if(block instanceof SteamTrainBlock.ReturnTap)return state.getValue(VoxelPlantBlock.FORMED)
                && state.getValue(SteamTrainBlock.IN_MODEL)&&state.getValue(SteamTrainBlock.Port.FACE)==face;
        if (block instanceof SteamCondenserBlock.Drain) return state.getValue(SteamCondenserBlock.Neck.FACING)==face;
        if (block instanceof BucketDockBlock) return ports.side(Role.WATER) == face;
        if (block instanceof RelayPumpBlock || block instanceof SteamGeneratorBlock)
            return ports.side(Role.WATER) == face || ports.side(Role.PRODUCT) == face;
        if (block instanceof WeirBlock) return ports.side(Role.PRODUCT) == face || ports.side(Role.BYPRODUCT) == face;
        if (block instanceof RiverPumpBlock || block instanceof LavaLadleBlock || block instanceof HeadRunnerBlock
                || block instanceof RefluxStillBlock) return ports.side(Role.PRODUCT) == face;
        return !sealed(block) && block instanceof ProcessBuffer.Host host && host.tankCapacity() > 0
                && (host.waterFace(state,ports,face) || host.hasCore() && ports.side(Role.MEDIUM) == face);
    }

    /// Measured at the actual joint. The two horizontal tubes in a saddle
    /// have separate collars; do not treat them as a common four-way tee.
    public static boolean coupled(BlockState state, Direction face) {
        return (state.getBlock() instanceof FluidPipeBlock
                || state.getBlock() instanceof SaddlePipeBlock && face.getAxis().isHorizontal())
                && state.getValue(PROPERTY_BY_DIRECTION.get(face));
    }

    public static BlockState connections(Level level, BlockPos pos, BlockState state, Set<BlockPos> planned) {
        for (var side : SIDES) {
            var other = pos.relative(side);
            var neighbor = planned.contains(other) ? state.getBlock().defaultBlockState() : PowerCableBlock.loaded(level, other);
            if (neighbor != null) state = state.setValue(PROPERTY_BY_DIRECTION.get(side),
                    state.getValue(JOINT).passes(side) && inlet(level, other, neighbor, side.getOpposite()));
        }
        return finishSpan(level, pos, state, planned, null, null);
    }

    private static BlockState finishSpan(Level level, BlockPos pos, BlockState state, Set<BlockPos> planned,
                                         @Nullable Direction change, @Nullable BlockState neighbor) {
        Direction only = null;
        int count = 0;
        for (Direction side : SIDES) {
            if (!state.getValue(PROPERTY_BY_DIRECTION.get(side))) continue;
            if (only != null && only != side.getOpposite()) return state.setValue(SPAN, false);
            only = side;
            count++;
        }
        if (count != 2 || only == null) return state.setValue(SPAN, false);
        if (!tube(level, pos, only, planned, change, neighbor)
                || !tube(level, pos, only.getOpposite(), planned, change, neighbor))
            return state.setValue(SPAN, false);
        return state.setValue(SPAN, true);
    }

    private static boolean tube(Level level, BlockPos pos, Direction side, Set<BlockPos> planned,
                                 @Nullable Direction change, @Nullable BlockState neighbor) {
        if (side == change) return neighbor != null && neighbor.getBlock() instanceof FluidPipeBlock;
        var other = pos.relative(side);
        if (planned.contains(other)) return true;
        var next = PowerCableBlock.loaded(level, other);
        return next != null && next.getBlock() instanceof FluidPipeBlock;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(context.getLevel(), context.getClickedPos(), defaultBlockState(), Set.of());
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        if (!(level instanceof Level world)) return state;
        var updated = state.setValue(PROPERTY_BY_DIRECTION.get(side), state.getValue(JOINT).passes(side)
                && inlet(world, other, neighbor, side.getOpposite()));
        PipeFitting.revisit(world, pos, state, side, ticks);
        return finishSpan(world, pos, updated, Set.of(), side, neighbor);
    }
    public static void refreshMachinePorts(ServerLevel level, BlockPos pos, BlockState machine) {
        level.invalidateCapabilities(pos);
        if (machine.getBlock() instanceof SurgeTankBlock) {
            var tank = ProcessBuffer.get(level, pos, false);
            if (tank != null) tank.updateDischarge(level, true);
        }
        for (var side : SIDES) {
            var other = pos.relative(side);
            BlockState state = PowerCableBlock.loaded(level, other);
            if (state == null) continue;
            BlockState updated;
            if (state.getBlock() instanceof FluidPipeBlock) updated = connections(level, other, state, Set.of());
            else if (state.getBlock() instanceof PenstockBlock) updated = PenstockBlock.connect(level, other, state);
            else if (state.getBlock() instanceof SaddlePipeBlock) updated = SaddlePipeBlock.connect(level, other, state);
            else continue;
            if (updated != state) {
                level.setBlock(other, updated, Block.UPDATE_CLIENTS);
                level.invalidateCapabilities(other);
            }
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return transform(state, mirror::mirror);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> transform) {
        var result = state.setValue(JOINT, state.getValue(JOINT).turn(transform));
        for (var side : Direction.Plane.HORIZONTAL) {
            var target = PROPERTY_BY_DIRECTION.get(transform.apply(side));
            result = result.setValue(target, state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        }
        return result;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        boolean wrench = stack.getItem() instanceof PowerProbeItem && player.isSecondaryUseActive();
        if (!wrench && !ProcessBuffer.bucket(stack) && !stack.is(Items.LAVA_BUCKET)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !ItemStack.matches(stack, actor.getItemInHand(hand)) || level.getBlockState(pos) != state)
            return InteractionResult.FAIL;
        if (wrench) {
            Joint joint = state.getValue(JOINT).change(hit.getDirection());
            var updated = connections(level, pos, state.setValue(JOINT, joint), Set.of());
            if (server.setBlockAndUpdate(pos, updated)) {
                server.invalidateCapabilities(pos);
                actor.sendOverlayMessage(Component.translatable("status.veilmatics.joint." + joint.getSerializedName()));
            }
        } else if (stack.getComponentsPatch().isEmpty() && Transaction.getLifecycle() == Transaction.Lifecycle.NONE) {
            var handler = new PipeTap(server, pos.immutable(), null);
            boolean moved = FluidUtil.interactWithFluidHandler(actor, hand, pos, handler, null);
            actor.sendOverlayMessage(moved ? readStatus(server, pos, state)
                    : Component.translatable("status.veilmatics.line." + (stack.is(Items.LAVA_BUCKET) ? "core"
                    : stack.is(Items.BUCKET) ? "draw" : "fill")));
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server && MachinePorts.permitted(actor, server, pos))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        return GlassPulse.handle(level, pos, type, data);
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var line = FluidLine.fromPipe(level, pos);
        if (line.exhausted()) return Component.translatable("status.veilmatics.line.limit", FluidLine.MAX_PIPES);
        if (line.capacity() == 0) return Component.translatable("status.veilmatics.line.empty");
        return Component.translatable("status.veilmatics.line." + (line.hot() ? "lava" : "water"),
                line.length(), line.machines(), EngineeringUnits.volume(line.capacity() - line.room()),
                EngineeringUnits.volume(line.capacity()));
    }
}
