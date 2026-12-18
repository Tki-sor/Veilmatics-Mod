package io.github.tki_sor.veilmatics.client.processscene;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import io.github.tki_sor.veilmatics.client.EtchingHallExhibit;
import io.github.tki_sor.veilmatics.server.ConduitBlock;
import io.github.tki_sor.veilmatics.server.EtchGantryClearance;
import io.github.tki_sor.veilmatics.server.EtchGantryPlan;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Action;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.PlantEnvelope;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// The existing drawing atlas supplies original or quoted cells, one
/// rotation and the payable bill. Inspection neither sends a new build nor
/// copies a machine's fluid, energy, or inventory into the design.
public final class AssemblyDrawingBench extends BenchScreen {
    private static final String TEXT="workbench.veilmatics.assembly.";
    private static final int INBOUND=0xffddb886, OUTBOUND=0xffbd87c9, TURN=0xff9bcdc6, DIAGNOSTIC=0xffef7664;
    private static final Rotation[] TURNS=Rotation.values();
    private final BooleanSupplier valid;
    private final EtchingHallExhibit hall;
    private final Report quote;
    private final AssemblyGeometry.Plan pipes,feedRoute,workRoom;
    private final BlockPos coordinates, focus;
    private final int bills;
    private Mode mode=Mode.FORMED;
    private int layer;
    private View check=View.NONE;
    private enum View { NONE, FLOW, CLEARANCE }

    public static boolean supports(Report source){
        return source.cells().stream().anyMatch(cell->cell.shape().is(ContentRegistry.ETCHING_HALL.get()));
    }
    public static void open(Screen parent,Report source,Report sheet,int selected,BooleanSupplier valid){
        if(supports(source))Minecraft.getInstance().gui.setScreen(new AssemblyDrawingBench(parent,source,sheet,selected,valid));
    }

    private AssemblyDrawingBench(Screen parent,Report source,Report sheet,int preferred,BooleanSupplier valid){
        super(parent,label("drawing"),-42,28,GREEN);
        this.valid=valid;quote=sheet;
        coordinates=sheet.action()==Action.REVIEW?sheet.pin():BlockPos.ZERO;
        var turn=TURNS[Math.floorMod(sheet.turns(),TURNS.length)];
        var states=new LinkedHashMap<BlockPos,BlockState>();
        var original=new HashMap<Integer,List<LoomPart>>();
        for(var tile:source.cells())if(!tile.runs().isEmpty())original.put(tile.key(),tile.runs());
        var line=new AssemblyGeometry.Builder();
        var at=coordinates;
        for(int i=0;i<sheet.cells().size();i++){
            var tile=sheet.cells().get(i);var pos=coordinates.offset(tile.offset(sheet.span(),turn));
            if(i==preferred)at=pos;
            var layers=original.get(tile.key());
            if(layers!=null)for(var part:layers)lane(line,coordinates,pos,part.rotate(turn));
            if(layers==null||!(tile.shape().getBlock() instanceof ConduitBlock))
                states.put(pos,sheet==source?tile.shape().rotate(turn):tile.shape());
        }
        focus=at;
        pipes=line.build();
        hall=new EtchingHallExhibit(states,at);
        var shape=hall.structure();
        var verified=shape.formed()?EtchGantryClearance.routes(shape):null;
        var envelope=PlantEnvelope.plan(shape,verified==null?List.of():EtchGantryClearance.spans(verified));
        feedRoute=verified==null?new AssemblyGeometry.Builder().build():flow(verified,coordinates);
        workRoom=clearance(envelope,coordinates);
        layer=hall.highestLayer();
        bills=sheet.missing();
    }

    private static Component label(String key,Object... args){return Component.translatable(TEXT+key,args);}
    @Override public void tick(){if(!valid.getAsBoolean())Minecraft.getInstance().gui.setScreen(null);}
    @Override boolean playback(){return false;}
    @Override double seconds(){return 0;}
    @Override float fit(){return hall.fit(frame.width(),frame.height(),mode);}

