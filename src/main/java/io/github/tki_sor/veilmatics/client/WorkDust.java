package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ParticleStatus;

/// A pair of metal filings on an actual contact, never a free-running particle
/// source. Same world light, depth test and solid material as the moving parts.
/// The pose is local to the machine; all distances here are in blocks.
enum WorkDust {
    HOT(0xFFF1CC8B, 0xFFCC955D, 0xFF946445, .198F, .146F),
    CRIMP(0xFFE6C998, 0xFFBC956E, 0xFF926E5A, .153F, .111F),
    GRIP(0xFFC5D6CF, 0xFF96ACA9, 0xFF748E90, .112F, .086F);

    static final float WINDOW = 4.5F;
    private final int crest, side, root;
    private final float run, rise;

    WorkDust(int crest, int side, int root, float run, float rise) {
        this.crest = crest;
        this.side = side;
        this.root = root;
        this.run = run;
        this.rise = rise;
    }

    /// Check at extraction after the renderer's own near-distance test.
    static boolean enabled() {
        return !WorkshopMotion.reduced() && Minecraft.getInstance().options.particles().get() != ParticleStatus.MINIMAL;
    }

    /// Caller supplies the real stroke age, including the partial tick. No
    /// particles or random histories are kept when the block leaves view.
    void submit(PoseStack poses, SubmitNodeCollector collector, int light, float x, float y, float z,
                Direction outward, float ageTicks) {
        if (!(ageTicks >= 0 && ageTicks < WINDOW)) return;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (m, out) -> draw(m, out, light, x, y, z, outward, ageTicks));
    }

    /// Append to an existing solid batch (white sample at 15,15).
    void draw(PoseStack.Pose m, VertexConsumer out, int light, float x, float y, float z,
              Direction outward, float ageTicks) {
        append(m, out, light, x, y, z, outward, ageTicks, 1);
    }

    /// Same path, but attached to a model drawn in sixteenths. Both the
    /// origin and the fleck's flight are expressed in that local space.
    void drawPixels(PoseStack.Pose m, VertexConsumer out, int light, float x, float y, float z,
                    Direction outward, float ageTicks) {
        append(m, out, light, x, y, z, outward, ageTicks, 16);
    }

    private void append(PoseStack.Pose m, VertexConsumer out, int light, float x, float y, float z,
                        Direction outward, float ageTicks, float unit) {
        if (!(ageTicks >= 0 && ageTicks < WINDOW)) return;
        fleck(m, out, light, x, y, z, outward, ageTicks / WINDOW, 1, unit);
        if (ageTicks > .55F && ageTicks < 3.9F)
            fleck(m, out, light, x, y, z, outward, (ageTicks - .55F) / 3.35F, -1, unit);
    }

    private void fleck(PoseStack.Pose pose, VertexConsumer out, int light,
                       float x, float y, float z, Direction axis, float age, int hand, float unit) {
        boolean first = hand > 0;
        float dx = axis.getStepX(), dz = axis.getStepZ(), dy = axis.getStepY();
        float travel = unit * run * (first ? 1 : .72F) * age * (1.45F - .45F * age);
        float spread = unit * hand * (.023F + age * (first ? .061F : .092F));
        float arc = age * (3.45F - 3.12F * age);
        x += dx * travel - (dy == 0 ? dz : dy) * spread;
        z += dz * travel + (dy == 0 ? dx * spread : travel * .55F);
        y += dy * travel + unit * rise * (first ? 1 : .71F) * arc;
        float radius = unit * (first ? .024F : .018F) * (1 - age * age);
        float rx = radius * (dx == 0 ? 1 : 1.34F), rz = radius * (dz == 0 ? 1 : 1.34F);
        LiquidMesh.volume(pose, out, light, x - rx, y - radius, z - rz, x + rx, y + radius, z + rz,
                first && age < .55F ? crest : side, side, root);
    }
}
