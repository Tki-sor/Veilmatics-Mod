package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.PortalPressPlan;
import io.github.tki_sor.veilmatics.server.PressBedRoute;
import io.github.tki_sor.veilmatics.server.PressBedTransferBlock;
import io.github.tki_sor.veilmatics.server.PressDieWork;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import io.github.tki_sor.veilmatics.server.PressHallBed;
import io.github.tki_sor.veilmatics.server.PressHallController;
import io.github.tki_sor.veilmatics.server.PressHallEccentricBlock;
import io.github.tki_sor.veilmatics.server.PressHallPlan;
import io.github.tki_sor.veilmatics.server.SteamEngineBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.PressHullSketch;
import io.github.tki_sor.veilmatics.server.PressPortalSketch;
import io.github.tki_sor.veilmatics.server.PortalPressLink;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

/// One player's possible placements, submitted to the real bearing and material
/// surveys. This reads like the machine because the world renderer draws it.
final class PortalPressExhibit {
    private static final BlockPos CABINET=new BlockPos(1,0,1);
    private record Placed(BlockPos at,BlockState state){}
    private record DrivePath(BlockPos link,BlockPos engine,BlockPos boiler,BlockPos fuel,BlockPos water){
        static DrivePath from(PressHallPlan.Drive d){
            var at=d.port();var face=d.shaftFace();var boiler=at.relative(face,3);
            return new DrivePath(at.relative(face),at.relative(face,2),boiler,
                boiler.above(),boiler.relative(face));
        }
    }
    private final List<Placed> loose, fitted;
    private final List<Placed> source;
    private final PressHallPlan.@Nullable Drive mechanical;
    private final PressHallPlan.@Nullable Drive mounted;
    private final PressPortalSketch.Shape shape;
    private final PortalPressPlan.Bridge bridge;
    private final @Nullable BlockPos loadedCrown;
    private final AssemblyGeometry.Plan remaining;
    private final BenchStand stand;
    private final double cx,cy,cz;
    final int width,height,depth;
    private final PressBedRoute routes;

    PortalPressExhibit(int example){this(example,true);}

    PortalPressExhibit(int example,boolean withSteam){this(example,withSteam,false);}

    PortalPressExhibit(int example,boolean withSteam,boolean oneCrown) {
        var parts=parts(example);
        var snapshot=VoxelPlant.preview(CABINET,p->parts.getOrDefault(p,Blocks.AIR.defaultBlockState()));
        var plan=PortalPressPlan.read(snapshot);
        shape=PressPortalSketch.steel(PressPortalSketch.steel(plan)).getFirst();
        bridge=plan.bridges().getFirst();
        // The displayed deep-die recipe loads only the original right bed.
        // The independent left plunger travels empty on the same camshaft.
        loadedCrown=oneCrown?bridge.stations().stream()
            .filter(b->b.die().equals(BlockPos.ZERO)&&PressDieWork.CROWN.fits(b.span()))
            .map(PressHallPlan.Bay::die).findFirst().orElseThrow():null;
        var ports=bridge.stations().stream().map(d->{
            boolean original=d.die().equals(BlockPos.ZERO);
            return new PressBedRoute.Die(d.die(),original?NORTH:WEST,original?WEST:NORTH);
        }).toList();
        routes=PressBedRoute.read(snapshot,ports);
        var dims=snapshot.bounds();
        var exterior=withSteam?builtSupply(parts,bridge.drives(),dims.min().getY()):Map.<BlockPos,BlockState>of();
        mechanical=bridge.drives().stream().filter(d->assembledSupply(d,exterior)).findFirst().orElse(null);
        mounted=mechanical!=null?mechanical:bridge.drives().stream().findFirst().orElse(null);
        source=exterior.entrySet().stream().map(e->new Placed(e.getKey(),e.getValue())).toList();
        int minX=dims.min().getX(),maxX=dims.max().getX(),minZ=dims.min().getZ(),maxZ=dims.max().getZ();
        int minY=dims.min().getY(),maxY=dims.max().getY();
        for(var cell:source){
            var pos=cell.at();
            minX=Math.min(minX,pos.getX());maxX=Math.max(maxX,pos.getX());
            minZ=Math.min(minZ,pos.getZ());maxZ=Math.max(maxZ,pos.getZ());
            minY=Math.min(minY,pos.getY());maxY=Math.max(maxY,pos.getY());
        }
        width=maxX-minX+1;height=maxY-minY+1;depth=maxZ-minZ+1;
        cx=(minX+maxX+1)*.5;
        cy=(minY+maxY+1)*.5;
        cz=(minZ+maxZ+1)*.5;
        stand=new BenchStand(width,depth,minY-cy);
        remaining=PressHullGeometry.build(PressHullSketch.decode(PressHullSketch.encode(CABINET,snapshot)).stream()
                .filter(cell->!shape.ownsOldShape(CABINET.offset(cell.pos()))).toList());
        var exposed=new ArrayList<Placed>();var built=new ArrayList<Placed>();
        for(var p:snapshot.parts().values()) {
            exposed.add(new Placed(p.pos(),p.state()));
            var projected=VoxelPlant.projected(snapshot,p,p.state());
            if (routes.seats().containsKey(p.pos())) {
                built.add(new Placed(p.pos(),PressBedTransferBlock.fitted(projected,routes.seats().get(p.pos()))));
            } else if(p.pos().equals(CABINET)||p.state().is(HALL_PRESS_ECCENTRIC.get())
                    ||bridge.stations().stream().anyMatch(b->b.die().equals(p.pos()))) {
                built.add(new Placed(p.pos(),projected));
            }
        }
        loose=List.copyOf(exposed);fitted=List.copyOf(built);
    }

