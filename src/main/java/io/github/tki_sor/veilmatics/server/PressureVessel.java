package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/// An enclosed gas space is the air the player surrounded with welded plate, not the
/// bounding box of the manifold. Each manway opens inward into exactly one compartment.
public final class PressureVessel {
    static final int PER_CELL=12_000, LIMIT=4096, MAX=PER_CELL*LIMIT;
    private static final Direction[] DIR=Direction.values();
    private PressureVessel() {}
    public static final class Plate extends VoxelPlantBlock{
        public Plate(Properties properties){super(properties,PneumaticBlock.FAMILY,"pressure_skin",false);}
    }
    public static final class Manway extends PneumaticBlock{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public Manway(Properties properties){super(properties,"vessel_manway",false);
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(Receiver.BAND,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,Receiver.BAND);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getNearestLookingDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected boolean admitsJoint(BlockState s,Direction face){return face!=s.getValue(FACING);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(Receiver.BAND,0),b.setValue(Receiver.BAND,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(Receiver.BAND,0);}
        @Override protected boolean observesPlant(){return true;}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot snap){
            var chamber=AirWorks.at(l,p);if(chamber!=null&&chamber.surveyed!=snap&&reliable(snap))
                new Meter(l,snap,plan(snap));
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var snap=VoxelPlant.read(l,p);var tap=AirWorks.at(l,p);if(tap==null||!reliable(snap))return snap.message();
            if(tap.surveyed!=snap)new Meter(l,snap,plan(snap));
            for(var room:plan(snap).rooms())if(room.mouths().contains(p)){
                int used=0,cap=0;for(var mouth:room.mouths()){var t=AirWorks.at(l,mouth);if(t==null)return snap.message();used+=t.gas();cap+=t.cellCapacity;}
                if(cap>0)return Component.translatable(T+"compartment",used,cap);
            }return Component.translatable(T+"leaking");
        }
    }
    static boolean reliable(VoxelPlant.Snapshot s){return s.phase()!=VoxelPlant.Phase.OFFLINE&&s.phase()!=VoxelPlant.Phase.TOO_LARGE;}
    record Room(List<BlockPos> air,List<BlockPos> mouths){}
    record Plan(List<Room> rooms,List<BlockPos> holes){}
    private record Memo(Map<BlockPos,VoxelPlant.Part> parts,Plan plan){}
    private static final ThreadLocal<Memo> LAST=new ThreadLocal<>();
    private static boolean wall(VoxelPlant.Part p){return p!=null&&(p.state().getBlock() instanceof Manway||p.state().getBlock() instanceof Plate);}
    static Plan plan(VoxelPlant.Snapshot s){
        var m=LAST.get();if(m!=null&&m.parts==s.parts())return m.plan;
        var parts=s.parts();var taps=new ArrayList<BlockPos>();int x0=Integer.MAX_VALUE,y0=x0,z0=x0,x1=Integer.MIN_VALUE,y1=x1,z1=x1;
        for(var v:parts.values())if(wall(v)){
            var p=v.pos();if(v.state().getBlock() instanceof Manway)taps.add(p);
            x0=Math.min(x0,p.getX());y0=Math.min(y0,p.getY());z0=Math.min(z0,p.getZ());
            x1=Math.max(x1,p.getX());y1=Math.max(y1,p.getY());z1=Math.max(z1,p.getZ());
        }
        var areas=new ArrayList<List<BlockPos>>();var mouths=new ArrayList<ArrayList<BlockPos>>();var spilled=new ArrayList<BlockPos>();
        var index=new HashMap<BlockPos,Integer>();taps.sort(Comparator.naturalOrder());
        for(var tap:taps){
            var seed=tap.relative(parts.get(tap).state().getValue(Manway.FACING).getOpposite());
            if(wall(parts.get(seed))){spilled.add(tap);continue;}
            var existing=index.get(seed);
            if(existing==null){
                var seen=new HashSet<BlockPos>();var work=new ArrayDeque<BlockPos>();work.add(seed);seen.add(seed);boolean leak=false;
                while(!work.isEmpty()){
                    var a=work.removeFirst();
                    if(a.getX()<=x0||a.getY()<=y0||a.getZ()<=z0||a.getX()>=x1||a.getY()>=y1||a.getZ()>=z1||seen.size()>LIMIT||index.getOrDefault(a,0)==-1){leak=true;break;}
                    for(var d:DIR){var n=a.relative(d);if(!wall(parts.get(n))&&seen.add(n))work.addLast(n);}
                }
                existing=leak?-1:areas.size();for(var p:seen)index.put(p,existing);
                if(!leak){var cells=new ArrayList<>(seen);cells.sort(Comparator.naturalOrder());areas.add(List.copyOf(cells));mouths.add(new ArrayList<>());}
            }
            if(existing<0)spilled.add(tap);else mouths.get(existing).add(tap);
        }
        var rooms=new ArrayList<Room>();
        for(int i=0;i<areas.size();i++)rooms.add(new Room(areas.get(i),List.copyOf(mouths.get(i))));
        var result=new Plan(List.copyOf(rooms),List.copyOf(spilled));LAST.set(new Memo(parts,result));return result;
    }
    /// Solids and water placed inside displace gas instead of being free storage.
    /// Initial survey is performed after an edit; eight cells per active header tick
    /// suffice thereafter. There is no per-frame/per-manway volume scan.
    static final class Meter {
        private final Plan plan;
        private final VoxelPlant.Snapshot shape;
        private final java.util.BitSet[] free;
        private int room,cell;
        Meter(ServerLevel l,VoxelPlant.Snapshot s,Plan plan){
            this.plan=plan;this.shape=s;this.free=new java.util.BitSet[plan.rooms.size()];
            for(var p:plan.holes){var t=AirWorks.at(l,p);if(t!=null){t.surveyed=s;t.configure(l,0,0);}}
            for(int i=0;i<free.length;i++){
                var cells=plan.rooms.get(i).air;var bits=new java.util.BitSet(cells.size());boolean loaded=true;
                for(int j=0;j<cells.size();j++){var st=PowerCableBlock.loaded(l,cells.get(j));if(st==null){loaded=false;break;}bits.set(j,st.isAir());}
                free[i]=bits;if(loaded)redistribute(l,i);
            }
        }
        private void redistribute(ServerLevel l,int i){
            var chamber=plan.rooms.get(i);var taps=new ArrayList<AirWorks>();long amount=0;
            for(var p:chamber.mouths){var t=AirWorks.at(l,p);if(t==null)return;taps.add(t);amount+=t.gas();}
            int capacity=free[i].cardinality()*PER_CELL,stored=(int)Math.min(capacity,amount),n=taps.size();
            for(int j=0;j<n;j++){
                var tap=taps.get(j);tap.surveyed=shape;
                tap.configure(l,capacity/n+(j<capacity%n?1:0),stored/n+(j<stored%n?1:0));
            }
        }
        boolean resample(ServerLevel l){
            if(free.length==0)return false;boolean touched=false;int startRoom=room,startCell=cell;
            for(int q=0;q<8;q++){
                var cells=plan.rooms.get(room).air;var st=PowerCableBlock.loaded(l,cells.get(cell));
                if(st!=null&&free[room].get(cell)!=st.isAir()){
                    free[room].set(cell,st.isAir());redistribute(l,room);touched=true;
                }
                if(++cell>=cells.size()){cell=0;room=(room+1)%free.length;}
                if(room==startRoom&&cell==startCell)break;
            }return touched;
        }
    }
}
