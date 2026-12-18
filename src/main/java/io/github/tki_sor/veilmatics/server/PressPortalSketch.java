package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// Read-only assembly geometry and a separately synchronized shared crosshead
/// pose. The arrays are not used to authorize manufacturing or buy energy.
public final class PressPortalSketch {
    public record Seat(BlockPos die,BlockPos ram){}
    public record Shape(BlockPos link,Direction front,BlockPos leftCrown,BlockPos rightCrown,
                        BlockPos leftFoot,BlockPos rightFoot,List<BlockPos> crown,List<BlockPos> bed,List<Seat> seats,
                        List<BlockPos> rear){
        public Shape{crown=List.copyOf(crown);bed=List.copyOf(bed);seats=List.copyOf(seats);rear=List.copyOf(rear);}
        public int floorY(){return seats.getFirst().die().getY();}
        public int span(){var s=seats.getFirst();return s.ram().getY()-s.die().getY();}
        public double slideBottom(double down){return PortalPressMotion.slideBottom(floorY(),span(),down);}
        public boolean ownsOldShape(BlockPos at){
            if(crown.contains(at)||bed.contains(at)||rear.contains(at))return true;
            for(var seat:seats)if(seat.ram().equals(at))return true;
            return false;
        }
    }
    public record Motion(BlockPos link,PortalPressCycle.Pose pose,int occupiedMask,int wideToolMask,

                         @Nullable BlockPos input,@Nullable Direction face,boolean shaft,PressCrossbarDrive.Rotor rotor){
        public boolean billet(int index){return (occupiedMask&(1<<index))!=0;}
        public boolean wideTool(int index){return (wideToolMask&(1<<index))!=0;}
        public boolean changedComparedTo(@Nullable Motion old){
            if(old==null||!link.equals(old.link)||occupiedMask!=old.occupiedMask||wideToolMask!=old.wideToolMask||
                    shaft!=old.shaft||!java.util.Objects.equals(input,old.input)||face!=old.face||!rotor.equals(old.rotor))return true;
            return pose.phase()!=old.pose.phase()||pose.token()!=old.pose.token()||
                   pose.workBefore()!=old.pose.workBefore()||pose.workAfter()!=old.pose.workAfter()||
                   Double.compare(pose.retreatFrom(),old.pose.retreatFrom())!=0;
        }
    }
    private static final long SEAM=Long.MIN_VALUE;
    private static final int STRIDE=16;

    /// Keep the established motion packet width. Low 32 bits hold the old
    /// phase ordinal; zero high bits are the original, non-retreating pose.
    private static long phaseWord(PortalPressCycle.Pose pose){
        int phase=pose.phase().ordinal();
        double start=pose.retreatFrom();
        if(start==-1)return phase;
        if(!Double.isFinite(start)||start<0||start>1)throw new IllegalArgumentException("Invalid press retreat pose");
        float stamp=start==0?0f:(float)start;
        // The lower dead point chooses the safe direction. Quantization must
        // not turn a nearly formed billet into an already formed one.
        if(start<PortalPressCycle.CONTACT&&stamp>=PortalPressCycle.CONTACT)
            stamp=Math.nextDown((float)PortalPressCycle.CONTACT);
        return ((long)(Float.floatToIntBits(stamp)+1)<<32)|(phase&0xffffffffL);
    }

    public static long[] steel(PortalPressPlan layout){
        var result=new ArrayList<Long>();
        for(var b:layout.bridges()){
            result.add(b.link().asLong());result.add((long)b.front().get3DDataValue());
            result.add(b.leftCrown().asLong());result.add(b.rightCrown().asLong());
            result.add(b.leftFoot().asLong());result.add(b.rightFoot().asLong());
            result.add((long)b.crown().size());for(var x:b.crown())result.add(x.asLong());
            result.add((long)b.bedLine().size());for(var x:b.bedLine())result.add(x.asLong());
            result.add((long)b.stations().size());for(var x:b.stations()){result.add(x.die().asLong());result.add(x.ram().asLong());}
            result.add((long)b.rear().size());for(var x:b.rear())result.add(x.asLong());
        }
        var a=new long[result.size()];for(int i=0;i<a.length;i++)a[i]=result.get(i);return a;
    }

