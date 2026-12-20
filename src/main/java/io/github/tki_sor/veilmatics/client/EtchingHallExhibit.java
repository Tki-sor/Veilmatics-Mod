package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.EtchingLayouts;
import io.github.tki_sor.veilmatics.server.EtchingPart;
import io.github.tki_sor.veilmatics.server.EtchLinkBlock;
import io.github.tki_sor.veilmatics.server.EtchDiverter;
import io.github.tki_sor.veilmatics.server.EtchBuildExamples;
import io.github.tki_sor.veilmatics.server.EtchSideCell;
import io.github.tki_sor.veilmatics.server.EtchGantryPlan;
import io.github.tki_sor.veilmatics.server.EtchGantryClearance;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.EtchBathLayout;
import io.github.tki_sor.veilmatics.server.EtchBathPlan;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// The design preview shows real, buildable component roles first, then renders
/// only the vessel regions accepted by the same formation rules as the world.
public final class EtchingHallExhibit {
    private final Map<BlockPos,BlockState> raw, visible;
    private final VoxelPlant.Snapshot shape;
    private final BlockPos anchor;
    private final EtchBathLayout vessel;
    private final EtchBathBody body;
    private final EtchGantryBody gantry;
    private final RouteQuote route;
    private final EtchLiftSample illustrated;
    private final DeckIcons deck=new DeckIcons(net.minecraft.client.Minecraft.getInstance().getItemModelResolver());
    private final VoxelPlant.Bounds extent;
    private final double centerX, centerY, centerZ;
    private final boolean wide, forked, export;
    private EtchSideCell.Stage sidePress;
    private final boolean circuitSelector;

    public record RouteQuote(int stations,int minJ,int maxJ){
        public String energy(){
            if(stations==0)return "–";
            return minJ==maxJ?EngineeringUnits.energy(minJ):EngineeringUnits.energy(minJ)+" – "+EngineeringUnits.energy(maxJ);
        }
    }

    public EtchingHallExhibit(String focus){
        this(example(focus),focus.equals("etching_diverter"),focus.equals("etching_crystal"),BlockPos.ZERO,focus.equals("wet_circuit_selector"));
        sidePress=switch(focus){case "wet_side_press","wet_circuit_selector" -> EtchSideCell.Stage.SIDE_PRESS;case "wet_staggered_press" -> EtchSideCell.Stage.STAGGERED;default -> null;};
    }

    public EtchingHallExhibit(EtchBuildExamples.Style shape){
        this(EtchBuildExamples.example(shape).withGuide(ContentRegistry.ETCHING_GANTRY_RAIL.get().defaultBlockState()),
                false,false,BlockPos.ZERO,false);
    }

    public EtchingHallExhibit(Map<BlockPos,BlockState> cells,BlockPos preferred){
        this(cells,false,false,preferred,false);
    }

    private static Map<BlockPos,BlockState> example(String focus){
        return switch(focus){
            case "wet_staggered_press" -> EtchSideCell.parts(EtchSideCell.Stage.STAGGERED);
            case "wet_circuit_selector" -> EtchSideCell.circuitLine();
            case "wet_side_press" -> EtchSideCell.parts(EtchSideCell.Stage.SIDE_PRESS);
            case "etching_crystal" -> EtchingLayouts.exportOrPress();
            case "etching_diverter" -> EtchingLayouts.network();
            case "etching_transfer" -> EtchingLayouts.interstage();
            case "etching_board_gate" -> EtchingLayouts.isolatedBoardGates();
            case "etching_settler" -> EtchingLayouts.reclaim();
            case "etching_platen","etching_laminator" -> EtchingLayouts.lamination();
            case "etching_bath","etching_electrode" -> EtchBuildExamples.example(EtchBuildExamples.Style.LINE)
                    .withGuide(ContentRegistry.ETCHING_GANTRY_RAIL.get().defaultBlockState());
            default -> EtchBuildExamples.example(EtchBuildExamples.Style.BRIDGE)
                    .withGuide(ContentRegistry.ETCHING_GANTRY_RAIL.get().defaultBlockState());
        };
    }

