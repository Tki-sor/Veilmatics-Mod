package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import org.jspecify.annotations.Nullable;

/// No source block is treated as an infinite power supply. A surveyed reservoir or a
/// measured water tower passes actual fluid into a separate lower, accepting outlet.
final class MillwheelWater{
 interface Supply{
   BlockPos source(); int available(); int levelAfter(int n); boolean shorted(FluidLine tail); int pass(FluidLine tail,int n);
 }
 private record Tank(BlockPos source,FluidLine in,int stock) implements Supply{
   public int available(){return in.available();}
   public int levelAfter(int n){return source.getY()*16+(int)Math.floor(16*TowerHead.surface(Math.max(0,stock-n)));}
   public boolean shorted(FluidLine tail){return in.sharesCircuit(tail);}
   public int pass(FluidLine tail,int n){return in.passTo(tail,n);}
 }
 private record Dam(BlockPos source,ReservoirEntity body,int available,EarthenBasin.Chart chart) implements Supply{
   public int levelAfter(int n){return (int)Math.floor(16*chart.surfaceY(Math.max(0,body.volume()-n)));}
   public boolean shorted(FluidLine tail){return false;} // wheelTail16 rejects this body's own sink.
   public int pass(FluidLine tail,int n){return body.pass(tail,Math.min(available,n));}
 }
 static @Nullable Supply supply(ServerLevel l,MillwheelForm.Jet j){
   var p=j.p();var face=j.feed();var dam=DamRunner.connection(l,p,face);
   if(dam!=null){if(dam.shut())return null;var gate=dam.gate();var st=PowerCableBlock.loaded(l,gate);
    if(st==null||!(st.getBlock() instanceof DamPlant.Gate)||l.hasNeighborSignal(gate)||st.getValue(DamPlant.Gate.OPENING)==0)return null;
    var shape=VoxelPlant.read(l,gate);var part=shape.parts().get(gate);if(!shape.formed()||part==null||!part.exposed(st.getValue(DamPlant.Gate.FACING))||!(TransportBlockEntity.present(l,gate) instanceof ReservoirEntity body))return null;
    var chart=body.chart(l,shape);if(!chart.certain())return null;
    int available=Math.max(0,Math.min(st.getValue(DamPlant.Gate.OPENING)*96,body.volume()-chart.floorAt(gate.getY())));
    return available>0?new Dam(gate,body,available,chart):null;
   }
   var gravity=FluidLine.gravity(l,p.relative(face),face.getOpposite());if(gravity==null||gravity.closed()||gravity.line().available()<=0)return null;
   var tank=ProcessBuffer.get(l,gravity.seat(),false);return tank==null?null:new Tank(gravity.seat(),gravity.line(),tank.stock(l));
 }
 static int drop16(Supply feed,FluidLine delivery,MillwheelForm.Jet j,MillwheelForm.Tail tail,int amount){
    if(feed.shorted(delivery))return 0;
    int tailLevel=delivery.wheelTail16(tail.p(),feed.source(),amount);if(tailLevel==Integer.MAX_VALUE)return 0;
    // Never claim more head than water actually reaches, or more drop than
    // the fitted wheel can intercept before a bucket passes bottom dead centre.
    int top=Math.min(feed.levelAfter(amount),j.p().getY()*16+8);
    int low=Math.max(tailLevel,(j.row().hub().getY()-j.row().radius())*16+4);
    return Math.clamp((long)top-low,0,32*j.row().radius()+8);
 }
 private MillwheelWater(){}
}
