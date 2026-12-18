package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class EtchLinkBlock extends EtchingPart.Port implements EntityBlock {
    static final String ROLE="internal_transfer";
    public static final EnumProperty<Direction> INPUT=EnumProperty.create("input",Direction.class);
    public static final BooleanProperty LOADED=BooleanProperty.create("loaded");
    static final VoxelShape CASE=Shapes.or(box(4,4.5,4,12,6,12),box(4,6,4,5.4,10,12),box(10.6,6,4,12,10,12));
    static final Map<Direction,VoxelShape> MOUTHS=Shapes.rotateAll(Shapes.or(box(5,4.5,0,11,6,4),
            box(4.7,6,0,6,10,4),box(10,6,0,11.3,10,4)));
    private static final VoxelShape[][] SHELLS=shells();
    private static VoxelShape[][] shells(){
        var result=new VoxelShape[6][6];
        for(var in:Direction.values())for(var out:Direction.values())
            result[in.ordinal()][out.ordinal()]=Shapes.or(CASE,MOUTHS.get(in),MOUTHS.get(out));
        return result;
    }
    static Direction input(BlockState s){
        if(s.getBlock() instanceof EtchLinkBlock)return s.getValue(INPUT);
        if(s.getBlock() instanceof EtchDiverter)return s.getValue(EtchDiverter.FORK).input();
        return null;
    }
    public EtchLinkBlock(Properties p){
        super(p,ROLE);
        registerDefaultState(defaultBlockState().setValue(INPUT,Direction.SOUTH).setValue(LOADED,false));
    }
    @Override public EtchLinkStore newBlockEntity(BlockPos pos,BlockState state){return new EtchLinkStore(pos,state);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(INPUT,LOADED);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        return super.getStateForPlacement(c).setValue(INPUT,c.getClickedFace().getOpposite());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(INPUT,r.rotate(s.getValue(INPUT)));}
    @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(INPUT,r.mirror(s.getValue(INPUT)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LOADED,false),b.setValue(LOADED,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LOADED,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){
        return SHELLS[s.getValue(INPUT).ordinal()][s.getValue(FACING).ordinal()];
    }
    @Override protected LayoutPort layoutPort(BlockState s){
        return new LayoutPort(s.getValue(FACING),Component.translatable(STATUS+"link_out"));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player player,BlockHitResult hit){
        if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
        if(!(level instanceof ServerLevel l)||!(player instanceof ServerPlayer actor))return InteractionResult.SUCCESS;
        if(!MachinePorts.permitted(actor,l,p)||!PortReadout.allowedSight(actor,p))return InteractionResult.FAIL;
        var from=s.getValue(INPUT);var to=s.getValue(FACING);var face=hit.getDirection();
        if(player.isSecondaryUseActive()){
            if(face==to)to=from;
            from=face;
        }else{
            if(face==from)from=to;
            to=face;
        }
        var after=s.setValue(INPUT,from).setValue(FACING,to);
        if(after!=s&&!l.setBlock(p,after,UPDATE_ALL))return InteractionResult.FAIL;
        actor.sendOverlayMessage(readStatus(l,p,after));
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        return Component.translatable(STATUS+"link_setting",PrismMirrorBlock.side(s.getValue(INPUT)),
                PrismMirrorBlock.side(s.getValue(FACING))).append(" · ").append(super.readStatus(l,p,s));
    }
}
