package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Locale;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 山脊单口电源。只有实际供电才安排一次冷却，不积攒空闲时间。
public class RidgeTurbineBlock extends VoxelPlantBlock implements PowerProbeItem.LocalReadout, EnergyBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private final boolean broad;
    private static final String STATUS = "status.veilmatics.ridge_turbine.";
    private static final int HEAD_HEIGHT = 28;
    private static final int RIDGE_HEIGHT = 24;

    /// The fixed nacelle and folded blades fit inside a single block. Unpaid
    /// airspace around a moving tip remains unoccupied and replaceable.
    private static final java.util.Map<Direction, VoxelShape> BODY = Shapes.rotateHorizontal(Shapes.or(
            box(4, 0, 4, 12, 3, 12), box(5, 3, 5, 11, 7, 11),
            box(3, 5, 2, 13, 12, 10), box(6, 6, 0, 10, 10, 2),
            box(.5, .5, 11, 15.5, 15.5, 15), box(6, 6, 10, 10, 10, 16)));

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY.get(state.getValue(FACING));
    }

    @Override public RidgeDrive newBlockEntity(BlockPos pos, BlockState state) {
        return new RidgeDrive(pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean movedByPiston) {
        super.neighborChanged(state,level,pos,block,orientation,movedByPiston);
        if (level instanceof ServerLevel server) RidgeDrive.checkBrake(server, pos, state);
    }

    public RidgeTurbineBlock(BlockBehaviour.Properties properties) {
        this(properties, false);
    }

    public RidgeTurbineBlock(BlockBehaviour.Properties properties, boolean broad) {
        this(properties,broad,broad?"foldwing":"rotor");
    }

    protected RidgeTurbineBlock(Properties properties,boolean broad,String role){
        super(properties,"wind",role,false);
        this.broad = broad;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, outletDirection(context));
    }

    private static Direction outletDirection(UseOnContext context) {
        return context.getHorizontalDirection().getOpposite();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return super.rotate(state,rotation).setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return super.mirror(state,mirror).setValue(FACING,mirror.mirror(state.getValue(FACING)));
    }

    public static boolean wide(BlockState state) {
        return state.getBlock() instanceof RidgeTurbineBlock fan && fan.broad;
    }

    static boolean canDraw(ServerLevel level, BlockPos pos, Direction output) {
        return supply(level, pos, output, false);
    }

    static boolean draw(ServerLevel level, BlockPos pos, Direction output) {
        return supply(level, pos, output, true);
    }

    private static boolean supply(ServerLevel level, BlockPos pos, Direction output, boolean commit) {
        if (!PowerCableBlock.activePosition(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof RidgeTurbineBlock) || MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return false;
        if (phase(level, pos, state) != Phase.READY) return false;
        if (commit) {
            int watts=installedWatts(level,pos,state);
            int delay=state.getBlock() instanceof SailBearingBlock ? Math.ceilDiv(Electrical.STORAGE_STEP_J*20,Math.max(1,watts)) : Electrical.windCycleTicks(level.isRaining(),wide(state));
            level.scheduleTick(pos,state.getBlock(),delay);
            RidgeDrive.delivered(level, pos, true);
        }
        return true;
    }

    /// The shaft and head stay in the central column. A deployed rotor
    /// projects six panels into the empty columns on either side. Check the
    /// real casing axis, never the rewired output terminal. This inexpensive
    /// subset is also used to close the blades as soon as a new wall arrives.
    public static boolean airGap(Level level, BlockPos pos, Direction front) {
        if (!level.isAreaLoaded(pos, 1) || !level.isEmptyBlock(pos.above())) return false;
        Direction right = front.getClockWise();
        var cell = new BlockPos.MutableBlockPos();
        for (int i = -1; i <= 1; i += 2) {
            for (int y = -1; y <= 1; y++) {
                cell.setWithOffset(pos, right.getStepX() * i, y, right.getStepZ() * i);
                if (!level.isEmptyBlock(cell)) return false;
            }
        }
        return true;
    }

    /// Two foldwings may share an air block without touching when their
    /// rotors occupy opposite ends of that block. Parallel heads collide
    /// only in the same plane; right-angle heads can meet at a back corner.
    public static boolean overlap(Level level, BlockPos pos, Direction front) {
        if (!level.isAreaLoaded(pos, 2)) return true;
        var cell = new BlockPos.MutableBlockPos();
        Direction right = front.getClockWise();
        for (int i = -1; i <= 1; i += 2) {
            int x = right.getStepX() * i, z = right.getStepZ() * i;
            for (int y = -2; y <= 2; y++) {
                if (Math.abs(y) <= 1 && rotorAt(level, cell.setWithOffset(pos, 2*x, y, 2*z), front)) return true;
                cell.setWithOffset(pos, x - front.getStepX(), y, z - front.getStepZ());
                if (rotorAt(level, cell, i == 1 ? right : right.getOpposite())) return true;
            }
        }
        return false;
    }

    private static boolean rotorAt(Level level, BlockPos pos, Direction axis) {
        BlockState block = level.getBlockState(pos);
        return wide(block) && block.getValue(FACING) == axis;
    }

    private static Phase clearance(ServerLevel level, BlockPos pos, Direction front) {
        if (!airGap(level, pos, front)) return Phase.BLOCKED_SWEEP;
        return overlap(level, pos, front) ? Phase.SHARED_SWEEP : Phase.READY;
    }

    enum Phase { WORLD, UNLOADED, PAUSED, HEIGHT, RIDGE, TOWER, SKY, CLEARANCE, COOLING,
        BLOCKED_SWEEP, SHARED_SWEEP, NO_SAILS, UNBALANCED, SPAN_LIMIT, READY }

    static Phase phase(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockTicks().hasScheduledTick(pos, state.getBlock())) return Phase.COOLING;
        if (!level.isAreaLoaded(pos, 2)) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.PAUSED;
        if(state.getBlock() instanceof SailBearingBlock)return SailBearingBlock.check(level,pos,state);
        Direction heading = state.getValue(FACING);
        Phase base = site(level, pos, MachinePorts.resolved(level, pos, Role.POWER_OUT, heading));
        return base == Phase.READY && wide(state) ? clearance(level, pos, heading) : base;
    }

    /// 在两根实轴上预看拟建机头，不检查尚不存在的电源或线路。
    static Component siteHint(ServerLevel level, UseOnContext context) {
        BlockPos head = context.getClickedPos().above();
        if (!PowerCableBlock.activePosition(level, head) || !level.isAreaLoaded(head, 2))
            return message(level, Phase.UNLOADED);
        if (!level.isEmptyBlock(head)) return Component.translatable(STATUS + "occupied", head.getY());
        Direction front = outletDirection(context);
        Phase result = site(level, head, front);
        if (result == Phase.READY && context.getPlayer() != null
                && context.getPlayer().getOffhandItem().is(ContentRegistry.FOLDWING_TURBINE_ITEM.get())) {
            result = clearance(level, head, front);
        }
        if (result != Phase.READY) return message(level, result);
        Component direction = Component.translatable("hud.veilmatics." + front.getSerializedName());
        return Component.translatable(STATUS + "site", direction, head.getY());
    }

    static boolean highEnough(ServerLevel level, BlockPos pos) {
        return pos.getY() >= level.getSeaLevel() + HEAD_HEIGHT;
    }

    private static Phase site(ServerLevel level, BlockPos pos, Direction front) {
        if (level.dimension() != Level.OVERWORLD) return Phase.WORLD;
        if (!highEnough(level, pos)) return Phase.HEIGHT;
        if (!tower(level, pos)) return Phase.TOWER;
        if (!exposed(level, pos)) return Phase.SKY;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side == front) continue;
            BlockPos clearance = pos.relative(side);
            if (!PowerCableBlock.activePosition(level, clearance)) return Phase.UNLOADED;
            if (!level.isEmptyBlock(clearance)) return Phase.CLEARANCE;
        }
        return ridge(level, pos) ? Phase.READY : Phase.RIDGE;
    }

    private static boolean tower(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos.below()).is(ContentRegistry.SHAFT.get())) return WindFarm.seated(level,pos);
        BlockPos foot = pos.below(3);
        if (!level.isInWorldBounds(foot)) return false;
        for (int depth = 1; depth <= 2; depth++) {
            BlockState pole = level.getBlockState(pos.below(depth));
            if (!pole.is(ContentRegistry.SHAFT.get())
                    || pole.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) return false;
        }
        BlockState base = level.getBlockState(foot);
        return !base.is(ContentRegistry.SHAFT.get()) && base.isFaceSturdy(level, foot, Direction.UP);
    }

    private static boolean exposed(ServerLevel level, BlockPos pos) {
        BlockPos above = pos.above();
        return level.isInWorldBounds(above) && level.isEmptyBlock(above) && SkyExposure.above(level, pos);
    }

    static int installedWatts(ServerLevel l,BlockPos p,BlockState s) {
        if(s.getBlock() instanceof SailBearingBlock)return l.getBlockEntity(p) instanceof RidgeDrive b?b.profile().watts(l.isRaining()):0;
        return Electrical.windWatts(l.isRaining(),wide(s));
    }
    static int stepJ(ServerLevel l,BlockPos p,BlockState s,long now){
        if(s.getBlock() instanceof SailBearingBlock){
            int w=installedWatts(l,p,s);
            return w/2+((w&1)!=0&&(now/10&1)!=0?1:0);
        }
        return Electrical.windStepJ(now,l.isRaining(),wide(s));
    }
    static boolean ridge(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getGenerator() instanceof IndustrialGenerator) {
            return IndustrialGenerator.surface(level.getSeed(), pos.getX(), pos.getZ())
                    >= level.getSeaLevel() + RIDGE_HEIGHT;
        }
        var biome = level.getBiome(pos);
        return biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(Biomes.WINDSWEPT_HILLS)
                || biome.is(Biomes.WINDSWEPT_GRAVELLY_HILLS) || biome.is(Biomes.WINDSWEPT_FOREST)
                || biome.is(Biomes.WINDSWEPT_SAVANNA);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state,level,pos,moved);
        MachinePorts.removed(level, pos);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer viewer && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Phase result = PowerCableBlock.activePosition(level, pos) ? phase(level, pos, state) : Phase.UNLOADED;
        if(result==Phase.UNBALANCED&&level.getBlockEntity(pos) instanceof RidgeDrive b){
            int x=b.profile().moment(true),y=b.profile().moment(false);
            var right=state.getValue(FACING).getClockWise();
            var face=Math.abs(y)>Math.abs(x)?(y>0?Direction.UP:Direction.DOWN):(x>0?right:right.getOpposite());
            var heavy=Component.translatable("hud.veilmatics."+face.getSerializedName());
            return Component.translatable(STATUS+"heavy",heavy);
        }
        return result == Phase.READY && (broad||this instanceof SailBearingBlock)
                ? Component.translatable(STATUS + "ready", EngineeringUnits.power(installedWatts(level,pos,state)))
                : message(level, result);
    }

    private static Component message(ServerLevel level, Phase phase) {
        String key = STATUS + phase.name().toLowerCase(Locale.ROOT);
        return switch (phase) {
            case HEIGHT -> Component.translatable(key, level.getSeaLevel() + HEAD_HEIGHT);
            case READY -> Component.translatable(key, EngineeringUnits.power(Electrical.windWatts(level.isRaining())));
            default -> Component.translatable(key);
        };
    }
}
