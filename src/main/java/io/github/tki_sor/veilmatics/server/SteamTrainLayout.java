package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SteamTrainCycle;
import io.github.tki_sor.veilmatics.simulation.SteamTrainCycle.Blade;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// Read the placed machine, not its bounds. The steam and exhaust galleries
/// turn around real neighbours; the turbine shaft itself must remain coaxial.
public final class SteamTrainLayout {
    public record Terminal(BlockPos pos, Direction outside) { }
    public record Stage(BlockPos pos, Blade blade, Direction.@Nullable Axis diffusionAxis,int housingSeats) { }
    private static final Direction.Axis[] ORIENTATIONS=Direction.Axis.values();
    public record Plan(Direction toInlet, BlockPos farBearing, List<Stage> stages,
                       List<Blade> blades, int stators, Terminal inlet, @Nullable Terminal exhaust,
                       List<BlockPos> steamChest, List<BlockPos> exhaustChest, Set<BlockPos> assembled,List<BlockPos> fields) {
        public int watts() { return SteamTrainCycle.shaftRating(stages.size(),1+fields.size()); }
    }
    private record Branch(Terminal terminal,List<BlockPos> cells){}
    private static final Direction[] SIDES=Direction.values();
    private SteamTrainLayout(){}

    private record Memo(java.lang.ref.WeakReference<VoxelPlant.Snapshot> shape,@Nullable Plan data){}
    private static final ThreadLocal<Memo> LAST=new ThreadLocal<>();
    public static @Nullable Plan read(VoxelPlant.Snapshot layout) {
        var old=LAST.get();
        if(old!=null&&old.shape.get()==layout)return old.data;
        var built=inspect(layout);
        LAST.set(new Memo(new java.lang.ref.WeakReference<>(layout),built));
        return built;
    }

    private static @Nullable Plan inspect(VoxelPlant.Snapshot layout) {
        var hub=layout.core();
        var parts=layout.parts();
        if (hub==null || !SteamTrainBlock.FAMILY.equals(layout.family())) return null;
        var actual=parts.get(hub);
        if (actual==null || !(actual.state().getBlock() instanceof SteamTrainBlock.Generator)) return null;
        var dir=actual.state().getValue(SteamTrainBlock.Port.FACE).getOpposite();
        var stages=new ArrayList<Stage>();
        BlockPos walk=hub.relative(dir);
        while (stages.size()<SteamTrainCycle.MAX_STAGES) {
            var node=parts.get(walk);
            if (node==null || !(node.state().getBlock() instanceof SteamTrainBlock.Axial a) ||
                a.blade()==null || node.state().getValue(SteamTrainBlock.Axial.AXIS)!=dir.getAxis()) break;
            Direction.Axis transverse=null;
            if(a.blade()==Blade.EXPANSION)for(var span:ORIENTATIONS) {
                if(span!=dir.getAxis()&&twin(parts,walk,dir.getAxis(),span)){transverse=span;break;}
            }
            int feet=0;
            for(var d:SIDES)if(d.getAxis()!=dir.getAxis()){
                var p=parts.get(walk.relative(d));if(role(p,SteamTrainBlock.BEARING)&&p.state().getValue(SteamTrainBlock.Axial.AXIS)==d.getAxis())
                    feet|=1<<d.get3DDataValue();
            }
            stages.add(new Stage(walk,a.blade(),transverse,feet));
            walk=walk.relative(dir);
        }
        if(stages.isEmpty())return null;
        // The inline admission chest carries its own inlet journal. A player can instead
        // fit a separate thrust bearing and route the inlet around a real service aisle.
        var end=parts.get(walk);
        boolean inline=role(end,SteamTrainBlock.INLET)&&end.state().getValue(SteamTrainBlock.Port.FACE)==dir;
        if(!inline&&(!role(end,SteamTrainBlock.BEARING)||end.state().getValue(SteamTrainBlock.Axial.AXIS)!=dir.getAxis()))return null;
        Collections.reverse(stages);
        var admitted=branch(parts, stages.getFirst().pos, SteamTrainBlock.INLET,Set.of());
        if(admitted==null||inline&&!admitted.terminal.pos.equals(walk))return null;
        var occupied=new HashSet<>(admitted.cells);
        occupied.add(admitted.terminal.pos);
        var from=stages.getLast().pos;
        var drained=branch(parts,from,SteamTrainBlock.EXHAUST,occupied);
        var assembled=new HashSet<BlockPos>(occupied);
        assembled.add(hub);assembled.add(walk);
        int fixedVanes=0;
        for(int i=0;i<stages.size();i++){
            var stage=stages.get(i);assembled.add(stage.pos);
            for(var d:SIDES)if((stage.housingSeats & 1<<d.get3DDataValue())!=0)assembled.add(stage.pos.relative(d));
            if(stage.diffusionAxis!=null){
                fixedVanes|=1<<i;
                var side=Direction.fromAxisAndDirection(stage.diffusionAxis,Direction.AxisDirection.POSITIVE);
                assembled.add(stage.pos.relative(side));assembled.add(stage.pos.relative(side.getOpposite()));
            }
        }
        if(drained!=null) { assembled.add(drained.terminal.pos);assembled.addAll(drained.cells); }
        var fields=new ArrayList<BlockPos>();
        for(int i=1;i<=SteamTrainCycle.MAX_STAGES;i++){
            var at=hub.relative(dir.getOpposite(),i);var field=parts.get(at);
            if(!role(field,SteamTrainBlock.FIELD)||field.state().getValue(SteamTrainBlock.Axial.AXIS)!=dir.getAxis())break;
            fields.add(at);assembled.add(at);
        }
        return new Plan(dir,walk,List.copyOf(stages),stages.stream().map(Stage::blade).toList(),
                fixedVanes,admitted.terminal,drained==null?null:drained.terminal,
                admitted.cells,drained==null?List.of():drained.cells,Set.copyOf(assembled),List.copyOf(fields));
    }

