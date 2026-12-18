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
    static final double RUNWAY_GAUGE=.176;
    private static final double RAIL_CROWN=.790;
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
            var cross=new Point(first.getX()+.5,first.getY(),first.getZ()+.5);
            runway(support,axis,cross,a,b);
            if(b-a>.42){
                var bus=draft.detail("feed_"+first.asLong()+"_"+axis,Layer.SERVICES);
                section(bus,axis,cross,a+.09,b-.09,.204,.222,.659,.677,DARK_COPPER);
                bus.finish();
            }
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

    /// Continuous narrow steel heads, deep on the side but not seen as a
    /// roof from above. The center is always left open for the downward falls.
    private static void runway(Part destination,Direction.Axis axis,Point hub,double a,double b){
        for(int sign:new int[]{-1,1}){
            double p=sign*RUNWAY_GAUGE;
            section(destination,axis,hub,a,b,p-.035,p+.035,.667,.684,BASE);
            section(destination,axis,hub,a,b,p-.019,p+.019,.684,.767,BEAM);
            section(destination,axis,hub,a,b,p-.030,p+.030,.767,RAIL_CROWN,RAIL);
        }
    }

    private static void junction(AssemblyGeometry.Builder b,BlockPos pos,int exits){
        int x=pos.getX(),y=pos.getY(),z=pos.getZ();
        double cx=x+.5,cz=z+.5;
        var hub=new Point(cx,y,cz);
        var joint=b.part("rail_chair_"+pos.asLong(),Layer.FRAME);
        boolean xRun=has(exits,Direction.EAST)||has(exits,Direction.WEST);
        boolean zRun=has(exits,Direction.NORTH)||has(exits,Direction.SOUTH);
        boolean lift=has(exits,Direction.UP)||has(exits,Direction.DOWN);
        // The shoes overlap the real rail heads at the splices. A bend has
        // both sets of heads but no independent square ring or roof panel.
        if(xRun||!zRun&&!lift)runway(joint,Direction.Axis.X,hub,cx-.245,cx+.245);
        if(zRun)runway(joint,Direction.Axis.Z,hub,cz-.245,cz+.245);
        if(lift){
            // Vertical sleeves surround the path and tie to the landing's
            // wheels, rather than running a plate across the hanging piece.
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                double lx=cx+sx*.237,lz=cz+sz*.237;
                joint.box(BASE,lx-.048,y+.265,lz-.048,lx+.048,y+.748,lz+.048)
                     .box(RAIL,lx-.044,y+.733,lz-.044,lx+.044,y+.785,lz+.044);
            }
        }
        joint.finish();
        var fit=b.detail("rail_splice_"+pos.asLong(),Layer.SERVICES);
        if(xRun^zRun){
            var axis=xRun?Direction.Axis.X:Direction.Axis.Z;
            var positive=xRun?Direction.EAST:Direction.SOUTH;
            double center=xRun?cx:cz;
            for(int sign:new int[]{-1,1}){
                double u=sign*RUNWAY_GAUGE;
                if(has(exits,positive)&&has(exits,positive.getOpposite()))continue;
                double end=has(exits,positive)?center-.223:center+.223;
                section(fit,axis,hub,end-.020,end+.020,u-.035,u+.035,.786,.831,DARK_COPPER);
            }
        }else if(xRun){
            // Fasteners on the flange at the four intersecting running heads.
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                double px=cx+sx*RUNWAY_GAUGE,pz=cz+sz*RUNWAY_GAUGE;
                fit.box(COPPER,px-.016,y+.652,pz-.016,px+.016,y+.677,pz+.016);
            }
        }
        fit.finish();
    }
}