    public static List<Shape> steel(long[] source){
        if(source.length>VoxelPlant.PART_LIMIT*12)return List.of();
        int n=0;var result=new ArrayList<Shape>();
        while(n<source.length){
            if(n+9>source.length)return List.of();
            var link=BlockPos.of(source[n++]);int f=(int)source[n++];
            if(f<2||f>5)return List.of();
            var left=BlockPos.of(source[n++]);var right=BlockPos.of(source[n++]);
            var first=BlockPos.of(source[n++]);var second=BlockPos.of(source[n++]);
            int crown=(int)source[n++];if(crown<=0||crown>VoxelPlant.PART_LIMIT||n+crown>=source.length)return List.of();
            var line=new ArrayList<BlockPos>();for(int i=0;i<crown;i++)line.add(BlockPos.of(source[n++]));
            int floor=(int)source[n++];if(floor<=0||floor>VoxelPlant.PART_LIMIT||n+floor>=source.length)return List.of();
            var bed=new ArrayList<BlockPos>();for(int i=0;i<floor;i++)bed.add(BlockPos.of(source[n++]));
            int count=(int)source[n++];if(count<1||count>PortalPressPlan.MAX_DIES||n+count*2>=source.length)return List.of();
            var seats=new ArrayList<Seat>();for(int i=0;i<count;i++)seats.add(new Seat(BlockPos.of(source[n++]),BlockPos.of(source[n++])));
            int supports=(int)source[n++];
            if(supports<0||supports>VoxelPlant.PART_LIMIT||n+supports>source.length)return List.of();
            var rear=new ArrayList<BlockPos>();for(int i=0;i<supports;i++)rear.add(BlockPos.of(source[n++]));
            result.add(new Shape(link,Direction.from3DDataValue(f),left,right,first,second,line,bed,seats,rear));
        }
        return List.copyOf(result);
    }

    public static long[] motion(List<Motion> states){
        var packed=new long[states.size()*STRIDE];int i=0;
        for(var state:states){
            var p=state.pose();
            packed[i++]=state.link().asLong();packed[i++]=p.token();packed[i++]=p.total();
            packed[i++]=p.workBefore();packed[i++]=p.workAfter();packed[i++]=p.elapsed();packed[i++]=p.measuredAt();
            packed[i++]=phaseWord(p);packed[i++]=state.occupiedMask();packed[i++]=state.wideToolMask();
            packed[i++]=state.input()==null?SEAM:state.input().asLong();

            packed[i++]=state.face()==null?-1:state.face().get3DDataValue();packed[i++]=state.shaft()?1:0;
            packed[i++]=state.rotor().program();packed[i++]=state.rotor().measuredAt();packed[i++]=state.rotor().settledAt();
        }
        return packed;
    }

    public static List<Motion> motion(long[] source){
        if(source.length>VoxelPlant.PART_LIMIT*STRIDE||source.length%STRIDE!=0)return List.of();
        int i=0;var result=new ArrayList<Motion>();
        while(i<source.length){
            var link=BlockPos.of(source[i++]);var token=source[i++];int total=(int)source[i++];
            int from=(int)source[i++],to=(int)source[i++],tick=(int)source[i++];long at=source[i++];
            long word=source[i++];int phase=(int)word,service=(int)(word>>>32);
            int mask=(int)source[i++],tools=(int)source[i++];long location=source[i++];int side=(int)source[i++];
            double retreat=service==0?-1:Float.intBitsToFloat(service-1);
            if(service<0||service!=0&&(!Double.isFinite(retreat)||retreat<0||retreat>1))return List.of();
            boolean shaft=source[i++]!=0;
            var rotor=new PressCrossbarDrive.Rotor((int)source[i++],source[i++],source[i++]);
            var phases=PortalPressCycle.Phase.values();
            if(token<0||total<0||from<0||to<from||to>total||tick<0||tick>PortalPressCycle.WINDOW||phase<0||
                phase>=phases.length||mask<0||mask>=1<<PortalPressPlan.MAX_DIES||tools<0||tools>=1<<PortalPressPlan.MAX_DIES||side< -1||side>=6)return List.of();
            result.add(new Motion(link,new PortalPressCycle.Pose(token,total,from,to,tick,at,phases[phase],retreat),mask,tools,

                location==SEAM?null:BlockPos.of(location),side<0?null:Direction.from3DDataValue(side),shaft,rotor));
        }
        return List.copyOf(result);
    }
    private PressPortalSketch(){}
}
