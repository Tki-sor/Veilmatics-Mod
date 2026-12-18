package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.shapes.*;

/// The station on the runway and the collet on the carriage are the same fitting.
/// The cutting tools are ordinary paid items borrowed from a reachable stock bin.
public final class ToolExchange extends VoxelPlantBlock {
    static final String ROLE="tool_exchange";
    public ToolExchange(Properties p){super(p,"precision",ROLE,false);}
    private static final VoxelShape FRAME=Shapes.or(box(1,0,2,15,3,14),box(1,3,3,4.5,12,13),box(11.5,3,3,15,12,13),box(4,3,10,12,6,13));
    @Override protected VoxelShape getShape(BlockState st,BlockGetter l,BlockPos p,CollisionContext collide){return FRAME;}
    static int need(int job){return job==FormedBoring.BEARING||job==FormedBoring.PALLET_BORE||DrillGrid.isJob(job)||job==FormedBoring.JACKET?1:2;}
    static Item item(int type){return type==1?BORING_SLIDE_ITEM.get():PROFILE_SPINDLE_ITEM.get();}
    record Station(BlockPos pos,int x,int z,List<BlockPos> bins){}
    private record Quote(Station station,BlockPos bin,ElectricWorkshopBlock.Batch slots){}
    private record Shelf(BlockPos bin,int type){}
    // Courtesy only: the actual inv/collet is always the authority on ownership.
    // FIFO interests expire if a bay stops asking. Restarting loses no stock.
    private static final java.util.Map<ServerLevel,Line> LINES=new java.util.WeakHashMap<>();
    private static final class Line {
        final java.util.Map<Shelf,Queue> byBin=new java.util.HashMap<>();long nextSweep;
    }
    private static final class Queue {
        final LinkedHashMap<BlockPos,Long> waiting=new LinkedHashMap<>();
        long touched;
    }
    private static Queue queue(ServerLevel l,BlockPos b,int type,boolean create){
        var line=LINES.get(l);if(line==null){if(!create)return null;line=new Line();LINES.put(l,line);}
        var now=l.getGameTime();if(now>=line.nextSweep){line.nextSweep=now+200;
            line.byBin.values().removeIf(x->now-x.touched>100);}
        var key=new Shelf(b,type);var q=create?line.byBin.computeIfAbsent(key,k->new Queue()):line.byBin.get(key);
        if(q!=null){q.waiting.values().removeIf(t->now-t>48);q.touched=now;}
        return q;
    }
    static void register(VoxelPlant.Snapshot s,PortalTraverse g,VoxelPlant.Part part,int x,int z){
        var pins=new ArrayList<BlockPos>();
        for(var f:Direction.values())if(part.exposed(f))pins.add(part.pos().relative(f));
        g.toolDocks.add(new Station(part.pos(),x,z,List.copyOf(pins)));
    }
    private static Quote quote(ServerLevel l,PortalTraverse g,ProcessBuffer h,int type,boolean returning,boolean request){
        var pose=h.portal();if(pose==null)return null;
        Quote found=null;int best=Integer.MAX_VALUE;
        for(var station:g.toolDocks)for(var b:station.bins){
            if(returning && (!station.pos.equals(h.toolDock)||!b.equals(h.toolBin)))continue;
            if(!l.isLoaded(b))continue;
            var block=l.getBlockState(b).getBlock();
            if(!(block instanceof BarrelBlock||block instanceof ChestBlock||l.getBlockState(b).is(WORKS_CRATE.get())))continue;
            Container box=MechanicalPressBlock.inventory(l,b);
            if(box==null||!ComparatorOutput.canMarkChanged(l,b,box))continue;
            var price=new ElectricWorkshopBlock.Batch(l);
            var q=queue(l,b,type,false);
            boolean stock=price.sharedReserve(box,b,item(type),returning?1:-1);
            if(!returning && q!=null){
                if(request)q.waiting.put(g.p,l.getGameTime());
                if(stock&&!q.waiting.isEmpty()&&!q.waiting.keySet().iterator().next().equals(g.p)){
                    // A spare second copy need not wait for the oldest bridge.
                    var spare=new ElectricWorkshopBlock.Batch(l);
                    stock=spare.sharedReserve(box,b,item(type),-2);
                }
            }
            if(!stock)continue;
            int distance=Math.abs(pose.x()-station.x)*200+Math.abs(pose.z()-station.z)*(100+40*g.width);
            if(distance<best){best=distance;found=new Quote(station,b,price);}
        }
        return found;
    }
    static boolean available(ServerLevel l,PortalTraverse g,int type){
        var h=ProcessBuffer.get(l,g.p,false);
        return h!=null&&(h.toolType==type||quote(l,g,h,type,false,false)!=null);
    }
    static int change(ServerLevel l,PortalTraverse g,BlockPos drive,int wanted,int peak,VoxelPlant.Snapshot s){
        var h=ProcessBuffer.get(l,g.p,false);if(h==null||!g.exchange)return 0;
        boolean returning=h.toolType!=0;int type=returning?h.toolType:wanted;if(type==0)return 0;
        var q=quote(l,g,h,type,returning,true);
        if(q==null)return 0; // No wandering and no motor debit for an unavailable tool/bin.
        var pose=h.portal();if(h.quillDepth!=0||pose.x()!=q.station.x||pose.z()!=q.station.z)
            return g.approach(l,drive,q.station.x,q.station.z,0,peak,s,returning);
        // Both sides change before comparator callbacks. No forged bit if two works
        // share one barrel; the second quote immediately sees that physical slot empty.
        if(returning){h.toolType=0;h.toolDock=null;h.toolBin=null;h.toolReturning=false;}
        else{h.toolType=type;h.toolDock=q.station.pos;h.toolBin=q.bin;h.toolReturning=false;}
        var rota=queue(l,q.bin,type,true);rota.waiting.remove(g.p);
        h.setChanged();q.slots.release();if(!h.isRemoved())h.portalChanged();return 0;
    }
    static void drop(ProcessBuffer h,ServerLevel l,BlockPos p){
        if(h.toolType==0)return;var one=item(h.toolType).getDefaultInstance();
        h.toolType=0;h.toolDock=null;h.toolBin=null;h.toolReturning=false;
        var coord=h.portal();var st=h.getBlockState();
        if(coord!=null&&st.hasProperty(PortalMillBlock.FACING)){
            var f=st.getValue(PortalMillBlock.FACING);
            var at=p.relative(f,coord.x()).relative(f.getClockWise(),coord.z()).below(h.quillDrop());
            if(l.isLoaded(at))p=at;
        }
        Block.popResource(l,p,one);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var s=VoxelPlant.read(l,p);var h=ProcessBuffer.get(l,p.below(),false);
        if(!s.formed())return Component.translatable("tooltip.veilmatics.item.tool_exchange.mount");
        if(h!=null&&h.portal()!=null)
            return h.toolType==0?Component.translatable("status.veilmatics.tool_exchange.empty"):
                Component.translatable(h.toolReturning?"status.veilmatics.tool_exchange.return":"status.veilmatics.tool_exchange.holding",item(h.toolType).getDefaultInstance().getHoverName());
        return Component.translatable("tooltip.veilmatics.item.tool_exchange.stock");
    }
}
