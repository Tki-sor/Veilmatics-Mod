package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The real frame-mounted crank and linkage seat. A loose optional link
/// retains its authored part model even in an adjacent formed legacy tower.
public final class PortalPressLink extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty FITTED=BooleanProperty.create("fitted");
    static final BooleanProperty LOCAL_CRANK=BooleanProperty.create("local_crank");
    static final BooleanProperty ART_CAST=BooleanProperty.create("art_cast");
    private static final java.util.Map<Direction,VoxelShape> BODY=Shapes.rotateHorizontal(Shapes.or(
        box(0,2.8,1.2,16,14.25,4.6),box(0,2.8,11.4,16,14.25,14.8),
        box(5.1,3.2,4.6,10.9,9.25,11.4)));
    public PortalPressLink(Properties p){
        super(p,PressHallPlan.FAMILY,PortalPressPlan.CROWN_LINK,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(FITTED,false).setValue(LOCAL_CRANK,false).setValue(ART_CAST,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        super.createBlockStateDefinition(builder);builder.add(FACING,FITTED,LOCAL_CRANK,ART_CAST);
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
        var raw=super.getStateForPlacement(c);
        return raw==null?null:raw.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState st,Rotation r){
        return super.rotate(st,r).setValue(FACING,r.rotate(st.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState st,Mirror m){
        return super.mirror(st,m).setValue(FACING,m.mirror(st.getValue(FACING)));
    }
    @Override protected boolean shapeChanged(BlockState a,BlockState b){
        return super.shapeChanged(planState(a),planState(b));
    }
    @Override protected BlockState planState(BlockState st){return super.planState(fitted(st,false,false,false));}
    @Override public BlockState formSurface(BlockState st,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
        return st.getValue(FORMED)?st:fitted(st,false,false,false);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos pos,BlockState state){
        var body=VoxelPlant.read(level,pos);
        PortalPressRun run=null;
        if((body.formed()||body.phase()==VoxelPlant.Phase.INCOMPLETE)&&body.core()!=null
                &&TransportBlockEntity.present(level,body.core()) instanceof PressHallCabinet cabinet){
            run=cabinet.portal(pos);
            if(run!=null&&run.working()&&(state.getValue(FITTED)||run.repairReadout(level)!=null))
                return run.readout(level);
            if(!state.getValue(FITTED))run=null;
        }
        if(PortalPressPlan.canDiagnose(body)){
            var fault=PortalPressPlan.read(body).issueFor(pos);
            if(fault!=null)return fault.message();
        }
        return run!=null?run.readout(level):body.message();
    }
    @Override protected VoxelShape getShape(BlockState st,BlockGetter l,BlockPos p,CollisionContext c){
        var front=st.getValue(FACING);
        if(!st.getValue(FORMED)||!st.getValue(FITTED))return BODY.get(front);
        return st.getValue(ART_CAST)?PortalPressSkin.art(PortalPressSkin.ArtCell.FRONT_HEAD,front,st.getValue(LOCAL_CRANK)):
            PortalPressSkin.link(front,st.getValue(LOCAL_CRANK));
    }
    static BlockState fitted(BlockState state,boolean active,boolean crank,boolean art){
        return state.setValue(FITTED,active).setValue(LOCAL_CRANK,crank).setValue(ART_CAST,art);
    }
    static void skin(ServerLevel l,VoxelPlant.Snapshot body,PortalPressPlan plan){
        PressHallPart.skinPortal(l,body,plan);
        var active=new java.util.HashSet<BlockPos>();
        var cranked=new java.util.HashSet<BlockPos>();
        var art=new java.util.HashSet<BlockPos>();
        for(var bridge:plan.bridges()){
            active.add(bridge.link());
            if(PortalPressArtSample.isArtLine(bridge))art.add(bridge.link());
            if(bridge.stations().stream().anyMatch(b->b.ram().above().equals(bridge.link())))cranked.add(bridge.link());
        }
        for(var fitting:body.parts().values())if(fitting.state().getBlock() instanceof PortalPressLink){
            var pos=fitting.pos();var previous=PowerCableBlock.loaded(l,pos);
            if(previous==null||!(previous.getBlock() instanceof PortalPressLink))continue;
            var next=fitted(previous,active.contains(pos),cranked.contains(pos),art.contains(pos));
            if(previous!=next)l.setBlock(pos,next,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
    }
}
