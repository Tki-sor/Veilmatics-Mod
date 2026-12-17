package io.github.tki_sor.veilmatics.server;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Sheet-metal exhaust has two physical collars. It neither stores steam nor borrows
/// water ports. A run only wakes when its outlet changes; loaded kilns verify the
/// short real route when reserving a batch, including when a neighbouring chunk sleeps.
public final class DraughtDuctBlock extends Block {
    public static final EnumProperty<Direction> IN = EnumProperty.create("intake",Direction.class);
    public static final EnumProperty<Direction> OUT = BlockStateProperties.FACING;
    static final int REACH = 24;
    private static final VoxelShape HUB = box(4.8,4.8,4.8,11.2,11.2,11.2);
    private static final VoxelShape[][] SHAPES = shapes();

    public DraughtDuctBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(IN,Direction.DOWN).setValue(OUT,Direction.UP));
    }

    private static VoxelShape[][] shapes() {
        var s=new VoxelShape[6][6]; var arms=Shapes.rotateAll(box(5,5,0,11,11,8));
        for (var from: Direction.values()) for (var to:Direction.values())
            s[from.ordinal()][to.ordinal()]=Shapes.or(HUB,arms.get(from),arms.get(to));
        return s;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> states) { states.add(IN,OUT); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) {
        return SHAPES[s.getValue(IN).ordinal()][s.getValue(OUT).ordinal()];
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        var guide=c.getClickedFace();
        return defaultBlockState().setValue(IN,guide.getOpposite()).setValue(OUT,guide);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r) {
        return s.setValue(IN,r.rotate(s.getValue(IN))).setValue(OUT,r.rotate(s.getValue(OUT)));
    }
    @Override protected BlockState mirror(BlockState s,Mirror m) {
        return s.setValue(IN,m.mirror(s.getValue(IN))).setValue(OUT,m.mirror(s.getValue(OUT)));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit) {
        var side=hit.getDirection();
        if (!MachineHints.handsEmpty(player) || side==s.getValue(IN) || side==s.getValue(OUT)) return InteractionResult.PASS;
        if (l instanceof ServerLevel server && player instanceof ServerPlayer human) {
            if (!MachinePorts.permitted(human,server,p)) return InteractionResult.FAIL;
            l.setBlockAndUpdate(p,s.setValue(OUT,side));
            server.scheduleTick(p,this,1);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess ticks,BlockPos p,
            Direction side,BlockPos near,BlockState other,RandomSource rnd) {
        if (l instanceof ServerLevel && side==s.getValue(OUT)) ticks.scheduleTick(p,this,1);
        return s;
    }
    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving) {
        super.onPlace(state,level,pos,old,moving);
        if (level instanceof ServerLevel) level.scheduleTick(pos,this,1);
    }

    /// Follow the one downstream leg instead of scanning neighbouring networks.
    /// A sawtooth path that loops or never reaches air cannot exhaust a batch.
    static boolean vents(BlockPos hood,Function<BlockPos,@Nullable BlockState> read) {
        var cursor=hood.mutable(); var next=Direction.UP;
        for (int steps=0;steps<=REACH;steps++) {
            var state=read.apply(cursor.move(next));
            if (state==null) return false;
            if (state.isAir()) return true;
            if (!(state.getBlock() instanceof DraughtDuctBlock) || state.getValue(IN)!=next.getOpposite()) return false;
            next=state.getValue(OUT);
        }
        return false;
    }
    static boolean vents(LevelReader world,BlockPos hood) {
        return vents(hood,p->world instanceof Level l ? PowerCableBlock.loaded(l,p) : null);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) {
        var cursor=p.mutable(); var side=s.getValue(IN);
        for (int steps=0;steps<REACH;steps++) {
            var st=PowerCableBlock.loaded(l,cursor.move(side));
            if (st==null) return;
            if (st.getBlock() instanceof CoolingHoodBlock && side==Direction.DOWN) {
                var fitted=st.setValue(CoolingHoodBlock.OPEN,vents(l,cursor));
                if (fitted!=st) l.setBlock(cursor,fitted,Block.UPDATE_CLIENTS);
                return;
            }
            if (!(st.getBlock() instanceof DraughtDuctBlock) || st.getValue(OUT)!=side.getOpposite()) return;
            side=st.getValue(IN);
        }
    }
}
