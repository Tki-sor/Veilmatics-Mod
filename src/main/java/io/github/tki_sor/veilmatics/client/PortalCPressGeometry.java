package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import io.github.tki_sor.veilmatics.server.PortalCPressCastProfile;
import io.github.tki_sor.veilmatics.server.PortalPressFrameProfile;
import net.minecraft.world.phys.AABB;

import static io.github.tki_sor.veilmatics.client.AssemblyGeometry.*;
import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.Die;
import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.Forms;
import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.Tool;
import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.PIN_Y;
import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.DIE_REACH;
import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.SLIDE_HEIGHT;
import static io.github.tki_sor.veilmatics.server.PortalCPressCastProfile.*;

/// One standing C casting assembled from the actual accepted bed, live
/// rear cells and the shared shaft. Its working plan is made of physically
/// separate slides, one per accepted die. The caller synchronizes them
/// by translating that plan with the same paid crank displacement.
public final class PortalCPressGeometry {
    private PortalCPressGeometry() {}
    private static final double WORK_HALF=.30;
    private static final double DEPTH=11/32.;

    public record BackPiece(double x,double y,double z) {
        public BackPiece {
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))
                throw new IllegalArgumentException("Invalid rear press member");
        }
    }
    public record Survey(double leftEnd,double rightEnd,double bedY,double crownY,double axisZ,
                         List<Die> dies,List<Double> journals) {
        public Survey {
            if(!Double.isFinite(leftEnd)||!Double.isFinite(rightEnd)||!Double.isFinite(bedY)
                    ||!Double.isFinite(crownY)||!Double.isFinite(axisZ)
                    ||rightEnd<leftEnd||crownY-bedY<3)
                throw new IllegalArgumentException("A C press needs an accepted bed and shaft axis");
            dies=dies.stream().distinct().sorted(Comparator.comparingDouble(Die::x).thenComparingDouble(Die::z)).toList();
            journals=journals.stream().distinct().sorted().toList();
        }
    }

    private record Metals(int dark,int shadow,int cast,int bright,int edge,int bronze,int oil,int tool) {}
    private static final Metals COLOR=new Metals(0xff1b2e36,0xff29414b,0xff48616b,0xff607a81,
        0xff8ca0a1,0xffb4784c,0xff805d46,0xffa7b6b6);
    private static final Metals GRAY=new Metals(0xff272a2a,0xff404747,0xff576363,0xff707779,
        0xffa0a7a7,0xff8f8c85,0xff696561,0xffbbc3c2);

    public static Forms build(Survey s,List<BackPiece> actualBack,boolean gray){
        var m=gray?GRAY:COLOR;
        var base=new Builder();var head=new Builder();var rails=new Builder();
        var lower=new Builder();var upper=new Builder();var slides=new Builder();
        double x0=s.leftEnd()-.50,x1=s.rightEnd()+.50;
        cast(base,"c_press_continuous_stepped_bed",Layer.FRAME,
             PortalCPressCastProfile.bed(x0,x1,s.bedY()-1,s.axisZ()),m);
        cast(head,"c_press_true_head_and_rear_shaft_spine",Layer.FRAME,
             PortalCPressCastProfile.head(x0,x1,s.crownY(),s.axisZ(),s.dies().stream().map(Die::x).toList()),m);
        rear(s,actualBack,base,head,m);
        for(double j:s.journals())journal(s,head,m,j);
        for(var d:s.dies()){
            guides(s,actualBack,rails,m,d);
            capsOnHead(head,m,d,s.crownY());
            slide(slides,m,d);
            toolLower(lower,m,d,s.bedY());
            toolUpper(upper,m,d);
        }
        return new Forms(finish(base,gray),finish(head,gray),finish(rails,gray),
                         finish(lower,gray),finish(slides,gray),finish(upper,gray));
    }

    private static Plan finish(Builder b,boolean gray){var plan=b.build();return gray?plan:PortalPressFinish.bake(plan);}

    /// Shared exposed-surface baker for the compact artist sample. The
    /// entire casting can remove hidden faces, while its submodels keep
    /// meaningful names and independent controls for cutaway/assembly.
    static Plan castParts(List<Cast> full,java.util.Map<String,List<Integer>> parts,Layer layer,boolean gray){
        var builder=new Builder();var m=gray?GRAY:COLOR;
        for(var entry:parts.entrySet()){
            var part=builder.part(entry.getKey(),layer);
            for(int i:entry.getValue())for(int axis=0;axis<3;axis++){
                skin(part,full,m,i,axis,false);
                skin(part,full,m,i,axis,true);
            }
            part.finish();
        }
        var plan=builder.build();
        return gray?plan:PortalPressFinish.bake(plan,PortalPressFinish.ART_SHEET);
    }
    private static int metal(Metals m,Finish f){return switch(f){
        case DARK->m.dark();case SHADOW->m.shadow();case CAST->m.cast();case MACHINED->m.bright();
        case EDGE->m.edge();case BRONZE->m.bronze();case OIL->m.oil();
    };}
    private static void cast(Builder into,String name,Layer layer,List<Cast> batch,Metals m){
        var part=into.part(name,layer);
        for(int i=0;i<batch.size();i++)for(int axis=0;axis<3;axis++){
            skin(part,batch,m,i,axis,false);
            skin(part,batch,m,i,axis,true);
        }
        part.finish();
    }

    private record FaceRect(double u0,double v0,double u1,double v1) {}
    private static double at(AABB b,int axis,boolean high){
        return switch(axis){
            case 0->high?b.maxX:b.minX;case 1->high?b.maxY:b.minY;default->high?b.maxZ:b.minZ;
        };
    }
    private static FaceRect footprint(AABB b,int u,int v){
        return new FaceRect(at(b,u,false),at(b,v,false),at(b,u,true),at(b,v,true));
    }
    private static void tile(List<FaceRect> out,double a,double b,double c,double d){
        if(c-a>1e-8&&d-b>1e-8)out.add(new FaceRect(a,b,c,d));
    }
    private static List<FaceRect> subtract(List<FaceRect> surfaces,FaceRect cover){
        var exposed=new ArrayList<FaceRect>();
        for(var f:surfaces){
            double a=Math.max(f.u0,cover.u0),b=Math.max(f.v0,cover.v0);
            double c=Math.min(f.u1,cover.u1),d=Math.min(f.v1,cover.v1);
            if(c<=a||d<=b){exposed.add(f);continue;}
            tile(exposed,f.u0,f.v0,a,f.v1);tile(exposed,c,f.v0,f.u1,f.v1);
            tile(exposed,a,f.v0,c,b);tile(exposed,a,d,c,f.v1);
        }
        return exposed;
    }
    private static Point on(int axis,double v,double u,double w){
        return switch(axis){
            case 0->new Point(v,u,w);case 1->new Point(w,v,u);default->new Point(u,w,v);
        };
    }

    /// C cast steps are a union of actual box volumes. Do not draw inner or
    /// doubled co-planar faces on its exposed shoulder; equal exposed planes
    /// use the final (machined/edge) cast's finish. Collision is unchanged.
    private static void skin(Part into,List<Cast> batch,Metals m,int i,int axis,boolean outward){
        var cell=batch.get(i);var box=cell.box();
        int u=(axis+1)%3,v=(axis+2)%3;
        double plane=at(box,axis,outward);
        List<FaceRect> exposed=List.of(footprint(box,u,v));
        final double eps=1e-8;
        for(int j=0;j<batch.size()&&!exposed.isEmpty();j++){
            if(i==j)continue;
            var cover=batch.get(j).box();double lo=at(cover,axis,false),hi=at(cover,axis,true);
            boolean outside=outward?hi>plane+eps&&lo<=plane+eps:lo<plane-eps&&hi>=plane-eps;
            boolean duplicate=j>i&&Math.abs(at(cover,axis,outward)-plane)<=eps;
            if((outside||duplicate)&&at(cover,u,true)>at(box,u,false)+eps&&at(cover,u,false)<at(box,u,true)-eps
                    &&at(cover,v,true)>at(box,v,false)+eps&&at(cover,v,false)<at(box,v,true)-eps)
                exposed=subtract(exposed,footprint(cover,u,v));
        }
        int material=metal(m,cell.metal());
        for(var f:exposed){
            var a=on(axis,plane,f.u0,f.v0);var b=on(axis,plane,f.u1,f.v0);
            var c=on(axis,plane,f.u1,f.v1);var d=on(axis,plane,f.u0,f.v1);
            if(outward)into.quad(material,a,b,c,d);else into.quad(material,a,d,c,b);
        }
    }

    private record Band(double y,double z,RearKind kind) {}
    private record Column(double x,double z) {}
    private static void rear(Survey s,List<BackPiece> actual,Builder base,Builder head,Metals m){
        var rows=new LinkedHashMap<Band,List<BackPiece>>();
        var posts=new LinkedHashMap<Column,List<Cast>>();
        for(var cell:actual.stream().distinct().sorted(Comparator.comparingDouble(BackPiece::y)
                .thenComparingDouble(BackPiece::z).thenComparingDouble(BackPiece::x)).toList()){
            var kind=cell.y()==s.bedY()-1?RearKind.FOOT:cell.y()==s.crownY()?RearKind.BEAM:RearKind.POST;
            var datum=new Rear(cell.x(),cell.y(),cell.z(),kind);
            if(kind==RearKind.POST){
                posts.computeIfAbsent(new Column(cell.x(),cell.z()),ignored->new ArrayList<>())
                    .addAll(PortalCPressCastProfile.rear(datum,s.bedY(),s.crownY()));
                if(cell.y()==s.bedY())columnFasteners(base,m,cell);
            }else rows.computeIfAbsent(new Band(cell.y(),cell.z(),kind),ignored->new ArrayList<>()).add(cell);
        }
        for(var p:posts.values())cast(base,"c_press_real_rear_column",Layer.FRAME,p,m);
        for(var entry:rows.entrySet()){
            var band=entry.getKey();var line=entry.getValue();var into=band.kind()==RearKind.BEAM?head:base;
            for(int a=0;a<line.size();){
                int b=a;
                while(b+1<line.size()&&line.get(b+1).x()==line.get(b).x()+1)b++;
                double from=line.get(a).x(),to=line.get(b).x();
                var datum=new Rear(from,band.y(),band.z(),band.kind());
                var skin=PortalCPressCastProfile.rear(datum,s.bedY(),s.crownY());
                // Each profile filled one X cell; join only its actual
                // contiguous neighbors, never a missing rear bearing bay.
                List<Cast> continuous=skin.stream().map(f->{
                    var e=f.box();return new Cast(new AABB(e.minX,e.minY,e.minZ,e.maxX+to-from,e.maxY,e.maxZ),f.metal());
                }).toList();
                cast(into,band.kind()==RearKind.BEAM?"c_press_cast_rear_head":"c_press_rear_skid",Layer.FRAME,continuous,m);
                a=b+1;
            }
        }
    }

    private static void columnFasteners(Builder into,Metals m,BackPiece c){
        var p=into.detail("c_press_fixed_heel_bolts",Layer.FRAME);
        for(double x:new double[]{c.x()-.350,c.x()+.350}){
            p.tube(m.oil(),new Point(x,c.y()+.223,c.z()-.418),
                new Point(x,c.y()+.271,c.z()-.418),.028,0,8,true,true);
        }
        p.finish();
    }

    private static void guides(Survey s,List<BackPiece> actual,Builder into,Metals m,Die die){
        var support=actual.stream().filter(cell->cell.x()==die.x()&&cell.z()==die.z()+1
                &&cell.y()>=s.bedY()&&cell.y()<=s.crownY())
            .map(BackPiece::y).distinct().sorted().toList();
        for(int from=0;from<support.size();){
            int end=from;
            while(end+1<support.size()&&support.get(end+1)==support.get(end)+1)end++;
            cast(into,"c_press_local_slide_guide",Layer.FRAME,
                 PortalCPressCastProfile.guideSlice(die.x(),s.bedY(),s.crownY(),die.z(),support.get(from),support.get(end)+1),m);
            from=end+1;
        }
    }

    private static void capsOnHead(Builder into,Metals m,Die d,double height){
        var p=into.detail("c_press_head_fasteners",Layer.FRAME);
        // Only the installed head fittings get fasteners. The center is
        // intentionally open for the crank and its eccentric pin.
        for(double offset:new double[]{-.34,.34}){
            double x=d.x()+offset;
            p.tube(m.oil(),new Point(x,height+.983,d.z()-.410),
                new Point(x,height+.996,d.z()-.410),.026,0,8,true,true);
        }
        p.finish();
    }

    private static void journal(Survey s,Builder into,Metals m,double x){
        double y=s.crownY(),z=s.axisZ();
        var p=into.part("c_press_measured_shaft_hanger",Layer.FRAME);
        for(var b:PortalPressFrameProfile.journalCradle(x,y,z))
            p.box(m.cast(),b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);
        double w=PortalPressFrameProfile.JOURNAL_WIDTH;
        p.tube(m.bright(),new Point(x-w,y+.50,z),new Point(x+w,y+.50,z),
            PortalPressFrameProfile.JOURNAL_OUTER,PortalPressFrameProfile.JOURNAL_HOLE,12,true,true).finish();
    }

    private static void slide(Builder into,Metals m,Die d){
        double x=d.x(),z=d.z();
        var p=into.part("c_press_one_local_short_slide",Layer.WORKING);
        // Every physical moving box has its own solid underside, face,
        // cap shoulders and narrow visible seat. No empty X is translated.
        p.box(m.dark(),x-.254,0,z-.242,x+.254,.086,z+.310)
         .box(m.cast(),x-.276,.073,z-.307,x+.276,.485,z+.330)
         .box(m.shadow(),x-.260,.101,z-.333,x+.260,.454,z-.304)
         .box(m.bright(),x-.267,.108,z-.338,x+.267,.179,z-.329)
         .box(m.bright(),x-.283,.459,z-.330,x+.283,.533,z-.201)
         .box(m.edge(),x-.274,.483,z-.334,x+.274,.529,z-.328)
         .box(m.cast(),x-.246,.445,z+.148,x+.246,.587,z+.338)
         .box(m.bright(),x-.248,.559,z+.216,x+.248,SLIDE_HEIGHT,z+.335);
        for(int sign:new int[]{-1,1}){
            double a=sign<0?x-WORK_HALF:x+.225,b=sign<0?x-.225:x+WORK_HALF;
            p.box(m.shadow(),a,.048,z+.190,b,.589,z+DEPTH)
             .box(m.bright(),a+.004,.069,z+.270,b-.004,.558,z+DEPTH-.002)
             .box(m.edge(),a+.004,.530,z+.248,b-.004,.606,z+.339);
        }
        p.finish();
        var ears=into.part("c_press_local_forged_pin_ears",Layer.WORKING);
        ears.box(m.dark(),x-.211,.452,z-.133,x+.211,.483,z+.141);
        for(int sign:new int[]{-1,1}){
            double a=sign<0?x-.185:x+.113,b=sign<0?x-.113:x+.185;
            ears.box(m.cast(),a,.461,z-.115,b,.530,z-.051)
                .box(m.cast(),a,.461,z+.052,b,.530,z+.121)
                .tube(m.bright(),new Point(a,PIN_Y,z),new Point(b,PIN_Y,z),.071,.039,12,true,true)
                .tube(m.oil(),new Point(sign<0?a-.008:b,PIN_Y,z),
                    new Point(sign<0?a:b+.008,PIN_Y,z),.058,.038,12,true,true);
        }
        ears.finish();
    }

    static Plan fittedWideUpper(boolean gray){
        var b=new Builder();var metal=gray?GRAY:COLOR;var d=new Die(0,0,Tool.CROWN);
        toolUpper(b,metal,d);
        return finish(b,gray);
    }
    static Plan actualJournals(List<Double> columns,boolean gray){
        var b=new Builder();var s=new Survey(0,0,0,3,0,List.of(),columns);
        for(double x:columns)journal(s,b,gray?GRAY:COLOR,x);
        return finish(b,gray);
    }

    private static void toolLower(Builder into,Metals m,Die d,double y){
        double x=d.x(),z=d.z();
        var support=into.part("c_press_cast_local_die_saddle",Layer.WORKING);
        support.box(m.dark(),x-.429,y-.100,z-.400,x+.429,y+.077,z+.400)
               .box(m.cast(),x-.374,y+.061,z-.358,x+.374,y+.247,z+.358)
               .box(m.shadow(),x-.337,y+.230,z-.333,x+.337,y+.351,z+.333)
               .box(m.bright(),x-.331,y+.328,z-.322,x+.331,y+.373,z+.322)
               .box(m.oil(),x-.347,y+.347,z-.155,x-.303,y+.394,z+.156)
               .box(m.oil(),x+.303,y+.347,z-.155,x+.347,y+.394,z+.156).finish();
        var die=into.part(d.tool()==Tool.CROWN?"portal_press_lower_channel_die":"portal_press_lower_flat_die",Layer.WORKING);
        if(d.tool()==Tool.CROWN){
            die.box(m.dark(),x-.288,y+.368,z-.294,x+.288,y+.382,z+.294)
               .box(m.tool(),x-.286,y+.378,z-.284,x-.214,y+.400,z+.284)
               .box(m.tool(),x+.214,y+.378,z-.284,x+.286,y+.400,z+.284);
        }else{
            die.box(m.bright(),x-.280,y+.366,z-.294,x+.280,y+.396,z+.294)
               .box(m.tool(),x-.267,y+.394,z-.277,x+.267,y+.400,z+.277);
        }
        die.finish();
    }

    private static void toolUpper(Builder into,Metals m,Die d){
        double x=d.x(),z=d.z();
        boolean deep=d.tool()==Tool.CROWN;
        double w=deep?.431:.249;
        var die=into.part(deep?"c_press_local_wide_forming_tool":"c_press_local_flat_tool",Layer.WORKING);
        die.box(m.dark(),x-w,-.122,z-.228,x+w,.005,z+.228)
           .box(m.cast(),x-w*.879,-.318,z-.213,x+w*.879,-.093,z+.213)
           .box(m.shadow(),x-w*.798,-.514,z-.200,x+w*.798,-.277,z+.200)
           .box(m.bright(),x-w*.834,-.624,z-.218,x+w*.834,-.488,z+.218)
           .box(m.tool(),x-w*.758,-DIE_REACH,z-.207,x+w*.758,-.608,z+.207).finish();
    }
}
