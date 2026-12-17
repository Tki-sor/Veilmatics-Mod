package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// Spent-seam hoist brine, selectively grown in real seed racks. The intake
/// only accepts a hoist's signed landing event; an ordinary water bucket has no ore credit.
public class BrineWorksBlock extends VoxelPlantBlock {
    static final String FAMILY="brine_works";
    BrineWorksBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    public static final class Core extends BrineWorksBlock implements EntityBlock{
        public Core(Properties p){super(p,"brine_controller",true);}
        @Override protected boolean accepts(VoxelPlant.Snapshot v){
            if(v.count("brine_vat")==0||v.count("growth_rack")==0)return false;
            boolean in=false,out=false;
            for(var a:v.parts().values())if(a.state().getBlock() instanceof Port && a.exposed(a.state().getValue(Port.FACING))){
                if(a.state().getValue(Port.MODE)==0)in=true;else out=true;
            }
            return in&&out;
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:Component.translatable("status.veilmatics.brine_works.open");}
        @Override public BrineWorksEntity newBlockEntity(BlockPos p,BlockState s){return new BrineWorksEntity(p,s);}
        @Override public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){
            return l instanceof ServerLevel server&&t==ContentRegistry.BRINE_WORKS_DATA.get()?(w,p,v,e)->((BrineWorksEntity)e).run(server):null;
        }
    }
    public static final class Vat extends BrineWorksBlock{
        public static final IntegerProperty LEVEL=IntegerProperty.create("liquor",0,4);
        public Vat(Properties p){super(p,"brine_vat",false);registerDefaultState(defaultBlockState().setValue(LEVEL,0));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LEVEL,0),b.setValue(LEVEL,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LEVEL,0);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(LEVEL);}
    }
    public static final class Rack extends BrineWorksBlock implements PowerInlet{
        public static final IntegerProperty SEED=IntegerProperty.create("seed",0,2), GROWTH=IntegerProperty.create("growth",0,4);
        public Rack(Properties p){super(p,"growth_rack",false);registerDefaultState(defaultBlockState().setValue(SEED,0).setValue(GROWTH,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(SEED,GROWTH);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(GROWTH,0),b.setValue(GROWTH,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(GROWTH,0);}
        @Override public boolean acceptsPower(BlockState s,Direction face){return true;}
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level w,BlockPos p,Player who,InteractionHand hand,BlockHitResult hit){
            int k=stack.is(Items.QUARTZ)?1:stack.is(Items.AMETHYST_SHARD)?2:-1;
            if(k<0)return super.useItemOn(stack,s,w,p,who,hand,hit);
            return configure(w,p,s,who,SEED,k,"seed");
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player who,BlockHitResult hit){
            if(who.isSecondaryUseActive()&&MachineHints.handsEmpty(who))return configure(w,p,s,who,SEED,0,"seed");
            return super.useWithoutItem(s,w,p,who,hit);
        }
    }
    public static final class Port extends BrineWorksBlock implements ProcessBuffer.Host{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final IntegerProperty MODE=IntegerProperty.create("mode",0,3);
        public Port(Properties p){super(p,"brine_port",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(MODE,0));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.brine_works.port"+s.getValue(MODE)));}
        @Override public int tankCapacity(){return 0;}
        @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx){var s=super.getStateForPlacement(ctx);return s==null?null:s.setValue(FACING,ctx.getClickedFace());}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,MODE);}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player who,BlockHitResult hit){
            if(who.isSecondaryUseActive()&&MachineHints.handsEmpty(who))return configure(w,p,s,who,MODE,(1+s.getValue(MODE))%4,"port");
            return super.useWithoutItem(s,w,p,who,hit);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){
            super.tick(s,l,p,r);if(s.getValue(MODE)==0||l.hasNeighborSignal(p)||l.getBlockState(p)!=s)return;
            var tray=WorkshopHatch.reserve(l,p,MachinePorts.Role.PRODUCT);if(tray==null)return;
            var side=s.getValue(FACING);var snap=VoxelPlant.read(l,p);var part=snap.parts().get(p);
            if(!snap.formed()||part==null||!part.exposed(side))return;
            if(TransportBlockEntity.present(l,p.relative(side)) instanceof TransportBlockEntity belt)belt.takeCast(l,p,side,tray);
            if(!tray.isEmpty())l.scheduleTick(p,this,4);
        }
        @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block block,net.minecraft.world.level.redstone.@Nullable Orientation from,boolean moved){
            super.neighborChanged(s,w,p,block,from,moved);
            if(w instanceof ServerLevel l&&s.getValue(MODE)>0&&WorkshopHatch.reserve(l,p,MachinePorts.Role.PRODUCT)!=null)l.scheduleTick(p,this,1);
        }
    }
    private static InteractionResult configure(Level w,BlockPos p,BlockState s,Player who,IntegerProperty type,int v,String key){
        if(w instanceof ServerLevel l&&who instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)&&l.getBlockState(p)==s){
            if(s.getValue(type)!=v)l.setBlockAndUpdate(p,s.setValue(type,v));
            actor.sendOverlayMessage(Component.translatable("status.veilmatics.brine_works."+key+v));
        }return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var view=VoxelPlant.read(l,p);var at=view.core();
        if(!view.formed()||at==null||!(TransportBlockEntity.present(l,at) instanceof BrineWorksEntity store))return Component.translatable("status.veilmatics.brine_works.open");
        return store.status();
    }
}