    @Override void controls(){
        int left=split+1,w=dock-3,row=toolY(),dy=Math.clamp((room()-50)/8,12,19);
        for(var way:Mode.values()){
            key(left,row+way.ordinal()*dy,w,dy-2,()->label(way.name().toLowerCase(Locale.ROOT)),()->mode=way,()->mode==way);
        }
        row+=4*dy+4;
        int half=w/2;
        key(left,row,half-1,dy-2,()->label("down"),()->adjust(-1),()->false);
        key(left+half,row,w-half,dy-2,()->label("up"),()->adjust(1),()->false);
        row+=dy;
        key(left,row,w,dy-2,()->label("flow"),()->show(View.FLOW),()->check==View.FLOW);
        key(left,row+dy,w,dy-2,()->label("clearance"),()->show(View.CLEARANCE),()->check==View.CLEARANCE);
    }
    private void adjust(int d){mode=Mode.SECTION;layer=Math.clamp(layer+d,hall.lowestLayer(),hall.highestLayer());}
    private void show(View option){
        check=check==option?View.NONE:option;
        if(check!=View.NONE&&(mode==Mode.RAW||mode==Mode.EXPLODED))mode=Mode.FORMED;
    }
    @Override void tapped(BenchProjection lens,double x,double y,boolean alternate){if(alternate)mode=mode.next();}

