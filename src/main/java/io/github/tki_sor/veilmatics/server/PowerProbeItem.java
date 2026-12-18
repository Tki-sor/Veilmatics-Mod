package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Reading;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// 读线路或本地工位。兼有两种读数的设备，潜行时只看工位。
public final class PowerProbeItem extends Item {
    private static final String STATUS = "status.veilmatics.power_probe.";
    private static final String CRAFTER = STATUS + "crafter.";
    private static final String FURNACE = STATUS + "furnace.";

    interface LocalReadout {
        Component readStatus(ServerLevel level, BlockPos pos, BlockState state);
    }

    public PowerProbeItem(Properties properties) {
        super(properties);
    }

    /// Change a casing in the player's own pack, never in a container, a
    /// crafting result or an equipped slot. Named and data-bearing items
    /// are deliberately not substitutes for blank building stock.
    @Override
    public boolean overrideStackedOnOther(ItemStack probe, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !probe.is(this)) return false;
        var replacement = fittingFor(player, slot);
        if (replacement == null) return false;
        slot.setByPlayer(replacement, slot.getItem());
        return true;
    }

    /// Shared by the server action and the cursor preview. The hovered slot
    /// can disappear on a screen change and a custom inventory may refuse it.
    public static @Nullable ItemStack fittingFor(Player player, @Nullable Slot slot) {
        if (slot == null || player.isSpectator()
                || player.containerMenu != player.inventoryMenu || slot.container != player.getInventory()
                || !slot.isActive() || slot.getContainerSlot() < 0 || slot.getContainerSlot() >= Inventory.INVENTORY_SIZE
                || !slot.mayPickup(player)) return null;
        var source = slot.getItem();
        var next = alternateCasing(source);
        if (next == null) return null;
        var replacement = new ItemStack(next, source.getCount());
        if (!slot.mayPlace(replacement) || replacement.getCount() > slot.getMaxStackSize(replacement)) return null;
        return replacement;
    }

    /// The order is also the palette on the shop floor drawing. Keep both
    /// directions adjacent so a Uses or Recipes query opens the exact pair.
    private static final class Patterns {
        static final java.util.List<Item> PARTS = java.util.List.of(
                Items.BARREL, ContentRegistry.WORKS_CRATE_ITEM.get(),
                ContentRegistry.ROCK_CONDENSER_ITEM.get(), ContentRegistry.THERMOPILE_ITEM.get(),
                ContentRegistry.METERED_FEEDER_ITEM.get(), ContentRegistry.LAVA_LADLE_ITEM.get(),
                ContentRegistry.POWERED_MINE_ITEM.get(), ContentRegistry.RIFFLE_TABLE_ITEM.get(),
                ContentRegistry.RIVER_PUMP_ITEM.get(), ContentRegistry.RELAY_PUMP_ITEM.get(),
                Items.IRON_TRAPDOOR, ContentRegistry.FIN_BANK_ITEM.get(),
                Items.PISTON, ContentRegistry.SHUTTLE_VALVE_ITEM.get(),
                Items.REPEATER, ContentRegistry.FLOAT_SWITCH_ITEM.get(),
                Items.COMPARATOR, ContentRegistry.DOSE_METER_ITEM.get(),
                Items.STONECUTTER, ContentRegistry.SWAGE_MILL_ITEM.get(),
                Items.CRAFTING_TABLE, ContentRegistry.PICKING_BENCH_ITEM.get(),
                ContentRegistry.MECHANICAL_PRESS_ITEM.get(), ContentRegistry.BANDER_ITEM.get(),
                ContentRegistry.SPLITTER_ITEM.get(), ContentRegistry.PAIRING_DRUM_ITEM.get(),
                ContentRegistry.STOCK_SENSOR_ITEM.get(), ContentRegistry.STOCK_GATE_ITEM.get(),
                ContentRegistry.MECHANICAL_LIFT_ITEM.get(), ContentRegistry.LANDING_HEAD_ITEM.get(),
                ContentRegistry.WORK_LAMP_ITEM.get(), ContentRegistry.INSET_LAMP_ITEM.get(),
                ContentRegistry.SERVICE_DECK_ITEM.get(), ContentRegistry.CRANE_RAIL_ITEM.get(),
                ContentRegistry.GUARD_RAIL_ITEM.get(), ContentRegistry.PIPE_STAND_ITEM.get());
        static final java.util.Map<Item, Item> TARGETS = index();

        private static java.util.Map<Item, Item> index() {
            var map = new java.util.IdentityHashMap<Item, Item>();
            for (int i = 0; i < PARTS.size(); i++) {
                var source = PARTS.get(i);
                if (map.put(source, PARTS.get(i ^ 1)) != null)
                    throw new IllegalStateException("Ambiguous retooling pattern: " + source);
            }
            return java.util.Collections.unmodifiableMap(map);
        }
    }

    public static java.util.List<Item> casingParts() { return Patterns.PARTS; }

    public static @Nullable Item alternateCasing(ItemStack source) {
        return source.isEmpty() || !source.isComponentsPatchEmpty() ? null : Patterns.TARGETS.get(source.getItem());
    }

    /// 先于闸刀和机台的普通交互处理，避免测量本身改变线路。
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return useOn(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || player.isSpectator()) return InteractionResult.PASS;
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return InteractionResult.FAIL;
        var target = PowerCableBlock.loaded(level, pos);
        if (target == null) return InteractionResult.FAIL;
        boolean circuit = PowerCableBlock.isProbeTarget(target);
        var local = target.getBlock() instanceof LocalReadout reader ? reader : null;
        boolean secondary = context.isSecondaryUseActive();
        if (secondary && WorksCrateBlock.accepts(target))
            return WorksCrateBlock.refit(context, target, player);
        if (secondary && target.getBlock() instanceof CraneStopBlock card)
            return card.reverse(level, pos, player, target);
        if (secondary && target.getBlock() instanceof FluidPipeBlock pipe)
            return pipe.useItemOn(context.getItemInHand(), target, level, pos, player, context.getHand(),
                    new net.minecraft.world.phys.BlockHitResult(context.getClickLocation(),
                            context.getClickedFace(), pos, context.isInside()));
        boolean windSite = secondary && context.getClickedFace() == Direction.UP
                && (target.getBlock() instanceof WindMastBlock
                || target.is(ContentRegistry.SHAFT.get()) && target.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y);
        boolean wheel = secondary && target.is(ContentRegistry.WATER_WHEEL.get());
        boolean crafter = secondary && target.is(Blocks.CRAFTER);
        boolean furnace = secondary && (target.is(Blocks.FURNACE) || target.is(Blocks.BLAST_FURNACE));
        if (!furnace && !crafter && !windSite && !wheel && !circuit && local == null) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (player.level() != server || !player.isWithinBlockInteractionRange(pos, 0.0)
                    || !server.mayInteract(player, pos)) return InteractionResult.FAIL;
            if (!MechanicalPressBlock.active(server, pos)) {
                player.sendOverlayMessage(Component.translatable(STATUS + "unloaded"));
            } else if (furnace) {
                player.sendOverlayMessage(furnaceStatus(server, pos, target, player));
            } else if (crafter) {
                player.sendOverlayMessage(crafterStatus(server, pos, target, player));
            } else if (windSite) {
                player.sendOverlayMessage(RidgeTurbineBlock.siteHint(server, context));
            } else if (wheel) {
                var key = switch (MechanicalPressBlock.inspectWheel(server, pos, target)) {
                    case RUNNING -> STATUS + "wheel_flow";
                    case MISALIGNED -> STATUS + "wheel_axis";
                    case NO_WATER -> STATUS + "wheel_dry";
                    default -> "status.veilmatics.press.unloaded";
                };
                player.sendOverlayMessage(Component.translatable(key));
            } else if (secondary && local instanceof DemandWatchBlock dial && player instanceof ServerPlayer operator
                    && MachinePorts.permitted(operator, server, pos) && level.isAreaLoaded(pos, 2)
                    && TransportBlockEntity.present(server, pos) instanceof DemandDial instrument) {
                instrument.nextCable(server);
                player.sendOverlayMessage(dial.readStatus(server, pos, target));
            } else if (secondary && local instanceof WorkLampBlock lamp && player.mayBuild()) {
                player.sendOverlayMessage(lamp.reverse(server, pos, target));
            } else if (secondary && local instanceof TransportBlock) {
                var endpoint = TransportBlockEntity.present(server, pos);
                player.sendOverlayMessage(endpoint instanceof TransportBlockEntity node
                        && node.getType() == ContentRegistry.TRANSPORT.get() && node.getBlockState() == target
                        ? node.observeDeliveries(server) : Component.translatable(STATUS + "unloaded"));
            } else if (secondary && local instanceof VoxelPlantBlock && player instanceof ServerPlayer operator
                    && MachinePorts.permitted(operator,server,pos)) {
                operator.sendOverlayMessage(VoxelPlantProbe.inspect(server,pos,target,context.getClickedFace()));
            } else if (local != null && (!circuit || secondary
                    || local instanceof PowerPlant || local instanceof WireBridgeBlock || local instanceof SpanMastBlock
                    || local instanceof GravityWinchBlock || local instanceof PressLiftFitting.Head)) {
                player.sendOverlayMessage(local instanceof AmethystCollectorBlock collector
                        ? collector.readStatus(server, pos, target, player) : local.readStatus(server, pos, target));
            } else if (!secondary && cellDriven(server, pos, target, player)) {
                player.sendOverlayMessage(Component.translatable(STATUS + "cell_assembly"));
            } else {
                boolean locate = secondary && target.getBlock() instanceof PowerCableBlock;
                var reading = PowerCableBlock.inspect(server, pos);
                Component line = message(reading, locate ? pos : null);
                if (reading != null && target.getBlock() instanceof PowerAccumulatorBlock)
                    line = PowerAccumulatorBlock.inletStatus(server, pos, target, line);
                if (!locate) {
                    if (target.getBlock() instanceof PowerCableBlock && player instanceof ServerPlayer operator)
                        SupplyAudit.report(operator, server, pos, target);
                    var electrical = PowerCircuit.instrument(server,pos,target);
                    int delivered = electrical.paid(), demand = electrical.demand();
                    if (demand > delivered && local != null && !(local instanceof PowerAccumulatorBlock)
                            && !(local instanceof SteamGeneratorBlock) && !(local instanceof MoonCellGeneratorBlock)
                            && !(local instanceof RidgeTurbineBlock) && !(local instanceof WindFootBlock))
                        line = Component.translatable(STATUS + "unmet", EngineeringUnits.power(delivered),
                                EngineeringUnits.power(demand), line);
                    else if (delivered > 0)
                        line = Component.translatable(STATUS + "meter", EngineeringUnits.power(delivered), line);
                }
                player.sendOverlayMessage(line);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /// Called after the placement tool has resolved the hit to one specific
    /// cable. Do not aggregate an adjacent fluid or another electrical lane.
    public static Component cableStatus(ServerLevel level, BlockPos pos, int id, boolean locate) {
        var line = message(PowerCableBlock.inspect(level, pos, id), locate ? pos : null);
        if (locate) return line;
        int paid = PowerCircuit.laneW(level, pos, id);
        int requested = PowerCircuit.requestedW(level, pos, id);
        if (requested > paid)
            return Component.translatable(STATUS + "unmet", EngineeringUnits.power(paid),
                    EngineeringUnits.power(requested), line);
        return Component.translatable(STATUS + "meter", EngineeringUnits.power(paid), line);
    }

    private static Component furnaceStatus(ServerLevel server, BlockPos pos, BlockState state, Player player) {
        if (!(TransportBlockEntity.present(server, pos) instanceof AbstractFurnaceBlockEntity furnace)
                || furnace.getLevel() != server || !pos.equals(furnace.getBlockPos())
                || furnace.getBlockState() != state || !TransportBlockEntity.furnacePort(furnace)
                || !furnace.canOpen(player)) return Component.translatable(FURNACE + "unreadable");
        var flame = Component.translatable(FURNACE + (state.getValue(AbstractFurnaceBlock.LIT) ? "lit" : "unlit"));
        var input = furnace.getItem(0);
        var output = furnace.getItem(2);
        var summary = Component.translatable(FURNACE + "summary", flame, slot(input), slot(furnace.getItem(1)), slot(output));
        boolean blast = state.is(Blocks.BLAST_FURNACE);
        if (input.isEmpty() || furnace.getClass() != (blast ? BlastFurnaceBlockEntity.class : FurnaceBlockEntity.class))
            return summary;
        var issue = furnaceIssue(server, furnace, blast, input, output);
        return issue == null ? summary : summary.append(" · ").append(issue);
    }

    /// 原版炉的展示模板就是整批产物。只读配方，不试烧，也不执行自定义配方的装配逻辑。
    private static @Nullable Component furnaceIssue(ServerLevel server, AbstractFurnaceBlockEntity furnace,
                                                     boolean blast, ItemStack input, ItemStack output) {
        var sample = new SingleRecipeInput(input.copy());
        var recipes = server.recipeAccess();
        var match = blast ? recipes.getRecipeFor(RecipeType.BLASTING, sample, server).orElse(null)
                : recipes.getRecipeFor(RecipeType.SMELTING, sample, server).orElse(null);
        if (match == null) return Component.translatable(FURNACE + "no_recipe");
        if (output.isEmpty()) return null;
        var recipe = match.value();
        if (recipe.getClass() != (blast ? BlastingRecipe.class : SmeltingRecipe.class)
                || recipe.input().isCustom()) return null;
        var displays = recipe.display();
        if (displays.size() != 1 || !(displays.getFirst().result() instanceof SlotDisplay.ItemStackSlotDisplay shown))
            return null;
        var result = shown.stack();
        var key = result.item().unwrapKey().orElse(null);
        if (key == null || !"minecraft".equals(key.identifier().getNamespace()) || !result.components().isEmpty())
            return null;
        var product = result.item().value().getDefaultInstance();
        if (product.isEmpty() || !product.getComponentsPatch().isEmpty()) return null;
        int limit = furnace.getMaxStackSize(product);
        if (result.count() > limit) return null;
        if (ItemStack.isSameItemSameComponents(output, product) && output.getCount() + result.count() <= limit)
            return null;
        return Component.translatable(FURNACE + "batch_full", product.getItemName(), result.count());
    }

    private static Component slot(ItemStack stack) {
        return stack.isEmpty() ? Component.translatable(FURNACE + "empty")
                : Component.translatable(FURNACE + "stack", stack.getItemName(), stack.getCount());
    }

    /// 顶桶的驱动器只决定四联采用匣驱。潜行检查工位时再看其余四个桶。
    private static boolean cellDriven(ServerLevel server, BlockPos pos, BlockState state, Player player) {
        if (!state.is(ContentRegistry.ARCANE_ASSEMBLER.get())
                || !ElectricWorkshopBlock.mayUseSideCells(state.getValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE)))
            return false;
        var top = pos.above();
        if (!player.isAlive() || !TransportBlockEntity.available(server, top)
                || !player.isWithinBlockInteractionRange(top, 0.0) || !server.mayInteract(player, top)
                || PowerCableBlock.loaded(server, pos) != state) return false;
        var port = server.getBlockState(top);
        return WorksCrateBlock.accepts(port)
                && MechanicalPressBlock.inventoryAtActivePort(server, top, port) instanceof BarrelBlockEntity barrel
                && barrel.getClass() == BarrelBlockEntity.class && barrel.getLevel() == server
                && top.equals(barrel.getBlockPos()) && barrel.canOpen(player)
                && MechanicalPressBlock.hasModule(barrel, ContentRegistry.MOON_DRIVE.get());
    }

    /// 副手样品只指定前桶要收的物品，不推断合成结果。
    private static Component crafterStatus(ServerLevel server, BlockPos pos, BlockState state, Player player) {
        ItemStack sample = player.getOffhandItem();
        boolean productSample = !sample.isEmpty() && sample.getComponentsPatch().isEmpty()
                && (sample.is(ContentRegistry.RESONANT_FLUX.get()) || sample.is(Items.IRON_INGOT)
                    || sample.is(Items.COPPER_INGOT));
        if (!(TransportBlockEntity.present(server, pos) instanceof CrafterBlockEntity table)
                || table.getType() != BlockEntityTypes.CRAFTER || table.getBlockState() != state
                || (productSample && (table.getClass() != CrafterBlockEntity.class || table.getLevel() != server
                        || !pos.equals(table.getBlockPos())))
                || table.getLootTable() != null || !table.canOpen(player))
            return Component.translatable(CRAFTER + "unreadable");
        int enabled = 0, filled = 0;
        for (int slot = 0; slot < table.getContainerSize(); slot++) {
            if (table.isSlotDisabled(slot)) continue;
            enabled++;
            if (!table.getItem(slot).isEmpty()) filled++;
        }
        var outlet = pos.relative(state.getValue(BlockStateProperties.ORIENTATION).front());
        return Component.translatable(CRAFTER + "summary", filled, enabled,
                frontBarrel(server, outlet, player, sample, productSample));
    }

    private static Component frontBarrel(ServerLevel server, BlockPos pos, Player player, ItemStack sample,
                                          boolean productSample) {
        if (!TransportBlockEntity.available(server, pos) || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !server.mayInteract(player, pos)) return Component.translatable(CRAFTER + "unknown");
        var state = server.getBlockState(pos);
        if (!WorksCrateBlock.accepts(state)) return Component.translatable(CRAFTER + "no_barrel");
        if (!(TransportBlockEntity.present(server, pos) instanceof BarrelBlockEntity barrel)
                || barrel.getType() != BlockEntityTypes.BARREL || barrel.getBlockState() != state
                || (productSample && (barrel.getClass() != BarrelBlockEntity.class || barrel.getLevel() != server
                        || !pos.equals(barrel.getBlockPos())))
                || barrel.getLootTable() != null || !barrel.canOpen(player))
            return Component.translatable(CRAFTER + "unknown");
        boolean measuring = productSample || TransportBlockEntity.oreSample(sample);
        int limit = measuring ? barrel.getMaxStackSize(sample) : 0;
        int empty = 0, room = 0;
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
            if (measuring && !barrel.canPlaceItem(slot, sample)) continue;
            ItemStack stored = barrel.getItem(slot);
            if (stored.isEmpty()) empty++;
            else if (measuring && ItemStack.isSameItemSameComponents(stored, sample))
                room += Math.max(0, limit - stored.getCount());
        }
        if (measuring) return Component.translatable(CRAFTER + "capacity", sample.getHoverName(), empty * limit + room);
        return Component.translatable(CRAFTER + "barrel", empty);
    }

    private static Component message(@Nullable Reading reading, @Nullable BlockPos cable) {
        if (reading == null) return Component.translatable(STATUS + "unloaded");
        var source = reading.source();
        if (source == null) {
            var hint = switch (reading.finding()) {
                case NO_FURNACE_CHIP -> Component.translatable(STATUS + "furnace_chip");
                case FURNACE_UNAVAILABLE -> Component.translatable("status.veilmatics.alloy_furnace.unavailable");
                case NO_RESONATOR_CHIP -> Component.translatable(STATUS + "resonator_chip");
                case OPEN_SWITCH -> Component.translatable(STATUS + "open_switch");
                case WINDING -> Component.translatable("status.veilmatics.electric_motor.winding");
                case STARTER_WAIT -> Component.translatable("status.veilmatics.electric_motor.starter");
                case STARTER_LOCKED -> Component.translatable("status.veilmatics.flywheel_starter.paused");
                case BURST_LIMIT -> Component.translatable(STATUS + "burst_limit");
                case SPAN_LOSS -> Component.translatable("status.veilmatics.electric_motor.span_loss");
                case SHARED_CELL_BOX -> Component.translatable(STATUS + "shared_cell_box");
                case STEAM_ONLY -> Component.translatable(STATUS + "steam_only");
                case REVERSED_INLET -> Component.translatable(STATUS + "reversed_inlet");
                case COOLING -> Component.translatable(STATUS + "cooling");
                case SOURCE_COOLING -> Component.translatable(STATUS + "source_cooling");
                case LENGTH_LIMIT -> Component.translatable(STATUS + "length_limit", PowerCableBlock.MAX_LENGTH);
                case NODE_LIMIT -> Component.translatable(STATUS + "node_limit", PowerCableBlock.MAX_CABLES);
                case NO_CONTACT -> Component.translatable(STATUS + "no_contact");
                default -> Component.translatable(STATUS + "unavailable");
            };
            return hint.withStyle(ChatFormatting.YELLOW);
        }
        var name = source.getBlock().getName();
        var sourcePos = reading.sourcePos();
        if (cable != null && sourcePos != null) {
            return name.copy().append(" · ").append(relative(cable, sourcePos)).withStyle(ChatFormatting.AQUA);
        }
        var line = reading.hops() == 0 ? Component.translatable(STATUS + "direct", name)
                : Component.translatable(STATUS + "ready", name, reading.hops());
        return line.withStyle(ChatFormatting.AQUA);
    }

    /// 相对点击的导线给出电源方位，不把坐标差当成实际走线。
    private static Component relative(BlockPos cable, BlockPos source) {
        int dx = source.getX() - cable.getX();
        int dy = source.getY() - cable.getY();
        int dz = source.getZ() - cable.getZ();
        var offset = Component.empty();
        if (dx != 0) offset.append(horizontal(dx > 0 ? "east" : "west", dx)).append(" · ");
        if (dz != 0) offset.append(horizontal(dz > 0 ? "south" : "north", dz)).append(" · ");
        offset.append(dy == 0 ? Component.translatable(STATUS + "level")
                : Component.translatable(STATUS + (dy > 0 ? "above" : "below"), Math.abs(dy)));
        return Component.translatable(STATUS + "relative", offset);
    }

    private static Component horizontal(String direction, int delta) {
        return Component.translatable(STATUS + "offset", Component.translatable("hud.veilmatics." + direction), Math.abs(delta));
    }
}
