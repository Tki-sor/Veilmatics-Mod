package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ConduitEntity;
import io.github.tki_sor.veilmatics.server.LoomContents;
import io.github.tki_sor.veilmatics.server.LoomGeometry;
import io.github.tki_sor.veilmatics.server.LoomPart;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Independent insulated conductors, borosilicate walls and pressure
/// jackets. The bright moving core is an actual committed transfer, never
/// an inferred connection or a permanent decoration on an idle line.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ConduitRenderer implements BlockEntityRenderer<ConduitEntity,ConduitRenderer.State> {
    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.CONDUIT_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<ConduitEntity,State>) ConduitRenderer::new);
    }

    private ConduitRenderer(BlockEntityRendererProvider.Context context) {}
    public static final class State extends BlockEntityRenderState { final View model = new View(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(ConduitEntity frame, State s, float sub, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(frame,s,sub,camera,overlay);
        extract(frame.conduits(),s.model,sub,camera);
    }
    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        submit(s.model,s.lightCoords,poses,out);
    }

    public static final class View {
        private List<LoomPart> parts = List.of();
        private LoomContents.Geometry geometry;
        private SolidView eye;
        private int[] flow = {}, terminals = {};
        private float time;
        private boolean fine, glass;
    }

    public static void extract(LoomContents contents, View view, float sub, Vec3 camera) {
        var entity = contents.owner();
        var level = entity.getLevel();
        var pos = entity.getBlockPos();
        double distance = camera.distanceToSqr(Vec3.atCenterOf(pos));
        view.parts = List.of();
        if (level == null || distance > 64 * 64 || contents.parts().isEmpty()) return;
        view.parts = contents.parts();
        view.geometry = contents.geometry();
        view.eye = new SolidView((camera.x-pos.getX())*16,(camera.y-pos.getY())*16,(camera.z-pos.getZ())*16);
        long now = level.getGameTime();
        view.time = (now & 4095) + sub;
        view.fine = distance < 22*22;
        view.glass = false;
        if (view.flow.length < view.parts.size()) {
            view.flow = new int[view.parts.size()];
            view.terminals = new int[view.parts.size()];
        }
        for (int i = 0; i < view.parts.size(); i++) {
            view.glass |= view.parts.get(i).kind() == LoomPart.Kind.WATER;
            int flag = view.geometry.joints().get(i);
            int map = 0;
            while (flag != 0) {
                int j = Integer.numberOfTrailingZeros(flag);
                map |= contents.socket(i,SOCKET[j]) << (2*j);
                flag &= flag-1;
            }
            view.terminals[i] = map;
            if (view.parts.get(i).kind() == LoomPart.Kind.SIGNAL) {
                view.flow[i] = contents.signal(i) == 0 ? 0 : 4096;
                continue;
            }
            var stamp = contents.receipt(i);
            long age = now - stamp.time();
            // Show a quiet meniscus between full machine strokes. A pulse
            // still moves for just twelve ticks and is never extrapolated.
            view.flow[i] = stamp.value() == 0 || age < 0 || age > (view.parts.get(i).kind() == LoomPart.Kind.WATER ? 82 : 38) ? 0 :
                    stamp.in() | stamp.out()<<6 | (age <= 12 ? 4096 : 8192)
                            | (stamp.value() < 0 ? 16384 : 0) | (Math.abs(stamp.value()) > 1 ? 32768 : 0);
        }
    }

    public static void submit(View view, int light, PoseStack poses, SubmitNodeCollector out) {
        if (view.parts.isEmpty()) return;
        poses.pushPose();
        poses.scale(1/16f,1/16f,1/16f);
        out.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (frame,sink) -> draw(view,light,frame,sink,false));
        if (view.glass)
            out.submitCustomGeometry(poses,RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE),
                    (frame,sink) -> draw(view,light,frame,sink,true));
        poses.popPose();
    }

    private static final Direction[] SOCKET = Direction.values();
    private static final int IRON = 0xFF57737B, SHADE = 0xFF273D48, BRASS = 0xFFE1A56C, COPPER = 0xFF97593D;
    private static void draw(View view,int light,PoseStack.Pose pose,VertexConsumer out,boolean glass) {
        var pen = new Pen(view.eye,light,pose,out);
        if (!glass) for (var brace : view.geometry.braces()) {
            pen.hardware(brace.shank(),IRON,SHADE);
            pen.hardware(brace.pad(),BRASS,COPPER);
        }
        for (int i = 0; i < view.parts.size(); i++) {
            var part = view.parts.get(i);
            boolean tube = part.kind() == LoomPart.Kind.WATER;
            if (glass && !tube) continue;
            int fittings = view.geometry.joints().get(i);
            int stamp = view.flow[i];
            boolean active = (stamp & 4096) != 0;
            boolean lava = (stamp & 16384) != 0;
            boolean surge = (stamp & 32768) != 0;
            var form = view.geometry.forms().get(i);
            boolean gauge = tube && !glass && (view.geometry.gauges() & 1 << i) != 0;
            float r = (float)part.kind().radius();
            boolean manifold = Integer.bitCount(part.sides()) != 2 ||
                    ((part.sides() & 3) != 3 && (part.sides() & 12) != 12 && (part.sides() & 48) != 48);
            if (!glass && manifold)
                pen.swivel(LoomGeometry.centre(part),r,part.kind(),active,lava,view.fine);
            for (var leg : form.legs()) {
                pen.leg(leg);
                int bit = LoomPart.bit(leg.socket());
                var start = leg.from();
                var end = leg.to();
                boolean entry = (stamp & bit) != 0;
                boolean exit = (stamp & (bit<<6)) != 0;
                boolean forward = end.get(leg.axis()) > start.get(leg.axis());
                boolean moving = active && (entry || exit);
                float offset = (float)(view.time * (surge ? 1f : .5f));
                if (forward == entry) offset = -offset;
                float head = offset - 16*(float)Math.floor(offset / 16f);
                float lo = pen.lo, hi = pen.hi;
                if (gauge && hi-lo >= 4.25f) {
                    // One copper pickup ring, even on a manifold with six arms.
                    float at = forward ? lo+2.66f : hi-2.66f;
                    pen.shaft(at-.46f,at+.46f,r+.22f,BRASS,COPPER);
                    if (view.fine) {
                        int pick = !active ? IRON : lava ? 0xFFFFBC70 : 0xFF7DE4DF;
                        pen.shaft(at-.14f,at+.14f,r+.27f,pick,active ? pick : SHADE);
                    }
                    gauge = false;
                }
                if (glass) {
                    pen.shaft(lo,hi,r,0x498FD9DC,0x3260BCC8);
                    continue;
                }
                switch (part.kind()) {
                    case CABLE -> {
                        pen.shaft(lo,hi,r-.16f,0xFF355564,0xFF1D303C);
                        pen.rect(lo,hi,-.69f,r-.19f,.69f,r,BRASS,COPPER);
                        if (view.fine) {
                            pen.rect(lo,hi,r-.19f,-.52f,r,.52f,0xFFD6915F,0xFFB96C42);
                            pen.rect(lo,hi,-r,-.52f,.19f-r,.52f,0xFFD6915F,0xFFB96C42);
                        }
                        if (moving)
                            pen.flash(head,1.7f,r+.045f,0xFFB9F6E7,0xFF5DDFD0);
                    }
                    case SIGNAL -> {
                        pen.shaft(lo,hi,r,0xFF528079,0xFF284649);
                        if (view.fine) pen.rect(lo,hi,-.18f,r-.08f,.18f,r+.02f,
                                active ? 0xFFB0EADE : 0xFF80A89C,0xFF526963);
                    }
                    case WATER -> {
                        // Four narrow corner rails preserve the outline of a
                        // genuinely hollow, transparent and unpressurised pipe.
                        float edge = view.fine ? .23f : .31f;
                        pen.rect(lo,hi,-r,-r,-r+edge,-r+edge,IRON,SHADE);
                        pen.rect(lo,hi,r-edge,-r,r,-r+edge,IRON,SHADE);
                        pen.rect(lo,hi,-r,r-edge,-r+edge,r,0xFF9CD4D9,0xFF477684);
                        pen.rect(lo,hi,r-edge,r-edge,r,r,0xFF9CD4D9,0xFF477684);
                        if (stamp != 0) {
                            int top = lava ? (active ? 0xFFFFBF55 : 0xFFCC6C39) : (active ? 0xFF4AD6E0 : 0xFF367FA4);
                            int wall = lava ? (active ? 0xFFE45C26 : 0xFFBB4321) : (active ? 0xFF227FAF : 0xFF245B7C);
                            pen.shaft(lo,hi,r-.32f,top,wall);
                            if (moving && view.fine)
                                pen.flash(head,1.1f,r-.23f,lava ? 0xFFFFE08D : 0xFFB2FBED,lava ? 0xFFFFAD36 : 0xFF65D3E7);
                        }
                    }
                    case STEAM -> {
                        pen.shaft(lo,hi,r-.16f,0xFF8FA0A1,0xFF455761);
                        pen.rect(lo,hi,-1.01f,r-.2f,1.01f,r,0xFF243943,SHADE);
                        pen.rect(lo,hi,-.68f,r-.18f,.68f,r+.01f,
                                active ? 0xFFE6F5EB : 0xFFA87753,active ? 0xFFC8D2D0 : COPPER);
                        if (view.fine) pen.rect(lo,hi,-r,-.66f,-r+.25f,.66f,BRASS,COPPER);
                        if (moving) pen.flash(head,1.3f,r+.035f,0xFFFFFFFF,0xFFD0E6DB);
                    }
                }
                if (!leg.last()) {
                    pen.swivel(leg.to(),r,part.kind(),active,lava,view.fine);
                } else if ((fittings & bit) != 0 || !part.accepts(leg.socket()) || !part.sends(leg.socket())) {
                    float face = forward ? 16 : 0;
                    int sign = forward ? -1 : 1;
                    pen.cuff(face,sign,r,part.kind(),part.open(leg.socket()),active,part.accepts(leg.socket()),
                            part.sends(leg.socket()),view.fine,view.terminals[i] >> (2*leg.socket().ordinal()) & 3);
                }
            }
        }
    }

    /// In each run u follows the pipe and v,w span its cross section. Positive w
    /// is the crown on both horizontal axes, keeping the inspection strip above.
    private static final class Pen {
        private final SolidView eye;
        private final int light;
        private final PoseStack.Pose pose;
        private final VertexConsumer out;
        private Direction.Axis axis;
        private float cy, cz, lo, hi;
        Pen(SolidView eye,int light,PoseStack.Pose pose,VertexConsumer out) {
            this.eye = eye;
            this.light = light;
            this.pose = pose;
            this.out = out;
        }
        void leg(LoomGeometry.Leg leg) {
            axis = leg.axis();
            var a = leg.from();
            var b = leg.to();
            lo = (float)Math.min(a.get(axis),b.get(axis));
            hi = (float)Math.max(a.get(axis),b.get(axis));
            cy = (float)(axis == Direction.Axis.X ? a.z : a.x);
            cz = (float)(axis == Direction.Axis.Y ? a.z : a.y);
        }
        /// A short split sleeve around a bend. The copper band locates the
        /// swivel, the recessed sight on the top follows the actual medium.
        /// Straight through-runs have neither this body nor a repeated clamp.
        void swivel(Vec3 c,float r,LoomPart.Kind kind,boolean active,boolean lava,boolean fine) {
            float x=(float)c.x,y=(float)c.y,z=(float)c.z;
            float f=r+.145f;
            solid(x-f,y-f,z-f,x+f,y+f,z+f,IRON,0xFF36515E);
            if (!fine) return;
            float b=r+.26f;
            solid(x-b,y-.27f,z-b,x+b,y+.27f,z+b,BRASS,COPPER);
            float a=r-.24f;
            solid(x-a,y+f,z-a,x+a,y+b,z+a,0xFF1D3541,0xFF142A34);
            float t=a*.67f;
            int tint = switch(kind) {
                case WATER -> active ? lava ? 0xFFFFAD54 : 0xFF5BD8ED : 0xFF53858F;
                case STEAM -> active ? 0xFFFEFFED : 0xFF8F9997;
                case CABLE -> active ? 0xFF9EEEE0 : BRASS;
                case SIGNAL -> active ? 0xFFA7E4D7 : 0xFF789A93;
            };
            solid(x-t,y+b,z-t,x+t,y+r+.36f,z+t,tint,COPPER);
        }

        void cuff(float at,int sign,float r,LoomPart.Kind kind,boolean open,boolean active,boolean in,boolean out,boolean fine,int slot) {
            float a = at + sign*.03f, b = at + sign*.93f, f = r+.315f, inner = r-.24f;
            float low = Math.min(a,b), high = Math.max(a,b);
            int top = open ? BRASS : 0xFFCD7654, side = open ? COPPER : 0xFF7F3F32;
            boolean seated = slot != 0 && open;
            // Only a real machine socket gets a gland; through-joints
            // keep the short plain sleeve.
            if (seated && kind == LoomPart.Kind.CABLE) {
                top = 0xFF47606A;
                side = 0xFF243640;
            }
            ring(low, high, f, inner, top, side);
            if (fine) {
                float c = at + sign*1.32f;
                float from = Math.min(b,c), to = Math.max(b,c);
                if (seated && kind == LoomPart.Kind.WATER) {
                    // Two copper wrench flats lock the graphite packing
                    // around the glass. Don't cap the transparent tube.
                    ring(from,to,r+.11f,r-.05f,IRON,SHADE);
                    rect(from,to,-f,-r*.57f,-r+.02f,r*.57f,BRASS,COPPER);
                    rect(from,to,r-.02f,-r*.57f,f,r*.57f,BRASS,COPPER);
                } else if (seated && kind == LoomPart.Kind.CABLE) {
                    // The cable terminates in an insulated shoe held by
                    // two opposed copper jaws, not a second pipe union.
                    rect(from,to,-r,-r-.17f,r,-r+.06f,BRASS,COPPER);
                    rect(from,to,-r,r-.06f,r,r+.17f,BRASS,COPPER);
                } else if (kind == LoomPart.Kind.WATER) {
                    ring(from,to,r+.12f,r-.05f,IRON,SHADE);
                } else shaft(from,to,r+.12f,IRON,SHADE);
                int key = !open ? 0xFFE45334 : slot == 3 ? 0xFFFFA557 :
                        !in || slot == 1 ? 0xFFF3C96F : !out || slot == 2 || active ? 0xFF86FBE9 : 0xFF34515B;
                rect(low,high,-.58f,f-.04f,.58f,f+.05f,key,SHADE);
                if (slot != 0) {
                    // An asymmetric pair of terminal teeth points into the
                    // actual receiving socket or out of a delivery socket.
                    float left = at+sign*(slot==2 ? 1.78f : .86f);
                    float right = at+sign*(slot==2 ? .86f : 1.78f);
                    float mid = (left+right)*.5f;
                    rect(Math.min(mid,right),Math.max(mid,right),-.73f,r+.10f,.73f,r+.27f,key,COPPER);
                    rect(Math.min(mid,left),Math.max(mid,left),-.28f,r+.11f,.28f,r+.28f,key,COPPER);
                    rect(low,high,-f-.04f,-.52f,-f+.03f,.52f,key,key);
                    rect(low,high,f-.03f,-.52f,f+.04f,.52f,key,key);
                }
            }
        }
        void ring(float lo,float hi,float outer,float inner,int top,int side) {
            rect(lo,hi,-outer,-outer,outer,-inner,top,side);
            rect(lo,hi,-outer,inner,outer,outer,top,side);
            rect(lo,hi,-outer,-inner,-inner,inner,top,side);
            rect(lo,hi,inner,-inner,outer,inner,top,side);
        }
        void flash(float head,float width,float radius,int top,int side) {
            float start = Math.max(lo,head), stop = Math.min(hi,head+width);
            if (stop > start) shaft(start,stop,radius,top,side);
        }
        void shaft(float a,float b,float r,int top,int side) {
            rect(a,b,-r,-r,r,r,top,side);
        }
        void rect(float a,float b,float v0,float w0,float v1,float w1,int top,int side) {
            switch (axis) {
                case X -> solid(a,cz+w0,cy+v0,b,cz+w1,cy+v1,top,side);
                case Y -> solid(cy+v0,a,cz+w0,cy+v1,b,cz+w1,top,side);
                case Z -> solid(cy+v0,cz+w0,a,cy+v1,cz+w1,b,top,side);
            }
        }
        void hardware(net.minecraft.world.phys.AABB b,int top,int side) {
            solid((float)b.minX,(float)b.minY,(float)b.minZ,(float)b.maxX,(float)b.maxY,(float)b.maxZ,top,side);
        }
        void solid(float x,float y,float z,float u,float v,float w,int top,int side) {
            LiquidMesh.solid(eye,pose,out,light,Math.max(0,x),Math.max(0,y),Math.max(0,z),
                    Math.min(16,u),Math.min(16,v),Math.min(16,w),top,side,SHADE);
        }
    }
}
