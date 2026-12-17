package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Neutral bearing corners are real in-world structure. Inside them, the
/// conduit parts remain independent in geometry, permissions and supply.
public final class PlantServiceFrame extends VoxelPlantBlock implements EntityBlock {
    static final VoxelShape FRAME=Shapes.or(box(0,0,0,1.5,16,1.5),box(0,0,14.5,1.5,16,16),
            box(14.5,0,0,16,16,1.5),box(14.5,0,14.5,16,16,16)).optimize();
    public enum Joint implements StringRepresentable {
        OPEN(null), DOWN(Direction.DOWN), UP(Direction.UP), NORTH(Direction.NORTH), SOUTH(Direction.SOUTH),
        WEST(Direction.WEST), EAST(Direction.EAST);
        private final @Nullable Direction side;
        Joint(@Nullable Direction side){this.side=side;}
        @Override public String getSerializedName(){return side==null?"open":side.getName();}
        static Joint of(Direction f){return values()[f.get3DDataValue()+1];}
    }
    public static final EnumProperty<Joint> SEAM=EnumProperty.create("seam",Joint.class);

    public PlantServiceFrame(Properties p){
        super(p,null,"frame",false);
        registerDefaultState(defaultBlockState().setValue(SEAM,Joint.OPEN));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(SEAM);
    }
    @Override protected boolean admitsJoint(BlockState s,Direction f){return s.getValue(SEAM).side!=f;}
    @Override protected BlockState rotate(BlockState s,Rotation r){
        var side=s.getValue(SEAM).side;
        var pose=super.rotate(s,r);
        return side==null?pose:pose.setValue(SEAM,Joint.of(r.rotate(side)));
    }
    @Override protected BlockState mirror(BlockState s,Mirror m){
        var side=s.getValue(SEAM).side;
        var pose=super.mirror(s,m);
        return side==null?pose:pose.setValue(SEAM,Joint.of(m.mirror(side)));
    }
    static BlockState copyOf(BlockState state){
        return state.getBlock().defaultBlockState().setValue(SEAM,state.getValue(SEAM));
    }
    static boolean clear(LoomGeometry.Form fitting){
        return !Shapes.joinIsNotEmpty(FRAME,fitting.outline(),BooleanOp.AND);
    }
    @Override public ConduitEntity newBlockEntity(BlockPos p,BlockState s){return new ConduitEntity(p,s);}
    @Override protected int getSignal(BlockState s,BlockGetter l,BlockPos p,Direction pin){return SignalLanes.toRepeater(l,p,pin);}
    @Override protected boolean triggerEvent(BlockState s,Level l,BlockPos p,int type,int data){
        return l.getBlockEntity(p) instanceof ConduitEntity e && e.triggerEvent(type,data);
    }
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block b,
            net.minecraft.world.level.redstone.Orientation orientation,boolean moved){
        SignalLanes.wake(l,p);
        super.neighborChanged(s,l,p,b,orientation,moved);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return l.getBlockEntity(p) instanceof ConduitEntity e ? e.around(FRAME):FRAME;
    }
    @Override protected InteractionResult useItemOn(ItemStack items,BlockState s,Level l,BlockPos p,
            Player player,InteractionHand hand,BlockHitResult hit){
        if(items.is(ContentRegistry.POWER_PROBE.get())&&player.isShiftKeyDown()){
            // A pipe or cable has its own interface; this action is only
            // available when a player reaches the bearing corners themselves.
            var face=hit.getDirection();
            var point=hit.getLocation();
            var shift=face.getUnitVec3().scale(1/128d);
            var metal=FRAME.clip(point.add(shift),point.subtract(shift),p);
            if(metal!=null){
                if(l instanceof ServerLevel server && player instanceof ServerPlayer sp){
                    if(!MachinePorts.permitted(sp,server,p)||server.getBlockState(p)!=s)return InteractionResult.FAIL;
                    var next=s.getValue(SEAM).side==face?Joint.OPEN:Joint.of(face);
                    if(!server.setBlock(p,s.setValue(SEAM,next),UPDATE_ALL_IMMEDIATE))return InteractionResult.FAIL;
                    sp.sendOverlayMessage(Component.translatable(next==Joint.OPEN?
                            "status.veilmatics.plant_service.joint_open":"status.veilmatics.plant_service.joint_seam",
                            Component.translatable("status.veilmatics.voxel_probe.direction."+face.getSerializedName())));
                }
                return InteractionResult.SUCCESS;
            }
        }
        var result=ContentRegistry.CONDUIT.get().useItemOn(items,s,l,p,player,hand,hit);
        return result==InteractionResult.PASS?super.useItemOn(items,s,l,p,player,hand,hit):result;
    }
    @Override public ItemStack getCloneItemStack(LevelReader l,BlockPos p,BlockState s,boolean data,Player player){
        if(l instanceof Level world){
            var part=Conduits.find(world,p,Conduits.pick(world,p,player));
            if(part!=null)return part.kind().item().getDefaultInstance();
        }
        return ContentRegistry.PLANT_SERVICE_FRAME_ITEM.get().getDefaultInstance();
    }
    @Override public boolean onDestroyedByPlayer(BlockState s,Level l,BlockPos p,Player actor,
                                                 ItemStack tool,boolean harvest,FluidState fluid){
        if(!(l instanceof ServerLevel server)||!(actor instanceof ServerPlayer player))return false;
        int id=Conduits.pick(server,p,player);
        if(id>0 && Conduits.mine(player,p,id))return true;
        if(id==0&&MachinePorts.permitted(player,server,p)&&server.getBlockEntity(p) instanceof ConduitEntity src){
            if(src.conduits().parts().isEmpty())return super.onDestroyedByPlayer(s,l,p,actor,tool,harvest,fluid);
            if(detach(server,p,s,src)){
                if(harvest&&!player.hasInfiniteMaterials())Block.popResource(server,p,ContentRegistry.PLANT_SERVICE_FRAME_ITEM.get().getDefaultInstance());
                return true;
            }
        }
        server.sendBlockUpdated(p,s,s,UPDATE_ALL_IMMEDIATE);
        return false;
    }
    static boolean detach(ServerLevel l,BlockPos p,BlockState s,ConduitEntity frame){
        var paid=frame.conduits().parts();
        if(paid.isEmpty()||l.getBlockState(p)!=s||l.getBlockEntity(p)!=frame)return false;
        if(!l.setBlock(p,ContentRegistry.CONDUIT.get().defaultBlockState(),UPDATE_ALL_IMMEDIATE | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS))return false;
        if(l.getBlockEntity(p) instanceof ConduitEntity open)open.conduits().replace(paid);
        else for(var part:paid)Block.popResource(l,p,part.kind().item().getDefaultInstance());
        return true;
    }
}
