package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A dry vertical radiator. Useful against a wall where fin packs can't vent
/// through both sides. No block entity, no new heat, no per-tick world sweep.
public final class DraftStackBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final String KEY = "status.veilmatics.draft_stack.";
    private static final Direction[] AIR = {Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST};
    private static final int LIMIT = 8;
    public static final BooleanProperty ROOT = BooleanProperty.create("root");
    public static final BooleanProperty TOP = BooleanProperty.create("top");
    public static final BooleanProperty DRAFT = BooleanProperty.create("draft");
    private static final VoxelShape SHAFT = Shapes.or(box(3,0,5,13,16,11),box(5,0,3,11,16,13));
    private static final VoxelShape BELLOWS = Shapes.or(SHAFT,box(2,0,4,14,4,12),box(4,0,2,12,4,14));
    private static final VoxelShape LIP = Shapes.or(box(2.5,14,4,13.5,16,12),box(4,14,2.5,12,16,13.5));

    public DraftStackBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ROOT,false).setValue(TOP,true).setValue(DRAFT,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(ROOT,TOP,DRAFT);
    }

    private static boolean tube(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof DraftStackBlock;
    }

    private static boolean seat(@Nullable BlockState state) {
        if (state == null) return false;
        if (ExhaustBank.body(state)) return ReturnCasingBlock.open(state,Direction.UP);
        return state.getBlock() instanceof DraughtDuctBlock && state.getValue(DraughtDuctBlock.OUT)==Direction.UP;
    }

    /// A fitted duct has one inlet and one outlet. Walk both signatures
    /// faithfully, never branch through an adjacent hood or use steam pipes.
    static Column through(ExhaustBank.Site site, BlockPos start, Direction travel) {
        var at = start;
        for (int n=0; n<=DraughtDuctBlock.REACH; n++) {
            var turn = site.read(at);
            if (turn == null || !site.active(at))
                return new Column(null,at,0,0,Issue.UNLOADED);
            if (tube(turn) && travel == Direction.UP) return survey(site,at);
            if (n == DraughtDuctBlock.REACH || !(turn.getBlock() instanceof DraughtDuctBlock)
                    || turn.getValue(DraughtDuctBlock.IN) != travel.getOpposite())
                return new Column(null,at,0,0,Issue.DETACHED);
            travel = turn.getValue(DraughtDuctBlock.OUT);
            at = at.relative(travel);
        }
        return new Column(null,at,0,0,Issue.DETACHED);
    }

    private static Issue mounted(ExhaustBank.Site site, BlockPos base) {
        var at = base.below();
        var outlet = Direction.UP;
        for (int steps=0; steps<=DraughtDuctBlock.REACH; steps++) {
            var part = site.read(at);
            if (part == null || !site.active(at)) return Issue.UNLOADED;
            if (ExhaustBank.body(part))
                return ReturnCasingBlock.open(part,outlet) ? Issue.CLEAR : Issue.DETACHED;
            if (steps == DraughtDuctBlock.REACH || !(part.getBlock() instanceof DraughtDuctBlock)
                    || part.getValue(DraughtDuctBlock.OUT) != outlet) return Issue.DETACHED;
            var from = part.getValue(DraughtDuctBlock.IN);
            at = at.relative(from);
            outlet = from.getOpposite();
        }
        return Issue.DETACHED;
    }

    static BlockState fitted(BlockState state, BlockPos pos, Function<BlockPos,@Nullable BlockState> read) {
        return state.setValue(ROOT,seat(read.apply(pos.below()))).setValue(TOP,!tube(read.apply(pos.above())));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return fitted(defaultBlockState(),context.getClickedPos(),context.getLevel()::getBlockState);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side == Direction.DOWN) return state.setValue(ROOT,seat(neighbor));
        if (side != Direction.UP) return state;
        return state.setValue(TOP,!tube(neighbor)).setValue(DRAFT,state.getValue(DRAFT) && neighbor.isAir());
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var shaft = state.getValue(ROOT) ? BELLOWS : SHAFT;
        return state.getValue(TOP) ? Shapes.or(shaft,LIP) : shaft;
    }

    enum Issue { CLEAR, DETACHED, INTAKE, OUTLET, UNLOADED, LIMIT }

    record Column(@Nullable BlockPos base, BlockPos top, int sections, int vents, Issue issue) {}

    static Column survey(ExhaustBank.Site site, BlockPos base) {
        if (!tube(site.read(base)) || !seat(site.read(base.below())))
            return new Column(null,base,0,0,Issue.DETACHED);
        BlockPos part = base;
        int height = 1;
        for (; height <= LIMIT; ++height) {
            var above = site.read(part.above());
            if (above == null || !site.active(part))
                return new Column(base,part,height,0,Issue.UNLOADED);
            if (!tube(above)) {
                if (!above.isAir()) return new Column(base,part,height,0,Issue.OUTLET);
                for (var face : AIR)
                    if (site.air(base.relative(face)))
                        return new Column(base,part,height,(height+1)/2,Issue.CLEAR);
                return new Column(base,part,height,0,Issue.INTAKE);
            }
            part = part.above();
        }
        return new Column(base,part,LIMIT+1,0,Issue.LIMIT);
    }

    static void pulse(ServerLevel level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level,pos);
        if (!tube(state) || state.getValue(DRAFT)) return;
        if (level.setBlock(pos,state.setValue(DRAFT,true),UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                && !level.getBlockTicks().hasScheduledTick(pos,state.getBlock()))
            level.scheduleTick(pos,state.getBlock(),60);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(DRAFT)) level.setBlock(pos,state.setValue(DRAFT,false),UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(TOP) || !state.getValue(DRAFT) || random.nextInt(5)!=0 || !level.isEmptyBlock(pos.above())) return;
        level.addParticle(ParticleTypes.CLOUD,pos.getX()+.4+.2*random.nextFloat(),pos.getY()+1.01,
                pos.getZ()+.4+.2*random.nextFloat(),0,.035,0);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server)
            actor.sendOverlayMessage(readStatus(server,pos,state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = pos;
        for (int i = 0; i < LIMIT && tube(PowerCableBlock.loaded(level,base.below())); i++) base = base.below();
        if (tube(PowerCableBlock.loaded(level,base.below()))) return Component.translatable(KEY+"limit",LIMIT);
        ExhaustBank.Site site = p -> PowerCableBlock.loaded(level,p);
        var ready = mounted(site,base);
        if (ready != Issue.CLEAR)
            return Component.translatable(KEY+ready.name().toLowerCase(java.util.Locale.ROOT));
        var column = survey(site,base);
        return switch (column.issue) {
            case CLEAR -> Component.translatable(KEY+"clear",column.sections,column.vents,
                    EngineeringUnits.power(ExhaustTurbineBlock.outputW(column.vents,column.vents)));
            case LIMIT -> Component.translatable(KEY+"limit",LIMIT);
            default -> Component.translatable(KEY+column.issue.name().toLowerCase(java.util.Locale.ROOT));
        };
    }
}
