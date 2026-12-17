package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The inclusive upper bound for terrain meshing, published once per extraction. */
public final class WorkshopCutaway {
    private static volatile int ceiling = Integer.MAX_VALUE;

    private WorkshopCutaway() {}

    public static int ceiling() {
        return ceiling;
    }

    /// End of the last visible block. Widen before adding so the full-view
    /// sentinel cannot wrap to a negative height and hide whole machines.
    static double upperEdge() {
        return blockTop(ceiling);
    }

    static double blockTop(int lastVisibleBlock) {
        return lastVisibleBlock + 1.0;
    }

    public static void reset() {
        ceiling = Integer.MAX_VALUE;
    }

    /// Intersect an inclusive worker snapshot with the selected build layer.
    /// BoundingBox normalizes reversed bounds, so an entirely hidden slice must
    /// leave a single inaccessible point instead of swapping its limits.
    public static BoundingBox visibleVolume(BoundingBox source, int top) {
        if (top >= source.maxY()) return source;
        if (top < source.minY()) {
            return new BoundingBox(0, Integer.MIN_VALUE, 0, 0, Integer.MIN_VALUE, 0);
        }
        return new BoundingBox(source.minX(), source.minY(), source.minZ(), source.maxX(), top, source.maxZ());
    }

    public static int lastAffectedSection(int first, int second) {
        int upper = Math.max(first, second);
        return upper == Integer.MAX_VALUE ? Integer.MAX_VALUE : SectionPos.blockToSectionCoord(upper + 1);
    }

    public static void update(ClientLevel level, Camera camera, LevelExtractor extractor) {
        int previous = ceiling;
        int next = CameraController.planning() ? CameraController.layer() : Integer.MAX_VALUE;
        if (previous == next) return;
        ceiling = next;

        // The cut layer needs its top faces rebuilt. Include the section just
        // above the changed blocks for bottom faces and ambient occlusion.
        int min = Math.max(level.getMinSectionY(), SectionPos.blockToSectionCoord(Math.min(previous, next)));
        int max = Math.min(level.getMaxSectionY(), lastAffectedSection(previous, next));
        SectionPos center = SectionPos.of(camera.position());
        int radius = Minecraft.getInstance().options.getEffectiveRenderDistance();
        // No terrain can change in empty sections. Newly loaded chunks
        // already invalidate their own meshes, so never request a chunk here.
        var chunks = level.getChunkSource();
        int base = level.getMinSectionY();
        for (int z = center.z() - radius; z <= center.z() + radius; z++) {
            for (int x = center.x() - radius; x <= center.x() + radius; x++) {
                var chunk = chunks.getChunkNow(x, z);
                if (chunk == null) continue;
                for (int y = min; y <= max; y++) {
                    if (!chunk.getSection(y - base).hasOnlyAir()) {
                        extractor.setSectionDirty(x, y, z);
                    }
                }
            }
        }
    }

    public interface Snapshot {
        void veilmatics$checkCutaway();
    }
}
