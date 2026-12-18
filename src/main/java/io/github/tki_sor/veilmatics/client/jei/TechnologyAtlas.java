package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.ResearchClient;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.TechnologyGuide;
import io.github.tki_sor.veilmatics.client.TechnologyScreen;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// One index for the lifetime of this JEI runtime. Links point at registered
/// processes, never an entry in an ordered list of tabs or a translated label.
final class TechnologyAtlas implements TechnologyGuide.Handbook {
    private static @Nullable TechnologyAtlas live;
    private final IJeiRuntime runtime;
    private record Example(Identifier page, Component title, int score) {}
    private final Map<Item, Example> examples = new HashMap<>();
    private final Map<Identifier, Technology> projects = new HashMap<>();
    private final Map<String, Identifier> chapters = new HashMap<>();
    private final Map<String, Identifier> studies = new HashMap<>();

    static void attach(@Nullable IJeiRuntime runtime) {
        live = runtime == null ? null : new TechnologyAtlas(runtime);
        TechnologyGuide.bind(live);
    }

    private TechnologyAtlas(IJeiRuntime runtime) {
        this.runtime = runtime;
        var ranks = new HashMap<String, Integer>();
        for (var machine : MachineRecipe.Machine.values()) {
            var cards = runtime.getRecipeManager().createRecipeLookup(machine.type).get().toList();
            for (var card : cards) {
                Technology owner = subject(machine, card);
                if (owner == null) continue;
                projects.put(card.id(), owner);
                if (machine != MachineRecipe.Machine.ANALYSIS) registerExamples(machine, card, owner);
                if (machine == MachineRecipe.Machine.ANALYSIS) studies.put(owner.id(), card.id());
                int rating = rank(machine, card, owner);
                if (rating <= ranks.getOrDefault(owner.id(), -1)) continue;
                ranks.put(owner.id(), rating);
                chapters.put(owner.id(), card.id());
            }
        }
    }

    /// A recipe makes a machine. An example shows it working. Index the real
    /// equipment and products in JEI once; never infer an example from a tab
    /// number, a translated title or an unrelated bill for the same study.
    private void registerExamples(MachineRecipe.Machine machine, MachineRecipe card, Technology owner) {
        if(machine==MachineRecipe.Machine.PRESS&&card.id().equals(machine.recipeId("hall_plate")))
            for(var part:List.of(ContentRegistry.PORTAL_PRESS_LINK_ITEM,ContentRegistry.HALL_PRESS_INTAKE_ITEM,
                ContentRegistry.HALL_PRESS_PUSHER_ITEM,ContentRegistry.HALL_PRESS_ROLLOUT_ITEM,
                ContentRegistry.HALL_PRESS_ECCENTRIC_ITEM))
                offer(part.get(),card,135);
        var main = machine.blockItem().asItem();
        if (machine != MachineRecipe.Machine.WAREHOUSING && machine != MachineRecipe.Machine.KITTING
                && owner == TechTree.forItem(main)) offer(main, card, 110);
        for (int index = 0; index < card.kept().size(); index++) {
            for (var piece : card.kept().get(index).alternatives()) {
                Item item = piece.asItem();
                int rating = owner == TechTree.forItem(item) ? 100 : 55;
                // Hundreds of die drawings share the same hardware. Prefer a
                // familiar starter part to an arbitrary first datapack recipe.
                if (machine == MachineRecipe.Machine.KITTING) {
                    if (card.id().getPath().equals("kitting/shaft")) rating += 7;
                    else if (card.id().getPath().equals("kitting/power_cable")) rating += 5;
                }
                offer(item, card, index == 0 ? rating + 20 : rating);
            }
        }
        // Retired hardware is never the default way to produce a new motor.
        if (machine == MachineRecipe.Machine.SALVAGE) return;
        for (var result : card.outputs()) for (var piece : result.alternatives())
            offer(piece.asItem(), card, machine == MachineRecipe.Machine.KITTING ? 40 : 65);
    }

    private void offer(Item item, MachineRecipe card, int score) {
        if (TechTree.forItem(item) == null) return;
        var previous = examples.get(item);
        if (previous == null || previous.score < score) examples.put(item, new Example(card.id(), card.title(), score));
    }