    @Override BenchRenderer.Subject model(){
        float cut=mode==Mode.SECTION?layer+1-coordinates.getY():Float.POSITIVE_INFINITY;
        var view=mode;var annotation=check;int floor=layer;
        return c->{
            hall.stand().submit(c);
            hall.draw(c,0,view,floor,false);
            var pose=c.pose();
            pose.pushPose();
            pose.translate(hall.screenX(coordinates)+.5,hall.screenY(coordinates)-.5,hall.screenZ(coordinates)+.5);
            pose.rotateDegrees(Axis.YP,180);
            c.assembly(pipes,view==Mode.RAW?Mode.FORMED:view,true,cut);
            if(view==Mode.SECTION||view==Mode.FORMED){
                if(annotation==View.FLOW)c.assembly(feedRoute,Mode.FORMED,true,cut);
                if(annotation==View.CLEARANCE)c.assembly(workRoom,Mode.FORMED,true,cut);
            }
            pose.popPose();
        };
    }

    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        var size=hall.structure().bounds();
        chip(g,frame.left()+7,frame.top()+7,label(quote.action()==Action.REVIEW?"quoted_layout":"drawing_layout"),RIM);
        if(!hall.structure().formed())chip(g,frame.left()+7,frame.top()+24,hall.structure().message(),RED);
        if(quote.issue()!=ModuleIssue.CLEAR){
            var point=quote.action()==Action.REVIEW?quote.problem():focus;
            chip(g,frame.left()+7,frame.bottom()-40,Component.translatable(quote.issue().title()),RED);
            point(g,lens,point,DIAGNOSTIC);
        }else if(check==View.CLEARANCE){
            chip(g,frame.left()+7,frame.bottom()-40,label("stroke_space"),COPPER);
        }else if(check==View.FLOW){
            var budget=hall.route();
            chip(g,frame.left()+7,frame.bottom()-40,
                    budget.stations()>0?label("route_budget",budget.stations(),budget.energy()):label("route_missing"),COPPER);
            chip(g,frame.left()+7,frame.top()+24,label("route_key"),COPPER);
        }
        if(mode==Mode.SECTION)chip(g,frame.left()+7,frame.bottom()-22,
                label("layer",layer-hall.lowestLayer()+1,hall.highestLayer()-hall.lowestLayer()+1),COPPER);
        else if(hall.structure().formed())chip(g,frame.left()+7,frame.bottom()-22,
                label("measure",size.x(),size.y(),size.z(),hall.vesselCount(),hall.guideSpans()),accent);
        pair(g,foot-47,label("missing"),Integer.toString(bills),bills==0?GREEN:RED);
    }

    private void point(GuiGraphicsExtractor g,BenchProjection lens,BlockPos p,int color){
        if(mode==Mode.SECTION&&p.getY()>layer)return;
        var n=lens.project(hall.screenX(p),hall.screenY(p)+.36,hall.screenZ(p));
        int x=n.left(),y=n.top();
        if(x<frame.left()+7||x>frame.right()-7||y<frame.top()+7||y>frame.bottom()-7)return;
        g.outline(x-5,y-5,11,11,color);
        line(g,x-9,y,x-6,y,color);line(g,x+6,y,x+9,y,color);
    }

    private static void lane(AssemblyGeometry.Builder b,BlockPos origin,BlockPos at,LoomPart wire){
        var p=at.subtract(origin);
        var u=new Point(p.getX()+wire.x()/16.,p.getY()+wire.y()/16.,p.getZ()+wire.z()/16.);
        var rail=b.part("lane_"+p.asLong()+"_"+wire.id(),Layer.SERVICES);
        // Separate cores even if three kinds share one construction block.
        int color=switch(wire.kind()){
            case CABLE -> 0xffc49063; case WATER -> 0xff6eb6ba;
            case STEAM -> 0xffb7b0a0; case SIGNAL -> 0xffbd5c5a;
        };
        double width=wire.kind().radius()/16.;
        rail.box(color,u.x()-width,u.y()-width,u.z()-width,u.x()+width,u.y()+width,u.z()+width);
        for(var side:Direction.values())if(wire.open(side)){
            var tip=new Point(side.getStepX()==0?u.x():p.getX()+(side.getStepX()>0?1:0),
                    side.getStepY()==0?u.y():p.getY()+(side.getStepY()>0?1:0),
                    side.getStepZ()==0?u.z():p.getZ()+(side.getStepZ()>0?1:0));
            rail.tube(color,u,tip,width,.0,8,false,false);
        }
        rail.finish();
    }

    private record Arrow(Vec3 from,Vec3 to,int color){}
    private static AssemblyGeometry.Plan flow(EtchGantryPlan layout,BlockPos origin){
        var draft=new AssemblyGeometry.Builder();
        var edges=new java.util.LinkedHashSet<Arrow>();
        layout.routes().values().stream().sorted(java.util.Comparator.comparingLong(r->r.bath().asLong())).forEach(r->{
            travel(edges,r.inward(),INBOUND);
            travel(edges,r.outward(),OUTBOUND);
            edges.add(new Arrow(EtchGantryPlan.railCenter(r.bath().above()),EtchGantryPlan.dipPoint(r.bath()),TURN));
        });
        int n=0;
        for(var edge:edges){
            var from=local(edge.from(),origin);var to=local(edge.to(),origin);
            var path=to.minus(from);
            if(path.lengthSquared()<1e-7)continue;
            double length=Math.sqrt(path.lengthSquared());
            var d=path.times(1/length);
            double zBias=edge.color==OUTBOUND?.075:-.075;
            var bias=Math.abs(d.y())>.8?new Point(zBias,0,0)
                    :new Point(d.z()*zBias,.14,-d.x()*zBias);
            var a=from.plus(bias).plus(d.times(.12*length));
            var tip=to.plus(bias).minus(d.times(.13*length));
            var rear=tip.minus(d.times(Math.min(.16,length*.22)));
            var wing=Math.abs(d.y())>.8?new Point(.07,0,0):new Point(d.z()*.07,0,-d.x()*.07);
            var trace=draft.part("direction_"+n++,Layer.SERVICES);
            trace.beam(edge.color,a,tip,.024,.024)
                 .beam(edge.color,rear.plus(wing),tip,.027,.027)
                 .beam(edge.color,rear.minus(wing),tip,.027,.027).finish();
        }
        return draft.build();
    }
    private static void travel(java.util.Set<Arrow> set,List<BlockPos> cells,int color){
        for(int i=1;i<cells.size();i++)set.add(new Arrow(EtchGantryPlan.railCenter(cells.get(i-1)),EtchGantryPlan.railCenter(cells.get(i)),color));
    }
    private static Point local(Vec3 world,BlockPos origin){
        return new Point(world.x-origin.getX(),world.y-origin.getY(),world.z-origin.getZ());
    }

    private static AssemblyGeometry.Plan clearance(PlantEnvelope.Plan room,BlockPos origin){
        var draft=new AssemblyGeometry.Builder();
        int n=0;
        for(var part:room.spans()){
            var b=part.box();
            var a=draft.part("space_"+n++,Layer.LIQUID);
            double x0=b.minX-origin.getX(),y0=b.minY-origin.getY(),z0=b.minZ-origin.getZ();
            double x1=b.maxX-origin.getX(),y1=b.maxY-origin.getY(),z1=b.maxZ-origin.getZ();
            a.box(part.kind()==PlantEnvelope.Kind.MOTION?0x32e8aa69:0x4487b6bf,x0,y0,z0,x1,y1,z1).finish();
        }
        return draft.build();
    }
}
