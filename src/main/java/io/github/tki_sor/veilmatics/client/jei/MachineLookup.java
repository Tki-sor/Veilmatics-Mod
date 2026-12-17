package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.InstrumentArea;
import io.github.tki_sor.veilmatics.client.MachinePortsScreen;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.server.AssemblyProgram;
import io.github.tki_sor.veilmatics.server.CrystalPanBlock;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock.Feed;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.simulation.CanopyTrial;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RockCondenserBlock;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.MistTrial;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

/// A machine's name is a link to its process, not an extra button in the port editor.
/// Its actual item remains available to normal Recipe, Uses and Bookmark bindings.
final class MachineLookup implements IGuiContainerHandler<MachinePortsScreen> {
    private static final int X = 6, Y = 4, WIDTH = 115, HEIGHT = 16;

    @Override public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(
            IClickableIngredientFactory factory, MachinePortsScreen screen, double x, double y) {
        if (screen.draggingFloat()) return Optional.empty();
        var menu = screen.getMenu();
        var glass = InstrumentArea.fluid(menu.machine(), screen.showingInstruments(),
                x - screen.getLeftPos(), y - screen.getTopPos());
        if (glass != null) {
            boolean hot = glass == InstrumentArea.CORE || glass == InstrumentArea.HOT_WELL;
            int amount = hot ? menu.lavaMb() : glass.waterMb(menu.waterMb(), menu.storedJ());
            if (amount <= 0) return Optional.empty();
            return factory.createBuilder(NeoForgeTypes.FLUID_STACK, new FluidStack(hot ? Fluids.LAVA : Fluids.WATER, amount))
                    .buildWithArea(glass.area(screen.getLeftPos(),screen.getTopPos()));
        }
        var item = menu.displayItem();
        int left = screen.getLeftPos() + X, top = screen.getTopPos() + Y;
        if (item.isEmpty() || x < left || y < top || x >= left + WIDTH || y >= top + HEIGHT) return Optional.empty();
        return factory.createBuilder(item).buildWithArea(left, top, WIDTH, HEIGHT);
    }

