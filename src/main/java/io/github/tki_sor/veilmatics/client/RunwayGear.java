package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/// The rolling surface stays tangent to the beam. Spin the key and the
/// marked cheek around a constant axle instead of bobbing on eight flats.
/// All dimensions are model pixels, in a frame centred on the trolley.
final class RunwayGear {
    private RunwayGear() {}

    private static final float RADIUS = 1.625F;
    private static final float WHEEL_Y = 10.5F + RADIUS;
    private static final float DRUM_Y = 5.125F;
    private static final float WIND = 1F;
    private static final int STEEL = 0xFF415975;
    private static final int SHADE = 0xFF16283A;
    private static final int MINT = 0xFF9CB3BB;
    private static final int COPPER = 0xFFC67A46;
    private static final int BRASS = 0xFFEAB664;

    static void draw(BridgeCraneRenderer.State s, PoseStack.Pose pose, VertexConsumer v) {
        var eye = s.eye;
        int l = s.lightCoords;
        // Leave the lower flange clear even at the ends of travel. The wheel
        // legs run on the outside and the drums hang below the crossplate.
        LiquidMesh.solid(eye,pose,v,l, -4.625F,6.625F,-3.875F,4.625F,8.75F,3.875F,
                MINT,0xFF284A61,SHADE);
        var lens = s.lens;
        int pilot = lens.light(l);

        for (int side = -1; side <= 1; side += 2) {
            float x = side * 5.125F;
            LiquidMesh.solid(eye,pose,v,l, x-.5F,6.75F,-3.5F,x+.5F,8.625F,3.5F,
                    MINT,STEEL,SHADE);
            // Put the existing pair of glass strips between the wheel legs,
            // just outside the flange. End-on lamps under the beam disappear
            // from the construction camera. The two shoes survive at low LOD.
            float slit = side * 5.625F;
            LiquidMesh.solid(eye,pose,v,pilot, slit-.875F,8.625F,-1.875F,slit+.875F,9.5F,1.875F,
                    lens.top(),lens.side(),lens.shade());
            for (int end = -1; end <= 1; end += 2) {
                float z = end * 2.75F;
                LiquidMesh.solid(eye,pose,v,l, x-.5F,8.625F,z-.75F,x+.5F,12.75F,z+.75F,
                        MINT,0xFF56778C,SHADE);
                if (s.near) {
                    // The inner tire follows the lower flange; the bronze
                    // boss and eccentric key are on the aisle side of the fork.
                    roller(eye,pose,v,l, side*3.625F,1F,WHEEL_Y,z,RADIUS,0xFF6E8A94,STEEL);
                    roller(eye,pose,v,l, side*5.875F,.25F,WHEEL_Y,z,1.25F,COPPER,BRASS);
                }
            }

            float z = side * 1.5F;
            if (s.near) {
                roller(eye,pose,v,l, 0,3.375F,DRUM_Y,z,WIND,0xFF91A1AA,STEEL);
                for (int sign = -1; sign <= 1; sign += 2) {
                    float flange = sign * 3.625F;
                    roller(eye,pose,v,l, flange,.25F,DRUM_Y,z,1.50F,COPPER,BRASS);
                }
            } else {
                LiquidMesh.solid(eye,pose,v,l, -3.75F,3.875F,z-1.25F,3.75F,6.625F,z+1.25F,
                        BRASS,0xFFA96C39,SHADE);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                // Two ropes per drum leave tangentially. Their lower eyes
                // meet the spreader whether the jaws are extended or open.
                float lead = 2.375F * sign;
                float lip = 2.5F * side;
                float half = s.near ? .1875F : .3125F;
                LiquidMesh.solid(eye,pose,v,l, lead-half,s.tray+8.5F,lip-half,
                        lead+half,DRUM_Y,lip+half,0xFFDBE3D6,0xFF93AAB1,0xFF2C4153);
            }
        }
        if (s.detail && Math.abs(eye.x()) > 3.875) marks(s, pose, v);
    }

