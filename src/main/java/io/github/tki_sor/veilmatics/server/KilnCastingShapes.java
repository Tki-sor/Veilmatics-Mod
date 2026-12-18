package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.*;
final class KilnCastingShapes{
 private record Box(double l,double b,double n,double r,double t,double s){
  VoxelShape at(int quarter){double x0=l,z0=n,x1=r,z1=s;for(int i=0;i<quarter;i++){double a=16-z1,c=x0,f=16-z0,g=x1;x0=a;z0=c;x1=f;z1=g;}return Block.box(x0,b,z0,x1,t,z1);}
 }
 private static final Box[] DRAW={new Box(2,0,0,4,1,15),
    new Box(2,1,0,4,9,14),
    new Box(2,2,0,4,3,15),
    new Box(2,9,0,5,11,5),
    new Box(2,11,4,5,15,13),
    new Box(2,15,3,5,16,13),
    new Box(3,6,11,4,9,16),
    new Box(4,9,0,5,10,2),
    new Box(5,10,0,6,12,5),
    new Box(5,12,3,11,15,5),
    new Box(5,12,11,11,15,13),
    new Box(5,15,3,11,16,5),
    new Box(5,15,11,11,16,13),
    new Box(6,11,0,10,12,5),
    new Box(10,10,0,11,12,5),
    new Box(11,9,0,12,10,2),
    new Box(11,9,0,14,11,5),
    new Box(11,11,4,14,15,13),
    new Box(11,15,3,14,16,13),
    new Box(12,0,0,14,1,15),
    new Box(12,1,0,14,9,14),
    new Box(12,2,0,14,3,15),
    new Box(12,6,11,13,9,16)};
 private static final Box[] BELL={new Box(2,7,1,5,11,14),
    new Box(3,2,3,5,5,13),
    new Box(3,5,3,5,7,13),
    new Box(3,6,0,5,12,1),
    new Box(3,11,3,5,14,13),
    new Box(4,0,4,5,2,12),
    new Box(4,14,4,5,16,12),
    new Box(5,0,4,11,2,5),
    new Box(5,0,11,11,2,12),
    new Box(5,2,3,11,5,5),
    new Box(5,2,11,11,5,13),
    new Box(5,5,3,11,7,5),
    new Box(5,5,11,11,7,13),
    new Box(5,6,0,11,7,1),
    new Box(5,7,11,11,11,14),
    new Box(5,11,0,11,12,1),
    new Box(5,11,3,11,14,5),
    new Box(5,11,11,11,14,13),
    new Box(5,14,4,11,16,5),
    new Box(5,14,11,11,16,12),
    new Box(11,0,4,12,2,12),
    new Box(11,2,3,13,5,13),
    new Box(11,5,3,13,7,13),
    new Box(11,6,0,13,12,1),
    new Box(11,7,1,14,11,14),
    new Box(11,11,3,13,14,13),
    new Box(11,14,4,12,16,12)};
 private static final VoxelShape[][] SHAPES=new VoxelShape[2][4];
 static{for(int a=0;a<2;a++)for(int r=0;r<4;r++){var result=Shapes.empty();for(var box:a==0?DRAW:BELL)result=Shapes.or(result,box.at(r));SHAPES[a][r]=result.optimize();}}
 static VoxelShape port(Direction facing,boolean bell){int r=switch(facing){case EAST->1;case SOUTH->2;case WEST->3;default->0;};return SHAPES[bell?1:0][r];}
}