    @Override public Collection<IGuiClickableArea> getGuiClickableAreas(
            MachinePortsScreen screen, double mouseX, double mouseY) {
        if (screen.draggingFloat()) return List.of();
        var menu = screen.getMenu();
        if (screen.showingInstruments() && menu.machine() == PortStencil.TANK) {
            var roof = menu.roof();
            boolean tile = roof != null && InstrumentArea.APRON.hit(mouseX, mouseY);
            if (tile || InstrumentArea.COURSES.hit(mouseX, mouseY) && mouseX < 55 + 8 * menu.courses()) {
                int volume = menu.waterMb() + menu.overheadMb();
                var plan = roof == null ? new CanopyTrial.Settings(CanopyTrial.DEFAULT_LOW, CanopyTrial.DEFAULT_HIGH,
                        0, CanopyTrial.Settings.seed(menu.courses(), volume), false) : roof.plan().withWater(volume);
                var area = tile ? InstrumentArea.APRON.area(0,0) : new Rect2i(55, 23, 8 * menu.courses(), 16);
                return List.of(new Catchment(plan, roof != null, area));
            }
        }
        if (screen.showingInstruments() && menu.machine() == PortStencil.TANK && menu.jacketMistMask() != 0) {
            var seat = Evaporator.at(menu, mouseX, mouseY);
            if (seat.isPresent()) return List.of(seat.get());
        }
        if (screen.showingInstruments() && menu.machine() == PortStencil.TANK && menu.regenerators() > 0
                && InstrumentArea.RECUPERATOR.hit(mouseX, mouseY))
            return List.of(new Recovery(menu.hotPlates(), menu.freePlates(), Integer.bitCount(menu.jacketVentMask() & 63)));
        if (screen.showingInstruments() && menu.machine() == PortStencil.TANK
                && menu.jacketDiagram() >= 0 && InstrumentArea.JACKET.hit(mouseX,mouseY))
            return List.of(new Jacket(menu.waterMb(), menu.jacketDiagram(), menu.jacketHeatJ(),
                    menu.jacketFinDiagram(), menu.jacketDucts()));
        if (mouseX < X || mouseY < Y || mouseX >= X + WIDTH || mouseY >= Y + HEIGHT) return List.of();
        ItemStack actual = screen.getMenu().displayItem();
        if (actual.is(ContentRegistry.IMPULSE_TURBINE_ITEM.get()) || actual.is(ContentRegistry.STEAM_DRUM_ITEM.get())
                || actual.is(ContentRegistry.EXHAUST_TURBINE_ITEM.get()))
            return List.of(new Sheet(Machine.STEAM_POWER, menu));
        if (menu.machine() == PortStencil.TWIN)
            return List.of(new Splitter(menu.programCode() != 0));
        if (menu.assemblyState() != AssemblyProgram.State.MISSING)
            return List.of(new Sheet(Machine.KITTING, menu));
        if (menu.machine() == PortStencil.LOCATOR || menu.machine() == PortStencil.PICKER || menu.machine() == PortStencil.JIG)
            return List.of(new Sheet(Machine.WAREHOUSING, menu));
        if (actual.is(ContentRegistry.LAVA_LADLE_ITEM.get()))
            return List.of(new Sheet(Machine.THERMAL, menu));
        if (actual.is(ContentRegistry.SWAGE_MILL_ITEM.get()))
            return List.of(new MillSnapshot(menu.recipe(), menu.accelerated(), menu.faultPort()));
        if (menu.machine() == PortStencil.PAN)
            return List.of(new PanSnapshot(menu.programCode()));
        if (menu.machine() == PortStencil.HOIST)
            return List.of(new HoistSnapshot(menu.programCode()));
        if (menu.machine() == PortStencil.MAGNET)
            return List.of(new MagnetSnapshot(menu.waterMb(), menu.faultPort()));
        if (menu.machine() == PortStencil.CASTER)
            return List.of(new CastingSnapshot(menu.programCode()));
        if (menu.machine() == PortStencil.LATHE)
            return List.of(new LatheSnapshot(menu.programCode()));
        if (menu.machine() == PortStencil.SAWMILL)
            return List.of(new TimberSnapshot(menu.recipe()));
        if (menu.machine() == PortStencil.WIRE)
            return List.of(new WireSnapshot(menu.programCode(), menu.accelerated()));
        if (menu.machine() == PortStencil.KILN)
            return List.of(new KilnSnapshot(menu.kilnSockets(), menu.kilnRecoveryOnly()
                    || io.github.tki_sor.veilmatics.simulation.KilnCycle.recovered(menu.programCode())));
        if (menu.machine() == PortStencil.VOLUME_HEARTH)
            return List.of((Heading)(factory, gui) -> MachineBook.open(Machine.BLAST.recipeId("volume_iron")));
        if (menu.machine() == PortStencil.BLAST)
            return List.of(new BlastSnapshot(menu.programCode(), menu.blastJackets()));
        if (actual.is(ContentRegistry.SALVAGE_BENCH_ITEM.get()))
            return List.of(new SalvageSnapshot(menu.recipe(), menu.faultPort()));
        if (actual.is(ContentRegistry.ORE_CRUSHER_ITEM.get()) || actual.is(ContentRegistry.CRUSHER_ROLL_ITEM.get()))
            return List.of(new CrusherSnapshot(menu.recipe(), menu.faultPort()));
        if (actual.is(ContentRegistry.RIFFLE_TABLE_ITEM.get()))
            return List.of(new SluiceSnapshot(menu.recipe(), menu.programCode(), menu.waterMb(), menu.faultPort()));
        if (actual.is(ContentRegistry.SPILL_WEIR_ITEM.get())) return List.of(new Weir(menu.weirMark()));
        if (actual.is(ContentRegistry.HEAD_RUNNER_ITEM.get()))
            return List.of(new Runner(menu.runnerSourceMb(), menu.runnerReserveMb(), menu.runnerDelta16()));
        if (actual.is(ContentRegistry.SURGE_TANK_ITEM.get()))
            return List.of(new Reservoir(screen.getMenu().floorBuckets()));
        if (!actual.isEmpty()) {
            for (var machine : Machine.values()) {
                if (actual.is(machine.blockItem().asItem())) return List.of(new Sheet(machine, screen.getMenu()));
            }
        }
        return List.of();
    }

