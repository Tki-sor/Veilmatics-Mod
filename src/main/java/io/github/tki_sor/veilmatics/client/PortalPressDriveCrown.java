package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.PortalPressMotion;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;

/// The open machine crown exposes the actual keyed through-shaft, one paired
/// eccentric for each installed die, and the rigid rod down to its ram ear.
/// Coordinates start in the crown block at the real die axis, not at the
/// nearest decorative style slot or at the midpoint of the bridge.
final class PortalPressDriveCrown {
    private PortalPressDriveCrown(){}

    private record Metal(int deep,int iron,int face,int burnished,int brass,int oldBrass){}
    private static final Metal GRAY=new Metal(0xff404747,0xff576363,0xff717777,0xffa0a7a7,0xffa39786,0xff78736b);
    private static final Metal STEEL=new Metal(0xff29414b,0xff48616b,0xff607a81,0xff8ca0a1,0xffb4784c,0xff805d46);
    private record Rod(AssemblyGeometry.Plan shank,AssemblyGeometry.Plan head,AssemblyGeometry.Plan shoePin){}
    private record StationKey(int span,boolean gray){}
    private static final ConcurrentHashMap<StationKey,Rod> RODS=new ConcurrentHashMap<>();
    private static final AssemblyGeometry.Plan[][] ECCENTRICS={
        {eccentric(PortalPressMotion.radius(2),false),eccentric(PortalPressMotion.radius(3),false),eccentric(PortalPressMotion.radius(4),false)},
        {eccentric(PortalPressMotion.radius(2),true),eccentric(PortalPressMotion.radius(3),true),eccentric(PortalPressMotion.radius(4),true)}
    };
    private static final AssemblyGeometry.Plan[] STRAIGHT={straight(false),straight(true)};
    record Plan(AssemblyGeometry.Plan shaft){}

    /// The bridge has already passed the structural survey. Its frame mesh
    /// owns the fixed bearings; this path draws only the moving axle.
    /// Any interrupted list still gives separate axle pieces, never an
    /// invented span across coordinates absent from a survey or guide.
    static Plan crown(List<Integer> installedCrownX,boolean gray){
        var crown=installedCrownX.stream().distinct().sorted().toList();
        var shaft=new Builder();
        var m=metal(gray);
        var steel=shaft.part("portal_crown_machined_shaft",Layer.WORKING);
        var key=shaft.part("portal_crown_axial_key",Layer.WORKING);

        for(int first=0;first<crown.size();){
            int last=first;
            while(last+1<crown.size()&&crown.get(last+1)==crown.get(last)+1)last++;
            int from=crown.get(first),to=crown.get(last);
            steel.tube(m.face(),x(from-.43),x(to+.43),.069,0,12,true,true);
            key.box(m.burnished(),from-.39,.064,-.009,to+.39,.077,.009);
            first=last+1;
        }
        steel.finish();key.finish();
        return new Plan(paint(shaft,gray));
    }

    static void shaft(PoseStack pose,SubmitNodeCollector out,Plan crown,double angle,Mode mode,
                      boolean gray,boolean detail,double top,int light){
        rock(pose,out,crown.shaft(),mode,detail,top,light,PortalPressMotion.SHAFT_CENTER,0,angle);
    }

    /// Only called at the real selected straight inlet, already aligned so
    /// local positive X points out of the fitting and the origin is the flywheel.
    /// The inner end overlaps the crown shaft through its existing end journal.
    static void straightCoupling(PoseStack pose,SubmitNodeCollector out,double angleDegrees,
                                 Mode mode,boolean gray,boolean detail,double top,int light){
        rock(pose,out,STRAIGHT[gray?1:0],mode,detail,top,light,0,0,Math.toRadians(angleDegrees));
    }

    /// One real installed die station. Rotating about X changes only the rod's
    /// orientation. The machined shank and its integral ends keep a constant
    /// length; no frame ever stretches a rod or moves a real hinge off-axis.
    static void station(PoseStack pose,SubmitNodeCollector out,int span,double localBedY,double progress,
                        Mode mode,boolean gray,boolean detail,double top,int light){
        var eccentric=ECCENTRICS[gray?1:0][span<=2?0:span==3?1:2];
        stationWithThrow(pose,out,span,localBedY,progress,mode,gray,detail,top,light,eccentric);
    }

