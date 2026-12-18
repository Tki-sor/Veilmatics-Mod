package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import io.github.tki_sor.veilmatics.server.PortalCPressCastProfile.Finish;

/// Two presentations of the same actual shallow test article. Coordinates
/// are centered on the lower tool in X/Z and its cell floor in Y. Every
/// occupied box has a real responsible structural cell; nothing auto-fills
/// the open throat or any unoccupied span of the ordinary modular press.
public final class PortalPressArtProfile {
    public enum Variant { THICK_BODY, LARGE_WHEEL }
    public enum Group { BASE, BACK, HEAD, GUIDE }
    public record Solid(Group group,AABB box,Finish material,int ownerY,int ownerZ) {}
    private static final double HEAD_AXIS=3.5, BORE_HALF=.105, CAM_WINDOW=.23;
    private static final List<Solid> A=build(Variant.THICK_BODY), B=build(Variant.LARGE_WHEEL);
    private PortalPressArtProfile(){}

    public static List<Solid> solids(Variant variant){return variant==Variant.LARGE_WHEEL?B:A;}

    /// Only the toe and heel grow through the seam into an installed neighbor.
    /// The same outline serves collisions, construction ghosts and the cached mesh.
    /// A shaft crossing a blank cell carries no ram, cam housing or slide ways.
    private static final List<List<Solid>> LINE=makeColumns();
    public static List<Solid> solids(Variant v,boolean active,boolean leftConnected,boolean rightConnected){
        return LINE.get(v.ordinal()*8+(active?4:0)+(leftConnected?2:0)+(rightConnected?1:0));
    }
    private static List<List<Solid>> makeColumns(){
        var columns=new ArrayList<List<Solid>>();
        for(var variant:Variant.values())for(int bits=0;bits<8;bits++){
            boolean active=(bits&4)!=0,left=(bits&2)!=0,right=(bits&1)!=0;
            var pieces=new ArrayList<Solid>();
            for(var s:solids(variant)){
                if(s.group==Group.BASE){
                    var b=s.box;
                    // Recess only the upright web of a long footing; the toe, bolting flange
                    // and table remain at their approved single-machine datums.
                    boolean web=(left||right)&&s.material==Finish.CAST&&b.minY<-.8&&b.maxY<-.20;
                    double front=b.minZ+(web&&s.ownerZ==0?.068:0),back=b.maxZ-(web&&s.ownerZ==1?.062:0);
                    pieces.add(new Solid(s.group,new AABB(left?-.5:b.minX,b.minY,front,
                        right?.5:b.maxX,b.maxY,back),s.material,s.ownerY,s.ownerZ));
                }else if(active)pieces.add(s);
            }
            if(active){
                // The cast head picks up the same rear sill present in the
                // neighboring plain shaft bay. It stays behind the crank.
                add(pieces,Group.HEAD,Finish.CAST,3,0,-.5,3.26,.383,.5,3.65,.5);
                add(pieces,Group.BACK,Finish.CAST,3,1,-.5,3.24,.5,.5,3.69,1.234);
            }else{
                // A bolted shaft spine behind the crank bore, carried by actual
                // steel members. A missing rear post is omitted by its owner.
                add(pieces,Group.HEAD,Finish.CAST,3,0,-.5,3.26,.383,.5,3.65,.5);
                add(pieces,Group.HEAD,Finish.MACHINED,3,0,-.5,3.65,.411,.5,3.681,.5);
                add(pieces,Group.BACK,Finish.CAST,3,1,-.5,3.24,.5,.5,3.69,1.234);
                for(int y=0;y<3;y++){
                    add(pieces,Group.BACK,Finish.CAST,y,1,-.318,y,.794,.318,y+1,1.313);
                    add(pieces,Group.BACK,Finish.SHADOW,y,1,-.389,y,.958,.389,y+1,1.151);
                }
                add(pieces,Group.BACK,Finish.CAST,0,1,-.412,0,.619,.412,.178,1.401);
                add(pieces,Group.BACK,Finish.CAST,2,1,-.377,2.83,.685,.377,3,1.383);
                add(pieces,Group.BACK,Finish.CAST,3,1,-.377,3,.685,.377,3.24,1.383);
            }
            if(left||right){
                // Longitudinal machined lip and a recessed shadow line in the rear crown.
                // Both stop with their real crown owner, even when a neighbouring post is absent.
                add(pieces,Group.BACK,Finish.SHADOW,3,1,-.5,3.507,1.234,.5,3.552,1.241);
                add(pieces,Group.BACK,Finish.MACHINED,3,1,-.5,3.552,1.234,.5,3.570,1.257);
                if(!active){
                    // Each standing empty-bay column visibly carries the shaft sill, not a phantom die.
                    for(int side:new int[]{-1,1}){
                        double x0=side<0?-.404:.300,x1=side<0?-.300:.404;
                        add(pieces,Group.BACK,Finish.CAST,2,1,x0,2.735,.890,x1,2.925,1.170);
                        add(pieces,Group.BACK,Finish.SHADOW,0,1,x0,.177,.900,x1,.276,1.170);
                    }
                }
            }
            columns.add(List.copyOf(pieces));
        }
        return List.copyOf(columns);
    }

