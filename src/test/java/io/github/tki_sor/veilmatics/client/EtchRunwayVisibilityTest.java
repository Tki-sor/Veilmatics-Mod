package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.EtchGantryBody.bit;
import static net.minecraft.core.Direction.*;
import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.List;

final class EtchRunwayVisibilityTest {
    @Test void joinedBendLeavesMoreThanHalfThePoolAndTheInsideCornerOpen() {
        var longL=EtchGantryBody.compile(new int[]{
            -1,1,0,bit(EAST), 0,1,0,bit(WEST)|bit(EAST), 1,1,0,bit(WEST)|bit(SOUTH),
            1,1,1,bit(NORTH)|bit(SOUTH), 1,1,2,bit(NORTH)
        });
        assertEquals(5,longL.nodes().size());
        assertEquals(2,longL.spans());
        assertFalse(longL.nodes().contains(new BlockPos(0,1,1)));
        var faces=longL.mesh().fragments();
        assertTrue(covered(faces,0,0)<.50,"continuous narrow heads leave an open process view");
        assertTrue(covered(faces,1,0)<.50,"real turn needs no opaque square roof");
        assertEquals(0,covered(faces,0,1),"no brace spans the walked interior");
    }

    @Test void isolatedAndVerticalEndsDoNotInventHorizontalSpans() {
        var vertical=EtchGantryBody.compile(new int[]{0,1,0,bit(UP),0,2,0,bit(DOWN),2,1,0,0});
        assertEquals(1,vertical.spans());
        assertEquals(0,covered(vertical.mesh().fragments(),1,0));
        var disturbed=EtchGantryBody.compile(new int[]{0,1,0,bit(EAST), 1,1,0,0});
        assertTrue(disturbed.empty(),"nonreciprocal rail falls back to the known installed block");
    }

    private static double covered(List<AssemblyGeometry.Fragment> parts,int x,int z) {
        int n=64,count=0;
        for(int row=0;row<n;row++)for(int col=0;col<n;col++){
            // The effective pool is inside the ceramic liner, not the full block square.
            float atX=x+.15f+.70f*(col+.5f)/n,atZ=z+.15f+.70f*(row+.5f)/n;
            if(blocked(parts,atX,atZ))count++;
        }
        return (double)count/(n*n);
    }
    private static boolean blocked(List<AssemblyGeometry.Fragment> parts,float x,float z) {
        for(var p:parts)for(int i=0;i<p.faces();i++)if(p.normal(i,1)>.999f){
            float x0=Float.POSITIVE_INFINITY,x1=Float.NEGATIVE_INFINITY,z0=x0,z1=x1;
            for(int c=0;c<4;c++){
                float px=p.position(i,c,0),pz=p.position(i,c,2);
                x0=Math.min(x0,px);x1=Math.max(x1,px);z0=Math.min(z0,pz);z1=Math.max(z1,pz);
            }
            if(x>=x0&&x<=x1&&z>=z0&&z<=z1)return true;
        }
        return false;
    }
}
