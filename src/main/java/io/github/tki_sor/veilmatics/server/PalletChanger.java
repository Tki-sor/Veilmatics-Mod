package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A magazine and an optional gravity return belong to one physical workholding bed.
/// Cutting heads, not a second recipe selector, decide which operation this bed runs.
public final class PalletChanger extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    static final String ROLE="pallet_changer";
    private static final java.util.Map<Direction,VoxelShape> ROLLERS=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,1,4,5,16),box(12,0,1,15,5,16),box(3,4,1,13,7,5),
        box(3,4,7,13,7,10),box(3,4,12,13,7,15)));
    public PalletChanger(Properties p){super(p,"precision",ROLE,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
        var s=super.getStateForPlacement(c);return s==null?null:s.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext h){return ROLLERS.get(s.getValue(FACING));}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),getName());}
    record Fit(BlockPos body,BlockPos bin,Direction outward){
        BlockPos returnPos(ServerLevel l){
            if(magazine(l,body.below())!=null)return body.below();
            for(var d:new Direction[]{outward.getClockWise(),outward.getCounterClockWise()}){
                var q=body.relative(d);if(!l.isLoaded(q))continue;var state=l.getBlockState(q);
                if(state.is(Blocks.HOPPER)&&state.getValue(HopperBlock.FACING)==d)return q;
            }
            return bin;
        }
    }
    static @Nullable Fit bin(VoxelPlant.Snapshot shape,BlockPos bed){
        for(var side:Direction.Plane.HORIZONTAL){
            var pos=bed.relative(side);var part=shape.parts().get(pos);
            if(part!=null && part.role().equals(ROLE) && part.state().getValue(FACING)==side && PortalTraverse.joint(shape,bed,side))
                return new Fit(pos,pos.relative(side),side);
        }
        return null;
    }
    static @Nullable Container magazine(ServerLevel l,BlockPos p){
        if(!l.isLoaded(p))return null;
        var s=l.getBlockState(p);var b=s.getBlock();
        if(!(b instanceof ChestBlock||b instanceof BarrelBlock||b instanceof HopperBlock||s.is(WORKS_CRATE.get())))return null;
        // The regular press deliberately talks only to stock chests. The
        // changer also exposes its open roller and gravity chute to real hoppers.
        Container box=b instanceof HopperBlock && TransportBlockEntity.present(l,p) instanceof Container hopper
            ?hopper:MechanicalPressBlock.inventory(l,p);
        return box!=null && ComparatorOutput.canMarkChanged(l,p,box)?box:null;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);var face=s.getValue(FACING);var fit=bin(shape,p.relative(face.getOpposite()));
        var work=shape.parts().get(p.relative(face.getOpposite()));
        if(fit!=null&&fit.body.equals(p)&&work!=null&&"rotary_fixture".equals(work.role())){
            var b=ProcessBuffer.get(l,work.pos(),false);
            return Component.translatable(SignalLanes.held(l,p)||b!=null&&b.turn!=null&&b.turn.unloadRequested?"status.veilmatics.pallet_changer.rim_out":"status.veilmatics.pallet_changer.rim_in");
        }
        var box=fit==null||!fit.body.equals(p)?null:magazine(l,fit.bin);
        return box==null?Component.translatable("status.veilmatics.pallet_changer.mount"):
            Component.translatable("status.veilmatics.pallet_changer.bin",box.countItem(MACHINING_PALLET.get()),box.countItem(LOADED_BEARING_PALLET.get()));
    }
}
