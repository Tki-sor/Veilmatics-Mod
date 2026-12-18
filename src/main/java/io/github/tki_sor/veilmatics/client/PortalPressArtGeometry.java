package io.github.tki_sor.veilmatics.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import io.github.tki_sor.veilmatics.server.PressPortalSketch;
import io.github.tki_sor.veilmatics.server.PortalPressFrameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.tki_sor.veilmatics.server.ArtPressToolBed;
import io.github.tki_sor.veilmatics.server.PortalCPressCastProfile.Cast;
import io.github.tki_sor.veilmatics.server.PortalPressArtProfile;
import io.github.tki_sor.veilmatics.server.PortalPressArtProfile.Variant;
import io.github.tki_sor.veilmatics.server.PortalPressMotion;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Builder;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.Forms;

/// The press's editable artist model. Its static casting is exactly the same
/// union as the server and quotation use, while each separately named moving
/// shape has its center or known pin left in local coordinates for animation.
public final class PortalPressArtGeometry {
    private PortalPressArtGeometry(){}
    private static final Forms[][] MODELS=new Forms[Variant.values().length][2];
    public static Forms build(Variant variant,boolean gray){
        var slot=MODELS[variant.ordinal()];
        int i=gray?1:0;
        if(slot[i]==null)slot[i]=bake(variant,gray);
        return slot[i];
    }
    private static final Plan[][] MOUNTS=new Plan[2][2];
    public static Plan cabinetMount(int side,boolean gray){
        if(side!=1&&side!=-1)return EMPTY;
        var sidePlans=MOUNTS[side<0?0:1]; int finish=gray?1:0;
        if(sidePlans[finish]!=null)return sidePlans[finish];
        var all=new ArrayList<Cast>();var pieces=new LinkedHashMap<String,List<Integer>>();
        for(var item:PortalPressArtProfile.cabinetMount(side))
            append(all,pieces,"compact_c_press_actual_cabinet_mount",new Cast(item.box(),item.material()));
        return sidePlans[finish]=PortalCPressGeometry.castParts(all,pieces,Layer.FRAME,gray);
    }
    private static final Plan EMPTY=new Builder().build();

