package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Separate injection and return legs joined by a hot rock exchanger.
/// Connected structure is not sufficient: a frame cannot conduct water,
/// and a casing shortcut back to the surface makes that outlet run cold.
public final class GeothermalWell extends VoxelPlantBlock implements ProcessBuffer.Host {
    public static final String FAMILY="geowell",HEAD="wellhead",TUBE="bore",ROCK="heat_shoe",VALVE="steam_return";
    public static final EnumProperty<Direction> FEED=BlockStateProperties.HORIZONTAL_FACING,OUT=BlockStateProperties.FACING;
    private static final Direction[] FACES=Direction.values();
    private static final VoxelShape HEAD_SHAPE=box(1,0,1,15,14,15);
    public GeothermalWell(Properties p){super(p,FAMILY,HEAD,true);registerDefaultState(defaultBlockState().setValue(FEED,Direction.NORTH));}
    @Override public int tankCapacity(){return 2000;}
    @Override public boolean waterFace(BlockState s,MachinePorts ports,Direction face){return s.getValue(FORMED)&&s.getValue(FEED)==face&&!joined(s,face);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FEED);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FEED,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FEED,r.rotate(s.getValue(FEED)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FEED,m.mirror(s.getValue(FEED)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return HEAD_SHAPE;}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FEED),word("feed"));}
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return !layout(s).loops().isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:word("loop");}
    @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){FluidPipeBlock.refreshMachinePorts(l,p,s);LoomContact.refresh(l,p);}
    @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player player,InteractionHand h,BlockHitResult hit){
        if(!ProcessBuffer.bucket(st))return super.useItemOn(st,s,w,p,player,h,hit);
        return s.getValue(FORMED)&&s.getValue(FEED)==hit.getDirection()&&!joined(s,hit.getDirection())?ProcessBuffer.interact(st,s,w,p,player,h,hit.getDirection()):InteractionResult.FAIL;
    }
    static Component word(String key,Object...args){return Component.translatable("status.veilmatics.geowell."+key,args);}
    public static class Member extends VoxelPlantBlock{
        private static final VoxelShape[] PIPE=new VoxelShape[64];
        private static final VoxelShape EXCHANGER=box(1.9,.5,1.9,14.1,13.1,14.1),GATE=box(2,1,2,14,15,14);
        static {
            VoxelShape[] arm={box(4.45,0,4.45,11.55,5,11.55),box(4.45,11,4.45,11.55,16,11.55),box(4.45,4.45,0,11.55,11.55,5),box(4.45,4.45,11,11.55,11.55,16),box(0,4.45,4.45,5,11.55,11.55),box(11,4.45,4.45,16,11.55,11.55)};
            for(int mask=0;mask<64;mask++){var s=box(4.1,4.1,4.1,11.9,12.35,11.9);for(int i=0;i<6;i++)if((mask&(1<<i))!=0)s=Shapes.or(s,arm[i]);PIPE[mask]=s.optimize();}
        }
        public Member(Properties p,String role){super(p,FAMILY,role,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){
            if(role().equals(ROCK))return EXCHANGER;if(role().equals(VALVE))return GATE;
            int mask=0;if(s.getValue(FORMED)){for(var f:FACES)if(joined(s,f))mask|=1<<f.get3DDataValue();}
            else mask=(1<<Direction.NORTH.get3DDataValue())|(1<<Direction.SOUTH.get3DDataValue());
            return PIPE[mask];
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return status(l,p);}
    }
    public static final class Valve extends Member {
        public Valve(Properties p){super(p,VALVE);registerDefaultState(defaultBlockState().setValue(OUT,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(OUT);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(OUT,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(OUT,r.rotate(s.getValue(OUT)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(OUT,m.mirror(s.getValue(OUT)));}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(OUT),word("steam"));}
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){SteamDuctBlock.renew(l,p,s);LoomContact.refresh(l,p);}
    }
    record Layout(VoxelPlant.Snapshot shell,Map<BlockPos,List<BlockPos>> loops){}
    private static final Map<ProcessBuffer,Layout> CACHE=new WeakHashMap<>();
    private static boolean is(VoxelPlant.Snapshot s,BlockPos p,String tag){var part=s.parts().get(p);return part!=null&&part.role().equals(tag);}
    static Layout layout(VoxelPlant.Snapshot s){
        if(s.core()==null)return new Layout(s,Map.of());
        var ids=new HashMap<BlockPos,Integer>();int line=0;
        for(var part:s.parts().values()){
            if(!part.role().equals(TUBE)||ids.containsKey(part.pos()))continue;
            line++;var q=new ArrayDeque<BlockPos>();q.add(part.pos());ids.put(part.pos(),line);
            while(!q.isEmpty()){var p=q.removeFirst();for(var d:FACES){var n=p.relative(d);
                if(is(s,n,TUBE)&&ids.putIfAbsent(n,line)==null)q.addLast(n);}}
        }
        var cold=adjacent(ids,s.core());if(cold.isEmpty())return new Layout(s,Map.of());
        var exchangers=new HashMap<Integer,Set<BlockPos>>();
        for(var part:s.parts().values()){
            if(!part.role().equals(ROCK)||part.pos().getY()>s.core().getY()-2)continue;
            var edges=adjacent(ids,part.pos());if(Collections.disjoint(cold,edges))continue;
            for(int e:edges)if(!cold.contains(e))exchangers.computeIfAbsent(e,k->new TreeSet<>()).add(part.pos());
        }
        var circuits=new HashMap<BlockPos,List<BlockPos>>();
        for(var v:s.parts().values()){
            if(!v.role().equals(VALVE)||!v.exposed(v.state().getValue(OUT)))continue;
            var hot=adjacent(ids,v.pos());if(!Collections.disjoint(hot,cold))continue;
            var shoes=new TreeSet<BlockPos>();for(int e:hot){var set=exchangers.get(e);if(set!=null)shoes.addAll(set);}
            if(!shoes.isEmpty())circuits.put(v.pos(),List.copyOf(shoes));
        }
        return new Layout(s,Map.copyOf(circuits));
    }
    private static Set<Integer> adjacent(Map<BlockPos,Integer> m,BlockPos p){
        var result=new HashSet<Integer>();for(var d:FACES){var v=m.get(p.relative(d));if(v!=null)result.add(v);}return result;
    }
    static Layout layout(ProcessBuffer b,VoxelPlant.Snapshot s){var x=CACHE.get(b);if(x==null||x.shell()!=s){x=layout(s);CACHE.put(b,x);}return x;}
    static int contact(ServerLevel l,BlockPos p){
        int sides=0;for(var d:FACES){var n=p.relative(d);var b=PowerCableBlock.loaded(l,n);
            if(b!=null&&GeologicSamplerItem.rock(b)&&b.isFaceSturdy(l,n,d.getOpposite()))sides++;}
        return sides;
    }
    static SteamMain.Admission offer(ServerLevel l,BlockPos p,Direction out,boolean commit){
        if(l.dimension()!=Level.OVERWORLD||!PowerCableBlock.activePosition(l,p)||SignalLanes.held(l,p))return SteamMain.Admission.NONE;
        var s=VoxelPlant.read(l,p);var valve=s.parts().get(p);
        if(!s.formed()||valve==null||!valve.role().equals(VALVE)||!valve.exposed(out)||valve.state().getValue(OUT)!=out||s.core()==null||
                !PowerCableBlock.activePosition(l,s.core())||SignalLanes.held(l,s.core()))return SteamMain.Admission.NONE;
        var b=ProcessBuffer.get(l,s.core(),false);if(b==null||b.admittingSteam||b.waterMb()<Expansion.FEED_MB)return SteamMain.Admission.NONE;
        var shoes=layout(b,s).loops().get(p);if(shoes==null)return SteamMain.Admission.NONE;
        for(var shoe:shoes){
            if(!PowerCableBlock.activePosition(l,shoe))continue;
            var f=FormationHeat.at(l.getSeed(),shoe);if(shoe.getY()>f.top()||!FormationHeat.ready(l,shoe,f))continue;
            int sides=contact(l,shoe);if(sides<2)continue;
            try(var water=ProcessBuffer.reserveWater(l,s.core(),Expansion.FEED_MB)){
                if(water==null)return SteamMain.Admission.NONE;
                if(!commit)return SteamMain.Admission.WET;
                b.admittingSteam=true;
                try{
                    if(!FormationHeat.take(l,shoe,f,Math.max(20,125-f.quality()*14-Math.min(28,f.top()-shoe.getY())-(sides-2)*8)))continue;
                    water.commit();return SteamMain.Admission.WET;
                }finally{b.admittingSteam=false;}
            }
        }return SteamMain.Admission.NONE;
    }
    static Component status(ServerLevel l,BlockPos p){
        var s=VoxelPlant.read(l,p);if(!s.formed()||s.core()==null)return word("loop");
        var b=ProcessBuffer.get(l,s.core(),false);if(b==null)return word("loop");
        var unique=new HashSet<BlockPos>();for(var list:layout(b,s).loops().values())unique.addAll(list);
        int wet=0,ready=0;for(var shoe:unique){var f=FormationHeat.at(l.getSeed(),shoe);
            if(l.dimension()==Level.OVERWORLD&&shoe.getY()<=f.top()&&contact(l,shoe)>=2){wet++;if(FormationHeat.ready(l,shoe,f))ready++;}}
        if(wet==0)return word("cold",unique.size());
        if(b.waterMb()<Expansion.FEED_MB)return word("dry",b.waterMb(),Expansion.FEED_MB);
        return word("live",wet,ready,b.waterMb());
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return status(l,p);}
}
