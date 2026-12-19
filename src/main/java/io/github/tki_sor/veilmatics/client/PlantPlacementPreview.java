package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PlantEnvelope;
import io.github.tki_sor.veilmatics.server.BucketAssembly;
import io.github.tki_sor.veilmatics.server.BucketPlant;
import io.github.tki_sor.veilmatics.server.LunarAssembly;
import io.github.tki_sor.veilmatics.server.LunarCrownFit;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.PortalPressArtSample;
import io.github.tki_sor.veilmatics.server.PortalPressPlan;
import io.github.tki_sor.veilmatics.server.PressBayEntity;
import io.github.tki_sor.veilmatics.server.PressCrossbarDrive;
import io.github.tki_sor.veilmatics.server.PressDieWork;
import io.github.tki_sor.veilmatics.server.PressHallCabinet;
import io.github.tki_sor.veilmatics.server.PressHallPlan;
import io.github.tki_sor.veilmatics.server.PressPortalSketch;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Advisory, read-only and only for one valid selected placement. The game's
/// ordinary placement and the server machine decide if a build may operate.
final class PlantPlacementPreview {
    private static final long RESCAN_TICKS=5;
    private static final int JOIN=0xff79d9ca, PAUSE=0xffefb665, FAULT=0xffff775f;
    private static final GizmoStyle BLOCKER=GizmoStyle.strokeAndFill(0xdff29572,2f,0x20e8795f);
    private static @Nullable Quote seen;
    private record ElevatorQuote(ClientLevel level,BlockPos pos,BlockState state,long tick,BucketAssembly assembly){}
    private static @Nullable ElevatorQuote elevator;
    private record Fault(BlockPos where, Component caption){}
    private record PortalPreview(@Nullable BlockState outline,@Nullable Fault fault) {
        private static final PortalPreview NONE=new PortalPreview(null,null);
    }
    private record Quote(ClientLevel level,BlockPos pos,BlockState raw,long time,VoxelPlant.Snapshot shape,
                         PortalPreview portal,@Nullable EtchPlacementGhost wet,List<PlantEnvelope.Conflict> blocked,
                         @Nullable Fault lunar){}

    private PlantPlacementPreview(){}

