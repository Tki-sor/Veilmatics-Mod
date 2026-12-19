package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.*;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.*;
import net.minecraft.gizmos.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// An advisory for the single proposed cell only. Reads the same mounted
/// seat, turntable topology and swept volumes as the authoritative machine.
final class WorkshopMotionQuote {
    private WorkshopMotionQuote(){}
    private record Hint(Component text,@Nullable BlockPos at){}
    private record Cached(ClientLevel level,BlockPos cell,BlockState raw,long tick,@Nullable Hint hint){}
    private static @Nullable Cached last;
    static @Nullable Component caption(Minecraft mc){
        var cells=WorkshopPlan.preview();if(cells.size()!=1)return null;
        var h=read(mc,cells.getFirst());return h==null?null:h.text;
    }
    static boolean draw(Minecraft mc,WorkshopPlan.Cell cell){
        var h=read(mc,cell);if(h==null)return false;
        if(h.at!=null)Gizmos.cuboid(new AABB(h.at).inflate(.012),GizmoStyle.strokeAndFill(0xdff29572,2f,0x20e8795f)).setAlwaysOnTop();
        WorkshopOverlay.ghost(cell.pos(),cell.state(),h.at==null?0x79d9ca:0xefb665,true,false);return true;
    }
    private static @Nullable Hint read(Minecraft mc,WorkshopPlan.Cell cell){
        var l=mc.level;if(l==null||cell.status()!=WorkshopPlan.Status.READY||WorkshopPlan.confirmed())return null;
        long tick=l.getGameTime();var p=cell.pos();var raw=cell.state();
        if(last!=null && last.level==l && last.cell.equals(p) && last.raw==raw && tick>=last.tick && tick-last.tick<5)return last.hint;
        var val=analyze(l,p,raw);last=new Cached(l,p.immutable(),raw,tick,val);return val;
    }
    private static @Nullable Hint analyze(ClientLevel l,BlockPos p,BlockState raw){
        boolean hob=raw.getBlock() instanceof GearLatheBlock || raw.getBlock() instanceof IndexingHeadBlock;
        var below=PowerCableBlock.loaded(l,p.below());
        if(hob || below!=null && (below.getBlock() instanceof GearLatheBlock || below.getBlock() instanceof IndexingHeadBlock)){
            var seat=hob?p:p.below();BlockPos roof=seat.above();var tool=hob?raw:below;
            var face=tool.getValue(ToolRackBlock.FACING);
            if(GearLatheBlock.blocked(l,roof,face,hob?PowerCableBlock.loaded(l,roof):raw))
                return new Hint(Component.translatable("status.veilmatics.gear_lathe.obstacle",roof.toShortString()),roof);
            if(hob && raw.getBlock() instanceof IndexingHeadBlock){
                var cursor=p;var current=raw;boolean driven=false;
                for(int i=1;i<ToolRackBlock.MAX;i++){
                    cursor=cursor.relative(current.getValue(ToolRackBlock.FACING));current=PowerCableBlock.loaded(l,cursor);
                    if(current==null)break;if(current.getBlock() instanceof GearLatheBlock){driven=true;break;}
                    if(!(current.getBlock() instanceof IndexingHeadBlock))break;
                }
                if(!driven)return new Hint(Component.translatable("status.veilmatics.gear_lathe.detached"),p.relative(face));
            }
        }
        if(raw.is(ASSEMBLY_INDEXER.get()))return index(l,p,p,raw);
        for(Direction d:Direction.Plane.HORIZONTAL){
            var at=p.relative(d).relative(d.getClockWise());var center=PowerCableBlock.loaded(l,at);
            if(center!=null&&center.is(ASSEMBLY_INDEXER.get())){
                var hint=index(l,at,p,raw);
                if(hint!=null && p.equals(hint.at))return hint;
            }
            if(!(raw.is(ASSEMBLY_NEST.get())||raw.is(ASSEMBLY_RAM.get())||raw.is(STOCK_GRIP.get())||raw.is(TRANSFER_TRAY.get())||raw.is(KITTING_RAIL.get())))continue;
            for(int r=1;r<=2;r++){
                at=p.relative(d,r);center=PowerCableBlock.loaded(l,at);
                if(center!=null&&center.is(ASSEMBLY_INDEXER.get()))return index(l,at,p,raw);
            }
        }
        return null;
    }
    private static Hint index(ClientLevel l,BlockPos core,BlockPos pending,BlockState raw){
        var f=IndexFrame.preview(l,core,pending,raw);String key="status.veilmatics.assembly_indexer.";
        if(f.fault().isEmpty())return new Hint(Component.translatable(key+"ready"),null);
        if("sweep".equals(f.fault()))return new Hint(Component.translatable(key+"sweep_at",f.issueAt().toShortString()),f.issueAt());
        return new Hint(Component.translatable(key+f.fault()),f.issueAt());
    }
}
