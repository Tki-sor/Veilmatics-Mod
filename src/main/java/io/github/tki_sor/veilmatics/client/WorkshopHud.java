package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.MeteredFeederBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.CallBoardBlock;
import io.github.tki_sor.veilmatics.server.TapeSplicerBlock;
import io.github.tki_sor.veilmatics.server.IndicatorRodBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagBlock;
import io.github.tki_sor.veilmatics.server.WitnessRelayBlock;
import io.github.tki_sor.veilmatics.server.DeviationRelayBlock;
import io.github.tki_sor.veilmatics.server.RatioBalanceBlock;
import io.github.tki_sor.veilmatics.server.ShiftClockBlock;
import io.github.tki_sor.veilmatics.server.TapeDeckBlock;
import io.github.tki_sor.veilmatics.server.ChartRecorderBlock;
import io.github.tki_sor.veilmatics.server.GapWatchBlock;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeHudOverlayEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.client.event.RenderHudLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

@EventBusSubscriber(value = Dist.CLIENT, modid = Veilmatics.MOD_ID)
public final class WorkshopHud {
    private static final int MINT = WorkshopTrim.CYAN, TEXT = WorkshopTrim.PAPER;
    private static final int AMBER = WorkshopTrim.COPPER, LILAC = 0xFFD6B6FF;
    private static final int PANEL = WorkshopTrim.PANEL, DIM = WorkshopTrim.MUTED;

    private WorkshopHud() {}

