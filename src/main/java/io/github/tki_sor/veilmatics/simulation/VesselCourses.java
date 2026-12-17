package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/// Capacity is a horizontal slice of the actual pressure vessel, not its bounding box.
/// Empty storeys, cut-away corners, frames and running machinery hold no water.
/// A change to a vessel never rewrites the quantity of liquid it already owns.
public final class VesselCourses {
    public static final int CHAMBER_MB=8_000, SIGHT_MB=4_000, SUMP_MB=1_000;
    public static final int PACKET_MB=250, LIFT_J_PER_MB=2;
    private final int[] floor, capacity, before;
    private final int volume;
    private VesselCourses(TreeMap<Integer,Integer> rows) {
        floor=new int[rows.size()]; capacity=new int[floor.length]; before=new int[floor.length];
        int i=0, sum=0;
        for (var row:rows.entrySet()) {
            floor[i]=row.getKey(); capacity[i]=row.getValue(); before[i++]=sum;
            sum=Math.addExact(sum,row.getValue());
        }
        volume=sum;
    }
    public static final class Builder {
        private final TreeMap<Integer,Integer> rows=new TreeMap<>();
        public Builder add(int y,int mb) {
            if(mb<0)throw new IllegalArgumentException("Negative chamber");
            if(mb>0)rows.merge(y,mb,Math::addExact);
            return this;
        }
        public VesselCourses build(){return new VesselCourses(rows);}
    }
    public int capacity(){return volume;}
    private int lower(int y) {
        int i=Arrays.binarySearch(floor,y);
        return i<0?-i-1:i;
    }
    public int below16(int plane16){
        int y=Math.floorDiv(plane16,16), frac=Math.floorMod(plane16,16), i=lower(y);
        if(i==floor.length)return volume;
        return before[i]+(floor[i]==y ? (int)((long)capacity[i]*frac/16):0);
    }
    public int surface16(int water) {
        if(floor.length==0)return 0;
        if(water<=0)return floor[0]*16;
        int w=Math.min(volume,water), i=Arrays.binarySearch(before,w);
        // A precisely full lower chamber doesn't put pressure across an empty vertical gap.
        i=i<0?-i-2:Math.max(0,i-1);
        return floor[i]*16+(int)((long)(w-before[i])*16/capacity[i]);
    }
    public int gravity(int water,int port16,int crest16) {
        int top=Math.max(port16,crest16);
        int head=Math.max(0,surface16(water)-top);
        if(head==0)return 0;
        return Math.min(Math.max(0,Math.min(water,volume)-below16(top)), Math.min(1000,125+head*4));
    }
    /// Raising a packet through even one partial block requires work.
    public int liftJPerMb(int water,int crest16) {
        return LIFT_J_PER_MB * (1+Math.ceilDiv(Math.max(0,crest16-surface16(water)),16));
    }
    public int wet16(int y,int water) {
        int i=lower(y);
        if(i>=floor.length || floor[i]!=y)return 0;
        return Math.clamp((int)(16L*Math.max(0,Math.min(water,volume)-before[i])/capacity[i]),0,16);
    }
}