    /// Only the axle ends on the aisle side carry a visible eccentric.
    private static void marks(BridgeCraneRenderer.State s, PoseStack.Pose pose, VertexConsumer v) {
        var eye = s.eye;
        int l = s.lightCoords;
        float side = eye.x() > 0 ? 1 : -1;
        float payout = (-6.5F - s.tray) / WIND;
        float stripeY = DRUM_Y + .78F * (float) Math.cos(payout);
        float stripeZ = 1.5F + .78F * (float) Math.sin(payout);
        float end = side * 4F;
        for (int i = -1; i <= 1; i += 2) {
            float mark = stripeZ * i;
            LiquidMesh.solid(eye,pose,v,l, end-.125F,stripeY-.25F,mark-.25F,
                    end+.125F,stripeY+.25F,mark+.25F,MINT,0xFF4E372B,SHADE);
        }
        if (Math.abs(eye.x()) <= 6.125) return;
        float rotation = s.run / RADIUS;
        float keyY = WHEEL_Y + .68F * (float) Math.cos(rotation);
        float keyZ = .68F * (float) Math.sin(rotation);
        float stud = side * 6.25F;
        for (int i = -1; i <= 1; i += 2) {
            float z = i * 2.75F + keyZ;
            LiquidMesh.solid(eye,pose,v,l, stud-.125F,keyY-.25F,z-.25F,
                    stud+.125F,keyY+.25F,z+.25F,0xFFFCE2AE,0xFF553628,SHADE);
        }
    }

    // Eight facets, two caps. At most four wall quads and three cap quads
    // survive the eye test. No trig, pose stack pushes or new arrays per wheel.
    private static final float HALF = .41421356F;
    private static final float[] Y = {1, HALF,-HALF,-1,-1,-HALF, HALF,1,1};
    private static final float[] Z = {HALF,1,1, HALF,-HALF,-1,-1,-HALF, HALF};
    private static final float C = .70710677F;
    private static final float[] NY = {C,0,-C,-1,-C,0,C,1};
    private static final float[] NZ = {C,1,C,0,-C,-1,-C,0};

    static void roller(SolidView eye, PoseStack.Pose p, VertexConsumer v, int light, float x, float half,
                       float y, float z, float r, int edge, int cap) {
        float left = x - half, right = x + half;
        double dy = eye.y() - y, dz = eye.z() - z;
        for (int i = 0; i < 8; i++) {
            float ny = NY[i], nz = NZ[i];
            if (dy*ny + dz*nz <= r) continue;
            int colour = ny < -.9F ? SHADE : ny > .9F ? MINT : edge;
            float y0 = y + r*Y[i], z0 = z + r*Z[i], y1 = y + r*Y[i+1], z1 = z + r*Z[i+1];
            vertex(p,v,light,left, y0,z0,colour,0,ny,nz);
            vertex(p,v,light,left, y1,z1,colour,0,ny,nz);
            vertex(p,v,light,right,y1,z1,colour,0,ny,nz);
            vertex(p,v,light,right,y0,z0,colour,0,ny,nz);
        }
        if (eye.x() >= left && eye.x() <= right) return;
        int sign = eye.x() > right ? 1 : -1;
        float face = sign > 0 ? right : left;
        for (int start = 1; start < 7; start += 2) {
            vertex(p,v,light,face,y+r*Y[0],z+r*Z[0],cap,sign,0,0);
            for (int n = start; n <= start+2; n++) {
                int k = sign > 0 ? n : 8-n;
                vertex(p,v,light,face,y+r*Y[k],z+r*Z[k],cap,sign,0,0);
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer mesh, int l, float x, float y, float z,
                               int color, float nx, float ny, float nz) {
        mesh.addVertex(pose,x,y,z).setColor(color).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(l).setNormal(pose,nx,ny,nz);
    }
}
