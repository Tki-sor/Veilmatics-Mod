package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// A travelling bridge addresses the empty space between two actual runways.
/// Rails, paid crossmembers and workholding determine the envelope independently.
final class PortalTraverse extends CutterMotion {
    final BlockPos p;final Direction span,run;final int width,low,high;int sleeves;
    record Landing(BlockPos at,int x,int z){}
    record Interference(BlockPos at,boolean singleTrack){
        net.minecraft.network.chat.Component describe(){
            return net.minecraft.network.chat.Component.translatable(singleTrack?"status.veilmatics.twin_runway.missing":"status.veilmatics.portal_headstock.crossed",
                    at.getX(),at.getY(),at.getZ());
        }
    }
    boolean exchange;final List<ToolExchange.Station> toolDocks=new ArrayList<>();
    final List<Landing> landings=new ArrayList<>();
    List<BlockPos> homeOut=List.of();
    final Set<BlockPos> seats=new TreeSet<>();private boolean blocked;BlockPos blockedColumn;boolean turret;Map<BlockPos,BeamRun> lengths=Map.of();Map<BlockPos,DrillGrid> drillGrids=Map.of();
    PortalTraverse(BlockPos datum,Direction across,int width,int low,int high){
        super(datum.above());this.p=datum;span=across;run=across.getClockWise();this.width=width;this.low=low;this.high=high;
    }
    static boolean joint(VoxelPlant.Snapshot s,BlockPos p,Direction d){
        var a=s.parts().get(p);return a!=null&&!a.exposed(d);
    }
    static boolean way(VoxelPlant.Snapshot s,BlockPos p,Direction along){
        var part=s.parts().get(p);if(part==null)return false;var st=part.state();
        return st.getBlock() instanceof TraverseWayBlock&&st.getValue(TraverseWayBlock.AXIS)==along.getAxis()
                ||st.getBlock() instanceof TwinRunwayBlock&&st.getValue(TwinRunwayBlock.AXIS)==along.getAxis();
    }
    static int reach(VoxelPlant.Snapshot s,BlockPos a,BlockPos b,Direction step){
        int n=0;while(joint(s,a,step)&&joint(s,b,step)&&way(s,a.relative(step),step)&&way(s,b.relative(step),step)){
            a=a.relative(step);b=b.relative(step);n++;
        }
        return n;
    }
    static List<PortalTraverse> build(ServerLevel l,VoxelPlant.Snapshot s,List<BlockPos> beds,List<BlockPos> tools,Map<BlockPos,Interference> conflicts){
        var stations=new ArrayList<PortalTraverse>();var allocated=new HashSet<BlockPos>();
        var heads=new TreeSet<BlockPos>();for(var part:s.parts().values())if(part.role().equals("portal_datum"))heads.add(part.pos());
        for(var p:heads){
            var side=s.parts().get(p).state().getValue(PortalMillBlock.FACING);var run=side.getClockWise();
            var end=p;int w=0;
            while(joint(s,end,side)){
                var next=end.relative(side);var seg=s.parts().get(next);
                if(seg==null||!seg.role().equals("portal_spar")||seg.state().getValue(PortalMillBlock.FACING).getAxis()!=side.getAxis())break;
                end=next;w++;
            }
            // A cutter mounted on this carrier is never a spare stationary spindle,
            // even when a guide or girder has been removed.
            var crown=s.parts().get(p.above());boolean automatic=crown!=null&&crown.role().equals("tool_turret");
            boolean exchange=crown!=null&&crown.role().equals(ToolExchange.ROLE);
            boolean fitted=exchange|| (automatic?TurretIndex.installation(s,p.above(),tools):tools.remove(p.above()));var housing=ProcessBuffer.get(l,p,false);
            if(housing==null)continue;
            var old=housing.portal()==null?PortalPosition.parked():housing.portal();
            var a=p.below();var b=end.below();
            boolean complete=fitted&&joint(s,p,Direction.UP)&&w>=2&&joint(s,p,Direction.DOWN)&&joint(s,end,Direction.DOWN)&&way(s,a,run)&&way(s,b,run);
            int min=complete?-reach(s,a,b,run.getOpposite()):0,max=complete?reach(s,a,b,run):0;
            if(!complete||min==0&&max==0){if(old.width()>0)housing.setPortal(old.geometry(0,0,0));continue;}
            var g=new PortalTraverse(p,side,w,min,max);g.turret=automatic;g.exchange=exchange;
            g.sleeves=GantryQuill.fitted(s,p.above());
            if(housing.quillCapacity!=g.sleeves){housing.quillCapacity=g.sleeves;housing.portalChanged();}
            // One carriage per overlapping plane. No second head may phase through
            // the first; opposite parallel bays separated by an aisle remain usable.
            Interference obstruction=null;
            for(var other:stations)if((obstruction=g.interference(s,other))!=null)break;
            if(obstruction!=null){conflicts.put(p,obstruction);if(old.width()>0)housing.setPortal(old.geometry(0,0,0));continue;}
            if(old.width()!=w||old.before()!=min||old.after()!=max)housing.setPortal(old.geometry(w,min,max));
            var homeOut=new ArrayList<BlockPos>();
            for(var f:Direction.values())if(s.parts().get(g.tool).exposed(f))homeOut.add(g.tool.relative(f));
            g.homeOut=List.copyOf(homeOut);
            for(var member:s.parts().values())if(member.role().equals("portal_landing")||exchange&&member.role().equals(ToolExchange.ROLE)){
                var q=member.pos();int x=g.across(q,side),z=g.across(q,run);
                if(q.getY()!=p.getY()-1||z<min||z>max||x!=-1&&x!=w+1)continue;
                var inward=x<0?side:side.getOpposite();
                if(joint(s,q,inward)&&way(s,q.relative(inward),run)){
                    if(member.role().equals(ToolExchange.ROLE))ToolExchange.register(s,g,member,x<0?0:w,z);
                    else g.landings.add(new Landing(q,x<0?0:w,z));
                }
            }
            if(exchange&&g.toolDocks.isEmpty()){housing.setPortal(old.geometry(0,0,0));continue;}
            g.toolDocks.sort(Comparator.comparing(ToolExchange.Station::pos));
            g.landings.sort(Comparator.comparing(Landing::at));
            for(var table:beds)if(!allocated.contains(table)&&g.projects(table)){allocated.add(table);g.seats.add(table);}
            g.lengths=BeamRun.fit(s,g);g.drillGrids=DrillGrid.fit(s,g);stations.add(g);
        }
        return stations;
    }
    private int across(BlockPos pos,Direction dir){return (pos.getX()-p.getX())*dir.getStepX()+(pos.getZ()-p.getZ())*dir.getStepZ();}
    boolean inside(BlockPos q){return projects(q);}
    private int depth(BlockPos q){return p.getY()-2-q.getY();}
    private boolean projects(BlockPos q){int x=across(q,span),z=across(q,run);return depth(q)>=0&&depth(q)<=sleeves&&x>0&&x<width&&z>=low&&z<=high;}
    private Interference interference(VoxelPlant.Snapshot s,PortalTraverse o){
        if(p.getY()!=o.p.getY())return null;
        var a=at(0,low);var b=at(width,high);var c=o.at(0,o.low);var d=o.at(o.width,o.high);
        int x0=Math.max(Math.min(a.getX(),b.getX()),Math.min(c.getX(),d.getX())),x1=Math.min(Math.max(a.getX(),b.getX()),Math.max(c.getX(),d.getX()));
        int z0=Math.max(Math.min(a.getZ(),b.getZ()),Math.min(c.getZ(),d.getZ())),z1=Math.min(Math.max(a.getZ(),b.getZ()),Math.max(c.getZ(),d.getZ()));
        if(x0>x1||z0>z1)return null;
        // Perpendicular or superposed spans interlock. Only adjacent, parallel
        // bays may share one continuous edge, and only on actual twin rail.
        boolean alongZ=run.getAxis()==Direction.Axis.Z;
        var edge=new BlockPos(x0,p.getY(),z0);
        if(run.getAxis()!=o.run.getAxis() || (alongZ?x0!=x1:z0!=z1))return new Interference(edge,false);
        int mine=across(edge,span),theirs=o.across(edge,o.span);
        if(mine!=0&&mine!=width || theirs!=0&&theirs!=o.width)return new Interference(edge,false);
        for(int i=0;i<=(alongZ?z1-z0:x1-x0);i++){
            var q=edge.below().offset(alongZ?0:i,0,alongZ?i:0);
            var part=s.parts().get(q);
            if(part==null||!(part.state().getBlock() instanceof TwinRunwayBlock)||
                    part.state().getValue(TwinRunwayBlock.AXIS)!=run.getAxis())return new Interference(q,true);
        }
        return null;
    }
    private BlockPos at(int x,int z){return p.relative(span,x).relative(run,z);}
    @Override boolean serves(BlockPos q){return seats.contains(q);}
    @Override boolean docked(BlockPos q){return atPosition(q)&&drop==depth(q);}
    private int x,z,drop;
    void restore(ServerLevel l){var holder=ProcessBuffer.get(l,p,false);var pos=holder==null?null:holder.portal();x=pos==null?0:pos.x();z=pos==null?0:pos.z();drop=holder==null?0:holder.quillDepth;}
    private boolean atPosition(BlockPos q){return x==across(q,span)&&z==across(q,run);}
    @Override boolean trackOccupied(){return blocked;}
    private boolean open(ServerLevel l,BlockPos q){return l.hasChunkAt(q)&&l.getBlockState(q).getCollisionShape(l,q).isEmpty()&&l.getFluidState(q).isEmpty();}
    boolean carrying(ServerLevel l){var holder=ProcessBuffer.get(l,p,false);return holder!=null&&holder.portalProduct()!=null;}
    private static PortalReceiving entry(ServerLevel l,BlockPos p){return l.isLoaded(p)&&l.getBlockEntity(p) instanceof PortalReceiving b?b:null;}
    net.minecraft.network.chat.Component readout(ServerLevel l,net.minecraft.world.item.Item item){
        String key=landings.isEmpty()?"returning":"landing";
        if(!landings.isEmpty()&&landings.stream().noneMatch(q->{var hit=entry(l,q.at);return hit!=null&&hit.receiveFromGantry(item.getDefaultInstance(),false);}))key="no_landing";
        else if(blocked)key="blocked";
        return net.minecraft.network.chat.Component.translatable("status.veilmatics.portal_headstock."+key,item.getDefaultInstance().getHoverName());
    }
    int deliver(ServerLevel l,BlockPos drive,int peak,VoxelPlant.Snapshot s){
        var housing=ProcessBuffer.get(l,p,false);if(housing==null)return 0;var tray=housing.trayOnPortal();var carried=tray.getItem(0);
        if(carried.isEmpty())return 0;
        int gx=0,gz=0;Landing chosen=null;
        if(!landings.isEmpty()){
            int best=Integer.MAX_VALUE;
            for(var dock:landings){var recv=entry(l,dock.at);if(recv==null||!recv.receiveFromGantry(carried,false))continue;
                int cost=Math.abs(x-dock.x)*320+Math.abs(z-dock.z)*(220+40*width);
                if(cost<best){best=cost;chosen=dock;}}
            if(chosen==null){blocked=true;return 0;}gx=chosen.x;gz=chosen.z;
        }
        if(drop!=0||x!=gx||z!=gz)return approach(l,drive,gx,gz,0,peak,s,true);
        if(chosen!=null){
            var sink=entry(l,chosen.at);if(sink==null)return 0;
            // Debit before publishing to the landing: a synchronous comparator
            // cannot duplicate a second copy by removing/moving the headstock.
            var item=tray.removeItemNoUpdate(0);
            if(!sink.receiveFromGantry(item,true)){
                if(housing.isRemoved())Block.popResource(l,p,item);else tray.setItem(0,item);
            }else if(!housing.isRemoved())tray.setChanged();
            return 0;
        }
        var bill=new ElectricWorkshopBlock.Batch(l);
        for(var dest:homeOut){var box=MechanicalPressBlock.inventory(l,dest);
            if(box==null||!ComparatorOutput.canMarkChanged(l,dest,box))continue;
            if(!bill.sharedReserve(box,dest,carried.getItem(),1))continue;
            var original=tray.removeItemNoUpdate(0);if(original.isEmpty())return 0;
            bill.release();if(!housing.isRemoved())tray.setChanged();return 0;
        }
        blocked=true;return 0;
    }
    boolean ready(ServerLevel l,BlockPos q){return open(l,q.above());}
    @Override int advance(ServerLevel l,BlockPos drive,BlockPos seat,int peak,VoxelPlant.Snapshot snapshot){
        return serves(seat)?approach(l,drive,across(seat,span),across(seat,run),depth(seat),peak,snapshot,false):0;
    }
    int followCut(ServerLevel l,BlockPos drive,BlockPos contact,int peak,VoxelPlant.Snapshot s){
        return inside(contact)?approach(l,drive,across(contact,span),across(contact,run),depth(contact),peak,s,false):0;
    }
    int approach(ServerLevel l,BlockPos drive,int goalX,int goalZ,int goalDrop,int peak,VoxelPlant.Snapshot s,boolean loaded){
        blocked=false;
        blockedColumn=null;
        // A lowered bit must clear the actual bed before either bogie can move.
        int want=x!=goalX||z!=goalZ?0:goalDrop;
        if(drop==want)return x==goalX&&z==goalZ?0:travel(l,drive,goalX,goalZ,peak,s,loaded);
        var h=ProcessBuffer.get(l,p,false);if(h==null||goalDrop>sleeves||drop>sleeves){blocked=true;return 0;}
        int next=drop+Integer.signum(want-drop);
        var cell=at(x,z).below(1+next);
        if(!open(l,cell)){blocked=true;blockedColumn=cell;return 0;}
        int paid=GantryQuill.shift(l,h,drive,want,peak,s,loaded);
        if(!h.isRemoved())drop=h.quillDepth;
        return paid;
    }
    private int travel(ServerLevel l,BlockPos drive,int goalX,int goalZ,int peak,VoxelPlant.Snapshot snapshot,boolean loaded){
        blocked=false;
        var holder=ProcessBuffer.get(l,p,false);if(holder==null||z<low||z>high||x>width){blocked=true;return 0;}
        if(x==goalX&&z==goalZ)return 0;
        int nz=z+Integer.signum(goalZ-z),nx=nz==z?x+Integer.signum(goalX-x):x;
        if(nz!=z&&nz!=0)for(int col=0;col<=width;col++){
            var space=at(col,nz);
            if(open(l,space))continue;
            // The narrow shared saddle passes below the stationary upper spar
            // of its neighbour. A solid block or a neighbouring motor cannot.
            var above=snapshot.parts().get(space);var below=snapshot.parts().get(space.below());
            if((col==0||col==width) && above!=null && above.state().getBlock() instanceof PortalMillBlock.Spar
                    && below!=null && below.state().getBlock() instanceof TwinRunwayBlock && l.getFluidState(space).isEmpty())continue;
            blocked=true;return 0;
        }
        // The tip sits above the runway at either end, not through its rail bed.
        if(nx>0&&nx<width&&!open(l,at(nx,nz).below())){blocked=true;return 0;}
        int tariff=(nz!=z?100+40*width:200)+(loaded?120:0);
        int missing=Math.max(0,tariff-holder.portalCredit);int paid=missing==0?0:PowerCableBlock.transfer(l,drive,null,Math.min(missing,peak),peak,true);
        if(holder.isRemoved())return paid;
        if(paid>0){holder.portalCredit+=paid;holder.setChanged();}
        if(holder.portalCredit>=tariff&&VoxelPlant.read(l,drive)==snapshot){
            holder.portalCredit-=tariff;holder.setPortal(new PortalPosition(width,low,high,nx,nz,x,z,l.getGameTime()));x=nx;z=nz;
        }
        return paid;
    }
}
