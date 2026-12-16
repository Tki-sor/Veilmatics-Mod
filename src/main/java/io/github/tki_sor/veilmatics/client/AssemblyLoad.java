package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipePort;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.RecipeVariant;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion.Carrier;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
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
    private static final Carrier TRAY = AssemblyMotion.carrier(Port.FRONT, 0, false);
    private static final Carrier RETURN = AssemblyMotion.carrier(Port.RIGHT, 0, true);

    private record Die(@Nullable Item blank, @Nullable Item insert, @Nullable Item product,
                       @Nullable Item battery, @Nullable Item empty) {}

    private final DeckIcons icons;
    private final Map<String, Die> programs = new HashMap<>();
    private @Nullable Die quartet;

    AssemblyLoad(DeckIcons icons) { this.icons = icons; }

    @Nullable Frame pose(VesselRenderer.State s, ElectricWorkshopBlock machine, Level world, boolean close) {
        float p = s.phase;
        if (p <= .015f || p >= .995f) return null;
        String family = machine.recipeFamily(s.recipe);
        if (family == null) return null;
        if (programs.isEmpty()) {
            for (var row : machine.recipeDescriptions()) {
                var die = new Die(CellTray.one(row.consumed(), RecipePort.REAR),
                        CellTray.one(row.consumed(), RecipePort.TOP), CellTray.one(row.produced(), RecipePort.FRONT),
                        CellTray.one(row.consumed(), RecipePort.LEFT), CellTray.one(row.produced(), RecipePort.RIGHT));
                if (row.variant() == RecipeVariant.CELL) quartet = die;
                else programs.put(row.id(), die);
            }
        }
        var die = s.quartet ? quartet : programs.get(family);
        if (die == null) return null;
        boolean formed = s.ejecting && p >= .55f;
        var tray = formed && p > .75f ? AssemblyMotion.carrier(Port.product(s.outlets), p, false) : TRAY;
        var cell = formed && p > .86f && s.quartet ? AssemblyMotion.carrier(Port.residue(s.outlets), p, true) : RETURN;
        var stock = close ? icons.icon(formed ? die.product : die.blank, world) : null;
        return new Frame(tray, stock, s.quartet ? cell : null,
                close && s.quartet ? icons.icon(formed ? die.empty : die.battery, world) : null,
                stock != null && !formed && !s.quartet ? icons.icon(die.insert, world) : null, formed);
    }

    record Frame(Carrier plate, @Nullable ItemStackRenderState item, @Nullable Carrier returnTrack,
                 @Nullable ItemStackRenderState battery, @Nullable ItemStackRenderState insert, boolean formed) {
        /// A retained catalyst never rides the tool. Only one consumed part
        /// travels here; the cell-driven bed has its own four-up tooling.
        float fit(PoseStack poses, SubmitNodeCollector out, int light, AssemblyMotion.Arm right, float p, float surface) {
            if (insert == null) return 0;
            var seat = AssemblyMotion.placement(right, p);
            poses.pushPose();
            poses.translate(seat.jawX() - .38f, seat.contact(surface), seat.jawZ());
            float thickness = CarriedPart.bed(insert, poses, out, light, 1.76f, .32f, false);
            poses.popPose();
            return thickness * (1 - CellMotion.eased(p, .575f, .705f));
        }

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
