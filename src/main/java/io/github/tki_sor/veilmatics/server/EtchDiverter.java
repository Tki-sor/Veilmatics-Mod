package io.github.tki_sor.veilmatics.server;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A straight-through physical chute with one orthogonal switched limb.
/// Ordinary bent conveyors may join any of its three faces.
public final class EtchDiverter extends EtchingPart implements EntityBlock {
    public enum Fork implements StringRepresentable {
        DOWN_NORTH, DOWN_SOUTH, DOWN_WEST, DOWN_EAST,
        UP_NORTH, UP_SOUTH, UP_WEST, UP_EAST,
        NORTH_DOWN, NORTH_UP, NORTH_WEST, NORTH_EAST,
        SOUTH_DOWN, SOUTH_UP, SOUTH_WEST, SOUTH_EAST,
        WEST_DOWN, WEST_UP, WEST_NORTH, WEST_SOUTH,
        EAST_DOWN, EAST_UP, EAST_NORTH, EAST_SOUTH;
        private static final Fork[][] FACING = new Fork[6][6];
        static {for(var f:values())FACING[f.main.ordinal()][f.branch.ordinal()]=f;}
        final Direction main,branch;
        Fork(){
            var axes=name().split("_",2);
            main=Direction.valueOf(axes[0]);branch=Direction.valueOf(axes[1]);
        }
        public static Fork of(Direction main,Direction branch){
            var hint=FACING[main.ordinal()][branch.ordinal()];
            if(hint==null)throw new IllegalArgumentException("Etching fork outputs must turn at right angles");
            return hint;
        }
        Direction input(){return main.getOpposite();}
        @Override public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
    }
    static final String ROLE="internal_diverter";
    public static final EnumProperty<Fork> FORK=EnumProperty.create("fork",Fork.class);
    public static final BooleanProperty DIVERTED=BooleanProperty.create("diverted");
    private static final java.util.Map<Fork,VoxelShape> SHELLS=shells();
    private static java.util.Map<Fork,VoxelShape> shells(){
        var shapes=new java.util.EnumMap<Fork,VoxelShape>(Fork.class);
        for(var fork:Fork.values())shapes.put(fork,Shapes.or(EtchLinkBlock.CASE,EtchLinkBlock.MOUTHS.get(fork.input()),
                EtchLinkBlock.MOUTHS.get(fork.main),EtchLinkBlock.MOUTHS.get(fork.branch)));
        return shapes;
    }
    public EtchDiverter(Properties p){
        super(p,ROLE,false);
        registerDefaultState(defaultBlockState().setValue(FORK,Fork.NORTH_UP)
                .setValue(DIVERTED,false).setValue(EtchLinkBlock.LOADED,false));
    }
    @Override public EtchLinkStore newBlockEntity(BlockPos p,BlockState s){return new EtchLinkStore(p,s);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(FORK,DIVERTED,EtchLinkBlock.LOADED);
    }
    private static Fork aim(Direction main,Direction preferred){
        return Fork.of(main,preferred.getAxis()!=main.getAxis()?preferred:
                main.getAxis().isVertical()?Direction.NORTH:Direction.UP);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        return defaultBlockState().setValue(FORK,aim(c.getClickedFace(),c.getHorizontalDirection()))
                .setValue(DIVERTED,c.getLevel().hasNeighborSignal(c.getClickedPos()));
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){
        var f=s.getValue(FORK);
        return super.rotate(s,r).setValue(FORK,Fork.of(r.rotate(f.main),r.rotate(f.branch)));
    }
    @Override protected BlockState mirror(BlockState s,Mirror r){
        var f=s.getValue(FORK);
        return super.mirror(s,r).setValue(FORK,Fork.of(r.mirror(f.main),r.mirror(f.branch)));
    }
    private static BlockState passive(BlockState s){return s.setValue(DIVERTED,false).setValue(EtchLinkBlock.LOADED,false);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(passive(a),passive(b));}
    @Override protected BlockState planState(BlockState s){return passive(super.planState(s));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){
        return SHELLS.get(s.getValue(FORK));
    }
    @Override protected LayoutPort layoutPort(BlockState s){
        return new LayoutPort(s.getValue(FORK).main,Component.translatable(STATUS+"fork_main"));
    }
    static boolean selected(ServerLevel l,BlockPos p){
        return SignalLanes.held(l,p);
    }
    static void show(ServerLevel l,BlockPos p,boolean switched){
        var s=PowerCableBlock.loaded(l,p);
        if(s!=null&&s.getBlock() instanceof EtchDiverter&&s.getValue(DIVERTED)!=switched)
            l.setBlock(p,s.setValue(DIVERTED,switched),UPDATE_CLIENTS);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player player,BlockHitResult hit){
        if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
        if(!(level instanceof ServerLevel l)||!(player instanceof ServerPlayer actor))return InteractionResult.SUCCESS;
        if(!MachinePorts.permitted(actor,l,p)||!PortReadout.allowedSight(actor,p))return InteractionResult.FAIL;
        var f=s.getValue(FORK);var face=hit.getDirection();var next=f;
        if(actor.isSecondaryUseActive())next=aim(face,f.branch);
        else if(face.getAxis()!=f.main.getAxis())next=Fork.of(f.main,face);
        var after=s.setValue(FORK,next);
        if(after!=s&&!l.setBlock(p,after,UPDATE_ALL))return InteractionResult.FAIL;
        actor.sendOverlayMessage(readStatus(l,p,after));
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var f=s.getValue(FORK);
        return Component.translatable(STATUS+"fork_setting",PrismMirrorBlock.side(f.input()),
                PrismMirrorBlock.side(f.main),PrismMirrorBlock.side(f.branch),
                PrismMirrorBlock.side(selected(l,p)?f.branch:f.main)).append(" · ").append(super.readStatus(l,p,s));
    }
}
