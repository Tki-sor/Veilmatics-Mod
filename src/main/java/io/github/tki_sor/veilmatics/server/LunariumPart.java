package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jspecify.annotations.Nullable;

/// Each roof aperture admits existing moonlight, not a second kind of energy.
/// A single controller supplies modular charging bays and can fit around
/// factory roofs, balconies and passages without prescribing a footprint.
public class LunariumPart extends VoxelPlantBlock {
    static final String FAMILY="lunarium";
    static final String STATUS="status.veilmatics.lunarium.";
    static final String LIGHT="aperture", IN="cell_intake", OUT="cell_discharge", STORAGE="light_bank";

    private LunariumPart(Properties p,String role,boolean core) { super(p,FAMILY,role,core); }

    public static final class Core extends LunariumPart implements EntityBlock {
        public Core(Properties p) { super(p,"lunarium_core",true); }
        @Override public LunariumStore newBlockEntity(BlockPos p,BlockState s) {return new LunariumStore(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot body) {
            return missing(body).isEmpty();
        }
        private static String missing(VoxelPlant.Snapshot s) {
            var fit=LunarAssembly.of(s);
            // An intact collector can accumulate light without a charge dock.
            // A connected bank and dock can also operate on their retained
            // energy after the roof is removed, without inventing new light.
            if(!fit.roofs().isEmpty()||!fit.banks().isEmpty()&&!fit.intakes().isEmpty()&&!fit.outlets().isEmpty())return "";
            return fit.unsupported()!=null?"support":"no_aperture";
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot shape) {
            var cause=missing(shape);
            var obstruction=LunarAssembly.of(shape).unsupported();
            return cause.isEmpty()?null:obstruction==null?Component.translatable(STATUS+cause):LunarAssembly.unsupported(obstruction);
        }
        @Override protected void plantChanged(ServerLevel level,BlockPos pos,VoxelPlant.Snapshot shape) {
            if(shape.formed())wake(level,pos,2);
        }
        @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource r) {
            var s=VoxelPlant.read(level,pos);
            if(s.formed() && level.getBlockEntity(pos) instanceof LunariumStore store) {
                int delay=store.cycle(level,s);
                if(delay>0)wake(level,pos,delay);
            }
        }
        static void wake(ServerLevel l,BlockPos p,int delay) {
            var b=ContentRegistry.LUNARIUM.get();
            if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,delay);
        }
    }

    public static final class Aperture extends LunariumPart implements EntityBlock {
        @Override public MoonCrownBearing newBlockEntity(BlockPos p,BlockState s){return new MoonCrownBearing(p,s);}
        public static final BooleanProperty EXPOSED=BooleanProperty.create("active");
        public Aperture(Properties p) {
            super(p,LIGHT,false);
            registerDefaultState(defaultBlockState().setValue(EXPOSED,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b) {
            super.createBlockStateDefinition(b); b.add(EXPOSED);
        }
        @Override protected boolean shapeChanged(BlockState old,BlockState next) {
            return super.shapeChanged(old.setValue(EXPOSED,false),next.setValue(EXPOSED,false));
        }
        @Override protected BlockState planState(BlockState s) {return super.planState(s).setValue(EXPOSED,false);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r) {
            var shape=VoxelPlant.read(l,p);
            if(s.getValue(EXPOSED) && (!shape.formed() || !LunariumStore.night(l) || MoonLensBlock.skyPath(l,p,false)<0))
                l.setBlock(p,s.setValue(EXPOSED,false),UPDATE_CLIENTS);
        }
        static void show(ServerLevel l,BlockPos p,boolean light) {
            var s=PowerCableBlock.loaded(l,p);
            if(s!=null && s.getBlock() instanceof Aperture && s.getValue(EXPOSED)!=light)
                l.setBlock(p,s.setValue(EXPOSED,light),UPDATE_CLIENTS);
        }
    }

    /// Gauges show the real reserve currently occupying this bank.
    public static final class Bank extends LunariumPart {
        public static final IntegerProperty BAND=IntegerProperty.create("band",0,4);
        public Bank(Properties p){
            super(p,STORAGE,false);
            registerDefaultState(defaultBlockState().setValue(BAND,0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b){
            super.createBlockStateDefinition(b);b.add(BAND);
        }
        @Override protected boolean shapeChanged(BlockState old,BlockState next){
            return super.shapeChanged(old.setValue(BAND,0),next.setValue(BAND,0));
        }
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(BAND,0);}
        static void show(ServerLevel l,BlockPos p,int band){
            var s=PowerCableBlock.loaded(l,p);
            if(s!=null && s.getBlock() instanceof Bank && s.getValue(BAND)!=band)
                l.setBlock(p,s.setValue(BAND,band),UPDATE_CLIENTS);
        }
    }

    public static final class Socket extends LunariumPart implements ProcessBuffer.Host {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        final boolean inlet;
        public Socket(Properties p,boolean inlet) {
            super(p,inlet?IN:OUT,false);
            this.inlet=inlet;
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b) {
            super.createBlockStateDefinition(b);b.add(FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(FACING,c.getClickedFace());
        }
        @Override protected BlockState rotate(BlockState s,Rotation r) {
            return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));
        }
        @Override protected BlockState mirror(BlockState s,Mirror m) {
            return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));
        }
        @Override protected @Nullable LayoutPort layoutPort(BlockState s) {
            return new LayoutPort(s.getValue(FACING),Component.translatable(STATUS+role()));
        }
        @Override public int tankCapacity(){return 0;}
        static boolean outletTo(ServerLevel l,BlockPos p,Direction face){
            var state=PowerCableBlock.loaded(l,p);
            if(state==null || !(state.getBlock() instanceof Socket port) || port.inlet
                    || state.getValue(FACING)!=face || SignalLanes.held(l,p))return false;
            var body=VoxelPlant.read(l,p);
            var part=body.formed()?body.parts().get(p):null;
            return part!=null && part.exposed(face) && LunarAssembly.of(body).outlets().contains(p);
        }
        WorkshopHatch.Admission admit(ServerLevel l,ProcessBuffer owner,Direction face,ItemStack stock,boolean commit){
            if(!inlet || owner.getBlockState().getValue(FACING)!=face)return WorkshopHatch.Admission.WRONG_FACE;
            if(!stock.is(ContentRegistry.MOON_CELL.get()))return WorkshopHatch.Admission.WRONG_RECIPE;
            var body=VoxelPlant.read(l,owner.getBlockPos());
            var part=body.formed()?body.parts().get(owner.getBlockPos()):null;
            if(part==null || !part.exposed(face) || !LunarAssembly.of(body).intakes().contains(owner.getBlockPos()))return WorkshopHatch.Admission.WRONG_FACE;
            return WorkshopHatch.collect(owner,MachinePorts.Role.FEED,stock,4,commit);
        }
        static WorkshopHatch.@Nullable Tray pocket(ServerLevel l,BlockPos p,boolean intake,boolean allocate){
            var holder=ProcessBuffer.get(l,p,allocate);
            if(holder==null || !allocate&&holder.hatch==null)return null;
            return holder.workshop().tray(intake?MachinePorts.Role.FEED:MachinePorts.Role.PRODUCT);
        }
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot shape){
            if(shape.formed() && !inlet && !l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,2);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player user,BlockHitResult hit){
            if(!user.isShiftKeyDown() || !MachineHints.handsEmpty(user))return super.useWithoutItem(s,level,p,user,hit);
            if(level instanceof ServerLevel l && user instanceof ServerPlayer player && MachinePorts.permitted(player,l,p)){
                var contents=ProcessBuffer.get(l,p,false);
                if(contents!=null && contents.hatch!=null)contents.hatch.collect(player);
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected void tick(BlockState state,ServerLevel l,BlockPos p,RandomSource r) {
            if(inlet){
                var shape=VoxelPlant.read(l,p);
                if(shape.formed() && l.getBlockEntity(shape.core()) instanceof LunariumStore store)store.finishDocks(l,shape);
                return;
            }
            var saved=pocket(l,p,false,false);
            if(saved==null || saved.isEmpty())return;
            var side=state.getValue(FACING);
            if(!outletTo(l,p,side))return;
            if(TransportBlockEntity.present(l,p.relative(side)) instanceof TransportBlockEntity belt){
                var one=saved.getItem(0).copyWithCount(1);
                if(belt.receiveLunarCell(l,p,side,one,false)){
                    var sent=saved.removeItem(0,1);
                    if(!belt.receiveLunarCell(l,p,side,sent,true))
                        saved.setItem(0,one.copyWithCount(saved.getItem(0).getCount()+1));
                }
            }
            if(!saved.isEmpty())l.scheduleTick(p,this,5);
        }
    }

    @Override protected BlockState projectAssembly(BlockState state,VoxelPlant.Snapshot shape,BlockPos pos){
        var part=shape.parts().get(pos);
        if(shape.formed()&&part!=null&&LunarAssembly.of(shape).seated(part))return state;
        var raw=VoxelPlantBlock.shell(state,false,0);
        if(this instanceof Aperture)return raw.setValue(Aperture.EXPOSED,false);
        if(this instanceof Bank)return raw.setValue(Bank.BAND,0);
        return raw;
    }

    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s) {
        var shape=VoxelPlant.read(l,p);
        var part=shape.parts().get(p);
        var fit=LunarAssembly.of(shape);
        if(shape.formed()&&part!=null&&!fit.seated(part)){
            if(part.role().equals(LIGHT)&&!part.exposed(Direction.UP))return Component.translatable(STATUS+"no_aperture");
            if(s.getBlock() instanceof Socket&&!part.exposed(s.getValue(Socket.FACING)))
                return Component.translatable(STATUS+"mouth_inward",p.getX(),p.getY(),p.getZ());
            return LunarAssembly.unsupported(p);
        }
        if(shape.formed()&&l.getBlockEntity(shape.core()) instanceof LunariumStore b){
            if(s.getBlock() instanceof Aperture&&LunarCrownFit.low(l,p)){
                var above=p.above();
                return Component.translatable(STATUS+(MoonLensBlock.skyPath(l,p,false)<0?"shaded_clearance":"low_clearance"),
                        above.getX(),above.getY(),above.getZ());
            }
            return b.status(l,shape);
        }
        if(shape.phase()==VoxelPlant.Phase.INCOMPLETE&&shape.core()!=null){
            var missing=((Core)shape.parts().get(shape.core()).state().getBlock()).layoutHint(shape);
            if(missing!=null)return missing;
        }
        return shape.message();
    }
}
