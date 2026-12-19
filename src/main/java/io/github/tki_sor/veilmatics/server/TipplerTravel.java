package io.github.tki_sor.veilmatics.server;

import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// Installation clearance at 1/16 block resolution. Coordinates are local to the
/// rail centre: a = track, u = toward the receiving pit, v = above the pivot.
/// Only precomputed shapes are used while a wagon is running; no plant search.
final class TipplerTravel {
    static final float PIVOT=8.16f, CHEST_BASE=7.26f, CHEST_SCALE=.75f, MAX_LID=62f;
    // Native flat rails park the entity at 1/16 (old) or 0.1 (new); the
    // rigid wagon follows that real position while the steel cradle does not.
    private static final double BASE_LO=7, BASE_HI=7.6;
    private static final double EPS=.12; // curved travel between samples plus vanilla cart render jitter
    enum Part { LID, ROLL }
    record Fault(String key,BlockPos pos){}
    private record Cell(BlockPos offset,BitSet occupied){}
    private record Plan(Cell[] lid,Cell[] roll){}
    private static final Map<Integer,Plan> plans=new java.util.concurrent.ConcurrentHashMap<>();
    private TipplerTravel(){}
    private static Plan plan(Direction track,Direction out){
        return plans.computeIfAbsent(track.ordinal()*6+out.ordinal(),cacheKey->{
            var lid=new Bake(track,out);var roll=new Bake(track,out);
            for(double open=0;open<=MAX_LID;open+=2)for(int rear:new int[]{-1,1})lid.cover(open,0,rear);
            for(double tilt=0;tilt<=150;tilt+=2.5){
                for(int rear:new int[]{-1,1})roll.cover(MAX_LID,tilt,rear);
                double length=RotaryTippler.CART_HALF_LENGTH;
                // Native open tub: floor and rim walls, not a solid crate through the centre.
                roll.rect(-length,length,-8,8,-6.16,-4.16+(BASE_HI-BASE_LO),tilt);
                for(int k:new int[]{-1,1}){
                    roll.rect(k*9-1,k*9+1,-8,8,-4.16,3.84+(BASE_HI-BASE_LO),tilt);
                    roll.rect(-8,8,k*7-1,k*7+1,-4.16,3.84+(BASE_HI-BASE_LO),tilt);
                    // The fixed hollow insert belongs to the real native cargo block (not the lid).
                    double edge=k*CHEST_SCALE*6.5,hw=7*CHEST_SCALE;
                    roll.cart(edge-.5*CHEST_SCALE,edge+.5*CHEST_SCALE,-hw,hw,CHEST_BASE-PIVOT,CHEST_BASE-PIVOT+7.5,tilt);
                    roll.cart(-hw,hw,edge-.5*CHEST_SCALE,edge+.5*CHEST_SCALE,CHEST_BASE-PIVOT,CHEST_BASE-PIVOT+7.5,tilt);
                }
                roll.cart(-5.25,5.25,-5.25,5.25,CHEST_BASE-PIVOT,CHEST_BASE-PIVOT+.9,tilt);
                for(int side:new int[]{-1,1}){
                    roll.rect(-8,8,side*5.4-.76,side*5.4+.76,-8.10,-6.92,tilt);
                    for(int end:new int[]{-1,1})
                        roll.rect(end*5.1-1.52,end*5.1+1.52,side*7.9-1.34,side*7.9+1.34,-8.35,1.63,tilt);
                }
            }
            return new Plan(lid.cells(),roll.cells());
        });
    }
    static Fault blocked(ServerLevel world,BlockPos rail,BlockPos dock,Direction track,Direction out,boolean full,int step){
        var p=plan(track,out);
        int swing=Math.min(step,90-step);
        if(full||swing<=19){var hit=first(world,rail,dock,out,p.lid);if(hit!=null)return new Fault("lid_clearance",hit);}
        if(full||swing>=18){var hit=first(world,rail,dock,out,p.roll);if(hit!=null)return new Fault("roll_clearance",hit);}
        return null;
    }
    private static BlockPos first(ServerLevel w,BlockPos rail,BlockPos dock,Direction out,Cell[] cells){
        var bed=rail.below();
        for(var c:cells){
            var pos=rail.offset(c.offset);var st=PowerCableBlock.loaded(w,pos);
            if(st==null)return pos;
            if(st.isAir()||pos.equals(dock)||pos.equals(bed)&&st.is(TIPPLER_CRADLE.get())
                    ||pos.equals(bed.relative(out.getOpposite()))&&st.is(TIPPLER_DRIVE.get())
                    ||pos.getY()==bed.getY()&&pos.distManhattan(bed)==1&&st.is(TIPPLER_RING.get()))continue;
            if(pos.equals(rail)&&st.is(net.minecraft.tags.BlockTags.RAILS))continue;
            var shape=st.getCollisionShape(w,pos);
            for(var box:shape.toAabbs())if(hits(c.occupied,box))return pos;
        }
        return null;
    }
    private static int low(double p){return Math.clamp((int)Math.floor(p*16+1e-7),0,16);}
    private static int high(double p){return Math.clamp((int)Math.ceil(p*16-1e-7),0,16);}
    private static boolean hits(BitSet set,AABB b){
        int X=high(b.maxX),x=low(b.minX),Y=high(b.maxY),Z=high(b.maxZ);
        if(X<=x)return false;
        for(int y=low(b.minY);y<Y;y++)for(int z=low(b.minZ);z<Z;z++){
            int row=(y*16+z)*16,n=set.nextSetBit(row+x);
            if(n>=0&&n<row+X)return true;
        }
        return false;
    }
    /// The discharge is a narrow chute, not the full cell. A pipe against an
    /// unused edge is legal; the lower, straight fall belongs to the same bay.
    static boolean chuteOpen(ServerLevel l,BlockPos p,Direction out,int level){
        var st=PowerCableBlock.loaded(l,p);if(st==null)return false;
        if(st.isAir())return true;
        double lo=level==0?.02:.22,hi=level==0?.75:.77;
        if(out.getAxisDirection()==Direction.AxisDirection.NEGATIVE){double a=1-hi;hi=1-lo;lo=a;}
        AABB bore=out.getAxis()==Direction.Axis.X?new AABB(lo,0,.27,hi,1,.73):new AABB(.27,0,lo,.73,1,hi);
        for(var box:st.getCollisionShape(l,p).toAabbs())if(bore.intersects(box))return false;
        return true;
    }
    private static final class Bake {
        final Direction axial,out;final LinkedHashMap<BlockPos,BitSet> map=new LinkedHashMap<>();
        Bake(Direction axial,Direction out){this.axial=axial;this.out=out;}
        Cell[] cells(){return map.entrySet().stream().map(e->new Cell(e.getKey(),e.getValue())).toArray(Cell[]::new);}
        void cover(double angle,double tilt,int rear){
            double co=Math.cos(Math.toRadians(angle)),si=Math.sin(Math.toRadians(angle));
            // Native chest has a 14×5 lid, on a hinge nine texels up. Subdivide
            // into narrow strips so the void underneath the raised lid stays void.
            for(int z=0;z<14;z+=2)for(int h=0;h<5;h+=2){
                double A=99,B=-99,V=99,W=-99;
                for(int i:new int[]{z,z+2})for(int j:new int[]{h,Math.min(h+2,5)}){
                    double along=rear*CHEST_SCALE*(-7+i*co-j*si);
                    double vert=CHEST_BASE-PIVOT+CHEST_SCALE*(9+i*si+j*co);
                    A=Math.min(A,along);B=Math.max(B,along);V=Math.min(V,vert);W=Math.max(W,vert);
                }
                cart(A,B,-5.25,5.25,V,W,tilt);
            }
            // The telescoping opener rides the right-hand side of the cart and
            // follows the moving latch; neither the wheel jaw nor crank is in the chest volume.
            double tip=rear*CHEST_SCALE*(-7+14.6*co+1.7*si);
            double top=CHEST_BASE-PIVOT+CHEST_SCALE*(9-1.7*co+14.6*si);
            double pivot=rear*CHEST_SCALE*8.3,base=CHEST_BASE-PIVOT+CHEST_SCALE*3.8;
            int hand=rear*(out==axial.getCounterClockWise()?1:-1);
            double ux=hand*CHEST_SCALE*5.3, foot=rear*CHEST_SCALE*8.45;
            cart(foot-.49,foot+.49,ux-.71,ux+.71,CHEST_BASE-PIVOT-1.09,CHEST_BASE-PIVOT+3.04,tilt);
            // The hook reaches from the side rod to the actual latch near the middle.
            double inner=ux-hand*CHEST_SCALE*5.6;
            cart(tip-.33,tip+.33,Math.min(inner,ux)-.12,Math.max(inner,ux)+.12,top-.34,top+.32,tilt);
            for(int i=0;i<=8;i++){
                double f=i/8d,a=pivot+(tip-pivot)*f,v=base+(top-base)*f,u=ux;
                cart(a-.65,a+.65,u-.5,u+.5,v-.72,v+.72,tilt);
            }
        }
        void cart(double A,double B,double U,double W,double V,double H,double deg){
            rect(A,B,U,W,V+(BASE_LO-CHEST_BASE),H+(BASE_HI-CHEST_BASE),deg);
        }
        void rect(double A,double B,double U,double W,double V,double H,double deg){
            double co=Math.cos(Math.toRadians(deg)),si=Math.sin(Math.toRadians(deg));
            double x1=99,y1=99,z1=99,x2=-99,y2=-99,z2=-99;
            for(double a:new double[]{A,B})for(double u:new double[]{U,W})for(double v:new double[]{V,H}){
                double cross=u*co+v*si,y=PIVOT+v*co-u*si;
                double x=8+axial.getStepX()*a+out.getStepX()*cross,z=8+axial.getStepZ()*a+out.getStepZ()*cross;
                x1=Math.min(x1,x);x2=Math.max(x2,x);y1=Math.min(y1,y);y2=Math.max(y2,y);z1=Math.min(z1,z);z2=Math.max(z2,z);
            }
            int l=(int)Math.floor(x1-EPS),r=(int)Math.ceil(x2+EPS);
            for(int y=(int)Math.floor(y1-EPS);y<y2+EPS;y++)for(int z=(int)Math.floor(z1-EPS);z<z2+EPS;z++)
                for(int x=l;x<r;){
                    var key=new BlockPos(x>>4,y>>4,z>>4);int end=Math.min(r,(x|15)+1);
                    int start=(((y&15)*16+(z&15))*16+(x&15));
                    map.computeIfAbsent(key,k->new BitSet(4096)).set(start,start+end-x);x=end;
                }
        }
    }
}
