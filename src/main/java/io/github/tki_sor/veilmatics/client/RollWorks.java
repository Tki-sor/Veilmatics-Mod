package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;

/// Four-high stand plotted around the real conveyor deck. Angular velocities
/// are obtained from one strip velocity; adjacent contacting rolls never scrub.
final class RollWorks {
    static final float BED=MillTooling.PASSLINE-8, WORK=MillTooling.WORK_R, BACK=MillTooling.BACKUP_R;
    private RollWorks(){}
    static void draw(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s){
        boolean copper=s.rollStock==2, finish=s.gear!=0;
        float pass=Math.clamp(s.rollPass,0,1);
        float thin=copper?.62F:finish?.78F:1.37F;
        float stockH=finish?1.37F:2.45F;
        float gap=s.rollStock==0?thin+.60F:thin+(stockH-thin)*Math.max(0,1-pass*6.5F);
        float upper=BED+gap+WORK,bottom=BED-WORK,spin=(float)(s.turns*Math.TAU), drive=spin*(WORK/BACK);
        int status=finish?0xff79a8a5:0xffb78258;
        barrel(p,o,s,upper,WORK,spin,false,status);
        barrel(p,o,s,bottom,WORK,-spin,false,status);
        barrel(p,o,s,upper+WORK+BACK+(s.raisedBackup?MillTooling.YOKE_LIFT:0),BACK,-drive,true,status);
        barrel(p,o,s,bottom-WORK-BACK,BACK,drive,true,status);
        if(s.rollStock!=0)stock(p,o,s,pass,copper,stockH,thin);
        if(s.filingAge>=0&&s.rollStock!=0)
            WorkDust.HOT.drawPixels(p,o,s.lightCoords,1.6F,BED+thin+.22F,-1.35F,Direction.NORTH,s.filingAge);
        var stop=s.rollStop;
        if(stop!=null)LiquidMesh.solid(s.eye,p,o,stop.light(s.lightCoords),3.8F,-5.3F,-5.20F,4.53F,-4.94F,-4.30F,stop.top(),stop.side(),stop.shade());
    }
    /// Working rolls are bright ground steel; the larger backing drums retain
    /// their dark forged finish. Shallow witness marks stay on the outside collars.
    private static void barrel(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float cy,float r,float angle,boolean backup,int mark){
        int n=s.far?8:12;
        float x=backup?MillTooling.BACKUP_HALF_WIDTH:MillTooling.WORK_HALF_WIDTH;
        // Sliding bearing chocks fill the mill windows around the four necks,
        // not across the strip. Their centers follow the same nip adjustment.
        if (!s.far) for (int side=-1;side<=1;side+=2){
            float h=backup?1.47F:.96F, w=backup?2.00F:1.39F;
            float a=side<0?-7.46F:5.94F, b=side<0?-5.94F:7.46F;
            LiquidMesh.solid(s.eye,p,o,s.lightCoords,a,cy-h,-w,b,cy+h,w,
                    backup?0xff6f8083:0xff657c82,backup?0xff435a61:0xff435662,0xff34474e);
        }
        float ca=(float)Math.cos(angle),sa=(float)Math.sin(angle);
        final float stepC=s.far?.70710678F:.86602540F,stepS=s.far?.70710678F:.5F;
        for(int i=0;i<n;i++){
            float cb=ca*stepC-sa*stepS,sb=sa*stepC+ca*stepS;
            float ny=(ca+cb)*.51F,nz=(sa+sb)*.51F;
            float y0=cy+r*ca,z0=r*sa,y1=cy+r*cb,z1=r*sb;
            if(ny*(s.eye.y()-cy)+nz*s.eye.z()>r*.90F){
                // Lighting is tied to normals, not the rotating segment index.
                float h=Math.clamp((ny*.79F-nz*.30F)*.5F+.5F,0,1);
                int wall=backup?tint(44,59,66,46,h):tint(84,104,109,75,h);
                strip(p,o,s,-x,x,y0,z0,y1,z1,ny,nz,wall);
                if(s.close){
                    int collar=i==0?mark:backup?0xff586970:0xff879798;
                    strip(p,o,s,-x-.39F,-x,y0,z0,y1,z1,ny,nz,collar);
                    strip(p,o,s,x,x+.39F,y0,z0,y1,z1,ny,nz,collar);
                }
            }
            if(!s.far){
                int side=s.eye.x()<0?-1:1;
                float face=side*(x+(s.close?.39F:0));
                float tube=backup?.68F:.50F,neck=side*7.77F;
                int end=tint(56,72,78,22,i==0?.9F:.2F);
                // A true annulus on the roll end; the round neck emerges through its bearing.
                ring(p,o,s,side,face,cy,r,tube,ca,sa,cb,sb,end);
                if(s.close&&ny*(s.eye.y()-cy)+nz*s.eye.z()>tube*.9F)
                    strip(p,o,s,Math.min(neck,face),Math.max(neck,face),cy+tube*ca,tube*sa,cy+tube*cb,tube*sb,ny,nz,0xff536973);
                if(s.close){
                    // The projecting cover reads as a real journal from the
                    // open side; one inked witness rides on its rotating boss.
                    ring(p,o,s,side,side*7.49F,cy,backup?1.17F:.84F,tube,ca,sa,cb,sb,backup?0xff617279:0xff78878a);
                    ring(p,o,s,side,neck,cy,tube,0,ca,sa,cb,sb,i<=1?mark:0xff788b8c);
                }
            }
            ca=cb;sa=sb;
        }
    }
    private static int tint(int r,int g,int b,int d,float f){int k=Math.round(d*f);return 0xff000000|((r+k)<<16)|((g+k)<<8)|(b+k);}
    private static void ring(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,int side,float x,float y,float r,float h,
                             float c,float a,float nc,float na,int ink){
        if(side<0){float t=c;c=nc;nc=t;t=a;a=na;na=t;}
        v(p,o,s,x,y+r*c,r*a,side,0,0,ink);v(p,o,s,x,y+r*nc,r*na,side,0,0,ink);
        v(p,o,s,x,y+h*nc,h*na,side,0,0,ink);v(p,o,s,x,y+h*c,h*a,side,0,0,ink);
    }
    static void strip(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float x0,float x1,float y0,float z0,float y1,float z1,float ny,float nz,int ink){
        v(p,o,s,x0,y0,z0,0,ny,nz,ink);v(p,o,s,x0,y1,z1,0,ny,nz,ink);
        v(p,o,s,x1,y1,z1,0,ny,nz,ink);v(p,o,s,x1,y0,z0,0,ny,nz,ink);
    }
    /// Retain the same billet throughout its paid pass. What is still on
    /// the entry table remains thick; only metal past the gap becomes strip.
    private static void stock(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float t,boolean copper,float h0,float h1){
        float w0=s.gear!=0?5.5F:4.45F,w1=copper?5.20F:s.gear!=0?5.7F:5.5F;
        float len0=s.gear!=0?5.85F:4.45F,len1=len0*h0*w0/(h1*w1);
        float tail=(1-t)*len0,head=-t*len1,y=BED+.045F;
        int top=copper?0xffc98a59:0xffa1b0b1,side=copper?0xff9e563a:0xff687780;
        float z=head;
        // Insert two stations where the material tapers; at either end of
        // the stroke omit the absent section instead of hiding the full item.
        for(int i=0;i<3;i++){
            float next=i==0?Math.min(tail,-.46F):i==1?Math.min(tail,.46F):tail;if(next<=z)continue;
            float a=Math.clamp((z+.46F)/.92F,0,1),b=Math.clamp((next+.46F)/.92F,0,1);
            float wa=(w1+(w0-w1)*a)*.5F, wb=(w1+(w0-w1)*b)*.5F;
            float ya=y+h1+(h0-h1)*a, yb=y+h1+(h0-h1)*b;
            v(p,o,s,-wa,ya,z,0,1,0,top);v(p,o,s,-wb,yb,next,0,1,0,top);
            v(p,o,s,wb,yb,next,0,1,0,top);v(p,o,s,wa,ya,z,0,1,0,top);
            for(int l=-1;l<=1;l+=2){
                if(l*s.eye.x()<0)continue;
                float xa=l*wa,xb=l*wb;
                if(l<0){v(p,o,s,xa,y,z,l,0,0,side);v(p,o,s,xb,y,next,l,0,0,side);
                    v(p,o,s,xb,yb,next,l,0,0,side);v(p,o,s,xa,ya,z,l,0,0,side);}
                else{v(p,o,s,xa,ya,z,l,0,0,side);v(p,o,s,xb,yb,next,l,0,0,side);
                    v(p,o,s,xb,y,next,l,0,0,side);v(p,o,s,xa,y,z,l,0,0,side);}
            }
            if(z==head){v(p,o,s,wa,y,z,0,0,-1,side);v(p,o,s,-wa,y,z,0,0,-1,side);
                v(p,o,s,-wa,ya,z,0,0,-1,side);v(p,o,s,wa,ya,z,0,0,-1,side);}
            if(next==tail){v(p,o,s,-wb,y,next,0,0,1,side);v(p,o,s,wb,y,next,0,0,1,side);
                v(p,o,s,wb,yb,next,0,0,1,side);v(p,o,s,-wb,yb,next,0,0,1,side);}
            z=next;
        }
    }
    private static void v(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float x,float y,float z,float nx,float ny,float nz,int ink){
        o.addVertex(p,x,y,z).setColor(ink).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(s.lightCoords).setNormal(p,nx,ny,nz);
    }
}
