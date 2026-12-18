package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/// Draw one continuous cylinder per seated line. The sheet bends from the entry
/// tangent around the crown, in the part of the three rows that actually overlaps.
final class PlateRollMotion {
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/plate_roll.png");
    static final KineticSkin iron=KineticSkin.cut(0,0,4,4),shine=KineticSkin.cut(4,0,8,4),bronze=KineticSkin.cut(8,0,12,4),sheet=KineticSkin.cut(12,0,16,4);
    static void draw(PoseStack.Pose base,VertexConsumer v,HydroKinetics.State s){
        int[] a=s.gearWheels;
        for(int i=0;i+7<a.length;i+=8){
            if(a[i+1]>s.gear)continue;
            int x=a[i]*16,y=a[i+1]*16,z=a[i+2]*16,n=a[i+4],packed=a[i+5],code=(packed+1)/3,type=packed-code*3,profile=code%3;
            if(n<1||n>512)continue;float register=code==0?0:(code/3-1)*2.25f;
            var axis=Direction.from3DDataValue(a[i+3]);var p=base.copy();p.translate(x,y,z);
            var eye=s.eye.relativeTo(x,y,z);
            if(axis.getAxis()==Direction.Axis.Z){p.rotateDegrees(Axis.YP,-90);eye=new SolidView(eye.z(),eye.y(),-eye.x());}
            float end=16*n-8,mid=(end-8)/2;double phase=(type==0?0:type*Math.IEEEremainder(s.gearTurns,1.)*360);
            // Faceted forged roller, shared body across seams, visible journals
            // with only one narrow highlight strip rotating around the shell.
            var rot=p.copy();rot.rotateDegrees(Axis.XP,(float)phase);var ve=eye.pitched(phase);
            KineticSkin.box(rot,v,s.lightCoords,ve,-10,-1.65f,-1.65f,end+2,1.65f,1.65f,iron,bronze);
            for(int face=0;face<4;face++){var side=rot.copy();side.rotateDegrees(Axis.XP,face*45);var ce=ve.pitched(face*45.);
                if(profile==0)KineticSkin.box(side,v,s.lightCoords,ce,-7.95f,-3.45f,-1.41f,end-.05f,3.45f,1.41f,face==2?shine:iron,shine);
                else{
                    // The center track passes over the raised die and into the lower grooves.
                    float outside=profile==1?2.72f:3.55f,inner=profile==1?4.45f:2.43f;
                    KineticSkin.box(side,v,s.lightCoords,ce,-7.95f,-outside,-outside*.41f,-2.55f+register,outside,outside*.41f,iron,shine);
                    KineticSkin.box(side,v,s.lightCoords,ce,-2.55f+register,-inner,-inner*.41f,2.55f+register,inner,inner*.41f,face==2?shine:iron,shine);
                    KineticSkin.box(side,v,s.lightCoords,ce,2.55f+register,-outside,-outside*.41f,end-.05f,outside,outside*.41f,iron,shine);
                }}
            if(!s.far)for(int lane=1;lane<n;lane++)KineticSkin.box(rot,v,s.lightCoords,ve,16*lane-8.3f,-1.46f,-3.55f,16*lane-7.7f,1.46f,3.55f,shine,iron);
            int pieces=Math.min(a[i+7],s.plateSheets-a[i+6]);if(type!=-1||s.plateFlow<=0||pieces<1)continue;
            if(s.plateGauge==4){
                if(profile!=1)continue;float travel=(float)(1-s.plateFlow)*7;float side=((a[i+6]&1)==0?4.5f:-4.5f)+register;
                KineticSkin.box(p,v,s.lightCoords,eye,side-1.25f,-4.2f,-8+travel,side+1.25f,-2.1f,4.4f+travel,iron,shine);
                if((a[i+6]&1)==0&&travel>3)for(float z0:new float[]{-5,1})KineticSkin.box(p,v,s.lightCoords,eye,side,-4.7f,z0+travel,16-side,-4,z0+travel+.8f,iron,bronze);
                continue;
            }if(s.plateGauge==3){
                if(profile!=1)continue;
                float travel=(float)(1-s.plateFlow)*6;
                KineticSkin.box(p,v,s.lightCoords,eye,-5.5f+register,-4.4f,-8+travel,5.5f+register,-3.9f,2+travel,sheet,shine);
                for(float lip:new float[]{-5.5f,5.0f})KineticSkin.box(p,v,s.lightCoords,eye,lip+register,-4,-8+travel,lip+register+.6f,-1.5f,2+travel,bronze,shine);
                continue;
            }if(profile!=0)continue;
            int lanes=pieces;float from=-7.3f,to=from+16*lanes-1.3f;
            int count=s.far?5:9;double angle=s.plateGauge==2?201:78,progress=1-s.plateFlow;
            for(int j=0;j<count;j++){double theta=-95+(angle*(.33+.67*progress))*j/(count-1.);
                var bend=p.copy();bend.rotateDegrees(Axis.XP,(float)theta);var pos=eye.pitched(theta);float half=(float)(Math.abs(angle)*Math.PI/180*4.45/count/2+.17);
                KineticSkin.box(bend,v,s.lightCoords,pos,from,4.05f,-half,to,4.48f,half,sheet,shine);}
        }
    }
    private PlateRollMotion(){}
}
