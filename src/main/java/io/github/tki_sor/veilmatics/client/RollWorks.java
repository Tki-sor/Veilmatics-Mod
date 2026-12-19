package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
import net.minecraft.client.renderer.texture.OverlayTexture;
import io.github.tki_sor.veilmatics.simulation.RolledSection;

/// Four-high stand plotted around the real conveyor deck. Angular velocities
/// are obtained from one strip velocity; adjacent contacting rolls never scrub.
final class RollWorks {
    static final float BED=MillTooling.PASSLINE-8, WORK=MillTooling.WORK_R, BACK=MillTooling.BACKUP_R;
    private RollWorks(){}
    static void draw(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s){
        boolean copper=s.rollStock==2, finish=s.gear!=0;
        float pass=Math.clamp(s.rollPass,0,1);
        var from=finish?RolledSection.BLANK:RolledSection.INGOT;
        var to=finish?RolledSection.PLATE:copper?RolledSection.COPPER_STRIP:RolledSection.BLANK;
        // The carrier is the datum. Do not lift the opening and then draw an
        // airborne billet to meet it. A cold mill does not shower hot sparks.
        // A set of screws moves only when adjusted, not on every billet.
        // Rough blanks and narrower copper strip leave the same nip.
        float gap=finish?RolledSection.PLATE.height:RolledSection.BLANK.height;
        float upper=BED+gap+WORK,bottom=BED-WORK,spin=(float)(s.turns*Math.TAU), drive=spin*(WORK/BACK);
        int status=finish?0xff79a8a5:0xffb78258;
        barrel(p,o,s,upper,WORK,spin,false,status);
        barrel(p,o,s,bottom,WORK,-spin,false,status);
        barrel(p,o,s,upper+WORK+BACK+(s.raisedBackup?MillTooling.YOKE_LIFT:0),BACK,-drive,true,status);
        barrel(p,o,s,bottom-WORK-BACK,BACK,drive,true,status);
        if(s.rollStock!=0)stock(p,o,s,pass,copper,from,to);
        var stop=s.rollStop;
        if(stop!=null){
            float x=s.millDriveLeft?15F:-15F;
            // Inset in the actual delivery-side upright instead of a light
            // suspended over the strip after the casting was enlarged.
            LiquidMesh.solid(s.eye,p,o,stop.light(s.lightCoords),x-.62F,-4.25F,-7.62F,
                    x+.62F,-3.88F,-7.50F,stop.top(),stop.side(),stop.shade());
        }
    }
    /// Working rolls are bright ground steel; the larger backing drums retain
    /// their dark forged finish. Shallow witness marks stay on the outside collars.
    private static void barrel(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float cy,float r,float angle,boolean backup,int mark){
        int n=s.far?12:20;
        float x=backup?MillTooling.BACKUP_HALF_WIDTH:MillTooling.WORK_HALF_WIDTH;
        // Sliding bearing chocks fill the mill windows around the four necks,
        // not across the strip. Their centers follow the same nip adjustment.
        if (!s.far) for (int side=-1;side<=1;side+=2){
            float h=backup?3.75F:2.30F, w=backup?4.05F:2.72F;
            float a=side<0?-17.50F:12.60F, b=side<0?-12.60F:17.50F;
            LiquidMesh.solid(s.eye,p,o,s.lightCoords,a,cy-h,-w,b,cy+h,w,
                    backup?0xff6f8083:0xff657c82,backup?0xff435a61:0xff435662,0xff34474e);
        }
        // Keep the silhouette fixed. Only the witness on the end of each
        // shaft turns; the machined barrel is a body of revolution.
        float ca=1,sa=0;
        final float stepC=s.far?.86602540F:.95105652F,stepS=s.far?.5F:.30901699F;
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
                    int collar=backup?0xff586970:0xff879798;
                    strip(p,o,s,-x-.39F,-x,y0,z0,y1,z1,ny,nz,collar);
                    strip(p,o,s,x,x+.39F,y0,z0,y1,z1,ny,nz,collar);
                }
            }
            {
                int side=s.eye.x()<0?-1:1;
                float face=side*(x+(s.close?.39F:0));
                float tube=backup?1.50F:1.13F,neck=side*19F;
                int end=tint(56,72,78,22,(ny+1)*.5F);
                // A true annulus on the roll end; the round neck emerges through its bearing.
                ring(p,o,s,side,face,cy,r,s.far?0:tube,ca,sa,cb,sb,end);
                if(s.close&&ny*(s.eye.y()-cy)+nz*s.eye.z()>tube*.9F)
                    strip(p,o,s,Math.min(neck,face),Math.max(neck,face),cy+tube*ca,tube*sa,cy+tube*cb,tube*sb,ny,nz,0xff536973);
                if(s.close){
                    // The projecting cover reads as a real journal from the
                    // open side; one inked witness rides on its rotating boss.
                    ring(p,o,s,side,side*17.55F,cy,backup?2.75F:1.94F,tube,ca,sa,cb,sb,backup?0xff617279:0xff78878a);
                    ring(p,o,s,side,neck,cy,tube,0,ca,sa,cb,sb,0xff788b8c);
                }
            }
            ca=cb;sa=sb;
        }
        if(!backup){
            // Two output shafts, not a decorative fourth motor. The toothed
            // halves turn opposite ways and engage only on the installed side.
            int side=s.millDriveLeft?-1:1;
            float ca2=(float)Math.cos(angle),sa2=(float)Math.sin(angle), rad=1.44F;
            for(int i=0;i<8;i++){
                float cb=ca2*.70710678F-sa2*.70710678F,sb=sa2*.70710678F+ca2*.70710678F;
                float ny=(ca2+cb)*.51F,nz=(sa2+sb)*.51F;
                if(ny*(s.eye.y()-cy)+nz*s.eye.z()>rad*.88F){
                    strip(p,o,s,side>0?19:-22.8F,side>0?22.8F:-19,cy+rad*ca2,rad*sa2,cy+rad*cb,rad*sb,ny,nz,
                            i==0?0xff95a7a5:0xff4e676a);
                    float rim=1.86F;
                    for(int half=0;half<2;half++){
                        float a=19.68F+half*1.46F,b=a+1.15F;
                        strip(p,o,s,side>0?a:-b,side>0?b:-a,cy+rim*ca2,rim*sa2,cy+rim*cb,rim*sb,ny,nz,
                                i%2==0?0xff8a6550:0xff65544b);
                    }
                }
                ca2=cb;sa2=sb;
            }
        }
        if (!s.far) {
            int side=s.eye.x()<0?-1:1;
            float xFace=side*19.015F, radius=backup?1.50F:1.13F;
            float c=(float)Math.cos(angle),a=(float)Math.sin(angle);
            ring(p,o,s,side,xFace,cy,radius,radius*.20F,c*.94F+a*.34F,a*.94F-c*.34F,
                    c*.94F-a*.34F,a*.94F+c*.34F,mark);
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
    static void carried(PoseStack.Pose p,VertexConsumer o,int light,RolledSection sec,boolean copper){
        LiquidMesh.volume(p,o,light,-sec.width*.5F,.045F,-sec.length*.5F,sec.width*.5F,.045F+sec.height,sec.length*.5F,
                copper?0xffc98a59:0xffa1b0b1,copper?0xff9e563a:0xff687780,copper?0xff774833:0xff495966);
    }
    private static void stock(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float paid,boolean copper,RolledSection in,RolledSection out){
        float t=RolledSection.bitten(paid),h0=in.height,h1=out.height,w0=in.width,w1=out.width;
        float shift=RolledSection.offset(s.rollApproach,paid,in,out);
        float tail=(1-t)*in.length,head=-t*out.length,y=BED+.045F;
        int top=copper?0xffc98a59:0xffa1b0b1,side=copper?0xff9e563a:0xff687780;
        float z=head;
        // Insert two stations where the material tapers; at either end of
        // the stroke omit the absent section instead of hiding the full item.
        for(int i=0;i<3;i++){
            float next=i==0?Math.min(tail,-.46F):i==1?Math.min(tail,.46F):tail;if(next<=z)continue;
            float a=t==0?1:t==1?0:Math.clamp((z+shift+.46F)/.92F,0,1);
            float b=t==0?1:t==1?0:Math.clamp((next+shift+.46F)/.92F,0,1);
            float wa=(w1+(w0-w1)*a)*.5F, wb=(w1+(w0-w1)*b)*.5F;
            float ya=y+h1+(h0-h1)*a, yb=y+h1+(h0-h1)*b;
            v(p,o,s,-wa,ya,z+shift,0,1,0,top);v(p,o,s,-wb,yb,next+shift,0,1,0,top);
            v(p,o,s,wb,yb,next+shift,0,1,0,top);v(p,o,s,wa,ya,z+shift,0,1,0,top);
            for(int l=-1;l<=1;l+=2){
                if(l*s.eye.x()<0)continue;
                float xa=l*wa,xb=l*wb;
                if(l<0){v(p,o,s,xa,y,z+shift,l,0,0,side);v(p,o,s,xb,y,next+shift,l,0,0,side);
                    v(p,o,s,xb,yb,next+shift,l,0,0,side);v(p,o,s,xa,ya,z+shift,l,0,0,side);}
                else{v(p,o,s,xa,ya,z+shift,l,0,0,side);v(p,o,s,xb,yb,next+shift,l,0,0,side);
                    v(p,o,s,xb,y,next+shift,l,0,0,side);v(p,o,s,xa,y,z+shift,l,0,0,side);}
            }
            if(z==head){v(p,o,s,wa,y,z+shift,0,0,-1,side);v(p,o,s,-wa,y,z+shift,0,0,-1,side);
                v(p,o,s,-wa,ya,z+shift,0,0,-1,side);v(p,o,s,wa,ya,z+shift,0,0,-1,side);}
            if(next==tail){v(p,o,s,-wb,y,next+shift,0,0,1,side);v(p,o,s,wb,y,next+shift,0,0,1,side);
                v(p,o,s,wb,yb,next+shift,0,0,1,side);v(p,o,s,-wb,yb,next+shift,0,0,1,side);}
            z=next;
        }
    }
    private static void v(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,float x,float y,float z,float nx,float ny,float nz,int ink){
        o.addVertex(p,x,y,z).setColor(ink).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(s.lightCoords).setNormal(p,nx,ny,nz);
    }
}
