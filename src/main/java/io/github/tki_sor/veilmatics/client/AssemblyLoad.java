package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipePort;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion.Carrier;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// One representative blank on the die, not the contents of an adjacent
/// inventory. The charged drive has four physical pockets and a return track.
final class AssemblyLoad {
    private record Die(@Nullable Item blank, @Nullable Item product, @Nullable Item battery, @Nullable Item empty) {}

    private final DeckIcons icons;
    private final Map<String, Die> programs = new HashMap<>();

    AssemblyLoad(DeckIcons icons) { this.icons = icons; }

    @Nullable Frame pose(VesselRenderer.State s, ElectricWorkshopBlock machine, Level world, boolean close) {
        float p = s.phase;
        if (p <= .015f || p >= .995f) return null;
        String family = machine.recipeFamily(s.recipe);
        if (family == null) return null;
        if (programs.isEmpty()) {
            for (var row : machine.recipeDescriptions()) {
                programs.put(row.id(), new Die(CellTray.one(row.consumed(), RecipePort.REAR),
                        CellTray.one(row.produced(), RecipePort.FRONT), CellTray.one(row.consumed(), RecipePort.LEFT),
                        CellTray.one(row.produced(), RecipePort.RIGHT)));
            }
        }
        var die = programs.get(s.quartet ? family + "_cell" : family);
        if (die == null) return null;
        boolean formed = s.ejecting && p >= .55f;
        float slide = formed ? p : 0;
        return new Frame(AssemblyMotion.carrier(Port.product(s.outlets), slide, false),
                close ? icons.icon(formed ? die.product : die.blank, world) : null,
                s.quartet ? AssemblyMotion.carrier(Port.residue(s.outlets), slide, true) : null,
                close && s.quartet ? icons.icon(formed ? die.empty : die.battery, world) : null, formed);
    }

    record Frame(Carrier plate, @Nullable ItemStackRenderState item, @Nullable Carrier returnTrack,
                 @Nullable ItemStackRenderState battery, boolean formed) {
        float submit(PoseStack poses, SubmitNodeCollector out, int light) {
            if (battery != null && returnTrack != null) {
                poses.pushPose();
                poses.translate(returnTrack.x(), returnTrack.y(), returnTrack.z());
                CarriedPart.rest(battery, poses, out, light, returnTrack.span(), .37f);
                poses.popPose();
            }
            if (item == null) return plate.y() + .27f;
            boolean four = returnTrack != null;
            float height = 0;
            for (int i = 0; i < (four ? 4 : 1); i++) {
                float x = four ? (i % 2 - .5f) * plate.span() * .52f : 0;
                float z = four ? (i / 2 - .5f) * plate.span() * .52f : 0;
                poses.pushPose();
                poses.translate(plate.x() + x, plate.y(), plate.z() + z);
                height = CarriedPart.bed(item, poses, out, light, plate.span() * (four ? .46f : 1), .38f, false);
                poses.popPose();
            }
            return plate.y() + height;
        }
    }
}
