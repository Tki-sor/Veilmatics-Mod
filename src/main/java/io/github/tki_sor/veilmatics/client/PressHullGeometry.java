package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.PressHullSketch.*;
import static net.minecraft.core.Direction.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// Long members are emitted once across connected real cells; only genuine
/// ends, bends, support bearings and thickness changes get separate geometry.
public final class PressHullGeometry {
    private static final int FLANGE=0xff4e676e,WEB=0xff2e444c,EDGE=0xff73878a,
            FOOT=0xff273a42,CAP=0xff3a525b,COPPER=0xffae754b,PIN=0xff8b5c3c;
    public static AssemblyGeometry.Plan build(List<Cell> cells){
        var actual=new LinkedHashMap<BlockPos,Cell>();for(var c:cells)actual.put(c.pos(),c);
        var mesh=new AssemblyGeometry.Builder();
        for(var c:actual.values()){
            switch(c.kind()){
                case COLUMN->{if(!continues(actual,c,DOWN,COLUMN))column(mesh,c,actual);}
                case CROWN->{
                    boolean mirrored=continues(actual,c,EAST,CROWN)||continues(actual,c,WEST,CROWN);
                    boolean cross=continues(actual,c,NORTH,CROWN)||continues(actual,c,SOUTH,CROWN);
                    if(!mirrored&&!cross)cap(mesh,c.pos());
                    if(!continues(actual,c,WEST,CROWN)&&continues(actual,c,EAST,CROWN))crown(mesh,c,EAST,actual);
                    if(!continues(actual,c,NORTH,CROWN)&&continues(actual,c,SOUTH,CROWN))crown(mesh,c,SOUTH,actual);
                    if(mirrored&&cross)corner(mesh,c.pos());
                }
                case RAM->cylinder(mesh,c.pos());
                default->{}
            }
        }
        return mesh.build();
    }
    private static boolean continues(Map<BlockPos,Cell> cells,Cell a,Direction toward,int kind){
        var b=cells.get(a.pos().relative(toward));
        return b!=null&&b.kind()==kind&&a.joins(toward)&&b.joins(toward.getOpposite());
    }
    private static Cell last(Map<BlockPos,Cell> cells,Cell first,Direction dir,int kind){
        var end=first;
        while(continues(cells,end,dir,kind))end=cells.get(end.pos().relative(dir));
        return end;
    }
    private static void column(AssemblyGeometry.Builder mesh,Cell first,Map<BlockPos,Cell> cells){
        var p=first.pos();var end=last(cells,first,UP,COLUMN).pos();
        double x=p.getX()+.5,z=p.getZ()+.5,y=p.getY(),top=end.getY()+1,d=.236,w=.073;
        var I=mesh.part("press_weight_post",AssemblyGeometry.Layer.FRAME);
        I.box(FLANGE,x-d,y,z-d,x-d+w,top,z+d)
          .box(FLANGE,x+d-w,y,z-d,x+d,top,z+d)
          .box(WEB,x-d+w,y,z-.048,x+d-w,top,z+.048)
          .box(EDGE,x-d+.003,y,z-d+.015,x-d+.018,top,z-d+.067)
          .finish();
        // A base shoe belongs to the actual lowest column, not every voxel.
        mesh.part("press_floor_shoe",AssemblyGeometry.Layer.FRAME)
          .box(FOOT,x-.37,y,z-.37,x+.37,y+.105,z+.37)
          .box(CAP,x-.27,y+.105,z-.27,x+.27,y+.212,z+.27)
          .finish();
        mesh.detail("foundation_anchor_bolts",AssemblyGeometry.Layer.FRAME)
          .box(PIN,x-.315,y+.105,z-.315,x-.245,y+.175,z-.245)
          .box(PIN,x+.245,y+.105,z+.245,x+.315,y+.175,z+.315).finish();
        if(cells.get(end.above())!=null&&cells.get(end.above()).kind()==CROWN){
            mesh.part("crown_bearing_shoe",AssemblyGeometry.Layer.FRAME)
                .box(CAP,x-.285,top-.192,z-.255,x+.285,top+.028,z+.255)
                .box(COPPER,x-.262,top+.017,z-.249,x+.262,top+.069,z+.249)
                .finish();
        }
    }
    private static void crown(AssemblyGeometry.Builder mesh, Cell a,Direction dir,Map<BlockPos,Cell> cells){
        var lo=a.pos();var hi=last(cells,a,dir,CROWN).pos();
        double x=lo.getX()+.5,z=lo.getZ()+.5,y=lo.getY()+.37,w=.227;
        boolean onX=dir==EAST;double span=1+lo.distManhattan(hi);
        double start=(onX?x:z)-.234;double end=start+span-.532;
        double u=onX?z:x,v=y+(onX?0:-.004);
        var run=mesh.part("continuous_reaction_crown",AssemblyGeometry.Layer.FRAME);
        axial(run,onX,FOOT,start,end,u-w,u+w,v,v+.114);
        axial(run,onX,WEB,start,end,u-.052,u+.052,v+.114,v+.398);
        axial(run,onX,FLANGE,start,end,u-w,u+w,v+.398,v+.51);
        axial(run,onX,EDGE,start,end,u-w+.006,u-w+.031,v+.506,v+.516);
        run.finish();
        bearing(mesh,lo,dir,u,v,true);bearing(mesh,hi,dir,u,v,false);
    }
    private static void axial(AssemblyGeometry.Part p,boolean x,int color,double lo,double hi,double near,double far,double y0,double y1){
        if(x)p.box(color,lo,y0,near,hi,y1,far);else p.box(color,near,y0,lo,far,y1,hi);
    }
    private static void bearing(AssemblyGeometry.Builder mesh,BlockPos end,Direction dir,double cross,double y,boolean inbound){
        double u=(dir==EAST?end.getX():end.getZ())+.5+(inbound?-.235:.235);
        var p=mesh.part("crown_reaction_plate",AssemblyGeometry.Layer.FRAME);
        axial(p,dir==EAST,CAP,u-.044,u+.044,cross-.24,cross+.24,y-.018,y+.514);
        axial(p,dir==EAST,COPPER,u-.026,u+.026,cross-.252,cross+.252,y+.185,y+.266);p.finish();
    }
    private static void corner(AssemblyGeometry.Builder mesh,BlockPos b){
        double x=b.getX()+.5,z=b.getZ()+.5,y=b.getY();
        mesh.part("branch_breastplate",AssemblyGeometry.Layer.FRAME)
            .box(CAP,x-.246,y+.358,z-.246,x+.246,y+.449,z+.246)
            .box(FLANGE,x-.248,y+.78,z-.248,x+.248,y+.887,z+.248).finish();
        mesh.detail("recessed_crown_pins",AssemblyGeometry.Layer.FRAME)
            .box(PIN,x-.19,y+.879,z-.19,x-.145,y+.903,z-.145)
            .box(PIN,x+.145,y+.879,z+.145,x+.19,y+.903,z+.19).finish();
    }
    private static void cylinder(AssemblyGeometry.Builder mesh,BlockPos p){
        double x=p.getX()+.5,y=p.getY(),z=p.getZ()+.5;
        var top=new AssemblyGeometry.Point(x,y+.827,z);var low=new AssemblyGeometry.Point(x,y+.255,z);
        mesh.part("ringed_cylinder_cover",AssemblyGeometry.Layer.COVER)
            .tube(FLANGE,low,top,.231,.171,12,true,true).finish();
        mesh.part("visible_compression_cylinder",AssemblyGeometry.Layer.WORKING)
            .tube(WEB,new AssemblyGeometry.Point(x,y+.20,z),top,.173,.074,12,true,true)
            .tube(COPPER,new AssemblyGeometry.Point(x,y+.155,z),new AssemblyGeometry.Point(x,y+.22,z),.242,.069,12,true,true)
            .tube(CAP,new AssemblyGeometry.Point(x,y+.122,z),new AssemblyGeometry.Point(x,y+.155,z),.185,.07,12,true,true).finish();
        mesh.part("fixed_cylinder_tie",AssemblyGeometry.Layer.FRAME)
            .box(FOOT,x-.36,y+.842,z-.36,x+.36,y+1,z+.36)
            .box(FLANGE,x-.303,y+.747,z-.303,x+.303,y+.842,z+.303).finish();
        mesh.detail("cylinder_linkage",AssemblyGeometry.Layer.WORKING)
            .box(COPPER,x+.245,y+.444,z-.125,x+.382,y+.735,z+.125)
            .box(PIN,x+.236,y+.484,z-.079,x+.39,y+.638,z+.079).finish();
    }
    private static void cap(AssemblyGeometry.Builder mesh,BlockPos b){
        double x=b.getX()+.5,z=b.getZ()+.5,y=b.getY();
        mesh.part("isolated_ram_bearing_boss",AssemblyGeometry.Layer.FRAME)
            .box(FOOT,x-.231,y+.35,z-.231,x+.231,y+.459,z+.231)
            .box(WEB,x-.153,y+.459,z-.153,x+.153,y+.747,z+.153)
            .box(FLANGE,x-.231,y+.747,z-.231,x+.231,y+.883,z+.231).finish();
    }
    private PressHullGeometry(){}
}