    @Override public @Nullable Component example(Item item) {
        var operation = examples.get(item);
        return operation == null ? null : operation.title();
    }

    @Override public boolean demonstrate(Item item) {
        var operation = examples.get(item);
        if (operation == null || Minecraft.getInstance().level == null) return false;
        if (item == io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.PULP_SCREEN_ITEM.get())
            return MachineBook.open(operation.page(), page -> {
                if (page instanceof TimberPlate saw) saw.inspect(4);
            });
        if (item == io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CASTING_TROUGH_ITEM.get()
                || item == io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CASTING_DIVERTER_ITEM.get())
            return MachineBook.open(operation.page(), page -> {
                if (page instanceof CastingPlate casting) casting.inspect(2, 2);
            });
        int portal=portalSample(item);
        if(portal>=0)return MachineBook.open(operation.page(),page->{
            if(page instanceof PressHallPlate press)press.inspectPortal(portal);
        });
        return MachineBook.open(operation.page());
    }

    private static int portalSample(Item item){
        if(item==ContentRegistry.PORTAL_PRESS_LINK_ITEM.get()||item==ContentRegistry.HALL_PRESS_INTAKE_ITEM.get())return 0;
        if(item==ContentRegistry.HALL_PRESS_PUSHER_ITEM.get()||item==ContentRegistry.HALL_PRESS_ROLLOUT_ITEM.get())return 1;
        return item==ContentRegistry.HALL_PRESS_ECCENTRIC_ITEM.get()?2:-1;
    }