    /// A different real crest can cast its own eccentric around the same
    /// key and pin. Rod dimensions, spindle travel and sectioning stay shared.
    static void stationWithThrow(PoseStack pose,SubmitNodeCollector out,int span,double localBedY,double progress,
                                 Mode mode,boolean gray,boolean detail,double top,int light,
                                 AssemblyGeometry.Plan eccentric){
        if(mode==Mode.RAW)return;
        // Section viewers may share a fractional ceiling. Ordinary world
        // drawing skips the exact clipping path when a full part is visible.
        var parts=RODS.computeIfAbsent(new StationKey(span,gray),k->rod(k.span(),k.gray()));
        double shaftY=PortalPressMotion.SHAFT_CENTER,angle=PortalPressMotion.angle(progress);
        double z=PortalPressMotion.pinZ(span,progress);
        double high=PortalPressMotion.pinY(0,span,progress);
        double low=PortalPressMotion.slideBottom(localBedY,span,PortalPressMotion.displacement(span,progress))
                +PortalPressMotion.SHOE_PIN;
        double rodAngle=Math.atan2(z,high-low);
        rock(pose,out,eccentric,mode,detail,top,light,shaftY,0,angle);
        rock(pose,out,parts.shank(),mode,detail,top,light,low,0,rodAngle);
        // Cylindrical eyes stay on the true cross-shaft axes; the lower
        // eye's brackets belong to the backed-up ram, not to this cast rod.
        rock(pose,out,parts.head(),mode,detail,top,light,high,z,0);
        rock(pose,out,parts.shoePin(),mode,detail,top,light,low,0,0);
    }

    private static AssemblyGeometry.Plan straight(boolean gray){
        var m=metal(gray);
        var b=new Builder();
        double reach=PortalPressDriveGeometry.WHEEL_OUTWARD;
        b.part("portal_real_straight_drive_journal",Layer.WORKING)
            .tube(m.iron(),x(-reach-.592),x(.50-reach),.066,0,12,true,true)
            .tube(m.face(),x(-reach-.594),x(-reach-.517),.092,.067,12,true,true)
            .tube(m.oldBrass(),x(-.148),x(-.116),.096,.067,12,true,true)
            .tube(m.brass(),x(.110),x(.141),.093,.067,12,true,true)
            .box(m.burnished(),.113,.063,-.012,.157,.080,.012).finish();
        return paint(b,gray);
    }

    private static AssemblyGeometry.Plan eccentric(double r,boolean gray){
        var m=metal(gray);
        var b=new Builder();
        var thrower=b.part("portal_split_eccentric_cheeks",Layer.WORKING);
        // Two tapered forged cheeks straddle the real rod eye. The dark
        // recess between them is a hole, not a painted fake bearing face.
        for(int side:new int[]{-1,1}){
            double a=side==1?.098:-.140,c=side==1?.140:-.098,h=(a+c)*.5;
            thrower.tube(m.deep(),p(a,0,0),p(c,0,0),.144,.070,16,true,true)
                .beam(m.iron(),p(h,.079,0),p(h,r-.027,0),.107,.042)
                .tube(m.iron(),p(a,r,0),p(c,r,0),.071,.042,14,true,true)
                .tube(m.deep(),p(a,-.074,0),p(c,-.074,0),.087,.010,12,true,true);
        }
        thrower.finish();
        b.part("portal_eccentric_captive_pin",Layer.WORKING)
            .tube(m.oldBrass(),p(-.160,r,0),p(.160,r,0),.042,0,14,true,true)
            .tube(m.brass(),p(-.165,r,0),p(-.140,r,0),.058,.014,12,true,true)
            .tube(m.brass(),p(.140,r,0),p(.165,r,0),.058,.014,12,true,true).finish();
        return paint(b,gray);
    }

    private static Rod rod(int span,boolean gray){
        double length=PortalPressMotion.rodLength(span);
        var m=metal(gray);
        var b=new Builder();
        var steel=b.part("portal_rigid_forged_rod",Layer.WORKING);
        // The I-web is one forging, with machined leading shoulders. At
        // higher crown levels the part is genuinely longer, not a resized
        // animation pushed under the fixed bearing.
        steel.box(m.deep(),-.040,.055,-.038,.040,length-.055,.038)
            .box(m.iron(),-.082,.080,-.044,-.047,length-.080,.044)
            .box(m.iron(),.047,.080,-.044,.082,length-.080,.044)
            .box(m.face(),-.082,.080,-.045,.082,length-.080,-.035)
            .box(m.face(),-.082,.080,.035,.082,length-.080,.045);
        var flanges=b.detail("portal_rod_forged_ribs",Layer.WORKING);
        for(double z:new double[]{-.044,.044})
            flanges.beam(m.burnished(),p(-.053,.082,z),p(-.045,length-.082,z),.010,.008)
                .beam(m.burnished(),p(.053,.082,z),p(.045,length-.082,z),.010,.008);
        for(double y:new double[]{.048,length-.105})
            steel.box(m.iron(),-.086,y,-.044,.086,y+.057,.044);
        steel.finish();flanges.finish();

        var head=new Builder();
        head.part("portal_rigid_rod_split_eye",Layer.WORKING)
            .tube(m.iron(),x(-.093),x(.093),.073,.042,14,true,true)
            .tube(m.oldBrass(),x(-.094),x(-.078),.067,.042,12,true,true)
            .tube(m.brass(),x(.078),x(.094),.067,.042,12,true,true).finish();
        var bottom=new Builder();
        bottom.part("portal_rod_crosshead_pin",Layer.WORKING)
            .tube(m.iron(),x(-.102),x(.102),.061,.035,12,true,true)
            .tube(m.brass(),x(-.129),x(.129),.035,0,12,true,true).finish();
        return new Rod(paint(b,gray),paint(head,gray),paint(bottom,gray));
    }

