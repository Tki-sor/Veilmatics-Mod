package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/// Ordinary blocks in the empty disk matter. Check at most 192 cells per wake,
/// not one world search per bucket per tick; player edits dirty only nearby wheels.
@EventBusSubscriber(modid="veilmatics")
final class WheelSweep{
 private static final Map<ServerLevel,Map<Long,Set<WheelSweep>>> watched=new WeakHashMap<>();
 private final Set<Long> sections=new HashSet<>(),material=new HashSet<>();
 private MillwheelForm.Layout f=MillwheelForm.NONE;private int row,dx,dy;private long validUntil;private boolean clean,scanning;
 void forget(ServerLevel l){var m=watched.get(l);if(m!=null)for(long k:sections){var v=m.get(k);if(v!=null){v.remove(this);if(v.isEmpty())m.remove(k);}}sections.clear();}
 void reset(ServerLevel l,MillwheelForm.Layout next){
  forget(l);f=next;material.clear();if(f.ready()){
   var m=watched.computeIfAbsent(l,k->new HashMap<>());for(var r:f.rows()){
    material.add(r.hub().asLong());for(var p:r.paddles())for(int i=1;i<=p.radius();i++)material.add(p.hub().relative(p.dir(),i).asLong());
    int reach=r.radius();var c=r.hub();int ax=f.axis()==Direction.Axis.Z?reach:0,az=f.axis()==Direction.Axis.X?reach:0;
    for(int x=(c.getX()-ax)>>4;x<=((c.getX()+ax)>>4);x++)for(int y=(c.getY()-reach)>>4;y<=((c.getY()+reach)>>4);y++)for(int z=(c.getZ()-az)>>4;z<=((c.getZ()+az)>>4);z++){
     long k=SectionPos.asLong(x,y,z);if(sections.add(k))m.computeIfAbsent(k,i->new HashSet<>()).add(this);
    }
   }
  } dirty();
 }
 private void dirty(){row=0;dx=dy=f.ready()?-f.rows().getFirst().radius():0;clean=false;scanning=f.ready();validUntil=Long.MIN_VALUE;}
 boolean checked(ServerLevel l){
  long now=l.getGameTime();if(!scanning&&now<validUntil)return clean;
  if(!scanning)dirty();int budget=192;
  while(scanning&&budget-->0){
   if(row>=f.rows().size()){scanning=false;clean=true;validUntil=now+200;break;}
   var r=f.rows().get(row);int radius=r.radius();int sx=dx,sy=dy;
   if(++dx>radius){dx=-radius;if(++dy>radius){row++;if(row<f.rows().size())dx=dy=-f.rows().get(row).radius();}}
   // Cells whose nearest interior corner is outside the bucket sweep need no clearance.
   int nearX=Math.max(0,Math.abs(sx)*2-1),nearY=Math.max(0,Math.abs(sy)*2-1);
   if((long)nearX*nearX+(long)nearY*nearY>(long)(2*radius+1)*(2*radius+1))continue;
   var p=r.hub().offset(f.axis()==Direction.Axis.Z?sx:0,sy,f.axis()==Direction.Axis.X?sx:0);if(material.contains(p.asLong()))continue;
   var s=PowerCableBlock.loaded(l,p);if(s==null||!s.isAir()&&!s.getCollisionShape(l,p).isEmpty()){scanning=false;clean=false;validUntil=now+40;break;}
  }
  return clean;
 }
 private static void touch(ServerLevel l,BlockPos p){var m=watched.get(l);if(m==null)return;var owners=m.get(SectionPos.asLong(p));if(owners!=null)for(var w:owners)w.dirty();}
 @SubscribeEvent static void place(BlockEvent.EntityPlaceEvent e){if(e.getLevel() instanceof ServerLevel l)touch(l,e.getPos());}
 @SubscribeEvent static void dig(net.neoforged.neoforge.event.level.block.BreakBlockEvent e){if(e.getPlayer().level() instanceof ServerLevel l)touch(l,e.getPos());}
}
