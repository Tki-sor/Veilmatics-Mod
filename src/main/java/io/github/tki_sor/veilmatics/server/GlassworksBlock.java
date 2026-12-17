package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// The shape is the furnace. Baths provide molten storage; electrode terminals draw
/// real power, and the chosen wall sockets feed ore or send a heat to a casting line.
public class GlassworksBlock extends VoxelPlantBlock {
    static final String FAMILY="glassworks";
    GlassworksBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    public static final class Core extends GlassworksBlock implements EntityBlock{
        public Core(Properties p){super(p,"glass_controller",true);}
        @Override protected boolean accepts(VoxelPlant.Snapshot view){
            if(view.count("bath")==0||view.count("electrode")==0)return false;
            boolean in=false,out=false;
            for(var part:view.parts().values())if(part.state().getBlock() instanceof Mouth &&
                    part.exposed(part.state().getValue(Mouth.FACING))){
                if(part.state().getValue(Mouth.OUTLET))out=true;else in=true;
            }
            return in&&out;
        }
        @Override public GlassworksEntity newBlockEntity(BlockPos p,BlockState state){return new GlassworksEntity(p,state);}
        @Override public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){
            if(!(level instanceof ServerLevel server)||type!=ContentRegistry.GLASSWORKS_STORE.get())return null;
            return (l,p,s,e)->((GlassworksEntity)e).run(server);
        }
    }
    public static final class Bath extends GlassworksBlock{
        public static final IntegerProperty MELT=IntegerProperty.create("melt",0,4);
        public Bath(Properties p){super(p,"bath",false);registerDefaultState(defaultBlockState().setValue(MELT,0));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(MELT,0),b.setValue(MELT,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(MELT,0);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(MELT);}
    }
    public static final class Electrode extends GlassworksBlock implements PowerInlet{
        public static final BooleanProperty LIT=BlockStateProperties.LIT;
        public Electrode(Properties p){super(p,"electrode",false);registerDefaultState(defaultBlockState().setValue(LIT,false));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LIT,false),b.setValue(LIT,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LIT,false);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(LIT);}
        @Override public boolean acceptsPower(BlockState state,Direction face){return true;}
    }
    public static final class Mouth extends GlassworksBlock implements ProcessBuffer.Host{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final BooleanProperty OUTLET=BooleanProperty.create("outlet");
        public Mouth(Properties p){super(p,"glass_mouth",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(OUTLET,false));}
        @Override public int tankCapacity(){return 2000;}
        @Override public boolean waterFace(BlockState s,MachinePorts ports,Direction face){return !s.getValue(OUTLET)&&s.getValue(FACING)==face;}
        @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx){
            var s=super.getStateForPlacement(ctx);return s==null?null:s.setValue(FACING,ctx.getClickedFace());
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,OUTLET);}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot shape){
            if(shape.formed())release(l,p,l.getBlockState(p).getValue(FACING));
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource rng){
            super.tick(s,l,p,rng);
            if(!s.getValue(OUTLET)||!l.getBlockState(p).is(this))return;
            var buffer=ProcessBuffer.get(l,p,false);
            if(buffer==null||buffer.hatch==null)return;
            var tray=WorkshopHatch.reserve(l,p,MachinePorts.Role.PRODUCT);if(tray==null)return;
            var face=s.getValue(FACING);var shape=VoxelPlant.read(l,p);var part=shape.parts().get(p);
            if(!shape.formed()||part==null||!part.exposed(face))return;
            if(!l.hasNeighborSignal(p)&&TransportBlockEntity.present(l,p.relative(face)) instanceof TransportBlockEntity belt){
                belt.takeCast(l,p,face,tray);
            }
            if(!tray.isEmpty())l.scheduleTick(p,this,4);
        }
        @Override protected void onPlace(BlockState s,Level level,BlockPos p,BlockState old,boolean moving){
            super.onPlace(s,level,p,old,moving);
            if(level instanceof ServerLevel l && (!old.is(this)||s.getValue(FACING)!=old.getValue(FACING)||s.getValue(OUTLET)!=old.getValue(OUTLET)))
                l.invalidateCapabilities(p);
        }
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level world,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
            if(!s.getValue(OUTLET)&&s.getValue(FACING)==hit.getDirection()&&ProcessBuffer.bucket(stack))
                return ProcessBuffer.interact(stack,s,world,p,player,hand,hit.getDirection());
            return super.useItemOn(stack,s,world,p,player,hand,hit);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player who,BlockHitResult hit){
            if(who.isSecondaryUseActive()&&MachineHints.handsEmpty(who)){
                if(level instanceof ServerLevel l && who instanceof ServerPlayer player&&MachinePorts.permitted(player,l,p)){
                    var next=s.cycle(OUTLET);l.setBlockAndUpdate(p,next);
                    player.sendOverlayMessage(Component.translatable("status.veilmatics.glassworks."+ (next.getValue(OUTLET)?"out":"in")));
                }return InteractionResult.SUCCESS;
            }
            return super.useWithoutItem(s,level,p,who,hit);
        }
    }
    static void release(ServerLevel l,BlockPos p,Direction face){
        var b=ProcessBuffer.get(l,p,false);var state=l.getBlockState(p);
        if(state.getBlock() instanceof Mouth && state.getValue(Mouth.OUTLET)&&b!=null&&b.hatch!=null&&b.hatch.loadedProduct())
            l.scheduleTick(p,state.getBlock(),1);
    }
    @Override public Component readStatus(ServerLevel level,BlockPos p,BlockState state){
        var view=VoxelPlant.read(level,p);var core=view.core();
        if(!view.formed()||core==null || !(TransportBlockEntity.present(level,core) instanceof GlassworksEntity kiln))
            return Component.translatable("status.veilmatics.glassworks.open");
        return kiln.readout();
    }
}
