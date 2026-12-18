package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/// The datum locates an overhead bridge. Every paid spare girder is a real
/// part of its span, not a blueprint multiplier. Stock stands below the runway.
public class PortalMillBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    final boolean datum;
    private static final java.util.Map<Direction,VoxelShape> END=Shapes.rotateHorizontal(Shapes.or(box(1,0,1,5,13,15),box(1,12,2,15,16,14)));
    private static final java.util.Map<Direction,VoxelShape> ROOF=Shapes.rotateHorizontal(box(3,13,0,13,16,16));
    PortalMillBlock(Properties p,boolean datum){super(p,"precision",datum?"portal_datum":"portal_spar",false);this.datum=datum;registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    public static final class Datum extends PortalMillBlock implements ProcessBuffer.Host {
        public Datum(Properties p){super(p,true);}
        @Override public int tankCapacity(){return 0;}
    }
    public static final class Spar extends PortalMillBlock { public Spar(Properties p){super(p,false);} }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(FACING)!=b.getValue(FACING);}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return (datum?END:ROOF).get(s.getValue(FACING));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var view=VoxelPlant.read(l,p);if(!datum||!view.formed())return view.message();
        if(view.core()!=null)FormedBoring.installed(l,view.core(),view);
        var h=ProcessBuffer.get(l,p,false);var b=h==null?null:h.portal();
        var geometry=b==null||b.width()<2?FormedBoring.setupPortal(l,p,view):
               Component.translatable("status.veilmatics.portal_headstock.bays",b.width(),b.after()-b.before()+1,b.x(),b.z());
        var carrying=h==null?null:h.portalProduct();
        var report=carrying==null?geometry:geometry.copy().append("\n").append(FormedBoring.portalReadout(l,p,carrying,view));
        return FormedBoring.depthInfo(l,p,view,report);
    }
}
