package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.DeepLodes;
import io.github.tki_sor.veilmatics.server.DeepLodes.Material;
import io.github.tki_sor.veilmatics.server.GeologicSamplerItem;
import io.github.tki_sor.veilmatics.server.GeologicSamplerItem.Sample;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// A pocket plotting table. Its only source is the player's six old readings:
/// blank cells stay blank even when a visible vein straddles the edge.
final class SurveyDial {
    static final int HEIGHT = 54;
    private static final int STEP = 11, CELL = DeepLodes.CELL_SIZE;
    private static final String HUD = "hud.veilmatics.assay.";
    private static final int IRON = 0xFFDDE5E1, COPPER = 0xFFFFB276;
    private final List<Sample> samples;
    private final Sample selected;
    private @Nullable BlockPos origin;
    private Material filter = Material.NONE;
    private @Nullable Sample target;
    private int cx, cz, dx, dz;
    private int unchartedX, unchartedZ;
    private boolean scouting;
    private Component location = Component.empty(), product = Component.empty(), path = Component.empty();

    SurveyDial(List<Sample> samples, Sample selected) {
        this.samples = samples;
        this.selected = selected;
    }

    /// Nearest *edge*, not centre. A drill may use any exposed block in a cell.
    private static int offset(int cell, int block) {
        long start = (long) cell * CELL;
        return Math.clamp(Math.clamp((long) block, start, start + CELL - 1) - block,
                Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    void refresh(LocalPlayer owner) {
        var held = owner.getOffhandItem();
        var type = !held.getComponentsPatch().isEmpty() ? Material.NONE : held.is(Items.RAW_IRON) ? Material.IRON : held.is(Items.RAW_COPPER) ? Material.COPPER : Material.NONE;
        var here = owner.blockPosition();
        if (here.equals(origin) && type == filter && owner.tickCount % 20 != 0) return;
        origin = here;
        filter = type;
        cx = DeepLodes.cell(here.getX());
        cz = DeepLodes.cell(here.getZ());
        var border = owner.level().getWorldBorder();
        target = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (var point : samples) {
            if (type == Material.NONE ? !point.equals(selected)
                    : point.material() != type || point.spent() || point.grade() <= 0) continue;
            int x = offset(point.x(), here.getX()), z = offset(point.z(), here.getZ());
            if (!border.isWithinBounds(here.getX() + .5 + x, here.getZ() + .5 + z)) continue;
            double distance = (double) x * x + (double) z * z;
            if (distance >= nearest) continue;
            nearest = distance;
            target = point;
            dx = x;
            dz = z;
        }
        var focus = target;
        scouting = false;
        if (focus == null) {
            dx = dz = 0;
            location = Component.translatable(HUD + "cell", cx, cz);
            product = Component.translatable(HUD + "missing", name(type));
            path = untried(owner, here, cx, cz);
            return;
        }
        location = Component.translatable(HUD + "record", focus.x(), focus.z());
        product = focus.spent() ? Component.translatable(HUD + "spent", name(focus.material()))
                : focus.material() == Material.NONE ? name(Material.NONE)
                : Component.translatable(HUD + "grade", name(focus.material()),
                      Component.translatable("message.veilmatics.geologic_sampler." + switch (focus.grade()) {
                          case 1 -> "low";
                          case 2 -> "medium";
                          default -> "high";
                      }));
        if (focus.spent() || focus.material() == Material.NONE) {
            path = untried(owner, here, focus.x(), focus.z());
        } else {
            path = GeologicSamplerItem.bearing(dx, dz);
        }
    }

    private boolean recorded(int x, int z) {
        for (var note : samples) if (note.x() == x && note.z() == z) return true;
        return false;
    }

    /// The four adjacent cells are candidates, not predictions. As the player
    /// steps across the nearest edge, stop the needle there and ask for a sample.
    private Component untried(LocalPlayer owner, BlockPos here, int x, int z) {
        dx = dz = 0;
        long shortest = Long.MAX_VALUE;
        if (!recorded(cx, cz)) return Component.translatable(HUD + "here");
        for (var side : Direction.Plane.HORIZONTAL) {
            int a = x + side.getStepX(), b = z + side.getStepZ();
            if (recorded(a, b)) continue;
            int ex = offset(a, here.getX()), ez = offset(b, here.getZ());
            if (!owner.level().getWorldBorder().isWithinBounds(here.getX() + .5 + ex, here.getZ() + .5 + ez)) continue;
            long blocks = Math.abs((long) ex) + Math.abs((long) ez);
            if (blocks >= shortest) continue;
            shortest = blocks;
            dx = ex;
            dz = ez;
            unchartedX = a;
            unchartedZ = b;
            scouting = true;
        }
        return scouting ? Component.translatable(HUD + "explore", GeologicSamplerItem.bearing(dx, dz))
                : Component.translatable(HUD + "resample");
    }

    private static Component name(Material ore) {
        return Component.translatable("deposit.veilmatics." + ore.id());
    }

    private static int ink(Sample mark) {
        if (mark.spent() || mark.material() == Material.NONE) return WorkshopTrim.MUTED;
        return mark.material() == Material.COPPER ? COPPER : IRON;
    }

    void draw(GuiGraphicsExtractor g, WorkshopDock.Button box, LocalPlayer player) {
        int left = box.x(), top = box.y(), width = box.w();
        WorkshopTrim.plate(g, box, WorkshopTrim.PANEL, 0);
        g.fill(left+54,top+7,left+55,top+47,0xFF315361);
        int label = left+61, max = width-65;
        WorkshopHud.text(g, location, label, top+8, max, WorkshopTrim.MUTED);
        WorkshopHud.text(g, product, label, top+22, max, target == null ? WorkshopTrim.MUTED : ink(target));
        WorkshopHud.text(g, path, label, top+36, max, WorkshopTrim.CYAN);

        // Screen up follows the camera. World +Z (south) is upwards at yaw zero.
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(left+27f, top+27f);
        pose.rotate((float) Math.toRadians(180 - CameraController.yaw()));
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int x = STEP*i, y = STEP*j;
            g.fill(x-5, y-5, x+5, y+5, i == 0 && j == 0 ? 0xFF2C4956 : 0xFF183442);
            if (scouting && cx + i == unchartedX && cz + j == unchartedZ) {
                g.fill(x-3, y, x+3, y+1, WorkshopTrim.CYAN);
                g.fill(x, y-3, x+1, y+3, WorkshopTrim.CYAN);
            }
        }
        for (var point : samples) {
            long i = (long) point.x()-cx, j = (long) point.z()-cz;
            if (Math.abs(i) > 1 || Math.abs(j) > 1) continue;
            int x = STEP*(int)i, y = STEP*(int)j;
            int shade = ink(point);
            g.fill(x-5, y-5, x+5, y+5, shade & 0x00FFFFFF | 0x3B000000);
            if (point.spent()) {
                for (int k = -2; k <= 2; k++) {
                    g.fill(x+k,y+k,x+k+1,y+k+1,shade);
                    g.fill(x+k,y-k,x+k+1,y-k+1,shade);
                }
            } else if (point.material() == Material.NONE) {
                g.fill(x-2, y, x+2, y+1, shade);
            } else {
                for (int bar = 0; bar < point.grade(); bar++) {
                    int a = x-4+3*bar;
                    g.fill(a, y+1-2*bar, a+2, y+3, shade);
                }
            }
            if (point.equals(target)) {
                g.fill(x-5, y-5, x+5, y-4, WorkshopTrim.CYAN);
                g.fill(x-5, y-4, x-4, y-2, WorkshopTrim.CYAN);
                g.fill(x+4, y-4, x+5, y-2, WorkshopTrim.CYAN);
            }
        }
        // The centre pip tracks position inside the cell, including negative coordinates.
        int px = Math.clamp((int) Math.floor((player.getX()-cx*(double)CELL)*10/CELL)-5,-5,4);
        int pz = Math.clamp((int) Math.floor((player.getZ()-cz*(double)CELL)*10/CELL)-5,-5,4);
        g.fill(px-1,pz-1,px+3,pz+3,0xFF0A1A28);
        g.fill(px,pz,px+2,pz+2,WorkshopTrim.CYAN);
        if (dx != 0 || dz != 0) {
            pose.rotate((float) Math.atan2(dx,-dz));
            g.fill(-1,-23,1,-21,WorkshopTrim.CYAN);
            g.fill(-2,-21,2,-20,WorkshopTrim.CYAN);
            g.fill(-3,-20,3,-19,WorkshopTrim.CYAN);
        }
        pose.popMatrix();
    }
}
