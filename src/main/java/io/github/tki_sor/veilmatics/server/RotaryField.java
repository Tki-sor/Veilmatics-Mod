package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// A pole pair requires an actual wound iron return. A dead-end branch holding
/// a spare coil cannot close the gap on behalf of a different winding.
public final class RotaryField {
    public static final int STATIONS=8,RADIUS=4;
    public record Pair(BlockPos hub,Direction radial,int radius,int windings){}
    public record Plan(Direction out,List<BlockPos> hubs,List<Pair> pairs,List<Pair> rotor,List<BlockPos> terminals,int strength){
        public int stroke(){return Math.min(5,strength);}
        public int teeth(){return 2*strength;}
        public int watts(){return Math.min(8000,teeth()*RotaryMachine.RETURN_J*2);}
    }
    static boolean role(VoxelPlant.Snapshot s,BlockPos p,String r){var a=s.parts().get(p);return a!=null&&a.role().equals(r);}
    static boolean coil(VoxelPlant.Snapshot s,BlockPos p){return role(s,p,"series_limb");}
    static boolean iron(VoxelPlant.Snapshot s,BlockPos p){return role(s,p,"return_iron")||coil(s,p)||role(s,p,"magnetic_switch");}
    static boolean edge(VoxelPlant.Snapshot s,BlockPos p,Direction d){return !(coil(s,p)||role(s,p,"magnetic_switch"))||s.parts().get(p).state().getValue(BlockStateProperties.AXIS)==d.getAxis();}
    static boolean pole(VoxelPlant.Snapshot s,BlockPos p,Direction f){return role(s,p,"pole_shoe")&&s.parts().get(p).state().getValue(RotaryParts.Face.FACE)==f;}
    private static int returnPath(VoxelPlant.Snapshot s,BlockPos a,BlockPos b,Direction radial,boolean enabled){
        record Step(BlockPos p,int depth,int coils){}
        var q=new ArrayDeque<Step>();var dist=new HashMap<BlockPos,Integer>();var best=new HashMap<BlockPos,Integer>();q.add(new Step(a,0,0));dist.put(a,0);
        int shortest=Integer.MAX_VALUE,turns=0;while(!q.isEmpty()){var t=q.remove();if(t.depth>=shortest)continue;
            for(var d:Direction.values()){if(t.p.equals(a)&&d==radial.getOpposite()||!edge(s,t.p,d))continue;
                var n=t.p.relative(d);if(n.equals(b)){if(d==radial.getOpposite())continue;shortest=t.depth+1;turns=Math.max(turns,t.coils);continue;}
                if(!iron(s,n)||enabled&&role(s,n,"magnetic_switch")&&s.parts().get(n).state().getValue(RotaryParts.Contactor.OPEN)||!edge(s,n,d.getOpposite()))continue;int k=t.depth+1,c=t.coils+(coil(s,n)?1:0),old=dist.getOrDefault(n,Integer.MAX_VALUE);
                if(k>old||k==old&&c<=best.getOrDefault(n,0))continue;dist.put(n,k);best.put(n,c);q.add(new Step(n,k,c));}}
        return turns;
    }
    public static @Nullable Plan read(VoxelPlant.Snapshot s){
        var c=s.core();if(c==null||!role(s,c,"dynamo_bearing"))return null;var out=s.parts().get(c).state().getValue(RotaryParts.Face.FACE);
        var hubs=new ArrayList<BlockPos>();var pairs=new ArrayList<Pair>();var metal=new ArrayList<Pair>();var checks=new HashSet<BlockPos>();var brushes=new ArrayList<BlockPos>();int strength=0;boolean wired=false,switched=s.count("magnetic_switch")!=0;
        for(var p:s.parts().values())if(p.role().equals("dynamo_brush")&&p.exposed(p.state().getValue(RotaryParts.Face.FACE)))brushes.add(p.pos());
        brushes.sort(Comparator.comparingLong(BlockPos::asLong));boolean seated=false;
        for(int i=1;i<=STATIONS+1;i++){var h=c.relative(out.getOpposite(),i);
            if((role(s,h,"dynamo_tail")||role(s,h,"through_bearing")&&s.parts().get(h).state().getValue(RotaryParts.Face.FACE)==out.getOpposite())&&s.parts().get(h).state().getValue(RotaryParts.Face.FACE).getAxis()==out.getAxis()){seated=true;break;}
            if(i>STATIONS||!role(s,h,"dynamo_rotor")||s.parts().get(h).state().getValue(BlockStateProperties.AXIS)!=out.getAxis())break;hubs.add(h);
            for(var d:List.of(Direction.EAST,Direction.UP,Direction.SOUTH)){if(d.getAxis()==out.getAxis())continue;
                int r=1;while(r<RADIUS){var a=h.relative(d,r);var b=h.relative(d.getOpposite(),r);
                    boolean plus=role(s,a,"rotor_cheek"),minus=role(s,b,"rotor_cheek");
                    if(plus!=minus)return null;if(!plus)break;checks.add(a);checks.add(b);r++;}
                var a=h.relative(d,r);var b=h.relative(d.getOpposite(),r);boolean twoShoes=pole(s,a,d.getOpposite())&&pole(s,b,d);
                if(r>1||twoShoes)metal.add(new Pair(h,d,r,0));
                if(twoShoes){int turns=returnPath(s,a,b,d,true);if(turns>0||!wired&&switched&&returnPath(s,a,b,d,false)>0)wired=true;if(turns>0){pairs.add(new Pair(h,d,r,turns));strength+=r;}}
            }}
        if(checks.size()!=s.count("rotor_cheek"))return null;
        if(!seated||hubs.isEmpty()||!wired||brushes.isEmpty())return null;
        return new Plan(out,List.copyOf(hubs),List.copyOf(pairs),List.copyOf(metal),List.copyOf(brushes),Math.min(24,strength));
    }
    private RotaryField(){}
}
