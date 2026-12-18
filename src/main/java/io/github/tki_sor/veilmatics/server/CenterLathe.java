package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A live center is not a capacity token: every occupied foundation between it and the head
/// must remain part of this plant. Calculate the longest unsupported piece from the steady
/// rests actually present. Empty maintenance volume remains empty.
public final class CenterLathe {
    public static final int MAX=9,LIGHT=13,HEAVY=14, CYLINDER=15, RIB=16, GROOVE=17;
    public static boolean job(int id){return id>=LIGHT&&id<=GROOVE;}
    public static int cut(int id){return profileJob(id)?14000:id==CYLINDER?16000:id==HEAVY?20000:12000;}
    public static Item product(int id){return id==GROOVE?GROOVED_FORM_ROLL_ITEM.get():id==RIB?BEADED_FORM_ROLL_ITEM.get():id==CYLINDER?POWER_CYLINDER_ITEM.get():id==HEAVY?WHEEL_AXLE_ITEM.get():FLYWHEEL_AXLE_ITEM.get();}
    static int job(Item i){return i==BEADED_FORM_ROLL_ITEM.get()?RIB:i==GROOVED_FORM_ROLL_ITEM.get()?GROOVE:i==POWER_CYLINDER_ITEM.get()?CYLINDER:i==WHEEL_AXLE_ITEM.get()?HEAVY:i==FLYWHEEL_AXLE_ITEM.get()?LIGHT:-1;}
    public static boolean supports(int id,int span,int free){return (id==LIGHT||id==HEAVY)&&span<=MAX&&span>=(id==HEAVY?5:2)&&free<=(id==HEAVY?3:4);}
    /// Every extra seated guide contributes two blocks of useful bar travel. A bank
    /// that cannot pass the far face leaves a blind hole and must not issue a cylinder.
    public static boolean through(int span,int free,int guides){
        return span>=3&&span<=MAX&&free<=4&&guides>0&&guides*2>=span-1;
    }
    static Item blank(int work){return profileJob(work)?BENDING_ROLL_ITEM.get():work==CYLINDER?ROLLED_STEEL_SLEEVE.get():SHAFT_ITEM.get();}
    static int pieces(int work){return work==CYLINDER||profileJob(work)?1:work==HEAVY?3:2;}
    public static boolean profileJob(int id){return id==RIB||id==GROOVE;}
    /// Three real template stops: machine the two shoulders or the center valley.
    /// Preserve the template stations (not only the title) with a partly cut roller.
    public static int profile(int marks){
        if(marks<0)return -1;int present=marks&511,deep=(marks>>>9)&511;
        if(Integer.bitCount(present)!=3)return -1;
        int left=Integer.numberOfTrailingZeros(present),right=31-Integer.numberOfLeadingZeros(present);
        int edges=(1<<left)|(1<<right),middle=present^edges;
        if(Math.abs(2*Integer.numberOfTrailingZeros(middle)-left-right)>1)return -1;
        return deep==middle?GROOVE:deep==edges?RIB:-1;
    }
    public static int freeInterval(int n,int mask){
        int last=0,max=0;for(int i=1;i<n;i++)if((mask&(1<<i))!=0){max=Math.max(max,i-last);last=i;}return Math.max(max,n-last);
    }
    public record Run(BlockPos start,BlockPos end,Direction direction,int length,int unsupported,int rests,int guides,int marks,java.util.List<BlockPos> feed){
        boolean fits(int id){return profileJob(id)?id==profile(marks)&&length>=4&&unsupported<=5:id==CYLINDER?through(length,unsupported,guides):supports(id,length,unsupported);}
        boolean clear(ServerLevel l){return clear(l,LIGHT);}
        boolean clear(ServerLevel l,int job){
            for(int i=1;i<length;i++){var p=start.relative(direction,i);
                if(!l.isLoaded(p)||!l.getFluidState(p).isEmpty())return false;var s=l.getBlockState(p);
                var sweep=job==CYLINDER?(direction.getAxis()==Direction.Axis.X?X_BORE:Z_BORE):(direction.getAxis()==Direction.Axis.X?X_ROD:Z_ROD);
                if(job==CYLINDER){
                    var top=p.above();if(!l.isLoaded(top)||!l.getFluidState(top).isEmpty())return false;
                    if(Shapes.joinIsNotEmpty(sweep.move(0,-1,0),l.getBlockState(top).getCollisionShape(l,top),BooleanOp.AND))return false;
                }
                if(s.is(BEAM_STEADY.get())&&s.getValue(BeamSteadyBlock.FACING).getAxis()==direction.getAxis())continue;
                if(Shapes.joinIsNotEmpty(sweep,s.getCollisionShape(l,p),BooleanOp.AND))return false;
            }return true;
        }
    }
    private static final VoxelShape X_ROD=Block.box(0,10.9,5.8,16,15.1,10.2),Z_ROD=Block.box(5.8,10.9,0,10.2,15.1,16);
    private static final VoxelShape X_BORE=Block.box(0,8.6,3.6,16,17.4,12.4),Z_BORE=Block.box(3.6,8.6,0,12.4,17.4,16);
    private static int guides(VoxelPlant.Snapshot view,BlockPos tail,Direction along) {
        var last=view.parts().get(tail);int count=0;
        for(int index=1;index<=4;index++){
            var p=tail.relative(along,index);var next=view.parts().get(p);var base=view.parts().get(p.below());
            if(next==null||last.exposed(along)||next.exposed(along.getOpposite())||next.exposed(Direction.DOWN)||base==null
                    ||!(next.state().getBlock() instanceof BoringGuideBlock)||next.state().getValue(BoringGuideBlock.FACING)!=along.getOpposite())break;
            count++;last=next;
        }
        return count;
    }
    private static int template(VoxelPlant.Snapshot shape,BlockPos head,Direction along,int length){
        int marked=0,narrow=0;
        for(int station=1;station<length;station++){
            var on=head.relative(along,station);int setting=-1;
            for(var side:new Direction[]{along.getClockWise(),along.getCounterClockWise()}){
                var pad=shape.parts().get(on.relative(side));if(pad==null||!(pad.state().getBlock() instanceof ProfileStopBlock)
                    ||pad.state().getValue(ProfileStopBlock.FACING)!=side.getOpposite()||pad.exposed(Direction.DOWN))continue;
                int d=pad.state().getValue(ProfileStopBlock.INSET)?1:0;
                if(setting>=0&&d!=setting)return -1;setting=d;
            }
            if(setting>=0){marked|=1<<station;if(setting==1)narrow|=1<<station;}
        }return marked|(narrow<<9);
    }
    static @Nullable Run fit(VoxelPlant.Snapshot s,BlockPos head){
        var a=s.parts().get(head);if(a==null||!(a.state().getBlock() instanceof TurningHeadstock)||a.exposed(Direction.DOWN))return null;
        var prev=s.parts().get(head.below());if(prev==null)return null;var d=a.state().getValue(TurningHeadstock.FACING);int rests=0;
        for(int i=1;i<=MAX;i++){
            var p=head.relative(d,i);var rail=s.parts().get(p.below());if(rail==null||prev.exposed(d)||rail.exposed(d.getOpposite())||!(rail.role().equals("frame")||rail.role().equals("service_frame")||rail.role().equals("traverse_way")))return null;
            prev=rail;var n=s.parts().get(p);if(n==null)continue;if(n.exposed(Direction.DOWN))return null;
            if(n.role().equals("live_center"))return i>=2&&n.state().getValue(LiveCenterBlock.FACING)==d.getOpposite()?new Run(head,p,d,i,freeInterval(i,rests),rests,guides(s,p,d),template(s,head,d,i),BarFeedCradle.line(s,head,d)):null;
            if(!n.state().is(BEAM_STEADY.get())||n.state().getValue(BeamSteadyBlock.FACING).getAxis()!=d.getAxis())return null;rests|=1<<i;
        }return null;
    }
    private CenterLathe(){}
}
