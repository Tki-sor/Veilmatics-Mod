package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// The four stops are geometric, not four hard-coded world coordinates. Rails
/// outside the swept circle can take a turn and can end in a feed or an exit.
record IndexFrame(Direction main,boolean reverse,BlockPos primary,BlockPos insert,BlockPos fork,BlockPos secondFork,String fault) {
    static IndexFrame bad(String text){return new IndexFrame(Direction.NORTH,false,BlockPos.ZERO,BlockPos.ZERO,BlockPos.ZERO,null,text);}
    boolean ok(){return fault.isEmpty();}
    private static BlockState peek(ServerLevel l,BlockPos p){return PowerCableBlock.loaded(l,p);}
    private static boolean is(ServerLevel l,BlockPos p,Block b){var s=peek(l,p);return s!=null&&s.is(b);}
    static IndexFrame inspect(ServerLevel l,BlockPos origin){
        for(Direction d:Direction.Plane.HORIZONTAL){
            if(!is(l,origin.relative(d),ASSEMBLY_NEST.get()))return bad("nests");
            var corner=origin.relative(d).relative(d.getClockWise());
            var s=peek(l,corner);
            if(s==null||!s.getCollisionShape(l,corner).isEmpty())return bad("sweep");
        }
        Direction ram=null;var ends=new EnumMap<Direction,List<BlockPos>>(Direction.class);
        var used=new HashSet<BlockPos>();
        for(Direction d:Direction.Plane.HORIZONTAL){
            var p=origin.relative(d,2);
            if(is(l,p,ASSEMBLY_RAM.get())){
                if(ram!=null)return bad("ram");ram=d;used.add(p);continue;
            }
            var route=terminals(l,origin,origin.relative(d),p,used);
            if(route.isEmpty())return bad("route");ends.put(d,route);
        }
        if(ram==null)return bad("ram");
        var a=ram.getOpposite();var b=a.getClockWise();var d=a.getCounterClockWise();boolean rev=false;
        if(is(l,ends.get(b).getFirst(),TRANSFER_TRAY.get())){var t=b;b=d;d=t;rev=true;}
        var primary=ends.get(a);var insert=ends.get(b);var exits=ends.get(d);
        if(primary.size()!=1||insert.size()!=1||!is(l,primary.getFirst(),STOCK_GRIP.get())
                ||!is(l,insert.getFirst(),STOCK_GRIP.get()))return bad("arms");
        for(var exit:exits)if(!is(l,exit,TRANSFER_TRAY.get()))return bad("exit");
        return new IndexFrame(a,rev,primary.getFirst().below(),insert.getFirst().below(),exits.getFirst(),
                exits.size()==2?exits.getLast():null,"");
    }
    private record Leg(BlockPos from,BlockPos pos){}
    private static List<BlockPos> terminals(ServerLevel l,BlockPos origin,BlockPos inner,BlockPos first,Set<BlockPos> used){
        var ends=new ArrayList<BlockPos>(2);var open=new ArrayDeque<Leg>();open.add(new Leg(inner,first));
        int rails=0,junctions=0;
        while(!open.isEmpty()){
            var leg=open.remove();var p=leg.pos;
            if(!used.add(p))return List.of(); // loop, crossed rail or shared radial port
            if(!is(l,p,KITTING_RAIL.get())){
                if(!is(l,p,STOCK_GRIP.get())&&!is(l,p,TRANSFER_TRAY.get())||ends.size()==2)return List.of();
                ends.add(p);continue;
            }
            if(++rails>12)return List.of();
            int choices=0;
            for(Direction dir:Direction.Plane.HORIZONTAL){
                var q=p.relative(dir);if(q.equals(leg.from)||q.distManhattan(origin)<2)continue;
                if(!is(l,q,KITTING_RAIL.get())&&!is(l,q,STOCK_GRIP.get())&&!is(l,q,TRANSFER_TRAY.get()))continue;
                open.add(new Leg(p,q));choices++;
            }
            if(choices==0||choices>2)return List.of();
            if(choices==2){
                if(++junctions>1)return List.of();
                var foot=p.below();var support=peek(l,foot);
                if(support==null||!support.isFaceSturdy(l,foot,Direction.UP))return List.of();
            }
        }
        return ends;
    }
}