    int stations(){return bridge.stations().size();}
    int work(){
        return bridge.stations().stream().filter(d->loadedCrown==null||loadedCrown.equals(d.die()))
            .mapToInt(d->(loadedCrown==null?PressDieWork.FLAT:PressDieWork.CROWN).workJ(d.span())).sum();
    }
    /// Directly exposed for the native logistics example check; no invented output.
    PressBedRoute routes(){return routes;}
    void draw(BenchRenderer.Canvas c,AssemblyGeometry.Mode mode,float cycle) {
        stand.submit(c);
        var pose=c.pose();pose.pushPose();pose.rotateDegrees(Axis.YP,180);pose.translate(-cx,-cy,-cz);
        for(var part:mode==AssemblyGeometry.Mode.RAW?loose:fitted) block(c,part);
        for(var part:source) block(c,part);
        if(mode!=AssemblyGeometry.Mode.RAW) {
            pose.pushPose();pose.translate(CABINET.getX(),CABINET.getY(),CABINET.getZ());
            c.assembly(remaining,mode);pose.popPose();
            // A model demonstration of an assembled drive, not a running
            // boiler or a sample of any actual fuel or energy payment.
            PortalPressWorld.illustrate(shape,mounted,mechanical==null?0:cycle,c,mode,loadedCrown);
        }
        pose.popPose();
    }

    boolean hasMechanicalExample(){return mechanical!=null;}

    private static void block(BenchRenderer.Canvas c,Placed part){
        var pose=c.pose();var at=part.at();
        pose.pushPose();pose.translate(at.getX()+.5,at.getY()+.5,at.getZ()+.5);
        pose.rotateDegrees(Axis.YP,180);c.block(part.state(),0,0,0,1);pose.popPose();
    }

