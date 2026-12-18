package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Layer;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Part;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Plan;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Point;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/// Whole gantry from the proved support graph. A straight run is swept once
/// without a cap per slot. Real bends, branches and stops alone own join plates.
public final class EtchGantryBody {
    private static final int BEAM=0xff3e585e, BASE=0xff263c43, RAIL=0xff728b8b,
            SPUR=0xff557070, INNER=0xff172d33, COPPER=0xffad825b, DARK_COPPER=0xff775139;
    private static final List<Direction> RUNS=List.of(Direction.EAST,Direction.UP,Direction.SOUTH);
    private static final Direction[] FACES=Direction.values();
    private static final Plan EMPTY_MESH=new AssemblyGeometry.Builder().build();
    public static final EtchGantryBody EMPTY=new EtchGantryBody(Map.of(),EMPTY_MESH,0);

    private final Map<BlockPos,Integer> cells;
    private final Plan mesh;
    private final int runs;
    private EtchGantryBody(Map<BlockPos,Integer> cells,Plan mesh,int runs){
        this.cells=Map.copyOf(cells);this.mesh=mesh;this.runs=runs;
    }

    public Plan mesh(){return mesh;}
    public Set<BlockPos> nodes(){return cells.keySet();}
    public int spans(){return runs;}
    public boolean empty(){return cells.isEmpty();}
    public AABB hull(BlockPos origin){
        var b=mesh.bounds();var l=b.min();var h=b.max();
        return new AABB(l.x()+origin.getX(),l.y()+origin.getY(),l.z()+origin.getZ(),
                h.x()+origin.getX(),h.y()+origin.getY(),h.z()+origin.getZ());
    }

    public static EtchGantryBody compile(int[] packed){
        if(packed.length==0||packed.length%4!=0||packed.length/4>VoxelPlant.PART_LIMIT)return EMPTY;
        var nodes=new LinkedHashMap<BlockPos,Integer>();
        for(int i=0;i<packed.length;i+=4){
            int x=packed[i],y=packed[i+1],z=packed[i+2],mask=packed[i+3];
            if(Math.abs((long)x)>VoxelPlant.PART_LIMIT||Math.abs((long)y)>VoxelPlant.PART_LIMIT
                    ||Math.abs((long)z)>VoxelPlant.PART_LIMIT||(mask&~63)!=0
                    ||nodes.put(new BlockPos(x,y,z),mask)!=null)return EMPTY;
        }
        // Refuse an incomplete or malformed graph, rather than stealing the
        // original baked model and drawing a connection the machine never had.
        for(var n:nodes.entrySet())for(var side:FACES)
            if(has(n.getValue(),side)&&!has(nodes.getOrDefault(n.getKey().relative(side),0),side.getOpposite()))return EMPTY;
        var b=new AssemblyGeometry.Builder();
        int count=0;
        for(var n:nodes.entrySet()){
            var start=n.getKey();int exits=n.getValue();
            for(var side:RUNS){
                if(!has(exits,side)||has(exits,side.getOpposite()))continue;
                var end=start;
                while(has(nodes.get(end),side))end=end.relative(side);
                rail(b,start,end,side);
                count++;
            }
            if(!straight(exits))junction(b,start,exits);
        }
        return new EtchGantryBody(nodes,b.build(),count);
    }

    public static int bit(Direction side){return 1<<side.get3DDataValue();}
    private static boolean has(int mask,Direction side){return (mask&bit(side))!=0;}
    private static boolean straight(int mask){
        for(var d:RUNS)if(mask==(bit(d)|bit(d.getOpposite())))return true;
        return false;
    }

