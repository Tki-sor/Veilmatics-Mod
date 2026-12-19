package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.jspecify.annotations.Nullable;

/// The pressure shell and its clearance lie in installation-local cross
/// sections. Empty corners and aisles don't belong to the machinery.
final class SteamTrainCastingSpace {
    private static final double EPS=.00001;
    // Cable tips and centre arms may pass through the recessed terminal
    // saddle. The four corners are still the cast top of the alternator.
    private static final net.minecraft.world.phys.shapes.VoxelShape TERMINAL_SLOT=Shapes.or(
            Shapes.box(0,0,.32,1,1,.68),Shapes.box(.32,0,0,.68,1,1));
    private record Frame(BlockPos origin,Direction forward,Direction cross){
        AABB box(double i,double end,double floor,double top,double left,double right) {
            double ax=origin.getX()+.5+forward.getStepX()*i+cross.getStepX()*left;
            double az=origin.getZ()+.5+forward.getStepZ()*i+cross.getStepZ()*left;
            double bx=origin.getX()+.5+forward.getStepX()*end+cross.getStepX()*right;
            double bz=origin.getZ()+.5+forward.getStepZ()*end+cross.getStepZ()*right;
            double base=origin.getY()+.5;
            return new AABB(Math.min(ax,bx),base+floor,Math.min(az,bz),Math.max(ax,bx),base+top,Math.max(az,bz));
        }
    }
    static VoxelPlant.@Nullable Obstruction check(VoxelPlant.Snapshot body,VoxelPlant.Space view,SteamTrainLayout.Plan p){
        var core=body.core();if(core==null)return null;
        var f=new Frame(core,p.toInlet(),SteamTrainFootprint.side(p.toInlet()));
        int n=p.sections().size();
        for(int i=1;i<=n;i++){
            var present=p.sections().get(n-i);
            boolean hp=i>n-Math.max(1,n/2);
            var q=SteamTrainFootprint.dimensions(SteamTrainLayout.code(present),p.toInlet(),!hp);
            double from=i==1?.77:i-.5,to=i==n?n+.43:i+.5;
            for(var slab:List.of(
                    f.box(from,to,-q.underside()*.68,-.25,-q.b()*.82,q.a()*.82),
                    f.box(from,to,-.25,.26,-q.b()-.06,q.a()+.06),
                    f.box(from,to,.26,q.cap()*.51,-q.b()*.93,q.a()*.93),
                    f.box(from,to,q.cap()*.51,q.cap()*.79,-q.b()*.77,q.a()*.77),
                    f.box(from,to,q.cap()*.79,q.cap(),-q.b()*.49,q.a()*.49))){
                var fault=interferes(view,p,slab);if(fault!=null)return warning(fault);
            }
            if(q.shoulders()) {
                var floor=f.box(i-.40,i+.40,SteamTrainFootprint.FOUNDATION,-.94,
                        -Math.min(q.b(),1.93)-.11,Math.min(q.a(),1.93)+.11);
                var occupied=interferes(view,p,floor);if(occupied!=null)return warning(occupied);
            }
        }
        var fieldCount=p.fields().size();
        double flank=fieldCount>1?SteamTrainFootprint.WIDE_ALTERNATOR_HALF:SteamTrainFootprint.BASE_ALTERNATOR_HALF;
        double roof=fieldCount>1?SteamTrainFootprint.WIDE_ALTERNATOR_TOP:SteamTrainFootprint.BASE_ALTERNATOR_TOP;
        for(var a:List.of(f.box(-fieldCount-.47,.19,-.79,.58,-flank-.11,flank+.11),
                f.box(-fieldCount-.32,.19,.58,roof,-flank*.95,flank*.95),
                f.box(-fieldCount-.05,-fieldCount+.48,roof,roof+.44,.19,.86),
                f.box(-fieldCount-.42,n+1.41,-1.38,-1.06,-.63,.63))){
            var point=interferes(view,p,a);if(point!=null)return warning(point);
        }

        // The high dog-leg starts at the actual inlet, then moves above
        // that terminal and toward the first physical pressure section.
        var j=p.steamChest().isEmpty()?p.inlet().pos():p.steamChest().getFirst();
        var from=p.sections().getFirst().pos();
        double x=j.getX()+.5,y=j.getY()+.5,z=j.getZ()+.5;
        double towardX=from.getX()-j.getX(),towardZ=from.getZ()-j.getZ();
        double distance=Math.hypot(towardX,towardZ);
        if(distance>EPS){towardX/=distance;towardZ/=distance;}
        double cx=from.getX()+.5-towardX*.49,cz=from.getZ()+.5-towardZ*.49;
        // Only the first adjacent installation cell carries the raised elbow.
        // The rest of the routed duct follows its installed bends below.
        for(var pipe:List.of(new AABB(x-.28,y+.08,z-.28,x+.28,y+2.13,z+.28),
                new AABB(Math.min(x,cx)-.25,y+1.61,Math.min(z,cz)-.25,Math.max(x,cx)+.25,y+2.13,Math.max(z,cz)+.25),
                new AABB(cx-.28,y+1.16,cz-.28,cx+.28,y+2.13,cz+.28))){
            var occupied=interferes(view,p,pipe);if(occupied!=null)return warning(occupied);
        }
        return null;
    }
    private static VoxelPlant.Obstruction warning(BlockPos p) {
        return new VoxelPlant.Obstruction(p,Component.translatable(SteamTrainBlock.TEXT+"shaft_clearance",p.getX(),p.getY(),p.getZ()));
    }
    private static @Nullable BlockPos interferes(VoxelPlant.Space view,SteamTrainLayout.Plan p,AABB a){
        for(var q:BlockPos.betweenClosed(BlockPos.containing(a.minX,a.minY,a.minZ),BlockPos.containing(a.maxX-EPS,a.maxY-EPS,a.maxZ-EPS))){
            if(p.assembled().contains(q))continue;
            var x=view.shape(q);if(x.isEmpty())continue;
            if(!p.fields().isEmpty()&&q.equals(p.fields().getLast().above())){
                var fitted=view.state(q);
                if(fitted!=null&&(Conduits.raw(fitted)==LoomPart.Kind.CABLE||Conduits.is(fitted)))
                    x=Shapes.join(x,TERMINAL_SLOT,BooleanOp.ONLY_FIRST);
            }
            if(x.isEmpty())continue;
            var loX=Math.max(0,a.minX-q.getX());var hiX=Math.min(1,a.maxX-q.getX());
            var loY=Math.max(0,a.minY-q.getY());var hiY=Math.min(1,a.maxY-q.getY());
            var loZ=Math.max(0,a.minZ-q.getZ());var hiZ=Math.min(1,a.maxZ-q.getZ());
            if(hiX-loX>EPS&&hiY-loY>EPS&&hiZ-loZ>EPS&&
               Shapes.joinIsNotEmpty(x,Shapes.box(loX,loY,loZ,hiX,hiY,hiZ),BooleanOp.AND))return q.immutable();
        }
        return null;
    }
    private SteamTrainCastingSpace(){}
}
