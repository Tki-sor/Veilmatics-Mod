package io.github.tki_sor.veilmatics.server;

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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A driven lap in a continuous shaft, not an independent electric polisher. The
/// bed follows the actual incoming shaft; its outgoing collar can turn separately.
public final class OpticalSpindleBlock extends Block implements ProcessBuffer.Host {
    public static final EnumProperty<Direction> IN=EnumProperty.create("intake",Direction.class,Direction.Plane.HORIZONTAL);
    public static final EnumProperty<Direction> OUT=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty COUPLED=BooleanProperty.create("coupled");
    public static final int PAID=128;
    private static final VoxelShape BASE=Shapes.or(box(1,0,1,15,5,15),box(3,5,3,13,9.66,13));
    private static final java.util.Map<Direction,VoxelShape> NOSE=Shapes.rotateHorizontal(box(5,1.6,0,11,4.3,4));
    private static final java.util.Map<Direction,java.util.Map<Direction,VoxelShape>> JOINTS=shapeTable();
    private static java.util.Map<Direction,java.util.Map<Direction,VoxelShape>> shapeTable() {
        var map=new java.util.EnumMap<Direction,java.util.Map<Direction,VoxelShape>>(Direction.class);
        for (var in:Direction.Plane.HORIZONTAL) {
            var half=Shapes.or(BASE,NOSE.get(in));
            var row=new java.util.EnumMap<Direction,VoxelShape>(Direction.class);
            for (var out:Direction.Plane.HORIZONTAL) row.put(out,Shapes.or(half,NOSE.get(out)));
            map.put(in,row);
        }
        return map;
    }
    public OpticalSpindleBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(IN,Direction.SOUTH).setValue(OUT,Direction.NORTH).setValue(COUPLED,false));
    }
    @Override public int tankCapacity() { return 0; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(IN,OUT,COUPLED); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return JOINTS.get(s.getValue(IN)).get(s.getValue(OUT)); }
    static boolean takes(BlockState s,Direction travel) {
        return s!=null && s.getBlock() instanceof OpticalSpindleBlock && s.getValue(IN)==travel.getOpposite() && s.getValue(OUT)!=s.getValue(IN);
    }
    private BlockState outlet(Level l,BlockPos p,BlockState s,Direction out) {
        return s.setValue(OUT,out).setValue(COUPLED,takes(PowerCableBlock.loaded(l,p.relative(out)),out));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        var face=c.getClickedFace();
        var away=face.getAxis().isHorizontal()?face:c.getHorizontalDirection();
        return outlet(c.getLevel(),c.getClickedPos(),defaultBlockState().setValue(IN,away.getOpposite()),away);
    }
    @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess t,BlockPos p,Direction side,
            BlockPos n,BlockState near,RandomSource r) {
        return side==s.getValue(OUT)?s.setValue(COUPLED,takes(near,side)):s;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player pl,BlockHitResult h) {
        var face=h.getDirection();
        if (!MachineHints.handsEmpty(pl)) return InteractionResult.PASS;
        if (l instanceof ServerLevel server && pl instanceof ServerPlayer human) {
            if (!MachinePorts.permitted(human,server,p)) return InteractionResult.FAIL;
            if (!pl.isSecondaryUseActive()) MachinePortsMenu.open(human,p);
            else if (face.getAxis().isHorizontal() && face!=s.getValue(IN)) l.setBlockAndUpdate(p,outlet(l,p,s,face));
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected BlockState rotate(BlockState s,Rotation r) {
        return s.setValue(IN,r.rotate(s.getValue(IN))).setValue(OUT,r.rotate(s.getValue(OUT)));
    }
    @Override protected BlockState mirror(BlockState s,Mirror m) {
        return s.setValue(IN,m.mirror(s.getValue(IN))).setValue(OUT,m.mirror(s.getValue(OUT)));
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel l,BlockPos p,boolean moved) {
        MachinePorts.removed(l,p);
    }
}