    /// A separate real cabinet owns these fittings. The signed side comes
    /// from the accepted cabinet, not from the camera or current power end.
    /// This does not change the normal bare body or assign a phantom seat.
    public static List<Solid> cabinetMount(int side){
        if(side!=1&&side!=-1)return List.of();
        var out=new ArrayList<Solid>();
        mount(out,side,Finish.CAST,.500,0,.59,1.493,.075,1.425);
        mount(out,side,Finish.MACHINED,.550,.075,.618,1.474,.096,1.403);
        for(double z:new double[]{.685,1.224}){
            // Shallow buttresses occupy only the cabinet's own cell; a
            // real floor, cable trench or machine below is never hidden.
            mount(out,side,Finish.SHADOW,.500,0,z,.790,.027,z+.101);
            mount(out,side,Finish.CAST,.500,.027,z,.713,.055,z+.101);
        }
        return List.copyOf(out);
    }
    private static void mount(List<Solid> out,int side,Finish finish,double x0,double y0,double z0,double x1,double y1,double z1){
        add(out,Group.BASE,finish,0,1,side>0?x0:-x1,y0,z0,side>0?x1:-x0,y1,z1);
    }
    private static List<Solid> build(Variant variant){
        var out=new ArrayList<Solid>();
        var large=variant==Variant.LARGE_WHEEL;
        // The two real footing blocks read as one heavy shoe instead of a
        // clearance box beneath each tool. All y >= 0 front work is separate.
        for(int z=0;z<=1;z++){
            double low=z==0?-.493:.5,high=z==0?.5:1.491;
            add(out,Group.BASE,Finish.DARK,-1,z,-.475,-.965,low,.475,-.845,high);
            // One deep mass above the narrow foot, not three equal trays.
            add(out,Group.BASE,Finish.CAST,-1,z,-.496,-.845,low,.496,-.210,high);
            add(out,Group.BASE,Finish.SHADOW,-1,z,-.478,-.210,low+(z==0?.024:0),.478,-.125,high-(z==1?.030:0));
            add(out,Group.BASE,Finish.CAST,-1,z,-.463,-.125,low+(z==0?.040:0),.463,0,high-(z==1?.043:0));
        }
        // Foundry-cast inward waist and outward shoulder profile. Six slices
        // per real block make the bend legible as a pixel stair, not a stack
        // of equal column modules. Root, waist and shoulders are fused.
        double[][] a={{0,.50,1.445,.482},{.46,.61,1.425,.464},{.90,.718,1.395,.451},
            {1.30,.762,1.391,.451},{1.67,.767,1.393,.451},{2.06,.719,1.421,.451},
            {2.39,.611,1.470,.463},{2.72,.50,1.482,.480},{3.0,.50,1.481,.493},
            {3.45,.50,1.448,.486},{3.69,.50,1.337,.473},{3.84,.56,1.15,.45}};
        double[][] b={{0,.50,1.468,.493},{.37,.53,1.441,.477},{.78,.62,1.380,.458},
            {1.20,.695,1.361,.435},{1.57,.720,1.372,.429},{1.91,.680,1.404,.451},
            {2.28,.560,1.469,.481},{2.65,.50,1.490,.495},{3.0,.50,1.485,.495},
            {3.42,.50,1.425,.493},{3.67,.50,1.307,.476},{3.81,.52,1.15,.45}};
        var curve=large?b:a;
        double ceiling=curve[curve.length-1][0];
        for(int seg=0;seg<24;seg++){
            double y=seg/6d,top=Math.min((seg+1)/6d,ceiling);if(y>=top)break;
            double mid=(y+top)*.5;
            double inner=read(curve,1,mid),outer=read(curve,2,mid),w=read(curve,3,mid);
            int owner=seg/6;
            add(out,Group.BACK,Finish.CAST,owner,1,-w,y,inner,w,top,outer);
            // The two cast gussets are load paths, not stacked stripes.
            // Their broad roots contact the actual shoe; each taper finishes
            // inside its shoulder. Quiet face, one continuous angled edge.
            if(y<2.84){
                double f=Math.clamp(mid/2.84,0,1);
                double leading=Math.max(.50,inner-.10*(1-f));
                double trailing=Math.min(outer,leading+.44*(1-f)+.095);
                double face=Math.min(.497,w+.040+.008*(1-f));
                // A thin rubbed rim follows the *existing* outer gusset into
                // its shoulder. Split its steel face instead of a painted-on
                // coplanar strip; no new collision or decorative bolts.
                double rim=trailing-(y<.32||y>2.33?0:.036);
                add(out,Group.BACK,Finish.CAST,owner,1,-face,y,leading,-w,top,rim);
                add(out,Group.BACK,Finish.CAST,owner,1,w,y,leading,face,top,rim);
                add(out,Group.BACK,Finish.MACHINED,owner,1,-face,y,rim,-w,top,trailing);
                add(out,Group.BACK,Finish.MACHINED,owner,1,w,y,rim,face,top,trailing);
            }
        }
        // Strong cheek pieces are sliced around the actual shaft bore. The
        // central x±.23 slot stays open from the top inspection skin down
        // past the crank pin, and the short rod can pivot between the jaws.
        double nose=large?-.495:-.459;
        for(int side:new int[]{-1,1}){
            double x0=side<0?-.494:CAM_WINDOW,x1=side<0?-CAM_WINDOW:.494;
            double y0=large?2.49:2.65,rear=large?.50:.5;
            // Take a true bevel out of the two hanging cheeks, increasingly
            // recessed toward the short slide. The cam slot stays through
            // the head and its course does not gain new solid volume.
            double[] lows={y0,2.742,2.826,2.912,3};
            double[] lips={.242,.173,.109,.049};
            for(int i=0;i<lips.length;i++)if(lows[i]<lows[i+1])
                add(out,Group.HEAD,i==0?Finish.SHADOW:Finish.CAST,2,0,x0,lows[i],nose+lips[i],x1,lows[i+1],rear);
            // Real keyed side shaft: hole x-through, true bore at 3.5/0.
            add(out,Group.HEAD,Finish.CAST,3,0,x0,3,nose+.026,x1,HEAD_AXIS-BORE_HALF,rear);
            add(out,Group.HEAD,Finish.SHADOW,3,0,x0,HEAD_AXIS-BORE_HALF,nose,x1,HEAD_AXIS+BORE_HALF,-BORE_HALF);
            add(out,Group.HEAD,Finish.CAST,3,0,x0,HEAD_AXIS-BORE_HALF,BORE_HALF,x1,HEAD_AXIS+BORE_HALF,rear);
            add(out,Group.HEAD,Finish.CAST,3,0,x0,HEAD_AXIS+BORE_HALF,nose,x1,3.756,rear);
            add(out,Group.HEAD,Finish.MACHINED,3,0,x0+.008,3.756,nose+.053,x1-.008,3.807,rear-.021);
            add(out,Group.HEAD,Finish.CAST,3,0,x0+.022,3.807,nose+.096,x1-.017,3.852,.448);
            add(out,Group.HEAD,Finish.CAST,3,0,x0+.031,3.852,nose+.140,x1-.028,large?3.873:3.909,.428);
        }
        // Side strips hold the cover together without a lid across the
        // observation well. The nearest strip never crosses the real cam.
        add(out,Group.HEAD,Finish.EDGE,3,0,-CAM_WINDOW,3.698,nose+.026,CAM_WINDOW,3.763,-.325);
        add(out,Group.HEAD,Finish.CAST,3,0,-CAM_WINDOW,3.763,nose+.043,CAM_WINDOW,3.842,-.346);
        add(out,Group.HEAD,Finish.CAST,3,0,-CAM_WINDOW,3.528,.367,CAM_WINDOW,3.831,.50);
        add(out,Group.HEAD,Finish.MACHINED,3,0,-CAM_WINDOW,3.831,.398,CAM_WINDOW,3.867,.50);
        // A lipped sliding keyway wraps each rigid moving shoe at its rear and sides.
        // The side liner starts beyond the .300 swept half-width; the back wall
        // starts beyond the 11/32 swept depth. Each shoe is anchored
        // in the matching rear member, never assigned to the front void.
        for(int y=1;y<=2;y++){
            double min=y==1?1.047:2,max=y==1?2:2.56;
            double mountMax=.813;
            for(int side:new int[]{-1,1}){
                double x0=side<0?-.441:.316,x1=side<0?-.316:.441;
                add(out,Group.GUIDE,Finish.SHADOW,y,1,x0,min,.373,x1,max,mountMax);
                double left=side<0?-.357:.302,right=side<0?-.302:.357;
                add(out,Group.GUIDE,Finish.CAST,y,1,left,min,.251,right,max,.414);
                // Replace the open sliver behind the shoe with a continuous
                // backing gib, no extra crosshead across the front of the throat.
                add(out,Group.GUIDE,Finish.SHADOW,y,1,side<0?-.364:.205,min,.346,
                        side<0?-.205:.364,max,.484);
                add(out,Group.GUIDE,Finish.MACHINED,y,1,side<0?-.345:.303,min,.242,
                        side<0?-.303:.345,max,.251);
                add(out,Group.GUIDE,Finish.EDGE,y,1,side<0?-.314:.303,min,.239,
                        side<0?-.303:.314,max,.242);
            }
        }
        return List.copyOf(out);
    }
    private static double read(double[][] keys,int axis,double y){
        for(int i=1;i<keys.length;i++)if(y<=keys[i][0]){
            var a=keys[i-1];var b=keys[i];var p=(y-a[0])/(b[0]-a[0]);
            return a[axis]+(b[axis]-a[axis])*p;
        }
        return keys[keys.length-1][axis];
    }
    private static void add(List<Solid> data,Group group,Finish finish,int y,int z,
                            double x0,double y0,double z0,double x1,double y1,double z1){
        if(x0<x1&&y0<y1&&z0<z1)data.add(new Solid(group,new AABB(x0,y0,z0,x1,y1,z1),finish,y,z));
    }
}
