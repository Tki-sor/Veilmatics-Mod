package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;

/// Check actual submitted quads. Changing the release floor must not put
/// an orange sheet across the empty space visible through the new lid.
final class ReserveWindowTest implements VertexConsumer {
    private int count;
    private float low,high,minX,maxX,minZ,maxZ;
    private boolean onlyMark;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Unexpected reserve sight gauge");
    }

    @Override public VertexConsumer addVertex(float x,float y,float z) {
        check(x >= 0 && y >= 0 && z >= 0 && x <= 1 && y <= 1 && z <= 1);
        if ((count & 3) == 0) {
            minX=maxX=x;
            minZ=maxZ=z;
        }
        minX=Math.min(minX,x); maxX=Math.max(maxX,x);
        minZ=Math.min(minZ,z); maxZ=Math.max(maxZ,z);
        low=Math.min(low,y); high=Math.max(high,y);
        if ((++count & 3) == 0 && onlyMark)
            check(maxX < .13f || minX > .87f || maxZ < .13f || minZ > .87f);
        return this;
    }

    @Override public VertexConsumer setNormal(float x,float y,float z) { return this; }
    @Override public VertexConsumer setColor(int r,int g,int b,int a) { return this; }
    @Override public VertexConsumer setColor(int color) { return this; }
    @Override public VertexConsumer setUv(float u,float v) { return this; }
    @Override public VertexConsumer setUv1(int u,int v) { return this; }
    @Override public VertexConsumer setUv2(int u,int v) { return this; }
    @Override public VertexConsumer setUv3(float u,float v) { return this; }
    @Override public VertexConsumer setLineWidth(float width) { return this; }

    static void run() {
        var pose = new PoseStack().last();
        var seat = new ReserveWindowTest();
        for (int sign = 0; sign < 8; sign++) {
            var eye = new SolidView((sign & 1)==0 ? -5:5,(sign & 2)==0 ? -5:5,(sign & 4)==0 ? -5:5);
            for (int i = 0; i <= 16_000; i++) {
                float level = i / 16_000f;
                seat.count = 0;
                seat.low = 1;
                seat.high = 0;
                seat.onlyMark = false;
                boolean detailed = (i & 1) == 0;
                ReserveWindow.draw(eye,pose,seat,0,level,0,detailed,false);
                if (i == 0) check(seat.count == 0);
                else {
                    check(detailed ? seat.count >= 24 && seat.count <= 36 : seat.count == 12);
                    check(seat.high >= ReserveGlass.height(level) && seat.high < ReserveGlass.height(level)+.004f);
                    check(seat.low >= .126f);
                }
            }
            seat.count = 0;
            seat.low = 1;
            seat.high = 0;
            ReserveWindow.draw(eye,pose,seat,0,1,0,true,true);
            check(seat.high == 1 && seat.low >= .126f);
            for (int i = 0; i <= 8000; i++) {
                float fill = i / 8000f;
                for (int links = 0; links <= (i == 8000 ? 3 : 1); links++) {
                    seat.count = 0;
                    seat.low = 1;
                    seat.high = 0;
                    TowerWindow.draw(eye,pose,seat,0,fill,false,links);
                    if (i == 0) check(seat.count == 0);
                    else {
                        check(seat.count != 0);
                        check(seat.low == ((links & TowerWindow.LOWER) != 0 ? 0 : .127f));
                        check(seat.high == ((links & TowerWindow.UPPER) != 0 ? 1 : ReserveGlass.height(fill)));
                    }
                }
            }
            for (Port side : Port.values()) for (int dose = 0; dose < 8; dose++) {
                for (int tick = 0; tick < 12; tick++) for (float fill : new float[]{.01f, .47f, 1f}) {
                    seat.count = 0;
                    seat.low = 1;
                    seat.high = 0;
                    ReserveWindow.pour(eye,pose,seat,0,fill,side,1-tick/12f,dose,false);
                    check(seat.count <= 52 && seat.low + .00001f >= ReserveGlass.height(fill));
                    if (tick == 0) check(seat.count == 0);
                    if (side == Port.DOWN || side != Port.UP && fill >= .5f)
                        check(seat.high <= ReserveGlass.height(fill)+.006f);
                }
            }
            for (int step = 1; step <= 16; step++) {
                seat.count = 0;
                seat.low = 1;
                seat.high = 0;
                seat.onlyMark = true;
                float mark = step/16f;
                ReserveWindow.draw(eye,pose,seat,0,0,mark,true,false);
                check(seat.count == 48);
                check(Math.abs((seat.low+seat.high)/2-ReserveGlass.height(mark)) < .00001);
            }
        }
        System.out.println("Reserve lid: 128008 inventory views, 128032 riser cuts and 128 open marker frames");
    }
}
