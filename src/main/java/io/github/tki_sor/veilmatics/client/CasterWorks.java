package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.ChillRollBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.CastingRun;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The shell and roller bed are baked. A single charged pour advances
/// down the mold, loses its orange skin, and leaves as a thin sheet.
final class CasterWorks {
    private CasterWorks() {}

    static void extract(ProcessBuffer unit, VesselRenderer.State state, Level world) {
        int code = unit.recipe();
        state.ejecting = state.active && CastingRun.poured(code);
        state.recipe = !state.active && CastingRun.poured(code) ? code & ~56 : code;
        float end = Math.clamp(unit.assemblyTicks() * .01f, 0, 1);
        float start = Math.clamp(CastingRun.start(code) * .01f, 0, end);
        state.phase = !state.active || WorkshopMotion.reduced() ? end
                : start + (end - start) * state.time / PowerWindow.TICKS;
        ToolRackMesh.seats(state, world, CastingRun.rack(code), ChillRollBlock.class);
    }

    static void submit(VesselRenderer.State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        ToolRackMesh.submit(state, poses, out, camera, CastingRun.rack(state.recipe), CasterWorks::draw);
    }

    private static void draw(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view,
                             int slot, boolean near) {
        int light = s.lightCoords;
        boolean hub = slot == 0;
        int count = CastingRun.count(s.recipe);
        float t = s.phase;
        boolean molten = s.active && t < .68f;
        if (hub) {
            solid(view, p, v, light, 13.4f, 9, 9, 14.7f, 9.35f, 11.5f, s.pilot);
            if (s.mode == ProcessBuffer.JAMMED) {
                var side = Port.blocked(s.outlets);
                float x = 8 + 7.6f * side.x, z = 8 + 7.6f * side.z;
                float w = side.x == 0 ? 2 : .38f, d = side.x == 0 ? .38f : 2;
                solid(view, p, v, light, x-w, 3.5f, z-d, x+w, 5.3f, z+d, s.pilot);
            }
            if (near && s.level > 0)
                solid(view, p, v, light, 1, 5.25f, 9, 1.38f, 5.25f + 3.4f * s.level, 11, 0xff58a4b0, 0xff448495, 0xff346072);
            if (molten && count > 0) {
                float wave = near && !WorkshopMotion.reduced() ? .21f * (float)Math.sin(9*t) : 0;
                solid(view, p, v, light, 5.2f, 12.2f, 9.4f, 10.8f, 12.64f + wave, 13.8f,
                        0xffffd389, 0xffe68745, 0xffb35129);
                if (near && t >= .12f && t <= .49f) {
                    solid(view, p, v, light, 7.1f, 7.2f, 6.25f, 8.9f, 9.65f, 6.95f, 0xffffbd67, 0xffffa44b, 0xffd06722);
                    solid(view, p, v, light, 7, 9.6f, 6.45f, 9, 10.04f, 7.4f, 0xffffd792, 0xfff7a74b, 0xffc25f28);
                }
            }
        }
        if (slot >= count || t <= 0) return;
        float front = Math.clamp((t-.07f) * 1.3f, 0, 1);
        float trailing = Math.clamp((t-.43f) * 1.85f, 0, 1);
        float span = hub ? 6.6f : 11.5f;
        float a = hub ? 7.35f - front * span : 3.5f + trailing * span;
        float b = hub ? 7.35f - trailing * span : 3.5f + front * span;
        if (b - a < .045f) return;
        float cool = s.active ? Math.clamp((t-.25f) * 2, 0, 1) : 1;
        boolean copper = CastingRun.material(s.recipe) == CastingRun.COPPER;
        boolean steel = CastingRun.material(s.recipe) == CastingRun.STEEL;
        float width = (copper ? 1.8f : 3.55f) * (.75f + cool * .25f);
        int finish = copper ? 0xffe69859 : steel ? 0xff86a8b8 : 0xffd8dacc;
        int face = mix(0xffffba62, finish, cool);
        float y = 8.2f - cool * .66f;
        solid(view, p, v, light, 8-width, 7.04f, a, 8+width, y, b, face,
                mix(0xffcd652f, copper ? 0xffaf582d : 0xff668392, cool), 0xff463636);
        if (!near) return;
        if (b - a > 1) {
            float seam = hub ? a+.25f : b-.68f;
            solid(view, p, v, light, 8-width+.2f, y, seam, 8+width-.2f, y+.075f, seam+.42f,
                    mix(0xffffdb92, copper ? 0xffffc483 : 0xffeef1de, cool), face, face);
        }
        if (s.active && !WorkshopMotion.reduced() && t >= .44f && t < .74f) {
            float q = (t - .44f) / .3f;
            float height = 7.5f + q * 2.9f;
            float z = hub ? 4 : 9;
            for (int i = -1; i <= 1; i += 2) {
                float x = 8 + i * (2.55f + q);
                solid(view, p, v, light, x-.21f, height, z-.2f, x+.21f, height+.45f, z+.2f,
                        q < .55f ? 0xff7db7c6 : 0xffc5d4cf, 0xff80b3be, 0xff6293a1);
            }
        }
    }

    private static int mix(int hot, int cold, float t) {
        int k = (int)(t*256);
        int rb = (hot & 0xff00ff)*(256-k) + (cold & 0xff00ff)*k;
        int g = (hot & 0xff00)*(256-k) + (cold & 0xff00)*k;
        return 0xff000000 | (rb >>> 8 & 0xff00ff) | (g >>> 8 & 0xff00);
    }
}