    private static Map<BlockPos,BlockState> builtSupply(Map<BlockPos,BlockState> body,
                                                       List<PressHallPlan.Drive> options,int floorY){
        for(var d:options){
            var route=DrivePath.from(d);var out=d.shaftFace();var in=out.getOpposite();
            var cells=List.of(route.link(),route.engine(),route.boiler(),route.fuel(),route.water());
            if(cells.stream().anyMatch(body::containsKey))continue;
            // All five external placements remain separate from the
            // surveyed press structure. In a world the crates are loaded by
            // the player, never filled or debited by this showcase.
            var supply=new LinkedHashMap<BlockPos,BlockState>();
            supply.put(route.link(),SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,out.getAxis()));
            supply.put(route.engine(),STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,in));
            supply.put(route.boiler(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,in));
            supply.put(route.fuel(),WORKS_CRATE.get().defaultBlockState());
            supply.put(route.water(),WORKS_CRATE.get().defaultBlockState());
            for(var machine:List.of(route.engine(),route.boiler(),route.water())){
                var deck=machine.below();
                if(!body.containsKey(deck))
                    supply.put(deck,SERVICE_DECK.get().defaultBlockState().setValue(ServiceDeckBlock.AXIS,out.getAxis()));
            }
            // Show the separate boiler and water crate resting on a genuine
            // service wing, not two suspended boxes disconnected from a base.
            for(var over:List.of(route.engine(),route.water()))for(var foot=over.below(2);foot.getY()>floorY;foot=foot.below()){
                if(body.containsKey(foot))break;
                supply.put(foot,PIER_COLUMN.get().defaultBlockState());
            }
            return supply;
        }
        return Map.of();
    }

    static boolean assembledSupply(PressHallPlan.Drive d,Map<BlockPos,BlockState> placed){
        var route=DrivePath.from(d);var air=Blocks.AIR.defaultBlockState();
        var link=placed.getOrDefault(route.link(),air);var engine=placed.getOrDefault(route.engine(),air);
        var boiler=placed.getOrDefault(route.boiler(),air);
        var out=d.shaftFace();var in=out.getOpposite();
        return link.is(SHAFT.get())&&link.getValue(BlockStateProperties.AXIS)==out.getAxis()
            &&engine.is(STEAM_ENGINE.get())&&engine.getValue(SteamEngineBlock.FACING)==in
            &&boiler.is(STEAM_GENERATOR.get())&&boiler.getValue(SteamGeneratorBlock.FACING)==in;
    }

    private static Map<BlockPos,BlockState> parts(int example) {
        if(example<0||example>2)throw new IllegalArgumentException("Flywheel press example");
        int edge=example==0?0:-4;
        var map=new LinkedHashMap<BlockPos,BlockState>();
        for(int x=edge;x<=0;x++){
            put(map,new BlockPos(x,-1,0),HALL_PRESS_BEAM.get());
            put(map,new BlockPos(x,4,0),HALL_PRESS_BEAM.get());
            put(map,new BlockPos(x,4,1),HALL_PRESS_BEAM.get());
        }
        support(map,0);
        if(edge<0)support(map,-3);
        map.put(BlockPos.ZERO.above(4),PORTAL_PRESS_LINK.get().defaultBlockState().setValue(PortalPressLink.FACING,NORTH));
        map.put(new BlockPos(1,4,0),HALL_PRESS_ECCENTRIC.get().defaultBlockState()
            .setValue(PressHallEccentricBlock.FACING,EAST));
        map.put(CABINET,HALL_PRESS_CONTROL.get().defaultBlockState().setValue(PressHallController.SOCKET,SOUTH));
        station(map,BlockPos.ZERO,NORTH);
        seat(map,BlockPos.ZERO.west(),HALL_PRESS_PUSHER.get(),NORTH,false);
        seat(map,BlockPos.ZERO.west().north(),HALL_PRESS_ROLLOUT.get(),NORTH,false);
        if(example==2){
            var left=BlockPos.ZERO.west(3);
            station(map,left,WEST);
            seat(map,left.north(),HALL_PRESS_PUSHER.get(),EAST,false);
            seat(map,left.north().east(),HALL_PRESS_ROLLOUT.get(),EAST,false);
        }
        return map;
    }

    private static void support(Map<BlockPos,BlockState> b,int x){
        put(b,new BlockPos(x,-1,1),HALL_PRESS_BEAM.get());
        for(int y=0;y<4;y++)put(b,new BlockPos(x,y,1),HALL_PRESS_COLUMN.get());
    }
    private static void station(Map<BlockPos,BlockState> b,BlockPos p,Direction feed){
        b.put(p,HALL_PRESS_BED.get().defaultBlockState().setValue(PressHallBed.FACING,NORTH));
        put(b,p.above(3),HALL_PRESS_RAM.get());
        seat(b,p.relative(feed),HALL_PRESS_INTAKE.get(),feed,true);
        seat(b,p.relative(feed,2),HALL_PRESS_ROLLOUT.get(),feed,true);
    }
    private static void seat(Map<BlockPos,BlockState> b,BlockPos p,Block part,Direction face,boolean in){
        var state=part.defaultBlockState().setValue(PressBedTransferBlock.FACING,face);
        b.put(p,state.hasProperty(PressBedTransferBlock.INBOUND)?state.setValue(PressBedTransferBlock.INBOUND,in):state);
    }
    private static void put(Map<BlockPos,BlockState> b,BlockPos p,Block part){b.put(p,part.defaultBlockState());}
}
