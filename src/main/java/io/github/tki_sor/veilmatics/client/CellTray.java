package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipePort;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipeStack;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// The bath only knows a public program, the paid stroke and the two outlet
/// directions. Never inspect a nearby tray or assume which salvage feed was used.
final class CellTray {
    private record Batch(@Nullable Item feed, @Nullable Item product, @Nullable Item residue) {
        private static final Batch EMPTY = new Batch(null, null, null);
    }

    private final ItemModelResolver models;
    private final Map<Integer,Batch> recipes = new HashMap<>();
    private final Map<Item,ItemStackRenderState> icons = new IdentityHashMap<>();

    CellTray(ItemModelResolver models) { this.models = models; }

    private static @Nullable Item one(List<RecipeStack> list, RecipePort side) {
        for (var row : list) if (row.port() == side && row.alternatives().size() == 1)
            return row.alternatives().getFirst();
        return null;
    }

    private static Batch batch(ElectricWorkshopBlock cell, int program) {
        String family = cell.recipeFamily(program);
        if (family == null) return Batch.EMPTY;
        for (var row : cell.recipeDescriptions()) {
            if (row.id().equals(family))
                return new Batch(one(row.consumed(), RecipePort.REAR), one(row.produced(), RecipePort.FRONT),
                        one(row.produced(), RecipePort.RIGHT));
        }
        return Batch.EMPTY;
    }

    /// The fixed default stacks are shared for the lifetime of this renderer,
    /// not across a resource reload. Respect animated resource-pack overrides.
    private @Nullable ItemStackRenderState icon(@Nullable Item item, Level world) {
        if (item == null) return null;
        var cached = icons.get(item);
        if (cached != null) return cached;
        var resolved = new ItemStackRenderState();
        models.updateForTopItem(resolved, new ItemStack(item), ItemDisplayContext.FIXED, world, null, 0);
        if (resolved.isEmpty()) return null;
        if (!resolved.isAnimated()) icons.put(item, resolved);
        return resolved;
    }

    static RunLight.Lens lens(int mode, long tick, float partial, VesselRenderer.State state) {
        return switch (mode) {
            case ProcessBuffer.RUNNING -> RunLight.WORK.still();
            case ProcessBuffer.JAMMED -> RunLight.BLOCKED.at(tick, partial, state.blockPos);
            case ProcessBuffer.UNPOWERED -> RunLight.OFF.still();
            default -> RunLight.IDLE.still();
        };
    }

    record Piece(@Nullable ItemStackRenderState icon, float x, float y, float z, float span, float thickness) {
        void submit(PoseStack poses, SubmitNodeCollector out, int light) {
            if (icon == null) return;
            poses.pushPose();
            poses.translate(x, y, z);
            CarriedPart.rest(icon, poses, out, light, span, thickness);
            poses.popPose();
        }
    }

    record Frame(float trayY, boolean finished, Piece plate, @Nullable Piece scrap) {
        void submit(PoseStack poses, SubmitNodeCollector out, int light) {
            plate.submit(poses, out, light);
            if (scrap != null) scrap.submit(poses, out, light);
        }
    }

    /// A low rectangular carrier between the shoes stays inside the bath.
    /// Only a paid hand-off can move its load, never the carrier, to a socket.
    @Nullable Frame pose(VesselRenderer.State s, ElectricWorkshopBlock cell, Level world, boolean close) {
        float p = s.phase;
        if (!s.active || p <= .022f || p >= .995f) return null;
        var recipe = recipes.get(s.recipe);
        if (recipe == null) {
            recipe = batch(cell, s.recipe);
            recipes.put(s.recipe, recipe);
        }
        if (recipe == Batch.EMPTY) return null;
        // Keep the blank just under the meniscus. A full 4 B bath should not
        // bury the etched crystal three pixels below a second opaque layer.
        float y = CellMotion.trayY(s.level,p);
        boolean finished = p >= .62f;
        float handoff = s.ejecting ? CellMotion.eject(p) : 0;
        var main = Port.product(s.outlets);
        boolean across = main.x != 0;
        // Let the rakes park first. For a side discharge, the load passes
        // above the 10.15 rim but below the 10.75 retracted contacts.
        float exit = CellMotion.eased(handoff,across ? .34f : .18f,1);
        float slide = across ? CellMotion.eased(handoff,.11f,.34f) : 0;
        float drop = main.y > 0 ? 4.58f : main.y < 0 ? -7.2f : 0;
        float span = (3.68f - 1.65f * exit) * (.64f + .36f * CellMotion.eased(p,.02f,.10f));
        float height = .46f - .17f * slide;
        float support = y - .57f*slide;
        float z = 6.53f;
        var plate = new Piece(close ? icon(finished ? recipe.product : recipe.feed,world) : null,
                8 + main.x*6.89f*exit, support + drop*exit, z + main.z*(main.z < 0 ? 5.4f : 8.32f)*exit,
                span, height);
        Piece scrap = null;
        if (recipe.residue != null && handoff > .30f && handoff < .997f) {
            // The small stream clears the bridge on its own side. At a
            // shared face the guide keeps both loads in separate grooves.
            var by = Port.residue(s.outlets);
            float t = CellMotion.eased(handoff,.30f,.98f);
            float sideStep = by.y != 0 ? -1.64f : by.x == 0 ? -2.12f : 0;
            float rear = by.z < 0 ? -2.86f : by.z > 0 ? 11.3f : by.x != 0 ? .77f : 0;
            float fall = by.y > 0 ? 4.9f : by.y < 0 ? -6.86f : 0;
            scrap = new Piece(close ? icon(recipe.residue,world) : null,8+sideStep+by.x*7.08f*t,
                    10.39f+fall*t,3.77f+rear*t,by.y != 0 ? 1.19f : 1.52f,.27f);
        }
        return new Frame(support,finished,plate,scrap);
    }
}