    /// NeoForge only posts Chat for the unfocused overlay. Leave typing,
    /// scrollback, clicks and any positions supplied by another mod alone.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void passiveChat(CustomizeHudOverlayEvent.Chat event) {
        var mc = Minecraft.getInstance();
        var g = event.getGuiGraphics();
        if (event.getPosY() != g.guiHeight() - 40 || event.getPosX() != 0 ||
                mc.gui.screen() != null || mc.player == null || mc.player.isSpectator()) return;
        boolean route = visible() && CameraController.planning() && !ModulePlanner.active();
        if (!route && mc.player.isCreative() && mc.player.getVehicle() == null) return;
        var hud = mc.gui.hud;
        int width = net.minecraft.client.gui.components.ChatComponent.getWidth(mc.options.chatWidth().get());
        int lift = VitalsScale.chatLift(g.guiWidth(), width, route,
                Math.max(hud.leftHeight, hud.rightHeight), hud.getChat().getScale());
        if (lift > 0) event.setPosY(event.getPosY() - lift);
    }

    @SubscribeEvent
    public static void hideCrosshair(RenderHudLayerEvent.Pre event) {
        if (VanillaHudLayers.CROSSHAIR.equals(event.getName()) && CameraController.controlsActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void render(RenderHudEvent.Post event) {
        var g = event.getGuiGraphics();
        boolean workshop = visible();
        WorkshopNotices.begin(g, workshop);
        if (!workshop) return;
        var layout = current(g.guiWidth(),g.guiHeight());
        var hover = layout.pick(CameraController.cursorX(), CameraController.cursorY());
        g.nextStratum();
        beginFrame(layout);
        var mode = !layout.plan() ? "follow" : CameraController.wholeSite() ? "overview" : "planning";
        var title = hud(mode, CameraController.layer()).copy()
                .append("   ").append(hud(switch (Math.floorMod(Math.round(CameraController.yaw() / 45.0F), 8)) {
                    case 1 -> "southwest";
                    case 2 -> "west";
                    case 3 -> "northwest";
                    case 4 -> "north";
                    case 5 -> "northeast";
                    case 6 -> "east";
                    case 7 -> "southeast";
                    default -> "south";
                }));
        var rail = FactoryLabels.header(g.guiWidth());
        if (!rail.narrow() && rail.clearCaption(28, 7, Minecraft.getInstance().font.width(title)+14))
            chip(g,layout,28,7,title,MINT);
        for (var tool : VIEW) {
            var b = layout.view(tool);
            if (b == null) continue;
            plate(g,b,PANEL);
            button(g,b,hover);
        }
        if (ModuleHud.draw(g,layout)) return;
        SolarSetout.caption(g);
        var stats = stats(layout);
        int ceiling = stats == null ? layout.base() : stats.panel().y();
        int next = rail.first(layout.plan());
        int summaryY = rail.narrow() ? next : 31;
        if (rail.narrow() && layout.plan()) next += 19;
        Component locked = WorkshopTarget.name();
        var lockedPos = WorkshopTarget.blockPosition(Minecraft.getInstance());
        if (locked != null && !FactoryPorts.targets(lockedPos) && (!layout.plan() || next+18 < ceiling)) {
            selection(g,layout,next,label("selected",locked));
            next += 19;
        } else if (rail.narrow() && !layout.plan() && !FactoryPorts.active()) {
            chip(g,layout,4,next,title,MINT);
            next += 19;
        }
        // The instrument next to the machine is the sole status display.
        // Do not replace its reading with the terrain behind a floating key.
        boolean building = layout.plan() && Minecraft.getInstance().player.getMainHandItem().getItem() instanceof BlockItem;
        if (!WorkshopPlan.fittingHost() && (!FactoryPorts.active() || building)
                && !FactoryPorts.targets(WorkshopPicking.target())
                && (!layout.plan() || next+18 < ceiling)
                && (lockedPos == null || !lockedPos.equals(WorkshopPicking.target()))) {
            target(g,layout,next,ceiling, FactoryPorts.targets(lockedPos));
        }
        if (layout.plan()) {
            int y = layout.base();
            var mc = Minecraft.getInstance();
            var stack = mc.player.getMainHandItem();
            // A socket readout is a complete action, even with an empty hand.
            // Preserve real placement or fitting hints and the compact Y ruler.
            if (summaryY + 18 < ceiling) {
                Component summary = null;
                if (building) {
                    int pins = WorkshopPlan.anchorCount();
                    if (BeltTurnDraft.active()) summary = BeltTurnDraft.title();
                    else if (RollDraft.active()) summary = RollDraft.title();
                    else if (pins == 0 && io.github.tki_sor.veilmatics.server.RollPermit.holds(stack))
                        summary = label("roll_start", ClientEntry.ANCHOR.getTranslatedKeyMessage());
                    else if (CanopyDraft.active()) summary = CanopyDraft.title();
                    else if (pins == 0 && io.github.tki_sor.veilmatics.server.CanopyPermit.holds(stack))
                        summary = label("apron_start", ClientEntry.ANCHOR.getTranslatedKeyMessage());
                    else if (RunwayDraft.active()) summary = RunwayDraft.title();
                    else if (pins == 0 && io.github.tki_sor.veilmatics.server.RunwayPermit.rail(stack))
                        summary = label("beam_start", ClientEntry.ANCHOR.getTranslatedKeyMessage());
                    else if (pinning()) summary = label("pinning", pins);
                    else if (WorkshopPlan.belt()) {
                        if (WorkshopPlan.draggingBelt()) summary = label("belt_pull");
                        else if (WorkshopPlan.latched()) summary = label("belt_end", pins);
                        else if (pins == 0 && !mc.options.keyUse.isUnbound())
                            summary = label("belt_start", mc.options.keyUse.getTranslatedKeyMessage());
                        else summary = label("belt_pins", pins);
                    } else summary = label("spacing", WorkshopPlan.spacing(), pins);
                } else if (!stack.is(ContentRegistry.POWER_PROBE.get())) {
                    summary = itemHint(stack, FactoryPorts.active() ? null : label("choose"));
                }
                if (rail.narrow()) {
                    var level = Component.literal("Y" + CameraController.layer());
                    summary = summary == null ? level : level.append("  ·  ").append(summary);
                }
                int left = rail.narrow() ? 4 : 53;
                if (summary != null && rail.clearCaption(left, summaryY, mc.font.width(summary)+14))
                    chip(g,layout,left,summaryY,summary,TEXT);
            }
            for (int i=0; i<BUILDERS.length; i++) {
                var b = layout.build(i);
                if (i == 0 || i == 2 || i == 4)
                    plate(g, layout.panel(b.x(),y,i == 4 ? 72 : 48,24),PANEL);
                button(g,b,hover);
            }
            if (stats != null) {
                var panel = stats.panel();
                protect(panel);
                plate(g,panel,PANEL);
                text(g,stats.total(),panel.x()+5,panel.y()+4,panel.w()-10,TEXT);
                if (panel.h()>15) text(g,stats.detail(),panel.x()+5,panel.y()+16,panel.w()-10,AMBER);
            }
        }
        if (hover != null && hover.tool() != Tool.PANEL) tooltip(g,hover);
    }

    private static void plate(GuiGraphicsExtractor g, Button b, int color) {
        WorkshopTrim.plate(g, b, color, 0);
    }

    private static int headerRight(Layout layout, int y) {
        int right = FactoryLabels.header(layout.width()).limit(y, DemoQuest.left(layout.width()));
        return WorkshopNotices.limit(right, y);
    }

    private static void chip(GuiGraphicsExtractor g, Layout layout, int x, int y, Component c, int color) {
        int w = Math.min(headerRight(layout,y)-x, Minecraft.getInstance().font.width(c)+14);
        if (w < 22) return;
        var box = layout.panel(x,y,w,18);
        protect(box);
        plate(g,box,PANEL);
        g.fill(x+2,y+5,x+3,y+13,color);
        text(g,c,x+7,y+5,w-12,color);
    }

    private static @Nullable Component itemHint(ItemStack stack, @Nullable Component fallback) {
        if (stack.is(ContentRegistry.MOON_CELL.get())) return label("cell_empty");
        if (stack.is(ContentRegistry.CHARGED_MOON_CELL.get())) return label("cell_charged");
        boolean drive = stack.is(ContentRegistry.MOON_DRIVE.get());
        if (!drive && !stack.is(ContentRegistry.MOON_STEEL.get())) return fallback;
        var use = Minecraft.getInstance().options.keyUse.getTranslatedKeyMessage();
        return label(drive ? "drive" : "retrofit_press", use);
    }

    private static Component direction(BlockState state, boolean reachable) {
        var block = state.getBlock();
        boolean store = reachable && WorksCrateBlock.accepts(state);
        Component facing = null;
        if (reachable && (block == Blocks.CRAFTER || store || block == Blocks.HOPPER)) {
            var front = block == Blocks.HOPPER ? state.getValue(HopperBlock.FACING)
                    : store ? state.getValue(BlockStateProperties.FACING)
                    : state.getValue(BlockStateProperties.ORIENTATION).front();
            facing = switch (front) {
                case UP -> label("upward");
                case DOWN -> label("downward");
                default -> hud(front.getSerializedName());
            };
            if (block == Blocks.HOPPER) return hud("hopper_state", facing,
                    state.getValue(HopperBlock.ENABLED) ? CommonComponents.GUI_NO : CommonComponents.GUI_YES);
            return store ? facing : hud("crafter_output", facing);
        }
        if (block == ContentRegistry.CALL_BOARD.get()) return CallBoardBlock.glance(state);
        if (block == ContentRegistry.TAPE_SPLICER.get()) return TapeSplicerBlock.glance(state);
        if (block == ContentRegistry.WITNESS_RELAY.get()) return WitnessRelayBlock.glance(state);
        if (block == ContentRegistry.DEVIATION_RELAY.get()) return DeviationRelayBlock.glance(state);
        if (block == ContentRegistry.RATIO_BALANCE.get()) return RatioBalanceBlock.glance(state);
        if (block == ContentRegistry.SHIFT_CLOCK.get()) return ShiftClockBlock.glance(state);
        if (block == ContentRegistry.TAPE_DECK.get()) return TapeDeckBlock.glance(state);
        if (block == ContentRegistry.CHART_RECORDER.get()) return ChartRecorderBlock.glance(state);
        if (block == ContentRegistry.GAP_WATCH.get()) return GapWatchBlock.glance(state);
        if (block == ContentRegistry.CAM_DRUM.get()) {
            var front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return hud("cam_clock", hud(front.getSerializedName()));
        }
        if (block == ContentRegistry.INDICATOR_ROD.get()) return IndicatorRodBlock.glance(state);
        if (block == ContentRegistry.ROUTE_FLAG.get()) return RouteFlagBlock.glance(state);
        if (block == ContentRegistry.LINE_SEMAPHORE.get()) {
            var contact = state.getValue(LineSemaphoreBlock.FACING);
            var target = switch (contact) {
                case UP -> label("upward");
                case DOWN -> label("downward");
                default -> hud(contact.getSerializedName());
            };
            var flag = state.getValue(LineSemaphoreBlock.FLAG);
            return flag == LineSemaphoreBlock.Flag.DARK ? hud("stock_reads", target) : flag.label();
        }
        if (block == ContentRegistry.HEAT_BRIDGE.get()) {
            return hud("heat_receiver", hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName()));
        }
        if (block == ContentRegistry.SHAFT_ELBOW.get()) {
            var first = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return hud(first.getSerializedName()).copy().append(" · ").append(hud(first.getClockWise().getSerializedName()));
        }
        if (PlanPlacement.frontOutputMachine(state) || block == ContentRegistry.BELT.get()
                || block == ContentRegistry.LOT_GATE.get()
                || block == ContentRegistry.SPLITTER.get() || block == ContentRegistry.PAIRING_DRUM.get()) {
            facing = hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName());
            if (block == ContentRegistry.BELT.get() && state.getValue(TransportBlock.UPGRADED)) {
                return facing.copy().append(" ×2");
            }
            if (block == ContentRegistry.SPLITTER.get() && state.getValue(TransportBlock.UPGRADED)) {
                return facing.copy().append(" ").append(hud("splitter_dwell"));
            }
        } else if (block instanceof PalletFrameBlock) {
            facing = hud("stacker_guide", hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName()));
        } else if (block == ContentRegistry.PICKING_BENCH.get()) {
            facing = hud("bench_front", hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName()));
        } else if (block == ContentRegistry.BANDER.get()) {
            facing = hud("bander_out", hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName()));
        } else if (block == ContentRegistry.STOCK_GATE.get()) {
            facing = hud("gate_faces", hud(state.getValue(BlockStateProperties.FACING).getSerializedName()));
        } else if (PlanPlacement.readsStock(state)) {
            facing = hud("stock_reads", hud(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getSerializedName()));
        } else if (block == ContentRegistry.MECHANICAL_LIFT.get()) {
            facing = label("upward");
        } else if (block == ContentRegistry.CHUTE.get() || block == ContentRegistry.SLUICE.get()) {
            facing = label("downward");
        } else if (block == ContentRegistry.SHAFT.get() || block == ContentRegistry.SHAFT_CLUTCH.get()
                || block == ContentRegistry.WATER_WHEEL.get()) {
            facing = Component.literal(state.getValue(BlockStateProperties.AXIS).name());
        }
        return facing;
    }

    // One health point equals half a heart. Preserve fractional damage to one decimal.
    static String health(float value) {
        int tenths = Math.round(value * 10);
        if (value > 0 && tenths == 0) return "<0.1";
        return tenths % 10 == 0 ? Integer.toString(tenths / 10) : Float.toString(tenths / 10f);
    }

    private static void selection(GuiGraphicsExtractor g, Layout layout, int y, Component name) {
        var mc = Minecraft.getInstance();
        if (!(WorkshopTarget.entity(mc) instanceof LivingEntity mob) || mob.getMaxHealth() <= 0) {
            var state = WorkshopTarget.blockState(mc);
            var facing = WorkcellLabels.companion(mc, WorkshopTarget.blockPosition(mc), state, true);
            if (facing == null && state != null) facing = direction(state, false);
            chip(g,layout,4,y,facing == null ? name : name.copy().append("   ").append(facing),MINT);
            return;
        }
        float max = mob.getMaxHealth(), hp = Math.clamp(mob.getHealth(),0f,max);
        String value = health(hp)+"/"+health(max);
        int room = headerRight(layout,y)-4;
        int number = mc.font.width(value)+5;
        if (number+128 > room) number = 0;
        int title = Math.min(mc.font.width(name),room-52-number);
        var box = layout.panel(4,y,title+52+number,18);
        protect(box);
        plate(g,box,PANEL);
        g.fill(6,y+5,7,y+13,MINT);
        text(g,name,11,y+5,title,MINT);
        int x = title+17;
        int filled = VitalsScale.fill(32, hp, max);
        g.fill(x,y+7,x+32,y+11,WorkshopTrim.FACE);
        if (filled > 0) g.fill(x,y+7,x+filled,y+11,
                VitalsScale.warning(hp,max) ? WorkshopTrim.ALERT : MINT);
        if (number > 0) g.text(mc.font,value,x+37,y+5,TEXT,false);
    }

    /// A distant floor behind a running machine used to add an amber
    /// “Unavailable” directly under its status. Keep the second line for
    /// actionable targets and for coordinates used to lay out a new run.
    static boolean showTerrain(boolean planning, boolean inspecting, boolean reachable, boolean support) {
        return planning || !inspecting || reachable || support;
    }

    private static void target(GuiGraphicsExtractor g, Layout layout, int y, int ceiling, boolean inspecting) {
        var mc = Minecraft.getInstance();
        if (mc.crosshairPickEntity != null) {
            chip(g,layout,4,y,mc.crosshairPickEntity.getDisplayName(),TEXT);
            return;
        }
        var pos = WorkshopPicking.target();
        if (pos == null) return;
        boolean reachable = WorkshopPicking.reachable();
        boolean support = layout.plan() && reachable && mc.hitResult instanceof BlockHitResult hit
                && hit.getBlockPos().equals(pos.below());
        boolean needs = WorkshopPlan.preview().stream()
                .anyMatch(cell -> cell.status() == Status.SUPPORT_NEEDED && pos.equals(cell.pos()));
        if (!showTerrain(layout.plan(), inspecting, reachable, needs)) return;
        String status = needs ? "target_needs_support" : support ? "support" : reachable ? "reachable" : "blocked";
        var target = hud(status,pos.getX(),pos.getY(),pos.getZ());
        int color = needs ? LILAC : reachable ? MINT : AMBER;
        int x = 4;
        if (mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()))) {
            var state = mc.level.getBlockState(pos);
            var block = state.getBlock();
            if (!layout.plan() && reachable && !needs && block == ContentRegistry.METERED_FEEDER.get()
                    && WorkshopPicking.faceBlocked(mc.hitResult)
                    && MeteredFeederBlock.nuggetPreset(mc.player, mc.player.getMainHandItem())
                    && mc.player.isAlive() && !mc.player.isSpectator() && mc.player.mayBuild()
                    && mc.level.mayInteract(mc.player, pos)) {
                reachable = false;
                target = hud("blocked", pos.getX(), pos.getY(), pos.getZ());
                color = AMBER;
            }
            if (!layout.plan() && reachable && block == ContentRegistry.SPLITTER.get()
                    && mc.player.getMainHandItem().isEmpty() && !mc.player.getOffhandItem().isEmpty()
                    && mc.player.mayBuild() && mc.level.mayInteract(mc.player, pos)) {
                var use = mc.options.keyUse;
                var action = use.isDefault() ? label("right_short") : use.getTranslatedKeyMessage();
                var offhand = mc.player.getOffhandItem();
                if (!state.getValue(TransportBlock.OCCUPIED)) {
                    var sample = offhand.getItem().getDefaultInstance();
                    target = label("splitter_sample", mc.options.keyShift.getTranslatedKeyMessage(), action, sample.getHoverName());
                } else if (!mc.player.isSecondaryUseActive() && offhand.is(Items.SHEARS)
                        && offhand.getComponentsPatch().isEmpty()) {
                    target = label("splitter_recover", action);
                }
            }
            if (!layout.plan() && reachable && !needs) {
                var phase = WorkcellLabels.companion(mc, pos, state, false);
                if (phase != null) {
                    chip(g, layout, x, y, FactoryLabels.identifies(pos) ? phase :
                            block.getName().copy().append("  ·  ").append(phase), TEXT);
                    return;
                }
            }
            Component facing = direction(state, reachable);
            if (facing != null && (!FactoryLabels.identifies(pos) || layout.plan())) {
                var item = block.asItem().getDefaultInstance();
                var name = item.getHoverName().copy().append("  ").append(facing);
                var box = layout.panel(4,y,Math.min(headerRight(layout,y)-6,mc.font.width(name)+27),18);
                protect(box);
                plate(g,box,PANEL);
                g.item(item,6,y+1);
                text(g,name,25,y+5,box.w()-26,TEXT);
                if (box.w()+mc.font.width(target)+20 > headerRight(layout,y)) {
                    if (layout.plan() && y+37 >= ceiling) return;
                    y+=19;
                }
                else x+=box.w()+1;
            }
            if (reachable && !needs && !layout.plan()) {
                int room = headerRight(layout,y)-x-14;
                if (block instanceof ElectricWorkshopBlock workshop) {
                    var recipe = workshop.recipeLabel(state);
                    if (recipe != null) {
                        var detail = target.copy().append(" · ").append(recipe);
                        if (mc.font.width(detail) <= room) target = detail;
                    }
                }
                target = Fieldbook.targetHint(mc, state, target, room);
            }
        }
        chip(g,layout,x,y,target,color);
    }

    record Stats(Button panel, Component total, Component detail) {}

    /// 能逐格放下不代表能传力。只认预览中相连的水平直轴，不猜间隔处已有的工位。
    private static boolean shaftTurn() {
        var cells = WorkshopPlan.preview();
        if (WorkshopPlan.confirmed() || cells.size() < 3 || WorkshopPlan.spacing() != 1
                || !cells.getFirst().state().is(ContentRegistry.SHAFT.get())) return false;
        for (int i = 1; i + 1 < cells.size(); i++) {
            var before = cells.get(i - 1);
            var corner = cells.get(i);
            var after = cells.get(i + 1);
            if (!before.state().is(ContentRegistry.SHAFT.get()) || !corner.state().is(ContentRegistry.SHAFT.get())
                    || !after.state().is(ContentRegistry.SHAFT.get())) continue;
            var in = corner.state().getValue(BlockStateProperties.AXIS);
            var out = after.state().getValue(BlockStateProperties.AXIS);
            if (in == out || !in.isHorizontal() || !out.isHorizontal()
                    || before.state().getValue(BlockStateProperties.AXIS) != in) continue;
            var pos = corner.pos();
            if (pos.distManhattan(before.pos()) == 1 && pos.get(in) != before.pos().get(in)
                    && pos.distManhattan(after.pos()) == 1 && pos.get(out) != after.pos().get(out)) return true;
        }
        return false;
    }

    static Stats stats(Layout layout) {
        if (!layout.plan() || WorkshopPlan.anchorCount() == 0) return null;
        var mc = Minecraft.getInstance();
        var total = hud("total", WorkshopPlan.preview().size(), WorkshopPlan.count(Status.READY)).copy();
        int built = WorkshopPlan.count(Status.BUILT);
        if (built > 0) total.append("   ").append(hud("built", built));
        var warnings = Component.empty();
        for (var s : new Status[]{Status.BLOCKED, Status.MISSING, Status.FAR, Status.SUPPORT_NEEDED}) {
            int n = WorkshopPlan.count(s);
            if (n == 0) continue;
            String id = switch (s) {
                case BLOCKED -> "obstructed";
                case MISSING -> "missing";
                case FAR -> "far";
                default -> "needs_support";
            };
            warnings.append(hud(id, n).copy().withColor((s == Status.SUPPORT_NEEDED ? LILAC : AMBER) & 0xffffff)).append("  ");
        }
        Component detail = warnings;
        var key = ClientEntry.CONFIRM.getTranslatedKeyMessage();
        if (BeltTurnDraft.active()) {
            total = BeltTurnDraft.total().copy();
            detail = BeltTurnDraft.hint();
        } else if (RollDraft.active()) {
            total = RollDraft.total().copy();
            detail = RollDraft.hint();
        } else if (CanopyDraft.active()) {
            total = CanopyDraft.total().copy();
            detail = CanopyDraft.hint();
        } else if (RunwayDraft.active()) detail = RunwayDraft.hint();
        else if (WorkshopPlan.invalidBelt()) detail = BeltDrawing.problem();
        else if (WorkshopPlan.overflow()) detail = hud("limit", BuildRoute.MAX_CELLS);
        else if (WorkshopPlan.invalidPipe())
            detail = hud("pipe_" + WorkshopPlan.pipeFault().name().toLowerCase(java.util.Locale.ROOT))
                    .copy().withColor(AMBER & 0xffffff);
        else if (WorkshopPlan.timedOut()) detail = hud("timeout", key);
        else if (WorkshopPlan.turned()) detail = hud("turned", key);
        else if (WorkshopPlan.waiting() || WorkshopPlan.running()) detail = hud(WorkshopPlan.waiting() ? "waiting" : "running");
        else if (warnings.getSiblings().isEmpty() && WorkshopPlan.pipeCrossings() > 0)
            detail = hud("pipe_crossed", WorkshopPlan.pipeCrossings());
        else if (warnings.getSiblings().isEmpty() && EqualizerGuide.hint() != null) detail = EqualizerGuide.hint();
        else if (warnings.getSiblings().isEmpty() && shaftTurn()) detail = hud("shaft_turn").copy().withColor(AMBER & 0xffffff);
        int w = Math.min(layout.width()-80, Math.max(mc.font.width(total), mc.font.width(detail))+10);
        int h = detail.getString().isEmpty() ? 15 : 27;
        int y = layout.base()-h-2;
        if (y < 53) return null;
        if (y < 90) {
            w = Math.min(w,headerRight(layout,y)-4);
            return new Stats(layout.panel(4,y,w,h),total,detail);
        }
        return new Stats(layout.panel(layout.width()/2-w/2,y,w,h),total,detail);
    }

    private static void button(GuiGraphicsExtractor g, Button b, Button hover) {
        var t = b.tool().context();
        int x = b.x(), y = b.y(), w = b.w(), h = b.h();
        boolean selected = switch (t) {
            case PIN -> pinning();
            case MODE -> CameraController.planning();
            case BUILD -> WorkshopPlan.running();
            case FLIP -> BeltDrawing.backwards() || BeltTurnDraft.active();
            case BEND -> WorkshopPlan.raised();
            case LATCH -> WorkshopPlan.latched();
            default -> false;
        };
        boolean hot = b.equals(hover), enabled = t.enabled(), down = enabled && pressed(b);
        int focus = t == Tool.EXIT || t == Tool.CANCEL ? WorkshopTrim.ALERT : AMBER;
        int ink = !enabled ? DIM : hot ? focus : selected || t == Tool.BUILD ? MINT : TEXT;
        if (selected || hot || down) {
            int face = down ? WorkshopTrim.DEPRESSED : hot ? WorkshopTrim.LIFT : WorkshopTrim.ACTIVE;
            WorkshopTrim.plate(g,b,face,!enabled ? DIM : hot ? focus : MINT);
        }
        var font = Minecraft.getInstance().font;
        var key = t.binding() == null ? "" : t.binding().getTranslatedKeyMessage().getString();
        boolean badge = !key.isEmpty() && font.width(key) <= 7 && w >= 24;
        int lift = down && !WorkshopMotion.reduced() ? 1 : 0;
        WorkshopGlyph.draw(g,t,x+(w-13)/2-(badge ? 2 : 0),y+(h-13)/2+lift,ink);
        if (badge) {
            g.fill(x+w-9,y+1,x+w-1,y+11,0xCE0C1B21);
            g.text(font,key,x+w-5-font.width(key)/2,y+2,enabled ? 0xFFC5DAD9 : DIM,false);
        }
    }

    private static void tooltip(GuiGraphicsExtractor g, Button b) {
        var mc = Minecraft.getInstance();
        var t = b.tool().context();
        var key = t.binding() == null ? null : t.binding().getTranslatedKeyMessage();
        Component name = t.caption();
        Component help = label("tip."+t.name().toLowerCase(java.util.Locale.ROOT));
        if (t == Tool.SLOT) {
            var stack = mc.player.getInventory().getItem(b.slot());
            name = stack.isEmpty() ? label("empty") : stack.getHoverName();
            help = WorkshopPlan.refillSource(mc.player.getInventory(), b.slot()) >= 0
                    ? label("tip.refill") : itemHint(stack, help);
            key = mc.options.keyHotbarSlots[b.slot()].getTranslatedKeyMessage();
        } else if (t == Tool.BUILD && WorkshopPlan.trayAmount() > 0) {
            help = WorkshopPlan.trayHint();
        } else if (t == Tool.FLIP && WorkshopPlan.turnCandidate()) {
            help = Component.translatable("belt.veilmatics.rewind_tip");
        } else if (BeltTurnDraft.active() && (t == Tool.FLIP || t == Tool.BUILD)) {
            help = t == Tool.FLIP ? Component.translatable("belt.veilmatics.rewind_cancel") : BeltTurnDraft.hint();
        } else if (RollDraft.active() && (t == Tool.BEND || t == Tool.PIN || t == Tool.BUILD)) {
            help = label(t == Tool.BEND ? "roll_toggle" : t == Tool.PIN ? "roll_lock" : "roll_place");
        } else if (CanopyDraft.active() && (t == Tool.LESS || t == Tool.MORE || t == Tool.BEND
                || t == Tool.PIN || t == Tool.BUILD)) {
            help = label(t == Tool.BEND ? "apron_turn" : t == Tool.PIN ? "apron_cut"
                    : t == Tool.BUILD ? "apron_place" : "apron_size");
        } else if (t == Tool.BEND && WorkshopPlan.belt() && BeltDrawing.single()) {
            help = label("tip.rotate");
        } else if (t == Tool.BEND && WorkshopPlan.bridgeKey()) {
            help = label(WorkshopPlan.raised() ? "tip.flatten" : "tip.span");
        } else if (t == Tool.LATCH && WorkshopPlan.latched()) {
            help = label("tip.release", ClientEntry.ANCHOR.getTranslatedKeyMessage());
        } else if (t == Tool.PIN) {
            help = label(WorkshopPlan.belt() ? "tip.pin_belt" : "tip.pin", mc.options.keyUse.getTranslatedKeyMessage());
        } else if ((t == Tool.LESS || t == Tool.MORE) && WorkshopPlan.fixedSpacing()) {
            help = label("fixed");
        }
        if (b.h() == 24 && b.y() > 51 && !t.enabled() && !(mc.player.getMainHandItem().getItem() instanceof BlockItem)) {
            help = itemHint(mc.player.getMainHandItem(), label("choose"));
        }
        if (key != null) name = name.copy().append("   [").append(key).append("]");
        int right = g.guiWidth()-6;
        if (g.guiHeight() < 240 || b.y() < 52) right = Math.min(right,DemoQuest.left(g.guiWidth())-3);
        int width = Math.min(right-10, Math.min(212,Math.max(mc.font.width(name),mc.font.width(help))+12));
        var lines = mc.font.split(help,width-12);
        int height = 20+lines.size()*11;
        int x = Math.clamp(b.x()+b.w()/2-width/2, 6, right-width);
        int y = b.y() < 52 ? b.y()+b.h()+4 : Math.max(4,g.guiHeight()-115-height);
        int accent = t == Tool.STANCE && WorkshopMode.combat() ? AMBER : MINT;
        if (t == Tool.STANCE && !CameraController.planning())
            y = Math.max(4,current(g.guiWidth(),g.guiHeight()).base()+20-height);
        g.nextStratum();
        var tip = new Button(Tool.PANEL,x,y,width,height,-1);
        protect(tip);
        WorkshopTrim.tip(g,tip);
        text(g,name,x+6,y+5,width-12,accent);
        for (var line : lines) {
            g.text(mc.font,line,x+6,y+17,TEXT,false);
            y += 11;
        }
    }

    private static String clipped(Component label, int width) {
        var font = Minecraft.getInstance().font;
        int left = width - font.width("…");
        return left < 0 ? "" : font.plainSubstrByWidth(label.getString(), left) + "…";
    }

    static void text(GuiGraphicsExtractor g, Component c, int x, int y, int w, int color) {
        if (w <= 0) return;
        var font = Minecraft.getInstance().font;
        if (font.width(c) <= w) g.text(font,c,x,y,color,false);
        else g.text(font,clipped(c,w),x,y,color,false);
    }

    private static Component hud(String id, Object... args) {
        return Component.translatable("hud.veilmatics."+id,args);
    }
}