    private EtchingHallExhibit(Map<BlockPos,BlockState> cells,boolean forked,boolean export,BlockPos preferred,boolean circuitSelector){
        this.forked=forked;this.export=export;
        this.circuitSelector=circuitSelector;
        var blueprint=new LinkedHashMap<BlockPos,BlockState>();
        cells.forEach((p,s)->blueprint.put(p.immutable(),VoxelPlant.constructionPart(s)));
        raw=java.util.Collections.unmodifiableMap(blueprint);
        var head=raw.entrySet().stream().filter(at->at.getValue().is(ContentRegistry.ETCHING_HALL.get()))
                .map(Map.Entry::getKey).min(java.util.Comparator.comparingInt(p->p.distManhattan(preferred)))
                .orElse(preferred);
        shape=VoxelPlant.preview(head,pos->raw.getOrDefault(pos,Blocks.AIR.defaultBlockState()));
        anchor=shape.core()==null?head:shape.core();
        var ready=new LinkedHashMap<BlockPos,BlockState>();
        raw.forEach((pos,s)->{
            var part=shape.parts().get(pos);
            ready.put(pos,shape.formed()&&part!=null?VoxelPlant.projected(shape,part,s):s);
        });
        visible=java.util.Collections.unmodifiableMap(ready);
        vessel=EtchBathLayout.read(EtchBathLayout.capture(shape));
        body=EtchBathBody.compile(vessel);
        gantry=EtchGantryBody.compile(EtchGantryPlan.guidePreview(shape));
        if (shape.formed()&&!gantry.empty()){
            var fitted=EtchGantryClearance.routes(shape).routes().values();
            // Show the bath with an actual internal outlet when the example has one.
            var demonstration=fitted.stream().sorted(java.util.Comparator.<io.github.tki_sor.veilmatics.server.EtchGantryPlan.Route>comparingInt(v->
                    raw.get(v.output()).getBlock() instanceof EtchLinkBlock||raw.get(v.output()).getBlock() instanceof EtchDiverter?0:1).thenComparingLong(v->v.bath().asLong())).findFirst();
            illustrated=demonstration.map(EtchLiftSample::new).orElse(null);
            var joules=fitted.stream().mapToInt(r->Electrical.ELECTROLYSIS_J+r.motionJ()).summaryStatistics();
            route=fitted.isEmpty()?new RouteQuote(0,0,0):new RouteQuote(fitted.size(),joules.getMin(),joules.getMax());
        }else {route=new RouteQuote(0,0,0);illustrated=null;}
        int minX=head.getX(),minY=head.getY(),minZ=head.getZ(),maxX=minX,maxY=minY,maxZ=minZ;
        for(var p:raw.keySet()){
            minX=Math.min(minX,p.getX());minY=Math.min(minY,p.getY());minZ=Math.min(minZ,p.getZ());
            maxX=Math.max(maxX,p.getX());maxY=Math.max(maxY,p.getY());maxZ=Math.max(maxZ,p.getZ());
        }
        if(circuitSelector)maxZ=Math.max(maxZ,EtchSideCell.CIRCUIT_RECEIVER.getZ()+1);
        if(export)minX=Math.min(minX,EtchingLayouts.ROUTED_CRYSTAL_GATE.getX()-2);
        extent=new VoxelPlant.Bounds(new BlockPos(minX,minY,minZ),new BlockPos(maxX,maxY,maxZ));
        centerX=minX+(maxX-minX)*.5;centerY=minY+(maxY-minY)*.5;centerZ=minZ+(maxZ-minZ)*.5;
        wide=extent.x()>4||extent.y()>4||extent.z()>4;
    }

    public VoxelPlant.Snapshot structure(){return shape;}
    public int vesselCount(){return vessel.basins().basins().size();}
    public int guideSpans(){return gantry.spans();}
    public RouteQuote route(){return route;}
    public int displayedWater(){return body.empty()?0:ProcessWater.ELECTROLYSIS_MB;}
    public int lowestLayer(){return extent.min().getY();}
    public int highestLayer(){return extent.max().getY();}
    public float fit(int w,int h,AssemblyGeometry.Mode mode){
        float margin=mode==AssemblyGeometry.Mode.EXPLODED?1.15f:.78f;
        float width=(float)Math.hypot(extent.x(),extent.z())+margin;
        float height=extent.y()+.35f*width+margin;
        return Math.min(w/width,h/height);
    }
    public float screenX(BlockPos p){return (float)(centerX-p.getX());}
    public float screenY(BlockPos p){return (float)(p.getY()-centerY);}
    public float screenZ(BlockPos p){return (float)(centerZ-p.getZ());}
    ResearchScene.Layout layout(){return new ResearchScene.Layout(wide?-45:-57,30,extent.x(),extent.y(),extent.z(),.065f);}
    public BenchStand stand(){return new BenchStand(extent.x(),extent.z(),lowestLayer()-centerY-.5);}
    void draw(BenchRenderer.Canvas c,float ticks){
        draw(c,ticks,AssemblyGeometry.Mode.FORMED,highestLayer(),true);
    }