    private static void rail(AssemblyGeometry.Builder draft,BlockPos first,BlockPos last,Direction run){
        var axis=run.getAxis();
        var support=draft.part("rail_"+first.asLong()+"_"+axis,Layer.FRAME);
        double a=along(first,axis)+.38,b=along(last,axis)+.62;
        if(axis==Direction.Axis.Y){
            var cross=new Point(first.getX()+.5,0,first.getZ()+.5);
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                double x=sx*.238,z=sz*.238;
                // Four real angle rails: the carriage can leave the vertical
                // column along either horizontal axis, not through a wall.
                section(support,axis,cross,a,b,x-.050,x+.050,z-.053,z+.053,BASE);
                section(support,axis,cross,a,b,x-.046,x+.046,z-.056,z-.028,RAIL);
                section(support,axis,cross,a,b,x-.057,x-.029,z-.046,z+.046,SPUR);
            }
            int length=last.getY()-first.getY();
            for(int n=0;n<=length;n++){
                double y=first.getY()+n+.685;
                // Small external sleeves at the four legs do not close a
                // transverse port at the landing or cover its working slot.
                for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                    double x=sx*.239,z=sz*.239;
                    section(support,axis,cross,y,y+.105,x-.073,x+.073,z-.073,z+.073,BEAM);
                }
            }
        }else{
            var cross=new Point(first.getX()+.5,first.getY()+.680,first.getZ()+.5);
            for(int sign:new int[]{-1,1}){
                double p=sign*.223;
                section(support,axis,cross,a,b,p-.061,p+.061,-.072,.012,BASE);
                section(support,axis,cross,a,b,p-.043,p+.043,.010,.089,BEAM);
                section(support,axis,cross,a,b,p-.068,p+.068,.086,.110,RAIL);
            }
            int length=axis==Direction.Axis.X?last.getX()-first.getX():last.getZ()-first.getZ();
            for(int i=0;i<=length;i+=2){
                double at=along(first,axis)+i+.444;
                section(support,axis,cross,at,at+.116,-.302,-.171,.061,.089,SPUR);
                section(support,axis,cross,at,at+.116,.171,.302,.061,.089,SPUR);
            }
            var bus=draft.detail("feed_"+first.asLong()+"_"+axis,Layer.SERVICES);
            section(bus,axis,cross,a+.09,b-.09,.277,.293,-.040,-.013,DARK_COPPER);
            bus.finish();
        }
        support.finish();
    }

    /// Axis-aligned sweeps have no seams except at the actual joints. The two
    /// cross sections leave an open central track instead of a cuboid casing.
    private static void section(Part p,Direction.Axis axis,Point center,double a,double b,
                                double u0,double u1,double v0,double v1,int color){
        switch(axis){
            case X -> p.box(color,a,center.y()+v0,center.z()+u0,b,center.y()+v1,center.z()+u1);
            case Y -> p.box(color,center.x()+u0,a,center.z()+v0,center.x()+u1,b,center.z()+v1);
            case Z -> p.box(color,center.x()+u0,center.y()+v0,a,center.x()+u1,center.y()+v1,b);
        }
    }
    private static int along(BlockPos p,Direction.Axis axis){return switch(axis){case X->p.getX();case Y->p.getY();case Z->p.getZ();};}

    private static void junction(AssemblyGeometry.Builder b,BlockPos pos,int exits){
        int x=pos.getX(),y=pos.getY(),z=pos.getZ();
        var joint=b.part("yoke_"+pos.asLong(),Layer.FRAME);
        // No bulkhead across the working axis. The same real opening can
        // receive a vertical run, a tray from below, or the forming bath.
        band(joint,x,y,z,.192,.327,.612,.672,BASE);
        band(joint,x,y,z,.228,.326,.672,.738,BEAM);
        band(joint,x,y,z,.270,.306,.737,.772,INNER);
        if(Integer.bitCount(exits)<=1){
            var stop=b.part("limit_"+pos.asLong(),Layer.COVER);
            boolean cross=has(exits,Direction.EAST)||has(exits,Direction.WEST);
            for(double u:new double[]{.262,.738})
                if(cross)stop.box(DARK_COPPER,x+.444,y+.744,z+u-.038,x+.556,y+.815,z+u+.038);
                else stop.box(DARK_COPPER,x+u-.038,y+.744,z+.444,x+u+.038,y+.815,z+.556);
            stop.finish();
        }else{
            var clamp=b.detail("bolts_"+pos.asLong(),Layer.WORKING);
            for(double dx:new double[]{.265,.695})for(double dz:new double[]{.265,.695})
                clamp.box(COPPER,x+dx,y+.733,z+dz,x+dx+.035,y+.766,z+dz+.035);
            clamp.finish();
        }
        joint.finish();
    }

    private static void band(Part out,int x,int y,int z,double o,double i,double bottom,double top,int color){
        out.box(color,x+o,y+bottom,z+o,x+1-o,y+top,z+i)
           .box(color,x+o,y+bottom,z+1-i,x+1-o,y+top,z+1-o)
           .box(color,x+o,y+bottom,z+i,x+i,y+top,z+1-i)
           .box(color,x+1-i,y+bottom,z+i,x+1-o,y+top,z+1-i);
    }
}