    private static @Nullable Quote look(Minecraft mc,WorkshopPlan.Cell cell){
        var level=mc.level;
        if(level==null||cell.status()!=WorkshopPlan.Status.READY||WorkshopPlan.confirmed()
                ||!(cell.state().getBlock() instanceof VoxelPlantBlock))return null;
        var last=seen;long tick=level.getGameTime();
        if(last!=null&&last.level()==level&&last.pos().equals(cell.pos())&&last.raw()==cell.state()
                &&tick>=last.time()&&tick-last.time()<RESCAN_TICKS)return last;
        var estimate=VoxelPlant.preview(cell.pos(),cell.state(),at->{
            if(level.isOutsideBuildHeight(at))return Blocks.AIR.defaultBlockState();
            if(!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(at.getX()),SectionPos.blockToSectionCoord(at.getZ())))return null;
            return level.getBlockState(at);
        });
        var wet=last!=null&&last.level()==level&&last.shape().equals(estimate)?last.wet():EtchPlacementGhost.make(estimate);
        var blocked=wet==null?List.<PlantEnvelope.Conflict>of():wet.inspect(level,at->at.equals(cell.pos())?cell.state():null);
        return seen=new Quote(level,cell.pos().immutable(),cell.state(),tick,estimate,portalPreview(level,estimate,cell),wet,blocked,
                lunarFault(level,estimate,cell));
    }

    private static @Nullable Fault lunarFault(ClientLevel level,VoxelPlant.Snapshot estimate,WorkshopPlan.Cell cell){
        if(!"lunarium".equals(estimate.family())||estimate.phase()!=VoxelPlant.Phase.FORMED
                &&estimate.phase()!=VoxelPlant.Phase.INCOMPLETE)return null;
        var fit=LunarAssembly.of(estimate);
        if(fit.unsupported()!=null)return new Fault(fit.unsupported(),LunarAssembly.unsupported(fit.unsupported()));
        if(cell.state().getBlock() instanceof LunariumPart.Aperture&&fit.roofs().contains(cell.pos())
                &&LunarCrownFit.low(level,cell.pos())){
            var top=cell.pos().above();
            return new Fault(top,Component.translatable("status.veilmatics.lunarium.low_clearance",top.getX(),top.getY(),top.getZ()));
        }
        return null;
    }

    private static @Nullable BucketAssembly elevator(Minecraft mc,WorkshopPlan.Cell cell){
        var level=mc.level;
        if(level==null||cell.status()!=WorkshopPlan.Status.READY||WorkshopPlan.confirmed()
                ||!(cell.state().getBlock() instanceof BucketPlant.Boot||cell.state().getBlock() instanceof BucketPlant.Guide))
            return null;
        long tick=level.getGameTime();
        var previous=elevator;
        if(previous!=null&&previous.level()==level&&previous.pos().equals(cell.pos())&&previous.state()==cell.state()
                &&tick>=previous.tick()&&tick-previous.tick()<RESCAN_TICKS)return previous.assembly();
        var fit=BucketAssembly.fromPart(cell.pos(),at->{
            if(at.equals(cell.pos()))return cell.state();
            if(level.isOutsideBuildHeight(at))return Blocks.AIR.defaultBlockState();
            return level.hasChunkAt(at)?level.getBlockState(at):null;
        });
        if(fit.complete()){
            var boot=fit.boot();
            var below=boot.below();
            fit=BucketAssembly.withClearance(fit,level,boot,level.hasChunkAt(below)?level.getBlockState(below):null);
        }
        elevator=new ElevatorQuote(level,cell.pos().immutable(),cell.state(),tick,fit);
        return fit;
    }

    /// Only for proposals that actually contain the new crosshead. The world
    /// and quote are read-only; the paid plan still checks the authoritative
    /// machine and real clearance before charging the player.
    private static PortalPreview portalPreview(ClientLevel level,VoxelPlant.Snapshot shape,WorkshopPlan.Cell cell) {
        if (shape.parts().values().stream().noneMatch(p->PortalPressPlan.CROWN_LINK.equals(p.role()))) return PortalPreview.NONE;
        if(shape.phase()==VoxelPlant.Phase.OFFLINE||shape.phase()==VoxelPlant.Phase.TOO_LARGE
                ||shape.phase()==VoxelPlant.Phase.CONFLICT||shape.phase()==VoxelPlant.Phase.WRONG_PART)return PortalPreview.NONE;
        var plan=PortalPressPlan.read(shape);
        var states=plan.collisionProjection(shape,p->p.equals(cell.pos())?cell.state():null,p->{
            if(!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(p.getX()),SectionPos.blockToSectionCoord(p.getZ())))return null;
            return level.getBlockState(p);
        });
        // The same accepted static castings used by the sweep prediction
        // also supply this one part's visible outline, without a second survey.
        var outline=staticOutline(cell.state(),states.apply(cell.pos()),cell.pos());
        var core=shape.core();
        List<PressPortalSketch.Motion> motion=core!=null&&!core.equals(cell.pos())&&level.hasChunkAt(core)
            &&level.getBlockEntity(core) instanceof PressHallCabinet cabinet?cabinet.portalMovement():List.of();
        for (var bridge : plan.bridges()) {
            var tools=new java.util.HashMap<BlockPos,PressDieWork>();
            for (var bay : bridge.stations()) if (!bay.die().equals(cell.pos())
                    && level.getBlockEntity(bay.die()) instanceof PressBayEntity existing && existing.hasFormingDie())
                tools.put(bay.die(),PressDieWork.CROWN);
            var hits=bridge.clearance(shape,tools).preview(level,states);
            if (!hits.isEmpty()) return new PortalPreview(outline,sweepFault(hits.getFirst()));
            var mouth=CPressPlacementMouth.conflict(level,bridge,cell);
            if(mouth!=null) return new PortalPreview(outline,new Fault(mouth.at(),mouth.message()));
            var wheel=previewWheel(bridge.link(),bridge.drives(),motion);
            if (wheel!=null) {
                var wheelHits=PlantEnvelope.plan(shape,PressCrossbarDrive.wheelSweep(wheel,PortalPressArtSample.wheel(bridge)),List.of()).preview(level,states);
                if (!wheelHits.isEmpty()) return new PortalPreview(outline,sweepFault(wheelHits.getFirst()));
            }
        }
        for (var issue : plan.issues()) {
            if (plan.bridges().isEmpty() || issue.pos().getX()==cell.pos().getX()
                    && issue.pos().getZ()==cell.pos().getZ())
                return new PortalPreview(outline,new Fault(issue.pos(),issue.message()));
        }
        return new PortalPreview(outline,null);
    }

    /// A purely moving part has no fitted static shape. Keep its visible
    /// loose-part outline instead of giving the overlay an empty voxel shape.
    private static @Nullable BlockState staticOutline(BlockState loose,@Nullable BlockState fitted,BlockPos at) {
        return fitted==null||fitted==loose||!visibleOutline(fitted.getShape(EmptyBlockGetter.INSTANCE,at))?null:fitted;
    }

    static boolean visibleOutline(VoxelShape shape) { return !shape.isEmpty(); }

    /// The survey accepts only seated coaxial fittings, including this one
    /// proposed part. If two valid ends are present, only a synchronized
    /// wheel which still belongs to this proposed bridge can reserve space.
    static PressCrossbarDrive.@Nullable Shaft previewWheel(BlockPos link,List<PressHallPlan.Drive> drives,
                                                            List<PressPortalSketch.Motion> motion) {
        if (drives.size()==1) {
            var only=drives.getFirst();
            return new PressCrossbarDrive.Shaft(only.port(),only.shaftFace());
        }
        if (drives.isEmpty()) return null;
        for (var view : motion) {
            if (!view.link().equals(link)||!view.shaft()||view.input()==null||view.face()==null) continue;
            for (var port : drives) if (port.port().equals(view.input())&&port.shaftFace()==view.face())
                return new PressCrossbarDrive.Shaft(port.port(),port.shaftFace());
        }
        return null;
    }

    private static Fault sweepFault(PlantEnvelope.Conflict hit) {
        return fault(hit.pos(),hit.reason()==PlantEnvelope.Reason.OFFLINE?"unloaded":"sweep");
    }

    private static Fault fault(BlockPos p,String key) {
        return new Fault(p,Component.translatable("hud.veilmatics.portal_press."+key,p.getX(),p.getY(),p.getZ()));
    }

    static void clear(){seen=null;elevator=null;}

    static @Nullable Component caption(){
        var mc=Minecraft.getInstance();var cells=WorkshopPlan.preview();
        if(cells.size()!=1)return null;
        var hoist=elevator(mc,cells.getFirst());
        if(hoist!=null)return hoist.hint();
        var quote=look(mc,cells.getFirst());
        if(quote==null)return null;
        if(quote.portal().fault()!=null)return quote.portal().fault().caption();
        if(quote.lunar()!=null)return quote.lunar().caption();
        var shape=quote.shape();
        if(shape.obstruction()!=null)return shape.obstruction().message();
        if(!quote.blocked().isEmpty())return EtchPlacementGhost.issue(quote.blocked().getFirst());
        String name="hud.veilmatics.assembly.";
        return shape.formed()?Component.translatable(name+"formed",shape.parts().size(),shape.bounds().x(),shape.bounds().y(),shape.bounds().z())
            :Component.translatable(name+shape.phase().name().toLowerCase(java.util.Locale.ROOT));
    }

    /// Draw actual joined edges only around the new part. Existing machine
    /// blocks stay put; a large layout never creates hundreds of extra ghosts.
    static boolean draw(Minecraft mc,WorkshopPlan.Cell cell){
        var hoist=elevator(mc,cell);
        if(hoist!=null){
            if(!hoist.complete())Gizmos.cuboid(new AABB(hoist.marker()).inflate(.01),BLOCKER).setAlwaysOnTop();
            WorkshopOverlay.ghost(cell.pos(),cell.state(),(hoist.complete()?JOIN:PAUSE)&0xffffff,true,false);
            return true;
        }
        var quote=look(mc,cell);
        if(quote==null)return false;
        var shape=quote.shape();var part=shape.parts().get(cell.pos());
        if(part==null)return false;
        var obstruction=quote.portal().fault()!=null?quote.portal().fault():quote.lunar();
        if(shape.obstruction()!=null)Gizmos.cuboid(new AABB(shape.obstruction().pos()).inflate(.01),BLOCKER).setAlwaysOnTop();
        if(obstruction!=null) Gizmos.cuboid(new AABB(obstruction.where()).inflate(.01),BLOCKER).setAlwaysOnTop();
        int ink=switch(shape.phase()){
            case FORMED->JOIN;case NO_CORE,INCOMPLETE,OFFLINE->PAUSE;
            case CONFLICT,TOO_LARGE,WRONG_PART->FAULT;
        };
        var projected=quote.portal().outline();
        if(projected==null)projected=VoxelPlant.projected(shape,part,cell.state());
        var wet=quote.wet();
        if(wet!=null)wet.draw(quote.blocked(),mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.cullFrustum);
        if(wet==null||!wet.replaces(cell.pos()))WorkshopOverlay.ghost(cell.pos(),projected,ink&0xffffff,true,false);
        Vec3 center=Vec3.atCenterOf(cell.pos());
        for(var face:Direction.values()){
            if(part.exposed(face))continue;
            var p=center.relative(face,.512);
            var first=face.getAxis().isVertical()?Direction.EAST:face.getClockWise();
            var second=face.getAxis().isVertical()?Direction.SOUTH:Direction.UP;
            var back=p.relative(first,-.275);var front=p.relative(first,.275);
            var left=back.relative(second,-.275);var right=back.relative(second,.275);
            var farLeft=front.relative(second,-.275);var farRight=front.relative(second,.275);
            Gizmos.line(left,right,ink,2).setAlwaysOnTop();Gizmos.line(farLeft,farRight,ink,2).setAlwaysOnTop();
            Gizmos.line(left,farLeft,ink,2).setAlwaysOnTop();Gizmos.line(right,farRight,ink,2).setAlwaysOnTop();
        }
        return true;
    }
}