    public void draw(BenchRenderer.Canvas c,float ticks,AssemblyGeometry.Mode mode,int layer,boolean demonstrate){
        draw(c,ticks,mode,layer,demonstrate,demonstrate?displayedWater():0);
    }

    public void drawLive(BenchRenderer.Canvas c,AssemblyGeometry.Mode mode,int layer,int measuredWater){
        draw(c,0,mode,layer,false,Math.max(0,measuredWater));
    }

    private void draw(BenchRenderer.Canvas c,float ticks,AssemblyGeometry.Mode mode,int layer,boolean demonstrate,int water){
        boolean original=mode==AssemblyGeometry.Mode.RAW||!shape.formed();
        boolean section=mode==AssemblyGeometry.Mode.SECTION;
        boolean exploded=mode==AssemblyGeometry.Mode.EXPLODED;
        float cutAbove=section?layer+1-anchor.getY():Float.POSITIVE_INFINITY;
        if(!original){
            var pole=c.pose();
            pole.pushPose();
            pole.translate(screenX(anchor)+.5f,screenY(anchor)-.5f,screenZ(anchor)+.5f);
            pole.rotateDegrees(Axis.YP,180);
            if(!gantry.empty())c.assembly(gantry.mesh(),mode,true,cutAbove);
            if(!body.empty()){
                if(exploded)pole.translate(0,-.38,0);
                body.submit(pole,c.out(),LightCoordsUtil.FULL_BRIGHT,exploded?0:water,cutAbove,true,true);
            }
            if(demonstrate&&!exploded&&illustrated!=null){
                float phase=WorkshopMotion.reduced()?.47f:(ticks%110)/110;
                EtchingAssemblyRenderer.showLift(illustrated,phase,gantry.nodes(),anchor,pole,c.out(),LightCoordsUtil.FULL_BRIGHT,cutAbove,deck);
            }
            pole.popPose();
        }
        float p=WorkshopMotion.reduced()?.47f:(ticks%110)/110;
        int charge=Math.clamp((int)(p*4.7),0,4);
        int trail=forked&&!WorkshopMotion.reduced()?(int)(ticks%330)/110:0;
        boolean circuitOut=circuitSelector&&!WorkshopMotion.reduced()&&((int)(ticks/110)&1)==1;
        boolean takeBranch=export||trail!=0;
        int step=Math.min(5,(int)(p*6));
        for(var tile:(original?raw:visible).entrySet()){
            var at=tile.getKey();var s=tile.getValue();
            if(section&&at.getY()>layer)continue;
            if(!original&&s.getBlock() instanceof EtchingPart.Bath){
                var rel=at.subtract(anchor);
                if(vessel.basins().index().containsKey(new EtchBathPlan.Cell(rel.getX(),rel.getY(),rel.getZ())))continue;
            }
            if(!original&&s.getBlock() instanceof EtchingPart.GantryRail&&gantry.nodes().contains(at.subtract(anchor)))continue;
            if(!original&&!exploded&&demonstrate){
                if(s.getBlock() instanceof EtchingPart.Settler)s=s.setValue(EtchingPart.Settler.WATER_LEVEL,Math.max(1,charge));
                if(s.getBlock() instanceof EtchingPart.Electrode){
                    int level=illustrated==null?charge:at.relative(s.getValue(EtchingPart.Port.FACING).getOpposite()).equals(illustrated.bath)?illustrated.stroke(p):0;
                    s=s.setValue(EtchingPart.Electrode.STROKE,level);
                }
                if(s.getBlock() instanceof EtchDiverter){
                    boolean first=at.equals(EtchingLayouts.FORK);
                    if(circuitSelector&&illustrated!=null&&at.equals(EtchSideCell.CIRCUIT_SELECTOR)){
                        s=s.setValue(EtchDiverter.DIVERTED,circuitOut).setValue(EtchLinkBlock.LOADED,illustrated.sideChute(p)==0);
                    }else s=s.setValue(EtchDiverter.DIVERTED,first?takeBranch:trail==1)
                        .setValue(EtchLinkBlock.LOADED,first?step==2:takeBranch&&step==3);
                }
                else if(s.getBlock() instanceof EtchLinkBlock){
                    int index=EtchingLayouts.INTERNAL_WAY.indexOf(at);
                    if(takeBranch){
                        if(index>=3)index=-1;
                        if(export&&at.equals(EtchingLayouts.UPPER_WAY.getFirst()))index=3;
                        if((export||trail==1)&&at.equals(EtchingLayouts.UPPER_WAY.getLast())
                            ||trail==2&&at.equals(EtchingLayouts.TOP_CHUTE))index=4;
                    }
                    boolean carrying=sidePress!=null&&illustrated!=null
                            ?!circuitOut&&((at.equals(EtchSideCell.dock(sidePress))&&illustrated.sideChute(p)==0)
                              ||(at.equals(EtchSideCell.dock(sidePress).west())&&illustrated.sideChute(p)==1))
                            :index==step;
                    s=s.setValue(EtchLinkBlock.LOADED,carrying);
                }
            }
            float raised=exploded&&s.getBlock() instanceof EtchingPart.Electrode?.38f:0;
            c.block(s,screenX(at),screenY(at)+raised,screenZ(at),1);
            if(!original&&!exploded&&s.getBlock() instanceof EtchingPart.Platen){
                // Use the same fitted tooling as the live world, not another
                // pressure animation or a decorative generic machine block.
                Direction drive=pressDrive(at);
                if(drive!=null){
                    float progress=demonstrate&&sidePress!=null&&illustrated!=null&&!circuitOut
                            &&at.equals(EtchSideCell.platen(sidePress))?illustrated.pressTime(p):-1;
                    var pose=c.pose();pose.pushPose();
                    pose.translate(screenX(at),screenY(at)-.5f,screenZ(at));pose.rotateDegrees(Axis.YP,180);
                    EtchDryPressRenderer.drawTool(pose,c.out(),LightCoordsUtil.FULL_BRIGHT,true,drive,
                            progress<0?0:EtchDryPressRenderer.pressure(progress));
                    if(progress>=0){
                        var icon=deck.icon(ContentRegistry.ETCHED_CRYSTAL.get(),net.minecraft.client.Minecraft.getInstance().level);
                        if(icon!=null){pose.translate(0,.585,0);CarriedPart.rest(icon,pose,c.out(),LightCoordsUtil.FULL_BRIGHT,.32f,.029f);}
                    }
                    pose.popPose();
                }
            }
            if(demonstrate&&!original&&!exploded&&(s.getBlock() instanceof EtchLinkBlock||s.getBlock() instanceof EtchDiverter)
                    &&s.getValue(EtchLinkBlock.LOADED)){
                var icon=deck.icon(ContentRegistry.ETCHED_CRYSTAL.get(),net.minecraft.client.Minecraft.getInstance().level);
                if(icon!=null){
                    var pose=c.pose();pose.pushPose();
                    pose.translate(screenX(at),screenY(at)-.5+.410,screenZ(at));pose.rotateDegrees(Axis.YP,180);
                    CarriedPart.rest(icon,pose,c.out(),LightCoordsUtil.FULL_BRIGHT,.2875f,.0475f);pose.popPose();
                }
            }
        }
        if(circuitSelector&&(!section||EtchSideCell.CIRCUIT_GATE.getY()<=layer)){
            var belt=ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.SOUTH);
            var entry=EtchSideCell.CIRCUIT_RECEIVER;
            for(int n=0;n<2;n++){
                var tile=entry.south(n);c.belt(belt,Direction.SOUTH,Direction.NORTH,screenX(tile),screenY(tile),screenZ(tile));
            }
            if(demonstrate&&!original&&!exploded&&circuitOut&&illustrated!=null){
                float travel=illustrated.exportBelt(p);
                if(travel>=0){
                    var icon=deck.icon(ContentRegistry.ETCHED_CRYSTAL.get(),net.minecraft.client.Minecraft.getInstance().level);
                    if(icon!=null){var pose=c.pose();pose.pushPose();pose.translate(screenX(entry),screenY(entry)-.25f,screenZ(entry)-travel);
                        pose.rotateDegrees(Axis.YP,180);CarriedPart.rest(icon,pose,c.out(),LightCoordsUtil.FULL_BRIGHT,.2875f,.04f);pose.popPose();}
                }
            }
        }
        if(export&&(!section||EtchingLayouts.ROUTED_CRYSTAL_GATE.getY()<=layer)){
            var outlet=EtchingLayouts.ROUTED_CRYSTAL_GATE;
            var belt=ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.WEST);
            for(int i=1;i<=2;i++){
                var at=outlet.west(i);
                c.belt(belt,Direction.WEST,Direction.EAST,screenX(at),screenY(at),screenZ(at));
            }
        }
    }
    private Direction pressDrive(BlockPos bed){
        for(Direction dir:Direction.Plane.HORIZONTAL){
            var tool=raw.get(bed.relative(dir));
            if(tool!=null&&tool.getBlock() instanceof EtchingPart.Laminator&&tool.getValue(EtchingPart.Port.FACING)==dir)return dir;
        }
        return null;
    }
}
