package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// The float follows the surface. Only an unbroken string *below* that float is a
/// cultivation line; a mass of frames or a submerged chest is not a second winch.
public class KelpFarm extends VoxelPlantBlock {
    static final String FAMILY="kelp_farm", FLOAT="float", LINE="dropper", IN="exchange", K="status.veilmatics.kelp.";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty TURNING=BooleanProperty.create("turning"), WET=BlockStateProperties.WATERLOGGED;
    public static final IntegerProperty GROWTH=IntegerProperty.create("growth",0,3);
    public static final int DEPTH=8, CYCLE=200, WATER=125, YIELD=2, GROWTH_STROKES=1, HARVEST_STROKES=1;
    KelpFarm(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var snap=VoxelPlant.read(l,p);if(!snap.formed())return snap.message();
        return l.getBlockEntity(snap.core()) instanceof KelpYard e?e.status(l,snap,p):snap.message();
    }
    public static class Facing extends KelpFarm {
        Facing(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    }
    public static final class Winch extends Facing implements EntityBlock {
        public Winch(Properties p){super(p,"winch",true);registerDefaultState(defaultBlockState().setValue(TURNING,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(TURNING);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(TURNING,false),b.setValue(TURNING,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(TURNING,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(1,0,1,15,13,15);}
        @Override public KelpYard newBlockEntity(BlockPos p,BlockState s){return new KelpYard(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.count(FLOAT)>0&&s.count(LINE)>0;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:Component.translatable(K+"form");}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING).getOpposite(),Component.translatable(K+"out"));}
        static void wake(ServerLevel l,BlockPos p,int n){var b=KELP_CAPSTAN.get();if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,n);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())wake(l,p,2);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            var shape=VoxelPlant.read(l,p);
            if(!shape.formed()){if(s.getValue(TURNING))l.setBlock(p,s.setValue(TURNING,false),UPDATE_CLIENTS);return;}
            if(l.getBlockEntity(p) instanceof KelpYard yard){boolean cut=yard.advance(l,shape);
                var now=l.getBlockState(p);if(now.getValue(TURNING)!=cut)l.setBlock(p,now.setValue(TURNING,cut),UPDATE_CLIENTS);
                wake(l,p,20);}
        }
    }
    public static final class Float extends KelpFarm {
        public Float(Properties p){super(p,FLOAT,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,0,0,16,6,16);}
    }
    public static final class Inlet extends Facing {
        public Inlet(Properties p){super(p,IN,false);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(K+"water"));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,0,0,16,8,16);}
    }
    public static final class Line extends KelpFarm implements SimpleWaterloggedBlock {
        public Line(Properties p){super(p,LINE,false);registerDefaultState(defaultBlockState().setValue(GROWTH,0).setValue(WET,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(GROWTH,WET);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(GROWTH,0).setValue(WET,false),b.setValue(GROWTH,0).setValue(WET,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(GROWTH,0).setValue(WET,false);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(WET,c.getLevel().getFluidState(c.getClickedPos()).isSource()&&c.getLevel().getFluidState(c.getClickedPos()).is(Fluids.WATER));}
        @Override protected FluidState getFluidState(BlockState s){return s.getValue(WET)?Fluids.WATER.defaultFluidState():super.getFluidState(s);}
        @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess ticks,BlockPos p,Direction d,BlockPos q,BlockState n,RandomSource r){
            if(s.getValue(WET))ticks.scheduleTick(p,Fluids.WATER,Fluids.WATER.getTickDelay(l));return super.updateShape(s,l,ticks,p,d,q,n,r);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(5,0,5,11,16,11);}
        /// Do not convert flowing water, a lava source or another waterlogged
        /// block into a new source when importing a farm drawing.
        static boolean sourceAt(ServerLevel level,BlockPos pos){
            var target=PowerCableBlock.loaded(level,pos);
            return target!=null&&target.is(Blocks.WATER)&&target.getFluidState().isSource();
        }
        static boolean seed(ServerLevel l,BlockPos p,ItemStack item,boolean creative){
            var s=PowerCableBlock.loaded(l,p);
            if(s==null||!(s.getBlock() instanceof Line)||!s.getValue(WET)||s.getValue(GROWTH)!=0||!item.is(Items.KELP)||!item.isComponentsPatchEmpty())return false;
            if(!l.setBlock(p,s.setValue(GROWTH,1),UPDATE_CLIENTS))return false;
            if(!creative)item.shrink(1);return true;}
        @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level w,BlockPos p,Player a,InteractionHand h,BlockHitResult hit){
            if(!stack.is(Items.KELP)||s.getValue(GROWTH)!=0)return InteractionResult.PASS;
            if(w instanceof ServerLevel l&&a instanceof ServerPlayer pl&&(!MachinePorts.permitted(pl,l,p)||!seed(l,p,stack,pl.hasInfiniteMaterials())))return InteractionResult.FAIL;
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player a,BlockHitResult hit){
            if(s.getValue(GROWTH)!=3||!MachineHints.handsEmpty(a)||a.isSecondaryUseActive())return super.useWithoutItem(s,w,p,a,hit);
            if(w instanceof ServerLevel l&&a instanceof ServerPlayer pl&&MachinePorts.permitted(pl,l,p)&&l.getBlockState(p)==s&&l.setBlock(p,s.setValue(GROWTH,1),UPDATE_CLIENTS)){
                var kelp=new ItemStack(Items.KELP,YIELD);if(!pl.addItem(kelp))Block.popResource(l,p,kelp);}
            return InteractionResult.SUCCESS;
        }
    }
}
