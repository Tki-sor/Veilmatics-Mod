package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import io.github.tki_sor.veilmatics.simulation.MoonMirror;
import io.github.tki_sor.veilmatics.simulation.MoonMirror.Vertex;
import net.minecraft.resources.Identifier;

/// Mirror halves are pressed plates with separate lining, shoulder and back.
/// One material sheet at 16 texels per block, shared by the in-world lens
/// and the manual. Nothing here allocates geometry while the mirror moves.
final class LunarCrescentOptic {
    private static final int CASE=0xff334953, CAST=0xff506878, EDGE=0xff83989c,
            DARK=0xff22363c, SILVER=0xffbec9c9, COPPER=0xffad7953;
    private static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/entity/machinery/lunar_mirror.png");
    static final Plan FIXED=mount(), GLASS=glass(), MIRROR=mirror(false), LINING=mirror(true);
    private LunarCrescentOptic(){}
    private static Point pt(double x,double y,double z){return new Point(x,y,z);}
    private static Point pt(Vertex p){return pt(p.x(),p.y(),p.z());}
    private static Point point(int i,int j,boolean inside){return pt(MoonMirror.vertex(i,j,inside));}
    private static UV uv(Point p,boolean silver){
        // An unbroken sheet across all facets. The y/z projection follows
        // the shell down from its highest point, rather than fitting one tile
        // to every small face. The two half sheets are 16x16 source texels.
        double surfaceV=(p.z()+MoonMirror.HINGE)*.86+(.22-p.y())*.44;
        return new UV((float)((p.x()+.50+(silver?1:0))*.5),(float)(.12+surfaceV));
    }
    private static void skin(Part patch,boolean silver,int tint,Point a,Point b,Point c,Point d){
        patch.quad(tint,a,b,c,d,new FaceUV(uv(a,silver),uv(b,silver),uv(c,silver),uv(d,silver)));
    }
    private static Plan mirror(boolean silverOnly){
        var b=new Builder();var sheet=b.part(silverOnly?"polished_moon_silver":"pressed_steel_back",Layer.WORKING,SHEET);
        var trim=b.part("rolled_lip_and_trunnion_ribs",Layer.WORKING);
        for(int i=0;i<MoonMirror.SPANS;i++)for(int j=0;j<MoonMirror.BANDS;j++){
            Point p=point(i,j,false),q=point(i+1,j,false),r=point(i+1,j+1,false),t=point(i,j+1,false);
            Point P=point(i,j,true),Q=point(i+1,j,true),R=point(i+1,j+1,true),T=point(i,j+1,true);
            if(silverOnly){
                skin(sheet,true,j==0?0xffe2ebed:j==1?0xfff9fbf8:0xffdce9ec,P,Q,R,T);
                continue;
            }
            skin(sheet,false,0xffffffff,p,t,r,q);
            if(j==0){
                // Short rolled silver face under a dark stowed slit. Not a
                // glowing outline; the light is a real material edge.
                trim.quad(i==1||i==4?0xffced5cb:0xff92a3a4,p,q,Q,P);
            }
            if(j==MoonMirror.BANDS-1)trim.quad(CAST,t,T,R,r);
            if(i==0)trim.quad(CASE,p,P,T,t);
            if(i==MoonMirror.SPANS-1)trim.quad(CASE,q,r,R,Q);
        }
        if(silverOnly){sheet.finish();return b.build();}
        // Each moving ear is keyed onto the real pivot. The two dark ribs
        // reach the outer plate, so neither a floating vane nor a decorative
        // rod changes length during travel.
        for(int side:new int[]{-1,1}){
            double x=.156*side;
            trim.tube(COPPER,pt(x-.035,0,0),pt(x+.035,0,0),.035,.013,8,true,true);
            trim.beam(CASE,pt(x,.003,0),pt(x,.148,-.041),.035,.029);
            trim.beam(CAST,pt(x,.14,-.041),pt(x*.83,.174,-.105),.031,.022);
        }
        sheet.finish();trim.finish();return b.build();
    }
    private static Plan mount(){
        var b=new Builder();var a=b.part("optic_well_and_fixed_bearing_cheeks",Layer.FRAME);
        a.tube(DARK,pt(0,-.229,0),pt(0,-.110,0),.118,.066,12,true,false)
         .tube(CASE,pt(0,-.118,0),pt(0,-.095,0),.177,.086,12,true,true)
         .tube(CAST,pt(0,-.090,0),pt(0,-.054,0),.249,.178,16,true,true)
         .tube(DARK,pt(0,-.054,0),pt(0,-.043,0),.232,.161,16,false,true)
         .tube(EDGE,pt(0,-.059,0),pt(0,-.052,0),.247,.230,16,false,true);
        for(int side:new int[]{-1,1})for(int end:new int[]{-1,1}){
            double x=end*.207,z=side*MoonMirror.HINGE;
            a.beam(CASE,pt(end*.126,-.103,side*.123),pt(x,-.028,z),.038,.043)
             .beam(CAST,pt(x,-.032,z),pt(x,-.003,z),.047,.043);
            a.tube(COPPER,pt(x-.025,0,z),pt(x+.025,0,z),.034,.013,8,true,true);
            double pin=end*.226;
            a.tube(EDGE,pt(pin-.022,0,z),pt(pin+.022,0,z),.017,0,6,true,true);
        }
        // Fixed journal and the two trunnion ears actually share one axle.
        for(int side:new int[]{-1,1})a.tube(DARK,pt(-.224,0,side*MoonMirror.HINGE),
                pt(.224,0,side*MoonMirror.HINGE),.013,0,8,true,true);
        a.tube(DARK,pt(0,-.095,0),pt(0,-.044,0),.164,0,16,true,true)
         .tube(CASE,pt(0,-.046,0),pt(0,-.027,0),.164,.136,16,true,true);
        a.finish();return b.build();
    }
    private static Plan glass(){
        var b=new Builder();var a=b.part("convex_moon_glass",Layer.WORKING);
        // Discrete inflections, not a pile of luminous disks. The broad
        // cyan lens and offset chip of caught light sit within a dark bezel.
        int n=16;
        for(int i=0;i<n;i++){
            double a0=Math.TAU*i/n,a1=Math.TAU*(i+1)/n;
            Point P=polar(a0,-.031,.146),Q=polar(a1,-.031,.146);
            Point R=polar(a0,-.004,.114),S=polar(a1,-.004,.114);
            Point T=polar(a0,.010,.056),U=polar(a1,.010,.056);
            a.quad(i<5?0xff77aaa7:0xff466e79,P,R,S,Q);
            a.quad(i<5?0xffa2cfbf:i<10?0xff89b9b3:0xff639b9f,R,T,U,S);
            a.quad(0xff9ac9bf,T,pt(0,.012,0),U,U);
        }
        a.box(0xffcde6d0,-.029,.011,-.007,.004,.014,.010);
        a.finish();return b.build();
    }
    private static Point polar(double angle,double y,double r){return pt(r*Math.cos(angle),y,r*Math.sin(angle));}
}
