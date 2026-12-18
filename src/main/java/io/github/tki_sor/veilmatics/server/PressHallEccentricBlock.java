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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// An optional actual shaft socket lives beside its own cylinder, not at a
/// magic position on the cabinet. The nose joins only that ram's crankcase.
public final class PressHallEccentricBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape[] BODY={
        Shapes.or(box(4,2,4,12,14,14),box(6,6,0,10,10,4)),
        Shapes.or(box(2,2,4,12,14,12),box(12,6,6,16,10,10)),
        Shapes.or(box(4,2,2,12,14,12),box(6,6,12,10,10,16)),
        Shapes.or(box(4,2,4,14,14,12),box(0,6,6,4,10,10))
    };
    public PressHallEccentricBlock(Properties p){
        super(p,PressHallPlan.FAMILY,PressHallPlan.ECCENTRIC,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
        var state=super.getStateForPlacement(c);return state==null?null:state.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState st,Rotation r){return super.rotate(st,r).setValue(FACING,r.rotate(st.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState st,Mirror m){return super.mirror(st,m).setValue(FACING,m.mirror(st.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return BODY[switch(s.getValue(FACING)){case NORTH->0;case EAST->1;case SOUTH->2;default->3;}];
    }
    @Override protected @Nullable LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
        return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.press_hall.shaft"));
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var snap=VoxelPlant.read(l,p);
        if(snap.formed()){
            var face=st.getValue(FACING);
            var key="status.veilmatics.portal_press.";
            for(var bridge:PortalPressPlan.read(snap).bridges()){
                if(bridge.drives().stream().noneMatch(d->d.port().equals(p)&&d.shaftFace()==face))continue;
                var shaft=new PressCrossbarDrive.Shaft(p,face);
                boolean linked=PressCrossbarDrive.coupled(l,shaft,null);
                var core=snap.core();
                var run=core!=null&&TransportBlockEntity.present(l,core) instanceof PressHallCabinet cabinet
                        ?cabinet.portal(bridge.link()):null;
                if(run==null)return Component.translatable(key+(linked?"shaft_fitted":"shaft_unlinked"));
                if(!run.usesShaft(p,face))return Component.translatable(key+"shaft_spare");
                return Component.translatable(key+(linked?"shaft_running_status":"shaft_open_status"),run.readout(l));
            }
            for(var bay:PressHallPlan.read(snap).bays())
                if(bay.drive()!=null&&bay.drive().port().equals(p))
                    return Component.translatable("status.veilmatics.press_hall.shaft_linked");
        }
        return Component.translatable("status.veilmatics.press_hall.shaft_align");
    }
}
