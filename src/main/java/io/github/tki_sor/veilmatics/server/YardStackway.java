package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

/// Only continuous physical overhead belt galleries carry material. Generic
/// frames are structural supports but never act as an invisible conveyor.
@net.neoforged.fml.common.EventBusSubscriber(modid="veilmatics")
public final class YardStackway extends VoxelPlantBlock{
    /// Vanilla normally bypasses the clicked block when sneaking with a
    /// nonempty hand. A sample only opts in this particular real chute.
    @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST)
    public static void useSample(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e){
        var u=e.getEntity();if(e.getHand()!=InteractionHand.MAIN_HAND||!u.isSecondaryUseActive()||u.isSpectator()||!u.mayBuild()
            ||!u.isWithinBlockInteractionRange(e.getPos(),0)||!e.getUseBlock().isDefault()||e.getUseItem().isFalse()
            ||Stockyard.Grain.find(ItemResource.of(e.getItemStack()))==null)return;
        var s=PowerCableBlock.loaded(e.getLevel(),e.getPos());if(s!=null&&s.getBlock() instanceof Spout)e.setUseBlock(net.minecraft.util.TriState.TRUE);
    }
    static final String RAIL="stock_gallery",DROP="tripper";
    public static final int RANGE=16,HAUL_J=10;
    static Component label(String key,Object...a){return Component.translatable("status.veilmatics.stockyard."+key,a);}
    public static final BooleanProperty COVERED=BooleanProperty.create("covered");
    public YardStackway(Properties p){super(p,Stockyard.FAMILY,RAIL,false);registerDefaultState(defaultBlockState().setValue(COVERED,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(COVERED);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(COVERED,false),b.setValue(COVERED,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(COVERED,false);}
    private static final VoxelShape HUB=box(4,4,4,12,8,12);
    private static final VoxelShape[] SPAN=new VoxelShape[16],TRESTLE=new VoxelShape[16];
    private static final VoxelShape[] RAILS={
        Shapes.or(box(2.3,5,0,3.4,13.2,8),box(12.7,5,0,14.0,13.2,8)),Shapes.or(box(8,5,2.3,16,13.2,3.4),box(8,5,12.7,16,13.2,14)),
        Shapes.or(box(2.3,5,8,3.4,13.2,16),box(12.7,5,8,14.0,13.2,16)),Shapes.or(box(0,5,2.3,8,13.2,3.4),box(0,5,12.7,8,13.2,14))};
    static{var arms=new VoxelShape[]{box(3,4,0,13,9,7),box(9,4,3,16,9,13),box(3,4,9,13,9,16),box(0,4,3,7,9,13)};
      for(int m=0;m<16;m++){var s=HUB;for(int k=0;k<4;k++)if((m&(1<<k))!=0)s=Shapes.or(s,arms[k]);SPAN[m]=s.optimize();for(int k=0;k<4;k++)if((m&(1<<k))!=0)s=Shapes.or(s,RAILS[k]);TRESTLE[m]=s.optimize();}}
    static boolean carries(@Nullable BlockState s){return s!=null&&(s.getBlock() instanceof YardStackway||s.getBlock() instanceof Spout||s.getBlock() instanceof Stockyard.Port);}
    @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
        if(!s.getValue(FORMED))return s.setValue(COVERED,false);
        var roof=near.apply(p.above());s=s.setValue(COVERED,roof!=null&&roof.getBlock() instanceof Stockyard.Apron);
        for(var side:Stockyard.SIDES)if(joined(s,side)&&!carries(near.apply(p.relative(side))))s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side),false);
        return s;
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext ctx){
        if(!s.getValue(FORMED))return TRESTLE[5];
        int mask=0;for(int k=0;k<4;k++)if(joined(s,Stockyard.SIDES[k]))mask|=1<<k;return s.getValue(COVERED)?SPAN[mask]:TRESTLE[mask];
    }
    public static final class Spout extends VoxelPlantBlock {
        /// A physical sample position, not a second inventory. 0 is unfiltered.
        public static final IntegerProperty SAMPLE=IntegerProperty.create("sample",0,Stockyard.Grain.values().length);
        public static final BooleanProperty OPEN=BooleanProperty.create("open");
        private static final VoxelShape BODY=Shapes.or(box(2,7,2,14,12,14),box(5,1,5,11,7,11));
        public Spout(Properties p){super(p,Stockyard.FAMILY,DROP,false);registerDefaultState(defaultBlockState().setValue(SAMPLE,0).setValue(OPEN,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(SAMPLE,OPEN);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext ctx){return BODY;}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(OPEN,false),b.setValue(OPEN,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(OPEN,false);}
        @Override protected void tick(BlockState st,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){if(st.getValue(OPEN))l.setBlock(p,st.setValue(OPEN,false),Block.UPDATE_CLIENTS);}
        static void delivered(ServerLevel l,BlockPos p){var s=l.getBlockState(p);if(s.getBlock() instanceof Spout sp){if(!s.getValue(OPEN))l.setBlock(p,s.setValue(OPEN,true),Block.UPDATE_CLIENTS);l.scheduleTick(p,sp,5);}}
        @Override protected @Nullable LayoutPort layoutPort(BlockState state){return new LayoutPort(Direction.DOWN,label("drop"));}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
            var g=VoxelPlant.read(l,p);if(!g.formed()||g.core()==null||!(l.getBlockEntity(g.core()) instanceof Stockyard.Ledger core))return g.message();
            for(var v:core.shape(g).tips())if(v.pos().equals(p)){
                var id=st.getValue(SAMPLE);var grain=id==0?label("unsorted"):new ItemStack(Stockyard.Grain.values()[id-1].material.get()).getHoverName();
                return label(SignalLanes.held(l,p)?"chute_closed":"chute_open",grain,v.steps(),Stockyard.FEED_J+v.steps()*HAUL_J);
            }return label("gallery_broken");
        }
        @Override protected InteractionResult useItemOn(ItemStack held,BlockState s,Level level,BlockPos p,Player user,InteractionHand hand,BlockHitResult hit){
            if(!user.isShiftKeyDown()||hand!=InteractionHand.MAIN_HAND)return super.useItemOn(held,s,level,p,user,hand,hit);
            var grain=Stockyard.Grain.find(ItemResource.of(held));if(grain==null)return super.useItemOn(held,s,level,p,user,hand,hit);
            if(level instanceof ServerLevel l&&user instanceof ServerPlayer u){if(!MachinePorts.permitted(u,l,p))return InteractionResult.PASS;l.setBlockAndUpdate(p,s.setValue(SAMPLE,1+grain.ordinal()));u.sendOverlayMessage(label("sample",held.getHoverName()));}
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player user,BlockHitResult hit){
            if(!user.isShiftKeyDown()||!MachineHints.handsEmpty(user))return super.useWithoutItem(s,level,p,user,hit);
            if(level instanceof ServerLevel l&&user instanceof ServerPlayer u){if(!MachinePorts.permitted(u,l,p))return InteractionResult.PASS;l.setBlockAndUpdate(p,s.setValue(SAMPLE,0));u.sendOverlayMessage(label("sample_clear"));}
            return InteractionResult.SUCCESS;
        }
    }
    record Outlet(BlockPos pos,BlockPos bed,int steps,int sample){}
    static List<Outlet> outlets(VoxelPlant.Snapshot g,VoxelPlant.Part core){
        var origin=core.pos();var intakeFace=core.state().getValue(Stockyard.FACE);
        var q=new ArrayDeque<BlockPos>();var visited=new HashMap<BlockPos,Integer>();var list=new ArrayList<Outlet>();
        q.add(origin);visited.put(origin,0);
        while(!q.isEmpty()){
            var p=q.remove();int distance=visited.get(p);if(distance==RANGE)continue;
            for(var dir:Stockyard.SIDES){
                // The intake face is reserved for the real supply chest/belt.
                if(p.equals(origin)&&dir==intakeFace)continue;
                var n=p.relative(dir);var b=g.parts().get(n);if(b==null||!(b.state().getBlock() instanceof YardStackway||b.state().getBlock() instanceof Spout)||visited.putIfAbsent(n,distance+1)!=null)continue;
                if(b.state().getBlock() instanceof Spout){
                    for(int h=2;h<=Stockyard.LAYERS+1;h++){var bed=n.below(h);var part=g.parts().get(bed);if(part!=null&&part.role().equals(Stockyard.FLOOR)){list.add(new Outlet(n,bed,distance+1,b.state().getValue(Spout.SAMPLE)));break;}}
                }else q.add(n);
            }
        }
        list.sort(Comparator.comparingInt(Outlet::steps).thenComparingLong(a->a.pos.asLong()));return List.copyOf(list);
    }
}
