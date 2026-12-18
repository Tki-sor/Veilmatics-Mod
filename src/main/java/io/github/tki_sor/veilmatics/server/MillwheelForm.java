package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import static io.github.tki_sor.veilmatics.server.MillwheelBlock.*;
import static net.minecraft.core.Direction.*;

/// A row is balanced by its opposite water buckets. Rows of different radii
/// may share the shaft; a nozzle pays only into the bucket it actually faces.
public final class MillwheelForm{
 public record Paddle(BlockPos hub,Direction dir,int radius){BlockPos cup(){return hub.relative(dir,radius);}}
 public record Row(BlockPos hub,List<Paddle> paddles,int radius,int sweep){}
 public record Jet(BlockPos p,Direction feed,Row row){}
 public record Tail(BlockPos p,Direction out){}
 public record Layout(Direction.Axis axis,List<Row> rows,List<Jet> jets,List<Tail> tails,Set<BlockPos> outlets,int diameter,int spoons,boolean balanced){
  public boolean ready(){return balanced&&!rows.isEmpty()&&!jets.isEmpty()&&!tails.isEmpty()&&!outlets.isEmpty();}
 }
 static final Layout NONE=new Layout(Direction.Axis.X,List.of(),List.of(),List.of(),Set.of(),0,0,false);
 static Layout read(VoxelPlant.Snapshot g){
  var c=g.core();var root=c==null?null:g.parts().get(c);if(root==null||!(root.state().getBlock() instanceof Main))return NONE;
  var axis=root.state().getValue(Bearing.AXIS);var pos=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);
  var hubs=new ArrayList<BlockPos>();var outs=new HashSet<BlockPos>();hubs.add(c);
  for(var f:List.of(pos,pos.getOpposite()))for(var p=c.relative(f);;p=p.relative(f)){
   var cell=g.parts().get(p);if(cell==null)break;var s=cell.state();
   if(s.getBlock() instanceof Bearing&&!p.equals(c)&&s.getValue(Bearing.AXIS)==axis){hubs.add(p);continue;}
   if(Face.outlet(s)&&s.getValue(Face.FACING)==f&&cell.exposed(f))outs.add(p);break;
  }
  hubs.sort(Comparator.comparingInt(p->axis.choose(p.getX(),p.getY(),p.getZ())));
  int max=0,spoons=0;boolean balanced=true;var rows=new ArrayList<Row>();var byCup=new HashMap<BlockPos,Row>();
  for(var hub:hubs){var paddles=new ArrayList<Paddle>();int[] radii=new int[6];int radius=0;
   for(var d:Direction.values())if(d.getAxis()!=axis){
    for(int i=1;;i++){var part=g.parts().get(hub.relative(d,i));if(part==null)break;var s=part.state();
     if(s.getBlock() instanceof Spoke&&s.getValue(Spoke.AXIS)==d.getAxis())continue;
     if(s.getBlock() instanceof Face f&&f.job==Job.BUCKET&&s.getValue(Face.FACING)==d){paddles.add(new Paddle(hub,d,i));radii[d.get3DDataValue()]=i;radius=Math.max(radius,i);}break;
    }
   }
   if(paddles.isEmpty())continue;
   for(var p:paddles)balanced&=radii[p.dir().getOpposite().get3DDataValue()]==p.radius();
   // The larger pockets of a wide-diameter wheel accept more per gate, but
   // energy per transferred mB still comes only from the measured level drop.
   var row=new Row(hub,List.copyOf(paddles),radius,Math.min(500,paddles.size()*(38+12*Math.min(radius,7))));rows.add(row);
   for(var p:paddles)byCup.put(p.cup(),row);max=Math.max(max,2*radius+1);spoons+=paddles.size();
  }
  var jets=new ArrayList<Jet>();var tails=new ArrayList<Tail>();
  for(var member:g.parts().values())if(member.state().getBlock() instanceof Face f){
   var p=member.pos();var d=member.state().getValue(Face.FACING);if(!member.exposed(d))continue;
   if(f.job==Job.NOZZLE){var lip=p.relative(d.getOpposite());var r=byCup.get(lip);
    if(r!=null&&lip.getY()>=r.hub().getY()&&p.getY()>=lip.getY())jets.add(new Jet(p,d,r));}
   if(f.job==Job.TAIL&&p.getY()<=c.getY())tails.add(new Tail(p,d));
  }
  jets.sort(Comparator.comparingLong(j->j.p.asLong()));tails.sort(Comparator.comparingLong(t->t.p.asLong()));
  return new Layout(axis,List.copyOf(rows),List.copyOf(jets),List.copyOf(tails),Set.copyOf(outs),max,spoons,balanced);
 }
 static int[] pose(Layout f,BlockPos c){int[] mesh=new int[5*f.spoons()];int i=0;for(var row:f.rows())for(var p:row.paddles()){
  mesh[i++]=p.hub.getX()-c.getX();mesh[i++]=p.hub.getY()-c.getY();mesh[i++]=p.hub.getZ()-c.getZ();mesh[i++]=p.dir.get3DDataValue();mesh[i++]=p.radius;
 }return mesh;}
 private MillwheelForm(){}
}