    private static Metal metal(boolean gray){return gray?GRAY:STEEL;}
    private static Point x(double x){return p(x,0,0);}
    private static Point p(double x,double y,double z){return new Point(x,y,z);}
    private static AssemblyGeometry.Plan paint(Builder b,boolean gray){
        var plan=b.build();
        return gray?plan:PortalPressFinish.bake(plan);
    }

    static void rock(PoseStack pose,SubmitNodeCollector out,AssemblyGeometry.Plan form,Mode mode,
                             boolean detail,double top,int light,double y,double z,double angle){
        if(form.isEmpty()||mode==Mode.RAW)return;
        pose.pushPose();
        pose.translate(0,y,z);
        if(angle==0 || angle==Math.TAU){
            MachineAssemblyView.world(pose,out,form,mode,detail,top-y,light);
        }else{
            pose.rotateDegrees(Axis.XP,(float)Math.toDegrees(angle));
            var lim=form.bounds();
            double c=Math.cos(angle),s=-Math.sin(angle),target=top-y;
            double highest=c*(c>=0?lim.max().y():lim.min().y())+s*(s>=0?lim.max().z():lim.min().z());
            double lowest=c*(c>=0?lim.min().y():lim.max().y())+s*(s>=0?lim.min().z():lim.max().z());
            if(mode==Mode.EXPLODED || highest<=target || Double.isNaN(top)){
                MachineAssemblyView.world(pose,out,form,mode,detail,Double.POSITIVE_INFINITY,light);
            }else if(lowest<target){
                // Cut against the real horizontal plane after the hinge
                // turns. The finite ceiling path keeps UVs and drilled
                // holes; it never rebuilds or stretches solid geometry.
                for(var batch:form.batches(mode,false)){
                    var sheet=batch.sheet()==null?LiquidMesh.SPRITE:batch.sheet();
                    out.submitCustomGeometry(pose,RenderTypes.entitySolid(sheet),
                        (frame,vertices)->clip(batch,detail,frame,vertices,light,c,s,target));
                }
            }
        }
        pose.popPose();
    }

    private static void clip(Batch batch,boolean detail,PoseStack.Pose pose,VertexConsumer out,
                             int light,double cos,double minusSin,double top){
        float[][] polygon=new float[5][5],corners=new float[4][5];
        double[] heights=new double[4];
        for(var p:batch.pieces()){
            var mesh=p.shape();
            if(!detail&&mesh.detail())continue;
            var o=p.offset();
            for(int f=0;f<mesh.faces();f++){
                for(int v=0;v<4;v++){
                    var a=corners[v];
                    a[0]=(float)o.x()+mesh.position(f,v,0);
                    a[1]=(float)o.y()+mesh.position(f,v,1);
                    a[2]=(float)o.z()+mesh.position(f,v,2);
                    a[3]=mesh.sheet()==null?LiquidMesh.WHITE:mesh.u(f,v);
                    a[4]=mesh.sheet()==null?LiquidMesh.WHITE:mesh.v(f,v);
                    heights[v]=a[1]*cos+a[2]*minusSin-top;
                }
                int n=0;
                for(int current=0,last=3;current<4;last=current++){
                    double a=heights[last],b=heights[current];
                    if((a<=0)!=(b<=0)){
                        float t=(float)(a/(a-b));
                        for(int k=0;k<5;k++)polygon[n][k]=corners[last][k]+t*(corners[current][k]-corners[last][k]);
                        n++;
                    }
                    if(b<=0)System.arraycopy(corners[current],0,polygon[n++],0,5);
                }
                if(n<3)continue;
                int rgb=mesh.color(f);
                float nx=mesh.normal(f,0),ny=mesh.normal(f,1),nz=mesh.normal(f,2);
                if(n==4){
                    for(int i=0;i<4;i++)vertex(pose,out,polygon[i],light,rgb,nx,ny,nz);
                }else for(int i=1;i+1<n;i++){
                    vertex(pose,out,polygon[0],light,rgb,nx,ny,nz);
                    vertex(pose,out,polygon[i],light,rgb,nx,ny,nz);
                    vertex(pose,out,polygon[i+1],light,rgb,nx,ny,nz);
                    vertex(pose,out,polygon[i+1],light,rgb,nx,ny,nz);
                }
            }
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,float[] p,int light,int color,
                               float nx,float ny,float nz){
        out.addVertex(pose,p[0],p[1],p[2]).setColor(color).setUv(p[3],p[4])
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
    }
}
