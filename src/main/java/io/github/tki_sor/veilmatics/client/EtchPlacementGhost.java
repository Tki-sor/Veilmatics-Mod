package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.EtchBathLayout;
import io.github.tki_sor.veilmatics.server.EtchBathPlan;
import io.github.tki_sor.veilmatics.server.EtchGantryClearance;
import io.github.tki_sor.veilmatics.server.EtchGantryPlan;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Action;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.PlantEnvelope;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The normal building tool can show a complete formed ghost without making
/// a second virtual factory. Faces belong to the actual accepted hull; the
/// warning comes from the very same powered clamp sweep as production.
final class EtchPlacementGhost {
    private record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,AABB bounds,GizmoStyle ink) {}
    private static final GizmoStyle BLOCKER=GizmoStyle.strokeAndFill(0xdff29572,2.0f,0x20e8795f);
    private static final GizmoStyle UNCERTAIN=GizmoStyle.strokeAndFill(0xcbe8bc6f,1.75f,0x1ce8bc6f);
    private final List<Face> faces;
    private final PlantEnvelope.Plan room;
    private final Set<BlockPos> rail;
    private final Set<EtchBathPlan.Cell> bath;
    private final BlockPos origin;

    private EtchPlacementGhost(VoxelPlant.Snapshot plant,BlockPos anchor){
        origin=anchor.immutable();
        var fitted=EtchBathLayout.read(EtchBathLayout.capture(plant));
        var gantry=EtchGantryBody.compile(EtchGantryPlan.guidePreview(plant));
        room=EtchGantryClearance.plan(plant);
        rail=gantry.nodes();bath=fitted.basins().index().keySet();
        var build=new ArrayList<Face>();
        var offset=Vec3.atLowerCornerOf(anchor);
        for(var q:EtchBathBody.compile(fitted).skinQuads()){
            face(build,point(q.a(),offset),point(q.b(),offset),point(q.c(),offset),point(q.d(),offset),q.argb());
        }
        for(var f:gantry.mesh().fragments()){
            if(f.detail())continue;
            for(int n=0;n<f.faces();n++)
                face(build,point(f,n,0,offset),point(f,n,1,offset),point(f,n,2,offset),point(f,n,3,offset),f.color(n));
        }
        faces=List.copyOf(build);
    }

    static @Nullable EtchPlacementGhost make(VoxelPlant.Snapshot plant){
        return plant.formed()&&"etching_hall".equals(plant.family())&&plant.core()!=null
                ?new EtchPlacementGhost(plant,plant.core()):null;
    }

    record Proposal(@Nullable EtchPlacementGhost ghost,List<PlantEnvelope.Conflict> blocked) {
        static final Proposal EMPTY=new Proposal(null,List.of());
        boolean replaces(BlockPos p){return ghost!=null&&ghost.replaces(p);}
        void draw(net.minecraft.client.renderer.culling.Frustum view){
            if(ghost!=null)ghost.draw(blocked,view);
        }
    }

    /// Internal cache belongs to one drawing and one world. Scope it to the
    /// quoted site, not hover coordinates or a previous rotated plan.
    static final class Survey {
        private @Nullable ClientLevel level;
        private @Nullable Report sheet;
        private Map<BlockPos,BlockState> cells=Map.of();
        private Proposal old=Proposal.EMPTY;
        Proposal inspect(ClientLevel loaded,Report report,BlockPos origin,Rotation orientation){
            if(report.action()!=Action.REVIEW||report.cells().isEmpty()||report.issue()==ModuleIssue.UNLOADED)
                return Proposal.EMPTY;
            if(level==loaded&&sheet==report)return old;
            var indexed=new LinkedHashMap<BlockPos,BlockState>();
            BlockPos core=null;
            for(var row:report.cells()){
                var at=origin.offset(row.offset(report.span(),orientation));
                var state=row.shape();
                indexed.put(at,state);
                if(state.is(ContentRegistry.ETCHING_HALL.get())){
                    // A multi-copy drawing keeps its normal per-slot ghost.
                    // Do not let a single sweep stand for several controllers.
                    if(core!=null)return found(loaded,report,indexed,Proposal.EMPTY);
                    core=at;
                }
            }
            if(core==null)return found(loaded,report,indexed,Proposal.EMPTY);
            EtchPlacementGhost ghost=level==loaded&&cells.equals(indexed)?old.ghost():null;
            if(ghost==null){
                var shape=VoxelPlant.preview(core,at->indexed.getOrDefault(at,Blocks.AIR.defaultBlockState()));
                ghost=make(shape);
            }
            return found(loaded,report,indexed,ghost==null?Proposal.EMPTY:new Proposal(ghost,ghost.inspect(loaded,indexed::get)));
        }

        private Proposal found(ClientLevel level,Report report,Map<BlockPos,BlockState> proposed,Proposal current){
            this.level=level;sheet=report;cells=Map.copyOf(proposed);old=current;
            return current;
        }
    }

    boolean replaces(BlockPos p){
        var rel=p.subtract(origin);
        return rail.contains(rel)||bath.contains(new EtchBathPlan.Cell(rel.getX(),rel.getY(),rel.getZ()));
    }

    List<PlantEnvelope.Conflict> inspect(ClientLevel world,Function<BlockPos,@Nullable BlockState> proposal){
        return room.preview(world,proposal);
    }

    static Component issue(PlantEnvelope.Conflict conflict){
        boolean unknown=conflict.reason()==PlantEnvelope.Reason.OFFLINE;
        var p=conflict.pos();
        return Component.translatable("hud.veilmatics.etch_preview."+ (unknown?"offline":"blocked"),
                p.getX(),p.getY(),p.getZ());
    }

    void draw(List<PlantEnvelope.Conflict> failed,net.minecraft.client.renderer.culling.Frustum camera){
        double ceiling=WorkshopCutaway.upperEdge();
        for(var f:faces){
            if(f.bounds.minY>=ceiling||f.bounds.maxY>ceiling||camera!=null&&!camera.isVisible(f.bounds))continue;
            Gizmos.rect(f.a,f.b,f.c,f.d,f.ink);
        }
        var done=new java.util.HashSet<BlockPos>();
        for(var hit:failed){
            if(done.size()>=16)break;
            if(hit.pos().getY()>=ceiling||!done.add(hit.pos()))continue;
            var at=new AABB(hit.pos()).inflate(.015);
            if(camera==null||camera.isVisible(at))
                Gizmos.cuboid(at,hit.reason()==PlantEnvelope.Reason.OFFLINE?UNCERTAIN:BLOCKER).setAlwaysOnTop();
        }
    }

    private static void face(List<Face> put,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int tint){
        var bounds=new AABB(a,b).minmax(new AABB(c,d)).inflate(.001);
        int t=0x4487b9b3, alpha=t&0xff000000;
        // Color hints stay subordinate to the actual line and shape.
        int r=((t>>16&255)*2+(tint>>16&255))/3;
        int g=((t>>8&255)*2+(tint>>8&255))/3;
        int h=((t&255)*2+(tint&255))/3;
        put.add(new Face(a,b,c,d,bounds,GizmoStyle.strokeAndFill(0x4d629494,.35f,alpha|r<<16|g<<8|h)));
    }

    private static Vec3 point(EtchBathBody.Point q,Vec3 offset){return offset.add(q.x(),q.y(),q.z());}
    private static Vec3 point(AssemblyGeometry.Fragment f,int face,int corner,Vec3 offset){
        return offset.add(f.position(face,corner,0),f.position(face,corner,1),f.position(face,corner,2));
    }
}