    @Override public boolean crafting(ItemStack stack) {
        if (Minecraft.getInstance().level == null) return false;
        var manager = runtime.getRecipeManager();
        var output = runtime.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack);
        var focus = List.<IFocus<?>>of(output);
        var pages = manager.createRecipeLookup(RecipeTypes.CRAFTING).limitFocus(focus).get().toList();
        if (pages.isEmpty()) return false;
        runtime.getGuiRuntime().getRecipesGui().showRecipes(
                manager.getRecipeCategory(RecipeTypes.CRAFTING), pages, focus);
        return true;
    }

    @Override public boolean forItem(ItemStack stack, String project, boolean unlock) {
        if (Minecraft.getInstance().level == null) return false;
        // Keep all real ways to obtain this part, not just crafting. Iron
        // plates, for example, also have their own production-line recipes.
        var output = runtime.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack.copyWithCount(1));
        var focus = List.<IFocus<?>>of(output);
        if (runtime.getRecipeManager().createRecipeCategoryLookup().limitFocus(focus).get().findAny().isPresent()) {
            runtime.getGuiRuntime().getRecipesGui().show(focus);
            return true;
        }
        // An extracted resource may have uses but no registered producer.
        // Prefer the exact bill it appears in rather than an unrelated usage.
        var page = (unlock ? chapters : studies).get(project);
        return page != null && MachineBook.open(page);
    }

    @Override public @Nullable Item pointingAt(Screen screen) {
        var gui = runtime.getGuiRuntime();
        if (screen != gui.getRecipesGui() || gui.getIngredientListOverlay().hasKeyboardFocus()) return null;
        var stack = gui.getRecipesGui().getIngredientUnderMouse(VanillaTypes.ITEM_STACK).orElse(null);
        if (stack == null) stack = gui.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
        if (stack == null) stack = gui.getBookmarkOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
        return stack == null || stack.isEmpty() ? null : stack.getItem();
    }

    /// A working line takes precedence over a parts list. Shared desks (e.g.
    /// mining and freight) have a separate subject for each production floor.
    private static @Nullable Technology subject(MachineRecipe.Machine machine, MachineRecipe card) {
        if (machine == MachineRecipe.Machine.SALVAGE) return TechTree.find("retooling");
        String path = card.id().getPath();
        if(machine==MachineRecipe.Machine.STONE_WIRE)return TechTree.find("wire_quarrying");
        if(PaperFormingPlate.supports(card))return TechTree.find("wet_forming");
        if(machine==MachineRecipe.Machine.SHAFT_FIRING||machine==MachineRecipe.Machine.CLAY_WASH)return TechTree.find("regenerative_firing");
        if (path.startsWith("blast/electric_") || path.startsWith("blast/volume_")) return TechTree.find("induction");
        if (machine == MachineRecipe.Machine.ANALYSIS) return TechTree.find(path.substring(path.indexOf('/') + 1));
        String chapter = switch (path) {
            case "warehousing/stockyard_spillway" -> "plant_restock";
            case "forestry/terrace","forestry/nursery_day","forestry/nursery_night",
                    "forestry/kelp_ocean","forestry/kelp_channel" -> "coppice";
            case "moon_room/spring_single", "moon_room/spring_cascade" -> "lunar_concentration";
            case "electrolysis/hall_laminated_boards" -> "circuit_lamination";
            case "moon_room/paired_engraving" -> "resonant_engraving";
            case "conveying/belt_line", "warehousing/belt_spur", "warehousing/check_rail" -> "handling";
            case "warehousing/swing_picker" -> "motors";
            case "power_grid/span", "power_grid/relay" -> "storage";
            case "power_grid/capacitor" -> "capacitor_storage";
            case "power_grid/sectional_pressure","power_grid/compact_pressure"->"pressure_storage";
            case "power_grid/air_fill", "power_grid/air_decant" -> "bottled_air";
            case "resonance/surplus_cell" -> "surplus_charging";
            case "warehousing/wayside_loader", "warehousing/loading_yoke", "warehousing/dispatch_mast", "warehousing/casing_press" -> "plant_restock";
            case "warehousing/drop_gauge", "warehousing/rail_yard" -> "cranes";
            case "warehousing/rail_fluid_junction" -> "bulk_liquid_freight";
            case "water_exchange/freight_lock_single","water_exchange/freight_lock_corner" -> "canal_freight";
            case "casting/steel", "casting/iron", "casting/copper" -> "casting";
            case "gearwork/steel", "warehousing/lift_relay", "gearwork/turn_flywheel_axle",
                    "gearwork/turn_wheel_axle", "gearwork/bore_steam_cylinder", "gearwork/bar_magazine_cell" -> "gear_hobbing";
            case "wirework/ingot", "wirework/strip", "wirework/coil", "wirework/payoff" -> "wire_drawing";
            case "carbonization/heat", "carbonization/fuel", "carbonization/stoker", "carbonization/trunk" -> "thermal_recovery";
            case "pumping/dew_desert", "pumping/dew_jungle" -> "plating";
            case "pumping/rinse_single", "pumping/rinse_double" -> "process_water";
            case "pumping/groundwater_gallery", "pumping/recharge_gallery" -> "survey";
            case "mining/magnet" -> "magnetic_separation";
            case "mining/hoist_iron", "mining/hoist_copper", "mining/pan_iron", "mining/pan_copper" -> "deep_mining";
            case "warehousing/ropeway", "warehousing/cable_feed" -> "ropeway";
            case "steam_power/expansion" -> "steam_bank";
            case "steam_power/header" -> "steamworks";
            case "steam_power/rotary_motor","steam_power/rotary_generator","steam_power/rotary_contactor","steam_power/shaft_alternator" -> "shaft_generation";
            case "pumping/double_wheel","pumping/bucket_wheel" -> "overshot_milling";
            case "press/reheat_shaft","press/reheat_ring","press/reheat_tower","press/hot_transfer","press/hardened_mandrel","press/hardened_race" -> "quench_treatment";
            case "press/stepped_shaft","press/forged_ring","press/reeved_ring" -> "drop_forging";
            case "rolling/form_warehouse_tracks","rolling/roll_wash_flumes","gearwork/turn_grooved_die","gearwork/turn_beaded_die" -> "roll_tooling";
            case "press/hall_plate","press/hall_crown" -> "gear_hobbing";
            case "rolling/closed_sleeve","rolling/curved_sheet" -> "plate_forming";
            case "steam_power/compound_starter","steam_power/compound_floor","steam_power/compound_tower" -> "steam_bank";
            case "steam_power/compound_offset" -> "recovery";
            case "steam_power/engine_house", "steam_power/engine_hall" -> "reciprocating_plant";
            case "steam_power/bank", "steam_power/exhaust" -> "recovery";
            case "warehousing/die_table", "warehousing/paired_die", "warehousing/order_rack" -> "assembly";
            default -> "";
        };
        if (!chapter.isEmpty() && TechTree.find(chapter) != null) return TechTree.find(chapter);
        var product = owner(card.outputs());
        if (product != null) return product;
        var kept = owner(card.kept());
        if (kept != null) return kept;
        return TechTree.forItem(machine.blockItem().asItem());
    }

    private static @Nullable Technology owner(List<MachineRecipe.Stack> slots) {
        for (var slot : slots) for (var item : slot.alternatives()) {
            var match = TechTree.forItem(item.asItem());
            if (match != null) return match;
        }
        return null;
    }

    private static int rank(MachineRecipe.Machine machine, MachineRecipe card, Technology subject) {
        if (machine == MachineRecipe.Machine.ANALYSIS) return 0;
        if (card.id().getPath().equals("blast/electric_ore_iron")) return 110;
        if (machine == MachineRecipe.Machine.SALVAGE && card.id().getPath().equals("salvage/recover_roll_stand")) return 400;
        var main = subject.unlocks().getFirst();
        if (machine == MachineRecipe.Machine.KITTING) {
            if (!card.outputs().isEmpty() && card.outputs().getFirst().alternatives().getFirst().asItem() == main)
                return 90;
            return 10;
        }
        return switch (card.id().getPath()) {
            case "warehousing/dispatch_mast", "warehousing/loading_yoke", "warehousing/wayside_loader", "warehousing/restock", "warehousing/casing_press", "warehousing/district_freight", "warehousing/sample_sorter", "warehousing/belt_spur", "warehousing/swing_picker", "warehousing/rail_yard",
                    "warehousing/ropeway", "warehousing/freight", "steam_power/expansion", "steam_power/bank",
                    "mining/hoist_iron", "mining/crush_iron", "mining/raw_iron", "blast/steel", "rolling/plate", "power_grid/span",
                    "power_grid/capacitor", "resonance/surplus_cell" -> 100;
            default -> machine.blockItem().asItem() == main ? 80 : 50;
        };
    }

    @Override public boolean contains(String id) { return chapters.containsKey(id); }

    @Override public boolean open(String id) {
        var page = chapters.get(id);
        return page != null && MachineBook.open(page);
    }

    static @Nullable Technology chapter(MachineRecipe card) {
        return live == null ? null : live.projects.get(card.id());
    }

    /// Pair each industrial illustration with its actual bill of research
    /// materials. The return goes to the chapter's preferred running process;
    /// JEI Back still returns to the exact variant and scrub position.
    static @Nullable Identifier companion(MachineRecipe card) {
        var topic = chapter(card);
        if (live == null || topic == null) return null;
        var bill = live.studies.get(topic.id());
        if (bill == null) return null;
        if (!bill.equals(card.id())) return bill;
        var chapter = live.chapters.get(topic.id());
        return bill.equals(chapter) ? null : chapter;
    }

    static void follow(MachineRecipe card) {
        var chapter = chapter(card);
        var mc = Minecraft.getInstance();
        if (chapter != null && mc.level != null) TechnologyScreen.open(mc.gui.screen(), chapter.id());
    }

    static void describe(ITooltipBuilder tip, Technology chapter) {
        var view = ResearchClient.view();
        String phase = view.known(chapter.id()) ? "studied" : chapter.id().equals(view.project()) ?
                (view.paused() ? "paused" : "active") : "future";
        tip.add(MachineRecipe.text("analysis." + phase, chapter.title()));
    }

    static void badge(GuiGraphicsExtractor g, Technology chapter, boolean hot) {
        var view = ResearchClient.view();
        int color = hot ? ProcessArt.PAPER : view.known(chapter.id()) ? ProcessArt.MINT
                : chapter.id().equals(view.project()) ? ProcessArt.GOLD : ProcessArt.SILVER;
        g.fill(2, 2, 17, 16, hot ? 0xFF32515D : ProcessArt.INK);
        g.fill(5, 9, 10, 10, color);
        g.fill(9, 5, 10, 14, color);
        g.fill(9, 5, 13, 6, color);
        g.fill(9, 13, 13, 14, color);
        g.fill(4, 8, 7, 11, color);
        g.fill(12, 4, 15, 7, color);
        g.fill(12, 12, 15, 15, color);
    }
}
