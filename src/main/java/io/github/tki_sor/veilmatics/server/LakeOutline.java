package io.github.tki_sor.veilmatics.server;

import java.util.*;
import java.util.function.IntBinaryOperator;

/// A bounded, resumable shoreline sounding. The sampler is the generator's
/// original terrain, never the footprint of an artificial reservoir. A cut
/// through the bank or an added bucket can neither move nor refill the account.
final class LakeOutline {
    static final int LIMIT=1536, WIDTH=96, MIN=16;
    record Pool(int ax,int az,int area,int volume){
        int seepage(){return Math.clamp(area/24,1,32);} // mB per second
    }
    final Set<Long> wet=new HashSet<>();
    private final Set<Long> seen=new HashSet<>();
    private final ArrayDeque<Long> todo=new ArrayDeque<>();
    private int xMin,xMax,zMin,zMax,ax,az,volume;
    boolean finished;
    Pool pool;
    LakeOutline(int x,int z){xMin=xMax=ax=x;zMin=zMax=az=z;add(x,z);}
    static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    static int x(long k){return (int)(k>>32);} static int z(long k){return (int)k;}
    private void add(int x,int z){long k=key(x,z);if(seen.add(k))todo.add(k);}
    int sample(IntBinaryOperator depth,int budget){
        int work=0;
        while(!finished && !todo.isEmpty() && work<budget){
            long k=todo.removeFirst();int x=x(k),z=z(k),d=depth.applyAsInt(x,z);work++;
            // A channel or a saltwater opening anywhere on the survey invalidates
            // a private freshwater balance, even for a far intake in a plains biome.
            if(d<0){finished=true;break;}
            if(d==0)continue;
            wet.add(k);volume+=Math.min(d,16)*1000;
            if(x<ax||x==ax&&z<az){ax=x;az=z;}
            xMin=Math.min(xMin,x);xMax=Math.max(xMax,x);zMin=Math.min(zMin,z);zMax=Math.max(zMax,z);
            if(wet.size()>LIMIT||xMax-xMin>=WIDTH||zMax-zMin>=WIDTH){finished=true;break;}
            add(x+1,z);add(x-1,z);add(x,z+1);add(x,z-1);
        }
        if(!finished && todo.isEmpty()){
            finished=true;if(wet.size()>=MIN)pool=new Pool(ax,az,wet.size(),volume);
        }
        return work;
    }
}
