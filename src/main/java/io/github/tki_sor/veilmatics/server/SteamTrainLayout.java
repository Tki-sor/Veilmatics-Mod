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
    public record Stage(BlockPos pos, @Nullable Blade blade, Direction.@Nullable Axis diffusionAxis,int housingSeats,int extraSeats) { }
    private static final Direction.Axis[] ORIENTATIONS=Direction.Axis.values();
    public record Plan(Direction toInlet, BlockPos farBearing, List<Stage> stages,
                       List<Stage> sections,List<Blade> blades, int stators, Terminal inlet, @Nullable Terminal exhaust,
                       List<BlockPos> steamChest, List<BlockPos> exhaustChest, Set<BlockPos> assembled,List<BlockPos> fields) {
        public int watts() { return SteamTrainCycle.shaftRating(stages.size(),1+fields.size()); }
    }
    private record Branch(Terminal terminal,List<BlockPos> cells){}
    private static final Direction[] SIDES=Direction.values();
    private SteamTrainLayout(){}

    private record Memo(java.lang.ref.WeakReference<VoxelPlant.Snapshot> shape,@Nullable Plan installed,@Nullable Plan fitted){}
    private static final ThreadLocal<Memo> LAST=new ThreadLocal<>();
    private static Memo memo(VoxelPlant.Snapshot layout){
        var old=LAST.get();
        if(old!=null&&old.shape.get()==layout)return old;
        var built=inspect(layout);
        var next=new Memo(new java.lang.ref.WeakReference<>(layout),built,built!=null&&fit(built)==null?built:null);
        LAST.set(next);return next;
    }
    public static @Nullable Plan read(VoxelPlant.Snapshot layout){return memo(layout).fitted;}

    private record FitFault(String key,BlockPos pos,int gap){
        net.minecraft.network.chat.Component label(){
            if(pos==null)return net.minecraft.network.chat.Component.translatable(SteamTrainBlock.TEXT+key,gap);
            return net.minecraft.network.chat.Component.translatable(SteamTrainBlock.TEXT+key,pos.getX(),pos.getY(),pos.getZ());
        }
    }
    private static @Nullable FitFault fit(Plan p){
        if(!p.toInlet.getAxis().isHorizontal())return new FitFault("shaft_horizontal",p.farBearing,0);
        int length=2+p.sections.size()+p.fields.size();
        if(length<7)return new FitFault("shaft_missing_length",null,7-length);
        if(p.sections.size()<3)return new FitFault("shaft_pressure_length",null,3-p.sections.size());
        if(p.fields.isEmpty())return new FitFault("shaft_field_length",null,1);
        if(p.exhaust==null)return new FitFault("shaft_exhaust_missing",p.sections.getLast().pos,0);
        var a=SteamTrainFootprint.side(p.toInlet);var b=a.getOpposite();
        var planned=p.sections;
        for(int i=1;i<planned.size();i++){
            var left=planned.get(i-1);var right=planned.get(i);
            if(SteamTrainFootprint.full(code(left),p.toInlet)&&SteamTrainFootprint.full(code(right),p.toInlet))return null;
        }
        int fewest=Integer.MAX_VALUE;BlockPos put=planned.getFirst().pos;
        for(int i=1;i<planned.size();i++){
            var missing=new ArrayList<BlockPos>();
            for(var here:List.of(planned.get(i-1),planned.get(i)))for(var face:List.of(a,b,Direction.DOWN,Direction.UP))
                if(!SteamTrainFootprint.seat(code(here),face))missing.add(here.pos.relative(face));
            if(!missing.isEmpty()&&missing.size()<fewest){fewest=missing.size();put=missing.getFirst();}
        }
        return new FitFault("shaft_missing_cross",put,0);
    }
    static int code(Stage s){return (s.blade==null?SteamTrainFootprint.PASSIVE:s.blade.ordinal())
            +(s.diffusionAxis==null?0:(s.diffusionAxis.ordinal()+1)*2)+(s.housingSeats<<3)+s.extraSeats;}

    private static @Nullable Plan inspect(VoxelPlant.Snapshot layout) {
        var hub=layout.core();
        var parts=layout.parts();
        if (hub==null || !SteamTrainBlock.FAMILY.equals(layout.family())) return null;
        var actual=parts.get(hub);
        if (actual==null || !(actual.state().getBlock() instanceof SteamTrainBlock.Generator)) return null;
        var dir=actual.state().getValue(SteamTrainBlock.Port.FACE).getOpposite();
        var stages=new ArrayList<Stage>();
        var sections=new ArrayList<Stage>();
        BlockPos walk=hub.relative(dir);
        while (sections.size()<SteamTrainCycle.MAX_STAGES) {
            var node=parts.get(walk);
            if (node==null || !(node.state().getBlock() instanceof SteamTrainBlock.Axial a) ||
                (a.blade()==null&&!role(node,SteamTrainBlock.BEARING)) || node.state().getValue(SteamTrainBlock.Axial.AXIS)!=dir.getAxis()) break;
            Direction.Axis transverse=null;
            if(a.blade()==Blade.EXPANSION)for(var span:ORIENTATIONS) {
                if(span!=dir.getAxis()&&twin(parts,walk,dir.getAxis(),span)){transverse=span;break;}
            }
            int feet=0;
            for(var d:SIDES)if(d.getAxis()!=dir.getAxis()){
                var p=parts.get(walk.relative(d));if(role(p,SteamTrainBlock.BEARING)&&p.state().getValue(SteamTrainBlock.Axial.AXIS)==d.getAxis())
                    feet|=1<<d.get3DDataValue();
            }
            // An axial end bearing with no surrounding pressure seats ends
            // the shaft. A separately built, supported bearing inside a
            // pressure sleeve carries the shaft but contributes no leaf stage.
            if(a.blade()==null&&Integer.bitCount(feet)<2)break;
            var block=new Stage(walk,a.blade(),transverse,feet,profileSeats(parts,walk,dir,feet));
            sections.add(block);
            if(a.blade()!=null)stages.add(block);
            walk=walk.relative(dir);
        }
        if(stages.isEmpty())return null;
        // The inline admission chest carries its own inlet journal. A player can instead
        // fit a separate thrust bearing and route the inlet around a real service aisle.
        var end=parts.get(walk);
        boolean inline=role(end,SteamTrainBlock.INLET)&&end.state().getValue(SteamTrainBlock.Port.FACE)==dir;
        if(!inline&&(!role(end,SteamTrainBlock.BEARING)||end.state().getValue(SteamTrainBlock.Axial.AXIS)!=dir.getAxis()))return null;
        Collections.reverse(stages);Collections.reverse(sections);
        var admitted=branch(parts, sections.getFirst().pos, SteamTrainBlock.INLET,Set.of());
        if(admitted==null||inline&&!admitted.terminal.pos.equals(walk))return null;
        var occupied=new HashSet<>(admitted.cells);
        occupied.add(admitted.terminal.pos);
        var from=sections.getLast().pos;
        var drained=branch(parts,from,SteamTrainBlock.EXHAUST,occupied);
        var assembled=new HashSet<BlockPos>(occupied);
        assembled.add(hub);assembled.add(walk);
        int fixedVanes=0;
        for(int i=0;i<sections.size();i++){
            var stage=sections.get(i);assembled.add(stage.pos);
            addProfileSeats(assembled,stage,dir);
            for(var d:SIDES)if((stage.housingSeats & 1<<d.get3DDataValue())!=0)assembled.add(stage.pos.relative(d));
            if(stage.diffusionAxis!=null){
                fixedVanes|=1<<stages.indexOf(stage);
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
        return new Plan(dir,walk,List.copyOf(stages),List.copyOf(sections),stages.stream().map(Stage::blade).toList(),
                fixedVanes,admitted.terminal,drained==null?null:drained.terminal,
                admitted.cells,drained==null?List.of():drained.cells,Set.copyOf(assembled),List.copyOf(fields));
    }

    private static int profileSeats(Map<BlockPos,VoxelPlant.Part> parts,BlockPos p,Direction axis,int seats){
        if(!axis.getAxis().isHorizontal())return 0;
        var side=SteamTrainFootprint.side(axis);int code=0;
        for(var d:List.of(side,side.getOpposite())){
            if((seats&1<<d.get3DDataValue())==0)continue;
            boolean a=d==side;
            if(seat(parts,p.relative(d,2),d))code|=a?SteamTrainFootprint.OUTER_A:SteamTrainFootprint.OUTER_B;
            if(seat(parts,p.relative(d).below(),Direction.DOWN))code|=a?SteamTrainFootprint.LOWER_A:SteamTrainFootprint.LOWER_B;
        }
        if((seats&1<<Direction.UP.get3DDataValue())!=0&&seat(parts,p.above(2),Direction.UP)){
            code|=SteamTrainFootprint.HIGH_CAP;
            if(seat(parts,p.above(3),Direction.UP))code|=SteamTrainFootprint.TALL_CAP;
        }
        return code;
    }

    private static boolean seat(Map<BlockPos,VoxelPlant.Part> parts,BlockPos p,Direction face) {
        var b=parts.get(p);
        return role(b,SteamTrainBlock.BEARING)&&b.state().getValue(SteamTrainBlock.Axial.AXIS)==face.getAxis();
    }

    private static void addProfileSeats(Set<BlockPos> placed,Stage source,Direction toInlet){
        int code=source.extraSeats;var pos=source.pos;var a=SteamTrainFootprint.side(toInlet);var b=a.getOpposite();
        if((code&SteamTrainFootprint.OUTER_A)!=0)placed.add(pos.relative(a,2));
        if((code&SteamTrainFootprint.OUTER_B)!=0)placed.add(pos.relative(b,2));
        if((code&SteamTrainFootprint.LOWER_A)!=0)placed.add(pos.relative(a).below());
        if((code&SteamTrainFootprint.LOWER_B)!=0)placed.add(pos.relative(b).below());
        if((code&SteamTrainFootprint.HIGH_CAP)!=0)placed.add(pos.above(2));
        if((code&SteamTrainFootprint.TALL_CAP)!=0)placed.add(pos.above(3));
    }

    static VoxelPlant.@Nullable Obstruction clearance(VoxelPlant.Snapshot s,VoxelPlant.Space available){
        var result=memo(s);
        if(result.fitted!=null)return SteamTrainCastingSpace.check(s,available,result.fitted);
        var base=result.installed;
        if(base==null)return null;
        var fault=fit(base);
        if(fault==null)return null;
        var highlight=fault.pos;
        if(highlight==null){
            var core=s.core();if(core==null)return null;
            highlight=core.relative(base.toInlet.getOpposite(),base.fields.size()+1);
        }
        return new VoxelPlant.Obstruction(highlight,fault.label());
    }

    static net.minecraft.network.chat.Component problem(VoxelPlant.Snapshot s){
        if(s.obstruction()!=null)return s.obstruction().message();
        var installed=memo(s).installed;
        if(installed!=null){
            var fault=fit(installed);
            if(fault!=null)return fault.label();
        }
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
        t.add(p.sections.size());
        for (var s:p.sections) t.add(code(s));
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
            if(n>0&&n<=SteamTrainCycle.MAX_STAGES&&encoded.length>=n+2&&
                    SteamTrainFootprint.foundry(Arrays.copyOfRange(encoded,2,n+2),toward)){
                // The render frustum includes all separate body slices and the
                // raised valve as well as the actual placed working inventory.
                out=out.minmax(new AABB(origin.getX()-3,origin.getY()-1,origin.getZ()-3,
                                  origin.getX()+4,origin.getY()+4,origin.getZ()+4));
                var tail=origin.relative(toward,n+1);
                out=out.minmax(new AABB(tail.getX()-3,tail.getY()-1,tail.getZ()-3,
                                  tail.getX()+4,tail.getY()+4,tail.getZ()+4));
            }
            for(int q=0;q<n;q++){
                var fitted=origin.relative(toward,n-q);int code=encoded[2+q];
                if((code&SteamTrainFootprint.TALL_CAP)!=0)out=out.minmax(new AABB(fitted.above(3)));
                else if((code&SteamTrainFootprint.HIGH_CAP)!=0)out=out.minmax(new AABB(fitted.above(2)));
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
                out=out.minmax(new AABB(origin.relative(toward.getOpposite(),fields)).inflate(1.55,2,1.55));}
        } catch(IndexOutOfBoundsException bad) { /* unfinished display packet: keep the known bounds */ }
        return out;
    }
    private static void write(List<Integer> p,BlockPos q){p.add(q.getX());p.add(q.getY());p.add(q.getZ());}
}