    private static Forms bake(Variant variant,boolean gray){
        var solid=new ArrayList<Cast>();
        var base=new LinkedHashMap<String,List<Integer>>();
        var head=new LinkedHashMap<String,List<Integer>>();
        var guides=new LinkedHashMap<String,List<Integer>>();
        var toolBed=new LinkedHashMap<String,List<Integer>>();
        for(var item:PortalPressArtProfile.solids(variant)){
            String name;
            Map<String,List<Integer>> target;
            switch(item.group()){
                case BASE->{name="compact_c_press_broad_cast_foot";target=base;}
                case BACK->{name="compact_c_press_continuous_curved_spine";target=base;}
                case HEAD->{name="compact_c_press_deep_open_head";target=head;}
                case GUIDE->{name="compact_c_press_integral_split_ways";target=guides;}
                default->throw new IllegalStateException("Unknown casting section");
            }
            append(solid,target,name,new Cast(item.box(),item.material()));
        }
        for(var p:ArtPressToolBed.profile())append(solid,toolBed,p.name(),new Cast(p.box(),p.finish()));
        return new Forms(PortalCPressGeometry.castParts(solid,base,Layer.FRAME,gray),
            PortalCPressGeometry.castParts(solid,head,Layer.FRAME,gray),
            PortalCPressGeometry.castParts(solid,guides,Layer.WORKING,gray),
            PortalCPressGeometry.castParts(solid,toolBed,Layer.WORKING,gray),slide(gray),upper(gray));
    }
    /// Called once per already cached shape/tool mask. The bridge datum is the
    /// link in X/Z, the die floor in Y; only the moving meshes use slide-bottom Y.
    /// Collect the real neighbors separately for the front toe and the rear heel:
    /// a gap in one row is not a reason to cap or fill the other row.
    public static Forms buildLine(PressPortalSketch.Shape shape,Variant variant,boolean gray,int toolMask){
        var bed=new HashSet<>(shape.bed());var rear=new HashSet<>(shape.rear());
        var crown=new HashSet<>(shape.crown());var owners=new HashSet<>(bed);
        owners.addAll(rear);owners.addAll(crown);
        var seats=new HashMap<BlockPos,Integer>();
        for(int i=0;i<shape.seats().size();i++){
            var seat=shape.seats().get(i);seats.put(seat.die(),i);owners.add(seat.ram());
        }
        var direction=shape.front().getClockWise();var back=shape.front().getOpposite();
        var all=new ArrayList<Cast>();
        var base=new LinkedHashMap<String,List<Integer>>();var head=new LinkedHashMap<String,List<Integer>>();
        var ways=new LinkedHashMap<String,List<Integer>>();var dies=new LinkedHashMap<String,List<Integer>>();
        var slides=new Builder();var upper=new Builder();var top=new Builder();
        var localSlide=slide(gray);var localUpper=upper(gray);
        Plan wideUpper=null;
        for(var at:shape.crown()){
            var origin=new BlockPos(at.getX(),shape.floorY(),at.getZ());
            var seat=seats.get(origin);boolean active=seat!=null;
            double x=local(shape.link(),at,direction),z=local(shape.link(),at,back);
            for(int row=0;row<2;row++){
                var foot=origin.below().relative(back,row);
                var cells=row==0?bed:rear;
                boolean left=cells.contains(foot.relative(direction.getOpposite()));
                boolean right=cells.contains(foot.relative(direction));
                for(var piece:PortalPressArtProfile.solids(variant,active,left,right)){
                    if(piece.ownerZ()!=row||!owners.contains(origin.above(piece.ownerY()).relative(back,row)))continue;
                    var c=new Cast(piece.box().move(x,0,z),piece.material());
                    switch(piece.group()){
                        case BASE->append(all,base,"line_c_press_continuous_cast_foot",c);
                        case BACK->append(all,base,active?"line_c_press_loaded_curved_spine":"line_c_press_actual_empty_bay_support",c);
                        case HEAD->append(all,head,active?"line_c_press_open_crank_house":"line_c_press_rear_shaft_spine",c);
                        case GUIDE->append(all,ways,"line_c_press_actual_station_slide_ways",c);
                    }
                }
            }
            if(!active)continue;
            place(slides,localSlide,x,z);
            boolean forming=(toolMask&(1<<seat))!=0;
            for(var part:ArtPressToolBed.profile(forming))
                append(all,dies,part.name(),new Cast(part.box().move(x,0,z),part.finish()));
            if(!forming)place(upper,localUpper,x,z);
            else{
                if(wideUpper==null)wideUpper=PortalCPressGeometry.fittedWideUpper(gray);
                place(upper,wideUpper,x,z);
            }
        }
        var lower=PortalCPressGeometry.castParts(all,dies,Layer.WORKING,gray);
        place(top,PortalCPressGeometry.castParts(all,head,Layer.FRAME,gray),0,0);
        var camCells=shape.seats().stream().map(s->s.ram().above()).toList();
        var bearings=PortalPressFrameProfile.intermediate(shape.crown(),shape.link(),camCells).stream()
            .map(p->local(shape.link(),p,direction)).toList();
        place(top,PortalCPressGeometry.actualJournals(bearings,gray),0,0);
        return new Forms(PortalCPressGeometry.castParts(all,base,Layer.FRAME,gray),top.build(),
            PortalCPressGeometry.castParts(all,ways,Layer.WORKING,gray),lower,slides.build(),upper.build());
    }
    private static double local(BlockPos origin,BlockPos p,Direction unit){
        return (p.getX()-origin.getX())*unit.getStepX()+(p.getZ()-origin.getZ())*unit.getStepZ();
    }
    private static void place(Builder into,Plan model,double x,double z){
        for(var f:model.fragments()){
            var p=f.detail()?into.detail(f.name(),f.layer(),f.sheet()):into.part(f.name(),f.layer(),f.sheet());
            var v=new Point[4];var uv=new AssemblyGeometry.UV[4];
            for(int face=0;face<f.faces();face++){
                for(int i=0;i<4;i++){
                    v[i]=new Point(f.position(face,i,0)+x,f.position(face,i,1),f.position(face,i,2)+z);
                    uv[i]=new AssemblyGeometry.UV(f.u(face,i),f.v(face,i));
                }
                p.quad(f.color(face),v[0],v[1],v[2],v[3],new AssemblyGeometry.FaceUV(uv[0],uv[1],uv[2],uv[3]));
            }
            p.finish();
        }
    }