    static net.minecraft.network.chat.Component problem(VoxelPlant.Snapshot s){
        var h=s.core();var core=h==null?null:s.parts().get(h);
        if(core!=null&&core.state().getBlock() instanceof SteamTrainBlock.Generator){
            Direction d=core.state().getValue(SteamTrainBlock.Port.FACE).getOpposite();
            for(int i=1;i<=SteamTrainCycle.MAX_STAGES+1;i++){
                var p=h.relative(d,i);var n=s.parts().get(p);if(n==null||!(n.state().getBlock() instanceof SteamTrainBlock.Axial part))break;
                if(n.state().getValue(SteamTrainBlock.Axial.AXIS)!=d.getAxis())
                    return net.minecraft.network.chat.Component.translatable(SteamTrainBlock.TEXT+"skew",p.getX(),p.getY(),p.getZ(),d.getAxis().getSerializedName().toUpperCase(java.util.Locale.ROOT));
                if(part.role().equals(SteamTrainBlock.BEARING))break;
            }
        }
        return net.minecraft.network.chat.Component.translatable(SteamTrainBlock.TEXT+"unformed");
    }
    private static boolean role(VoxelPlant.@Nullable Part p,String r){
        return p!=null && p.role().equals(r) && p.state().getBlock() instanceof SteamTrainBlock;
    }

    private static boolean twin(Map<BlockPos,VoxelPlant.Part> parts,BlockPos stage,Direction.Axis shaft,Direction.Axis side) {
        var heading=Direction.fromAxisAndDirection(side,Direction.AxisDirection.POSITIVE);
        for(var face:List.of(heading,heading.getOpposite())){
            var n=parts.get(stage.relative(face));
            if(!role(n,SteamTrainBlock.DIFFUSER)||n.state().getValue(SteamTrainBlock.Axial.AXIS)!=shaft)return false;
        }
        return true;
    }

    private static @Nullable Branch branch(Map<BlockPos,VoxelPlant.Part> parts,BlockPos start,
                                           String terminal,Set<BlockPos> excluded) {
        var queue=new ArrayDeque<BlockPos>();var previous=new HashMap<BlockPos,BlockPos>();
        queue.add(start);previous.put(start,start);
        while(!queue.isEmpty()){
            var p=queue.removeFirst();
            for(var d:SIDES) {
                var v=p.relative(d);
                if (previous.containsKey(v)||excluded.contains(v)) continue;
                var next=parts.get(v);
                if (!role(next,terminal)&&!role(next,SteamTrainBlock.CHEST)) continue;
                var self=parts.get(p);
                if (self==null || next==null || self.exposed(d) || next.exposed(d.getOpposite())) continue;
                previous.put(v,p);
                if (role(next,terminal)) {
                    var facing=next.state().getValue(SteamTrainBlock.Port.FACE);
                    if (!next.exposed(facing)) continue;
                    var path=new ArrayList<BlockPos>();
                    for (var parent=p;!parent.equals(start);parent=previous.get(parent)) path.add(parent);
                    Collections.reverse(path);
                    return new Branch(new Terminal(v,facing),List.copyOf(path));
                }
                queue.addLast(v);
            }
        }
        return null;
    }