    private interface Heading extends IGuiClickableArea {
        @Override default Rect2i getArea() { return new Rect2i(X, Y, WIDTH, HEIGHT); }
        @Override default void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("desk.read"));
        }

    }

    /// On a multi-seat reservoir each vertical glyph points to exactly
    /// one seat. Keep the heat scale, fins and bare vents on the air page.
    private record Evaporator(Rect2i area, MistTrial.Setup sample) implements IGuiClickableArea {
        static Optional<Evaporator> at(MachinePortsMenu menu, double x, double y) {
            int index = ((int)x - 107) / 11;
            int left = 107 + 11 * index;
            if (index < 2 || index >= 6 || x < left || x >= left+9 || y < 132 || y >= 144)
                return Optional.empty();
            int bit = 1 << index;
            if ((menu.jacketMistMask() & bit) == 0) return Optional.empty();
            int vents = Integer.bitCount(menu.jacketVentMask());
            int dry = menu.jacketDucts() + vents * CondensingJacket.FACE_W / CondensingJacket.DUCT_W;
            var sample = new MistTrial.Setup(menu.waterMb() + menu.overheadMb(),
                    menu.floorBuckets() * ProcessWater.BUCKET_MB, menu.jacketHeatJ(), dry,
                    (menu.jacketClosedMask() & bit) != 0, (menu.jacketFlushMask() & bit) != 0);
            return Optional.of(new Evaporator(new Rect2i(left,132,9,12), sample));
        }

        @Override public Rect2i getArea() { return area; }
        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("mist.read",EngineeringUnits.volume(sample.waterMb()),
                    EngineeringUnits.energy(sample.residualJ())));
            tip.add(MachineRecipe.text("mist.local"));
        }
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.STEAM_POWER.recipeId("wet_tower"), page -> {
                if (page instanceof MistPlate bench) bench.seed(sample);
            });
        }
    }

    /// Inspection copies a point in time, never a live menu or writable tank.
    private record Jacket(int water, int vents, int heat, int fitted, int ducts) implements IGuiClickableArea {
        @Override public Rect2i getArea() { return InstrumentArea.JACKET.area(0,0); }

        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("desk.cooling", EngineeringUnits.volume(water),
                    EngineeringUnits.energy(heat), Integer.bitCount(vents)));
            if (fitted != 0) tip.add(MachineRecipe.text("cooling.flux", Integer.bitCount(fitted), ducts,
                    EngineeringUnits.power(ducts * io.github.tki_sor.veilmatics.simulation.CondensingJacket.DUCT_W)));
        }

        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.STEAM_POWER.recipeId("surge_cooling"), page -> {
                if (page instanceof CoolingPlate tank) tank.selectJacket(water, vents, heat, fitted, ducts);
            });
        }
    }

    /// This is a one-bank lesson, not an inventory snapshot. Copy only the air
    /// setting (the other two faces of this demonstration have fixed equipment).
    private record Recovery(int hot, int free, int open) implements IGuiClickableArea {
        @Override public Rect2i getArea() { return InstrumentArea.RECUPERATOR.area(0,0); }
        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("recover.real", hot, free));
            tip.add(MachineRecipe.text("recover.try"));
        }
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.STEAM_POWER.recipeId("heat_bank"), page -> {
                if (page instanceof RecoveryPlate bank) bank.showCooling(open);
            });
        }
    }

    private record Catchment(CanopyTrial.Settings plan, boolean surveyed, Rect2i area) implements IGuiClickableArea {
        @Override public Rect2i getArea() { return area; }
        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text("rain.real", plan.courses(), EngineeringUnits.volume(plan.initial())));
            tip.add(MachineRecipe.text(surveyed ? "rain.survey" : "rain.try"));
        }
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.PUMPING.recipeId("rain_catchment"), page -> {
                if (page instanceof CanopyPlate roof) roof.startTower(plan);
            });
        }
    }

    private record PanSnapshot(int sample) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            boolean copper = (sample & 3) == CrystalPanBlock.COPPER;
            MachineBook.open(Machine.MINING.recipeId(copper ? "pan_copper" : "pan_iron"), page -> {});
        }
    }

    private record HoistSnapshot(int sample) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            boolean copper = HydroHoistBlock.source(sample) == HydroHoistBlock.COPPER;
            MachineBook.open(Machine.MINING.recipeId(copper ? "hoist_copper" : "hoist_iron"), page -> {
                if (page instanceof HoistPlate rig) rig.inspect(sample);
            });
        }
    }

    private record MagnetSnapshot(int water, MachinePorts.Role fault) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.MINING.recipeId("magnet"), page -> {
                if (page instanceof MagnetPlate drum) drum.inspect(water, fault);
            });
        }
    }

    private record CastingSnapshot(int setting) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            int metal = setting & 3;
            if (metal == 0 && (setting & 0x4000) != 0) metal = 3;
            MachineBook.open(Machine.CASTING.recipeId(CastingPlate.page(metal)), page -> {
                if (page instanceof CastingPlate caster)
                    caster.inspect(Math.clamp(setting >>> 11 & 7, 1, 4), setting >>> 6 & 7);
            });
        }
    }

    private record LatheSnapshot(int setting) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.GEARWORK.recipeId("steel"), page -> {
                if (page instanceof LathePlate lathe)
                    lathe.inspect(io.github.tki_sor.veilmatics.server.GearLatheBlock.seats(setting));
            });
        }
    }

    private record TimberSnapshot(int code) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            var wood = io.github.tki_sor.veilmatics.server.TimberMillBlock.wood(code);
            var n = io.github.tki_sor.veilmatics.server.TimberMillBlock.screens(code);
            MachineBook.open(Machine.RESAW.recipeId(TimberPlate.key(wood)), page -> {
                if (page instanceof TimberPlate mill) mill.inspect(n);
            });
        }
    }

    private record WireSnapshot(int sample, boolean water) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            int n = Integer.bitCount(io.github.tki_sor.veilmatics.simulation.WireRun.heads(sample));
            String id = n > 0 ? "coil" : io.github.tki_sor.veilmatics.simulation.WireRun.strip(sample) ? "strip" : "ingot";
            MachineBook.open(Machine.WIREWORK.recipeId(id), page -> {
                if (page instanceof WirePlate mill) mill.inspect(n, water);
            });
        }
    }

    private record KilnSnapshot(int sockets, boolean reclaimed) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.CARBONIZATION.recipeId(reclaimed ? "heat" : "fuel"), page -> {
                if (page instanceof KilnPlate kiln) kiln.inspect(1 + Integer.bitCount(sockets));
            });
        }
    }

    private record BlastSnapshot(int sample, int jackets) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.BLAST.recipeId(BlastPlate.page(sample)), page -> {
                if (page instanceof BlastPlate furnace) furnace.inspect(sample, jackets);
            });
        }
    }

    private record SalvageSnapshot(int recipe, MachinePorts.Role fault) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            var job = io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job.read(recipe);
            if (job == null) job = io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job.ROLL_STAND;
            MachineBook.open(Machine.SALVAGE.recipeId(job.page()), page -> {
                if (page instanceof SalvagePlate salvage) salvage.inspect(fault);
            });
        }
    }

    private record CrusherSnapshot(int sample, MachinePorts.Role fault) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            var feed = Feed.read(sample);
            MachineBook.open(Machine.MINING.recipeId((feed == null ? Feed.IRON : feed).page()), page -> {
                if (page instanceof CrusherPlate crusher) crusher.inspect(fault);
            });
        }
    }

    /// The bench takes a read-only snapshot. A dry, uncommissioned machine
    /// goes to a sample page, without implying that it contains iron.
    private record SluiceSnapshot(int ore, int route, int water, MachinePorts.Role fault) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            if (RiffleBlock.sluices(ore) == 2) {
                MachineBook.open(Machine.MINING.recipeId((ore & 3) == RiffleBlock.COPPER ? "sluice_copper" : "sluice_iron"));
                return;
            }
            var sheet = (ore & RiffleBlock.CRUSHED) != 0 ? "riffle_crushed_" : "riffle_";
            sheet += (ore & 3) == RiffleBlock.COPPER ? "copper" : "iron";
            MachineBook.open(Machine.MINING.recipeId(sheet), page -> {
                if (page instanceof RifflePlate table) table.inspect(route, water, fault);
            });
        }
    }

    private record Weir(int mark) implements Heading {
        @Override public void getTooltip(ITooltipBuilder tip) { tip.add(MachineRecipe.text("weir.live")); }
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.PUMPING.recipeId("spill_weir"), page -> {
                if (page instanceof WeirPlate model && mark >= 0) model.start(mark);
            });
        }
    }

    private record Runner(int source, int floor, int delta) implements Heading {
        @Override public void getTooltip(ITooltipBuilder tip) {
            tip.add(MachineRecipe.text(source >= 0 ? "runner.live" : "desk.read"));
        }
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.PUMPING.recipeId("head_runner"), page -> {
                if (page instanceof RunnerPlate model && source >= 0) model.start(source, floor, delta);
            });
        }
    }

    private record MillSnapshot(int pockets, boolean copper, MachinePorts.Role fault) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            boolean copperPage = fault == MachinePorts.Role.BYPRODUCT
                    || fault != MachinePorts.Role.PRODUCT && (pockets >= 10 && pockets % 10 == 0 || copper);
            MachineBook.open(Machine.MINING.recipeId(copperPage ? "swage_copper" : "swage_iron"), page -> {
                if (page instanceof SwagePlate mill) mill.inspect(pockets, copper, fault);
            });
        }
    }

    private record Splitter(boolean coupled) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.WAREHOUSING.recipeId("outfeed"), page -> {
                if (page instanceof OutfeedPlate splitter) splitter.seed(coupled);
            });
        }
    }

    private record Reservoir(int floor) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            MachineBook.open(Machine.PUMPING.recipeId("surge_buffer"), page -> {
                if (page instanceof SurgePlate tank) tank.selectReserve(floor);
            });
        }
    }

    /// The machine knows what it is doing, not how it acquired stored light.
    /// Preserve both steel paths until it actually attempts a cell exchange.
    static List<String> infusionVariants(int recipe) {
        return switch (recipe) {
            case MoonInfuserBlock.FILL_CELL -> List.of("moonlight_cell");
            case MoonInfuserBlock.DRAW_CELL -> List.of("cell_steel");
            case MoonInfuserBlock.MAKE_STEEL -> List.of("moonlight_steel", "cell_steel");
            default -> List.of();
        };
    }

    private record Sheet(Machine machine, MachinePortsMenu menu) implements Heading {
        @Override public void onClick(IFocusFactory ignored, IRecipesGui gui) {
            if (machine == Machine.WAREHOUSING) {
                String page = switch (menu.machine()) {
                    case LOCATOR -> "paired_die";
                    case PICKER -> "swing_picker";
                    case JIG -> "die_table";
                    case null, default -> null;
                };
                if (page != null && MachineBook.open(machine.recipeId(page), plate -> {
                    if (plate instanceof PickerPlate arm) arm.route(menu.pickerTandem(), menu.pickerFolded());
                })) return;
            } else if (machine == Machine.ASSEMBLY || machine == Machine.ELECTROLYSIS) {
                var workshop = machine == Machine.ASSEMBLY
                        ? ContentRegistry.ARCANE_ASSEMBLER.get() : ContentRegistry.ELECTROLYSIS_CELL.get();
                var family = workshop.recipeFamily(menu.recipe());
                if (family != null && MachineBook.program(machine, family, menu.accelerated())) return;
            } else if (machine == Machine.INFUSION) {
                int recipe = menu.recipe();
                boolean fast = menu.accelerated() && recipe != MoonInfuserBlock.FILL_CELL;
                if (MachineBook.program(machine, infusionVariants(recipe), fast)) return;
            } else if (machine == Machine.PRESS) {
                int program = menu.programCode();
                // The die only identifies the next billet, not a guessed input
                // for an unfinished stroke. Unknown inputs open the whole book.
                String billet = switch ((program >>> 5) & 7) {
                    case 1 -> "iron_ingot";
                    case 2 -> "hot_iron_ingot";
                    case 3 -> "hot_raw_iron";
                    case 4 -> "cold_nuggets";
                    default -> null;
                };
                if (billet != null && MachineBook.open(machine.recipeId(billet),
                        page -> page.selectUpgrade((program & 16) != 0))) return;
            } else if (machine == Machine.REFLUX) {
                int stages = Math.max(1, menu.programCode() & 15);
                if (MachineBook.open(machine.recipeId(RefluxPlate.name(stages)))) return;
            } else if (machine == Machine.CRYSTALLIZING) {
                int beds = io.github.tki_sor.veilmatics.server.CrystalBedBlock.count(menu.programCode());
                boolean sealed = (menu.programCode() & 3) != 0;
                String process = beds > 0 ? (sealed ? "nursery_reflux" : "nursery") : (sealed ? "reflux" : "open");
                if (MachineBook.open(machine.recipeId(process), page -> {
                    if (page instanceof CrystallizationPlate plate) plate.select(beds);
                })) return;
            } else if (machine == Machine.CONDENSING) {
                int inside = menu.programCode() & (RockCondenserBlock.WATER_INSIDE | RockCondenserBlock.LAVA_INSIDE);
                if (MachineBook.open(machine.recipeId("cobblestone"), page -> page.selectSupplies(inside))) return;
            } else if (machine == Machine.THERMAL) {
                if (menu.machine() == PortStencil.LADLE) {
                    if (MachineBook.open(machine.recipeId("ladle"))) return;
                } else {
                    int cold = menu.waterMb(), hot = menu.lavaMb(), charge = menu.storedJ(), demand = menu.watts();
                    if (MachineBook.open(machine.recipeId("junction"), page -> {
                        if (page instanceof ThermalPlate rig) rig.seed(cold, hot, charge, demand);
                    })) return;
                }
            } else if (machine == Machine.POWER_GRID) {
                int code = menu.programCode();
                long mirrors = menu.mirrorSites();
                if (MachineBook.open(machine.recipeId("field"), page -> {
                    if (page instanceof SolarPlate sun) sun.seed(code, mirrors);
                })) return;
            } else if (machine == Machine.STEAM_POWER && menu.machine()==PortStencil.THROTTLE) {
                if (MachineBook.open(machine.recipeId("expansion"))) return;
            } else if (machine == Machine.STEAM_POWER && menu.machine()==PortStencil.EXHAUST) {
                int code = menu.programCode();
                int heads = (code >>> 4) & 31, air = code >>> 9;
                var stage = io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock.Stage.read(code);
                if ((heads != 2 || air > 2) && MachineBook.open(machine.recipeId("bank"), page -> {
                    if (page instanceof TurbinePlate train) train.seed(heads, air);
                })) return;
                if (MachineBook.open(machine.recipeId("exhaust"), page ->
                        page.selectUpgrade(stage.vents() == 1))) return;
            } else if (machine == Machine.STEAM_POWER && menu.machine()==PortStencil.DRUM) {
                int initial=menu.programCode();
                boolean locked=menu.paused();
                if (MachineBook.open(machine.recipeId("header"),page -> {
                    if (page instanceof DrumPlate drum) drum.snapshot(initial,locked);
                })) return;
            } else if (machine == Machine.STEAM_POWER && menu.mode() == ProcessBuffer.RUNNING) {
                boolean condense = menu.recipe() == 1;
                if (MachineBook.open(machine.recipeId("boil_bucket"), page -> page.selectUpgrade(condense))) return;
            } else if (machine == Machine.ALLOYING && menu.pipedQuench()
                    && MachineBook.open(machine.recipeId("water_quench"))) return;
            gui.showTypes(List.of(machine.type));
        }
    }
}