    private static void append(List<Cast> all,Map<String,List<Integer>> parts,String name,Cast cast){
        parts.computeIfAbsent(name,k->new ArrayList<>()).add(all.size());all.add(cast);
    }

    private record Palette(int dark,int cast,int shadow,int machined,int edge,int oil,int die) {}
    private static Palette palette(boolean gray){return gray
        ?new Palette(0xff272a2a,0xff576363,0xff404747,0xff707779,0xffa0a7a7,0xff696561,0xffbbc3c2)
        :new Palette(0xff1b2e36,0xff48616b,0xff29414b,0xff607a81,0xff8ca0a1,0xff805d46,0xffa7b6b6);}
    private static Plan slide(boolean gray){
        var m=palette(gray);var b=new Builder();
        var p=b.part("compact_c_press_local_slide_block",Layer.WORKING);
        p.box(m.dark(),-.249,0,-.262,.249,.062,.293)
         .box(m.cast(),-.280,.062,-.309,.280,.473,.328)
         .box(m.shadow(),-.265,.102,-.330,.265,.428,-.309)
         .box(m.machined(),-.268,.142,-.341,.268,.206,-.33)
         .box(m.edge(),-.264,.437,-.331,.264,.465,-.309)
         .box(m.cast(),-.272,.473,.140,.272,.596,.329)
         .box(m.shadow(),-.231,.596,.211,.231,.625,.326);
        for(int side:new int[]{-1,1}){
            // A lapped steel wear plate stands proud of its dark cast carrier.
            // Do not put the two materials on the same plane: from the side
            // the carrier used to win the depth test and erase the moving shoe.
            double ax=side<0?-.292:.234,bx=side<0?-.234:.292;
            double lip0=side<0?-.300:.292,lip1=side<0?-.292:.300;
            p.box(m.shadow(),ax,.117,.052,bx,.568,.343);
            p.box(m.machined(),lip0,.156,.064,lip1,.529,.236);
            p.box(m.edge(),lip0,.156,.048,lip1,.529,.064);
            // The second pad runs inside the fixed gib; a dark oil groove
            // separates it from the visible front of the same sliding key.
            p.box(m.machined(),lip0,.161,.251,lip1,.525,.3437);
        }
        p.finish();
        var ears=b.part("compact_c_press_lower_pin_bridge",Layer.WORKING);
        for(int side:new int[]{-1,1}){
            double a=side<0?-.192:.118,d=side<0?-.118:.192;
            ears.box(m.cast(),a,.455,-.097,d,.539,.098);
            ears.tube(m.machined(),new Point(a,PortalPressMotion.SHOE_PIN,0),new Point(d,PortalPressMotion.SHOE_PIN,0),
                .067,.038,12,true,true);
            ears.tube(m.oil(),new Point(side<0?a-.006:d,PortalPressMotion.SHOE_PIN,0),
                new Point(side<0?a:d+.006,PortalPressMotion.SHOE_PIN,0),.049,.037,12,true,true);
        }
        ears.finish();return finish(b,gray);
    }
    private static Plan upper(boolean gray){
        var m=palette(gray);var b=new Builder();
        var tool=b.part("compact_c_press_local_flat_upper_die",Layer.WORKING);
        tool.box(m.dark(),-.247,-.148,-.224,.247,.008,.224)
            .box(m.cast(),-.232,-.299,-.211,.232,-.148,.211)
            .box(m.shadow(),-.184,-.501,-.180,.184,-.299,.180)
            .box(m.machined(),-.212,-.624,-.216,.212,-.501,.216)
            .box(m.die(),-.197,-.720,-.207,.197,-.624,.207).finish();
        return finish(b,gray);
    }
    private static Plan finish(Builder b,boolean gray){var p=b.build();return gray?p:PortalPressFinish.bake(p,PortalPressFinish.ART_SHEET);}
}
