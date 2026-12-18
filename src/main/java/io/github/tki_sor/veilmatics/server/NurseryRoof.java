package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// Extend a physical terrace rather than creating a parallel farm inventory. Each
/// covered bed can use the sun, or pay a real lamp at the end of its glazing rail.
public class NurseryRoof extends ReedTerrace {
    public static final int LIGHT_J=400, RETURN_MB=10, SPAN=6, HEIGHT=5;
    public static final BooleanProperty LIT=BooleanProperty.create("lit");
    static final String NK="status.veilmatics.nursery.";
    NurseryRoof(Properties p,String role){super(p,role,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING,LIT);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(FACING,r.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LIT,false),b.setValue(LIT,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LIT,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(0,4,0,16,10,16);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(s.getValue(LIT))l.setBlock(p,s.setValue(LIT,false),UPDATE_CLIENTS);}
    static void mark(ServerLevel l,BlockPos p){
        var s=PowerCableBlock.loaded(l,p);if(s==null||!(s.getBlock() instanceof NurseryRoof)||s.getValue(LIT))return;
        l.setBlock(p,s.setValue(LIT,true),UPDATE_CLIENTS);l.scheduleTick(p,s.getBlock(),24);
    }
    public static final class Pane extends NurseryRoof {
        public Pane(Properties p){super(p,"nursery_pane");}
        @Override protected boolean propagatesSkylightDown(BlockState s){return true;}
    }
    public static final class Lamp extends NurseryRoof implements PowerInlet,EnergyBuffer.Host {
        public Lamp(Properties p){super(p,"nursery_light");}
        @Override public boolean acceptsPower(BlockState s,Direction side){return side!=s.getValue(FACING)&&!joined(s,side);}
        static boolean ready(ServerLevel l,BlockPos p){
            var s=PowerCableBlock.loaded(l,p);if(s==null||!(s.getBlock() instanceof Lamp)||!s.getValue(FORMED)||SignalLanes.held(l,p)||!(l.getBlockEntity(p) instanceof EnergyBuffer))return false;
            int bank=EnergyBuffer.storedJ(l,p,s);
            // Store a partial draw on this physical lamp. It can never light a
            // bed until the full cost is in hand, even on a weak network.
            if(bank<LIGHT_J){int draw=PowerCableBlock.transfer(l,p,null,LIGHT_J-bank,LIGHT_J*SPAN,true);
                if(draw>0){bank+=draw;EnergyBuffer.storeJ(l,p,s,bank);}}
            return bank>=LIGHT_J;
        }
        static boolean consume(ServerLevel l,BlockPos p){
            var s=PowerCableBlock.loaded(l,p);if(s==null||!(s.getBlock() instanceof Lamp)||!s.getValue(FORMED)||SignalLanes.held(l,p))return false;
            int bank=EnergyBuffer.storedJ(l,p,s);
            return bank>=LIGHT_J&&EnergyBuffer.storeJ(l,p,s,bank-LIGHT_J);
        }
    }
    public static final class Gutter extends NurseryRoof {
        public Gutter(Properties p){super(p,"nursery_gutter");}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(NK+"drain"));}
    }
    record Bay(BlockPos pane,List<BlockPos> lamps,@Nullable BlockPos gutter){}
    static Map<BlockPos,Bay> bays(VoxelPlant.Snapshot shape){
        var parts=shape.parts();var lit=new HashMap<BlockPos,List<BlockPos>>();
        for(var a:parts.values())if(a.state().getBlock() instanceof Lamp){
            var d=a.state().getValue(FACING);
            for(int i=1;i<=SPAN;i++){var p=a.pos().relative(d,i);var b=parts.get(p);
                if(b==null||!(b.state().getBlock() instanceof Pane)||b.state().getValue(FACING).getAxis()!=d.getAxis())break;
                lit.computeIfAbsent(p,k->new ArrayList<>()).add(a.pos());}
        }
        var out=new HashMap<BlockPos,Bay>();
        for(var a:parts.values())if(a.state().getBlock() instanceof Bed){
            for(int y=1;y<=HEIGHT;y++){var p=a.pos().above(y);var b=parts.get(p);if(b==null)continue;
                if(y>=2&&b.state().getBlock() instanceof Pane){var lamps=lit.getOrDefault(p,List.of()).stream().sorted(Comparator.comparingLong(BlockPos::asLong)).toList();
                    out.put(a.pos(),new Bay(p,lamps,outlet(parts,p)));}break;}
        }
        return Map.copyOf(out);
    }
    private static @Nullable BlockPos outlet(Map<BlockPos,VoxelPlant.Part> parts,BlockPos p){
        for(int i=0;i<SPAN;i++){var b=parts.get(p);if(b==null||!(b.state().getBlock() instanceof Pane))return null;
            p=p.relative(b.state().getValue(FACING));var g=parts.get(p);
            if(g!=null&&g.state().getBlock() instanceof Gutter)return g.exposed(g.state().getValue(FACING))?p:null;}
        return null;
    }
    static boolean clear(ServerLevel l,BlockPos bed,Bay b){
        for(int y=1;y<b.pane().getY()-bed.getY();y++){var v=PowerCableBlock.loaded(l,bed.above(y));if(v==null||!v.isAir())return false;}
        return true;
    }
    static boolean sun(ServerLevel l,BlockPos bed,@Nullable Bay b){
        if(b==null)return ReedField.light(l,bed);
        return !l.isDarkOutside()&&!l.dimensionType().hasCeiling()&&l.dimensionType().hasSkyLight()&&SkyExposure.above(l,b.pane());
    }
    static @Nullable BlockPos lightSource(ServerLevel l,Bay b){for(var lamp:b.lamps())if(Lamp.ready(l,lamp))return lamp;return null;}
    static boolean collect(ServerLevel l,Bay b,TransactionContext tx){
        var p=b.gutter();if(p==null)return false;var s=PowerCableBlock.loaded(l,p);
        if(s==null||!(s.getBlock() instanceof Gutter))return false;var face=s.getValue(FACING);
        var mouth=AqueductCell.terminal(l,p.relative(face),face.getOpposite());
        return mouth!=null&&!mouth.out()&&mouth.room()>=RETURN_MB&&mouth.insert(0,FluidResource.of(Fluids.WATER),RETURN_MB,tx)==RETURN_MB;
    }
}
