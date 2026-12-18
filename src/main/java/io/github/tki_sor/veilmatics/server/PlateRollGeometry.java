package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Fit the sheet to the three *actual* contact lines. A longer roller on
/// only one stand does not create extra width. Blank space elsewhere is immaterial.
public final class PlateRollGeometry {
    public record Row(BlockPos start,Direction axis,int pieces,boolean crown,boolean drives,int bite,List<Integer> profiles) {
        int profileAt(int coordinate){return profiles.get(coordinate-first());}
        int first(){return along(start,axis);}
        int last(){return first()+pieces-1;}
        int line(){return along(start,lateral(axis));}
    }
    public record Die(Row entry,Row crown,Row exit,int from,int width,int left,int right,boolean sleeve,int plain,int channels,int trackPairs){
        int lane(int axis){return axis<from||axis>=from+width?-1:kind(entry,crown,exit,axis);}
        // At the second bite both side flanges must be supported in adjacent
        // real roll lanes. The separated pairs form independent full-width rails.
        boolean trackSide(int axis){
            if(lane(axis)!=2)return false;
            int lo=axis,hi=axis;int reg=crown.profileAt(axis)/3;while(lane(lo-1)==2&&crown.profileAt(lo-1)/3==reg)lo--;while(lane(hi+1)==2&&crown.profileAt(hi+1)/3==reg)hi++;
            return axis-lo < ((hi-lo+1)/2)*2;
        }
        public int price(){return sleeve?1600:1200;}
        public int span(){return left+right;}
    }
    public record Port(BlockPos pos,Direction face){BlockPos store(){return pos.relative(face);}}
    public record Layout(List<Row> draws,@Nullable Die die,List<Port> feeds,List<Port> exits){
        public boolean ready(){return die!=null&&!feeds.isEmpty()&&!exits.isEmpty();}
    }
    static int along(BlockPos p,Direction d){return d.getAxis()==Direction.Axis.X?p.getX():p.getZ();}
    static Direction lateral(Direction d){return d.getAxis()==Direction.Axis.X?Direction.SOUTH:Direction.EAST;}
    private static boolean roll(VoxelPlant.Part p,Direction d){return p!=null&&p.state().getBlock() instanceof PlateRollBlock.Roll&&p.state().getValue(PlateRollBlock.Roll.AXIS)==d.getAxis();}
    private static boolean end(VoxelPlant.Part p,Direction face){return p!=null&&p.state().getBlock() instanceof PlateRollBlock.End&&p.state().getValue(PlateRollBlock.End.FACE)==face;}
    private static boolean screw(VoxelPlant.Part p){return p.state().getBlock() instanceof PlateRollBlock.Screw;}
    private static int kind(Row front,Row crown,Row back,int x){
        int a=front.profileAt(x),b=crown.profileAt(x),c=back.profileAt(x);
        return a==0&&b==0&&c==0?0:a%3==2&&b%3==1&&c%3==2&&a/3==b/3&&c/3==b/3&&(crown.bite==1||crown.bite==2)?crown.bite:-1;
    }
    public static int[] motion(Layout layout,BlockPos origin){var d=layout.die();var geometry=new ArrayList<Integer>();
        for(var row:layout.draws()){
            int sign=d==null?0:row==d.entry()?1:row==d.exit()?1:row==d.crown()?-1:0;
            int plains=0,channels=0,trackSides=0;for(int i=0;i<row.pieces();){
                int surface=row.profiles().get(i),until=i+1;
                // Profiled stock has a shoulder in every roller segment. Only smooth runs merge in the mesh.
                int mode=d!=null&&row==d.crown()?d.lane(row.first()+i):-1;
                if(surface==0)while(until<row.pieces()&&row.profiles().get(until)==0&&(d==null||row!=d.crown()||d.lane(row.first()+until)==mode))until++;
                var pos=row.start().relative(row.axis(),i).subtract(origin);
                int from=0,across=0;
                if(mode==0){from=plains;across=until-i;plains+=across;}
                else if(mode==1){from=channels;across=until-i;channels+=across;}
                else if(mode==2&&d.trackSide(row.first()+i)){from=trackSides;across=until-i;trackSides+=across;}
                for(int n:new int[]{pos.getX(),pos.getY(),pos.getZ(),row.axis().get3DDataValue(),until-i,sign+surface*3,from,across})geometry.add(n);
                i=until;
            }
        }return geometry.stream().mapToInt(Integer::intValue).toArray();
    }
    public static Layout read(VoxelPlant.Snapshot snap){
        var parts=snap.parts();var rows=new ArrayList<Row>();var feeds=new ArrayList<Port>();var outs=new ArrayList<Port>();
        for(var p:parts.values()){
            var s=p.state();var pos=p.pos();
            if(s.getBlock() instanceof PlateRollBlock.Table table){var f=s.getValue(PlateRollBlock.Table.FACE);
                if(p.exposed(f))(table.out?outs:feeds).add(new Port(pos,f));continue;}
            if(!(s.getBlock() instanceof PlateRollBlock.Roll))continue;
            var d=Direction.fromAxisAndDirection(s.getValue(PlateRollBlock.Roll.AXIS),Direction.AxisDirection.POSITIVE);
            if(roll(parts.get(pos.relative(d.getOpposite())),d))continue;
            int n=1;while(roll(parts.get(pos.relative(d,n)),d))n++;
            var lo=parts.get(pos.relative(d.getOpposite()));var hi=parts.get(pos.relative(d,n));
            boolean seated=end(lo,d)&&end(hi,d.getOpposite()),crown=seated&&screw(lo)&&screw(hi);
            int bite=crown&&lo.state().getValue(PlateRollBlock.Screw.BITE).equals(hi.state().getValue(PlateRollBlock.Screw.BITE))?lo.state().getValue(PlateRollBlock.Screw.BITE):-1;
            boolean support=seated&&!screw(lo)&&!screw(hi);
            boolean connected=support&&(lo.state().getBlock() instanceof PlateRollBlock.Drive||hi.state().getBlock() instanceof PlateRollBlock.Drive);
            var forms=new ArrayList<Integer>(n);for(int i=0;i<n;i++){var st=parts.get(pos.relative(d,i)).state();
                int surface=((PlateRollBlock.Roll)st.getBlock()).surface;
                forms.add(surface==0?0:surface+3*(st.hasProperty(PlateRollBlock.Collar.REGISTER)?st.getValue(PlateRollBlock.Collar.REGISTER):1));
            }
            rows.add(new Row(pos,d,n,crown,connected,bite>=0?bite:support?-2:-1,List.copyOf(forms)));
        }
        rows.sort(Comparator.comparingLong(r->r.start.asLong()));
        feeds.sort(Comparator.comparingLong(x->x.pos.asLong()));outs.sort(Comparator.comparingLong(x->x.pos.asLong()));
        Die best=null;
        // Only a line that actually contains the motor bearing can drive a bed.
        for(var driven:rows)if(driven.drives)for(var upper:rows)if(upper.crown&&upper.bite>0&&upper.axis==driven.axis&&upper.start.getY()==driven.start.getY()+1){
            int a=upper.line()-driven.line();if(a==0)continue;
            for(var back:rows)if(back!=driven&&back.bite==-2&&back.axis==driven.axis&&back.start.getY()==driven.start.getY()){
                int b=back.line()-upper.line();if(Integer.signum(b)!=Integer.signum(a))continue;
                int lo=Math.max(driven.first(),Math.max(upper.first(),back.first())),hi=Math.min(driven.last(),Math.min(upper.last(),back.last()));
                if(hi<lo)continue;
                // Wider supports form a shallower arc; a deeper screw setting can close a short span.
                int left=Math.abs(a),right=Math.abs(b);boolean sleeve=2L*upper.bite>=1L*left*right+1;
                int plain=0,channels=0,pairs=0,run=0,lastRegistration=-1;for(int axis=lo;axis<=hi;axis++){
                    int type=kind(driven,upper,back,axis);if(type==0)plain++;else if(type==1)channels++;
                    if(type==2){int reg=upper.profileAt(axis)/3;if(reg!=lastRegistration)run=0;lastRegistration=reg;if((++run&1)==0)pairs++;}else run=0;
                }
                var d=new Die(driven,upper,back,lo,hi-lo+1,left,right,sleeve,plain,channels,pairs);
                if(best==null||(d.plain+d.channels+2*d.trackPairs)>(best.plain+best.channels+2*best.trackPairs)||(d.plain+d.channels+2*d.trackPairs)==(best.plain+best.channels+2*best.trackPairs)&&(d.width>best.width||d.width==best.width&&d.span()<best.span()))best=d;
            }
        }
        return new Layout(List.copyOf(rows),best,List.copyOf(feeds),List.copyOf(outs));
    }
}