    /// Same compact data used by the 3D designer and the real assembled model.
    /// Axis cells are in steam order, not coordinate or world insertion order.
    public static int[] encode(Plan p,BlockPos origin) { return encode(p,origin,SteamTrainCondenser.NONE); }
    public static int[] encode(Plan p,BlockPos origin,SteamTrainCondenser.Layout cooling) {
        var t=new ArrayList<Integer>();
        t.add(p.toInlet.ordinal());
        t.add(p.stages.size());
        for (var s:p.stages) t.add(s.blade.ordinal()+(s.diffusionAxis==null?0:(s.diffusionAxis.ordinal()+1)*2)+(s.housingSeats<<3));
        write(t,p.farBearing.subtract(origin));write(t,p.inlet.pos.subtract(origin));
        t.add(p.inlet.outside.ordinal());
        t.add(p.steamChest.size());
        for(var v:p.steamChest)write(t,v.subtract(origin));
        t.add(p.exhaust==null?0:1);
        if(p.exhaust!=null){write(t,p.exhaust.pos.subtract(origin));t.add(p.exhaust.outside.ordinal());t.add(p.exhaustChest.size());
            for(var v:p.exhaustChest)write(t,v.subtract(origin));}
        t.add(cooling.fins().size());
        for(var f:cooling.fins())write(t,f.pos().subtract(origin));
        t.add(cooling.routes().size());
        for(var r:cooling.routes()){
            write(t,r.from().subtract(origin));write(t,r.to().subtract(origin));t.add(r.wet()?1:0);
        }
        t.add(p.fields().size());
        return t.stream().mapToInt(Integer::intValue).toArray();
    }
    static AABB extent(BlockPos origin,int[] encoded) {
        var out=new AABB(origin);
        if(encoded.length<12)return out;
        try {
            int n=encoded[1];var toward=Direction.from3DDataValue(encoded[0]);
            for(int q=0;q<n;q++){
                var fitted=origin.relative(toward,n-q);int code=encoded[2+q];
                for(var d:SIDES)if(((code>>>3)&1<<d.get3DDataValue())!=0)out=out.minmax(new AABB(fitted.relative(d)));
                int stator=((code>>1)&3)-1;if(stator<0||stator>=ORIENTATIONS.length)continue;
                var spread=Direction.fromAxisAndDirection(ORIENTATIONS[stator],Direction.AxisDirection.POSITIVE);
                var at=origin.relative(toward,n-q);
                out=out.minmax(new AABB(at.relative(spread))).minmax(new AABB(at.relative(spread.getOpposite())));
            }
            int i=2+n;
            out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])));i+=3;
            out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])));i+=4;
            int length=encoded[i++];
            if(length<0||length>VoxelPlant.PART_LIMIT)return out;
            for(int j=0;j<length;j++,i+=3)out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])));
            if(encoded[i++]==1){
                out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])));i+=4;
                length=encoded[i++];
                if(length<0||length>VoxelPlant.PART_LIMIT)return out;
                for(int j=0;j<length;j++,i+=3)out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])));
            }
            if (i<encoded.length){
                length=encoded[i++];
                if(length<0||length>VoxelPlant.PART_LIMIT)return out;
                for(int j=0;j<length;j++,i+=3)out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])));
            }
            if(i<encoded.length){
                length=encoded[i++];
                if(length<0||length>VoxelPlant.PART_LIMIT)return out;
                for(int j=0;j<length;j++,i+=7){
                    out=out.minmax(new AABB(origin.offset(encoded[i],encoded[i+1],encoded[i+2])))
                           .minmax(new AABB(origin.offset(encoded[i+3],encoded[i+4],encoded[i+5])));
                }
            }
            if(i<encoded.length){int fields=encoded[i];if(fields>=0&&fields<=SteamTrainCycle.MAX_STAGES)
                out=out.minmax(new AABB(origin.relative(toward.getOpposite(),fields)));}
        } catch(IndexOutOfBoundsException bad) { /* unfinished display packet: keep the known bounds */ }
        return out;
    }
    private static void write(List<Integer> p,BlockPos q){p.add(q.getX());p.add(q.getY());p.add(q.getZ());}
}
