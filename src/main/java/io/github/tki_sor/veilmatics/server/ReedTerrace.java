package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Irrigated rows carry real roots. A construction drawing copies bare beds,
/// never plants, water, growth or the most recent stroke of a cutting reel.
public class ReedTerrace extends VoxelPlantBlock {
    static final String FAMILY="reed_terrace",CORE="headgate",GATE="irrigation_gate",BED="reed_bed",REEL="cane_reel",K="status.veilmatics.reed_terrace.";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty GROWTH=IntegerProperty.create("growth",0,4);
    public static final IntegerProperty STOCK=IntegerProperty.create("stock",0,2);
    public static final BooleanProperty CUTTING=BooleanProperty.create("cutting");
    public static final int WATER=50, BEAT=100, YIELD=2, ROW=6, FLOW=8;
    ReedTerrace(Properties props,String role,boolean core){super(props,FAMILY,role,core);}
    public static class Gate extends ReedTerrace {
        public Gate(Properties p){this(p,false);}
        Gate(Properties p,boolean core){super(p,core?CORE:GATE,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(FACING,r.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(K+"water"));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,0,0,16,isPlantCore()?14:9,16);}
    }
    public static final class Core extends Gate implements EntityBlock {
        public Core(Properties p){super(p,true);}
        @Override public ReedField newBlockEntity(BlockPos p,BlockState s){return new ReedField(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.count(BED)>0;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:Component.translatable(K+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())wake(l,p,2);}
        static void wake(ServerLevel l,BlockPos p,int delay){var b=ContentRegistry.TERRACE_HEADGATE.get();if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,delay);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            var shape=VoxelPlant.read(l,p);if(!shape.formed())return;
            if(l.getBlockEntity(p) instanceof ReedField f){f.step(l,shape);wake(l,p,20);}
        }
    }
    public static final class Bed extends ReedTerrace {
        public Bed(Properties p){super(p,BED,false);registerDefaultState(defaultBlockState().setValue(GROWTH,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(GROWTH);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(GROWTH,0),b.setValue(GROWTH,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(GROWTH,0);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return s.getValue(GROWTH)==0?box(0,0,0,16,5,16):Shapes.or(box(0,0,0,16,5,16),box(2,5,2,14,5+s.getValue(GROWTH)*2.6,14));}
        public static boolean plant(ServerLevel l,BlockPos p,ItemStack seed,boolean creative){
            var s=PowerCableBlock.loaded(l,p);if(s==null||!(s.getBlock() instanceof Bed)||s.getValue(GROWTH)!=0||!seed.is(Items.SUGAR_CANE)||!seed.isComponentsPatchEmpty())return false;
            if(!l.setBlock(p,s.setValue(GROWTH,1),UPDATE_CLIENTS))return false;
            if(!creative)seed.shrink(1);return true;
        }
        @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player pl,InteractionHand h,BlockHitResult hit){
            if(!st.is(Items.SUGAR_CANE)||s.getValue(GROWTH)!=0)return InteractionResult.PASS;
            if(w instanceof ServerLevel l&&pl instanceof ServerPlayer a&&(!MachinePorts.permitted(a,l,p)||!plant(l,p,st,pl.hasInfiniteMaterials())))return InteractionResult.FAIL;
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player pl,BlockHitResult hit){
            if(s.getValue(GROWTH)!=4||!MachineHints.handsEmpty(pl)||pl.isSecondaryUseActive())return super.useWithoutItem(s,w,p,pl,hit);
            if(w instanceof ServerLevel l&&pl instanceof ServerPlayer a&&MachinePorts.permitted(a,l,p)&&l.getBlockState(p)==s&&l.setBlock(p,s.setValue(GROWTH,1),UPDATE_CLIENTS)){
                var pick=new ItemStack(Items.SUGAR_CANE,YIELD);if(!a.addItem(pick))Block.popResource(l,p,pick);
            }return InteractionResult.SUCCESS;
        }
    }
    public static final class Reel extends ReedTerrace {
        public Reel(Properties p){super(p,REEL,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(CUTTING,false).setValue(STOCK,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING,CUTTING,STOCK);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(FACING,r.mirror(s.getValue(FACING)));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(CUTTING,false).setValue(STOCK,0),b.setValue(CUTTING,false).setValue(STOCK,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(CUTTING,false).setValue(STOCK,0);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(s.getValue(CUTTING))l.setBlock(p,s.setValue(CUTTING,false),UPDATE_CLIENTS);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING).getOpposite(),Component.translatable(K+"out"));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,0,0,16,13,16);}
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(this instanceof Bed&&s.getValue(GROWTH)==0)return Component.translatable(K+"bare");
        var plant=VoxelPlant.read(l,p);if(!plant.formed())return plant.message();
        if(!(l.getBlockEntity(plant.core()) instanceof ReedField f))return plant.message();
        return f.read(l,plant,p,s);
    }
}
