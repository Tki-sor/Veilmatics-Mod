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
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.util.FormattedCharSequence;
import java.util.List;
import net.minecraft.client.KeyMapping;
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
        if (!workshop) {
            WorkshopTrim.hover(null);
            WorkshopDock.interrupt();
            return;
        }
        var layout = current(g.guiWidth(),g.guiHeight());
        var hover = layout.pick(CameraController.cursorX(), CameraController.cursorY());
        g.nextStratum();
        beginFrame(layout);
        beginInput();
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
        int headingX = layout.plan() ? 54 : 28;
        var receipt = WorkshopPlan.receipt();
        if (receipt == null && !ModulePlanner.active() && !rail.narrow()
                && rail.clearCaption(headingX,7,Minecraft.getInstance().font.width(title)+14))
            chip(g,layout,headingX,7,title,MINT);
        for (var tool : VIEW) {
            var b = layout.view(tool);
            if (b == null || !tool.enabled()) continue;
            register(b);
            plate(g,b,PANEL);
            button(g,b,hover);
        }
        if (layout.plan()) {
            divider(g,layout,30);
            var m = ModulePlanner.current();
            boolean selecting = m != null && m.origin != null && m.source == null;
            int layer = CameraController.layer();
            value(g,layout,0,selecting ? heightCaption(layout) : Component.literal("Y"),
                    Integer.toString(selecting ? Math.abs(layer-m.origin.getY())+1 : layer),MINT);
        }
        if (ModuleHud.draw(g,layout)) {
            hoverTip(g,layout);
            return;
        }
        SolarSetout.caption(g);
        var stats = stats(layout);
        int ceiling = stats == null ? layout.height()-Math.max(59,layout.statusHeight()) : stats.panel().y();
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
        var deck = beltNotes(g, layout, stats);
        boolean aim = !WorkshopPlan.fittingHost() && (!FactoryPorts.active() || building)
                && !FactoryPorts.targets(WorkshopPicking.target())
                && (!layout.plan() || next+18 < ceiling)
                && (lockedPos == null || !lockedPos.equals(WorkshopPicking.target()));
        if (aim && !layout.plan() && next + SurveyDial.HEIGHT < ceiling) {
            var mc = Minecraft.getInstance();
            var dial = SurveyTrailHint.dial(mc);
            if (dial != null) {
                int right = Math.min(headerRight(layout, next), headerRight(layout, next + SurveyDial.HEIGHT - 1));
                int width = Math.min(154, right - 4);
                var rect = layout.panel(4, next, width, SurveyDial.HEIGHT);
                if (width >= 120 && !layout.coversAim(rect, CameraController.cursorX(), CameraController.cursorY())) {
                    protect(rect);
                    dial.draw(g, rect, mc.player);
                    next += SurveyDial.HEIGHT + 1;
                    aim = next + 18 < ceiling;
                }
            }
        }
        if (aim && deck == null) target(g, layout, next, ceiling, FactoryPorts.targets(lockedPos), null);
        if (layout.plan()) {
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
                        summary = label("roll_start", Tool.PIN.cue());
                    else if (CanopyDraft.active()) summary = CanopyDraft.title();
                    else if (pins == 0 && io.github.tki_sor.veilmatics.server.CanopyPermit.holds(stack))
                        summary = label("apron_start", Tool.PIN.cue());
                    else if (RunwayDraft.active()) summary = RunwayDraft.title();
                    else if (pins == 0 && io.github.tki_sor.veilmatics.server.RunwayPermit.rail(stack))
                        summary = label("beam_start", Tool.PIN.cue());
                    else if (WorkshopPlan.track() != null) summary = WorkshopPlan.track().title();
                    else if (WorkshopPlan.loom())
                        summary = LoomDraft.word(pins == 0 ? "start" : "route", pins == 0
                                ? mc.options.keyUse.getTranslatedKeyMessage() : ClientEntry.CONFIRM.getTranslatedKeyMessage());
                    else if (pinning()) summary = label("pinning", pins);
                    else if (WorkshopPlan.belt()) {
                        if (WorkshopPlan.draggingBelt()) summary = label("belt_pull");
                        else if (WorkshopPlan.latched()) summary = label("belt_end", pins);
                        else if (pins == 0 && !mc.options.keyUse.isUnbound())
                            summary = label("belt_start", mc.options.keyUse.getTranslatedKeyMessage());
                        else summary = label("belt_pins", pins);
                    } else {
                        var plant=PlantPlacementPreview.caption();
                        if(plant==null)plant=WorkshopMotionQuote.caption(mc);
                        summary=plant==null?label("spacing",WorkshopPlan.spacing(),pins):plant;
                    }
                } else if (!stack.is(ContentRegistry.POWER_PROBE.get())) {
                    summary = itemHint(stack, FactoryPorts.active() ? null : label("choose"));
                }
                int left = layout.rail()+7;
                if (summary != null && (deck != null || rail.clearCaption(left, summaryY, mc.font.width(summary)+14)))
                    chip(g, layout, left, summaryY, summary, TEXT, deck);
            }
            // A pin or drag hint takes precedence over a coordinate on the support below.
            if (aim && deck != null) target(g, layout, next, ceiling, FactoryPorts.targets(lockedPos), deck);
            boolean belt = WorkshopPlan.belt();
            boolean actions = false;
            for (var role : BUILDERS) {
                var command = role.context(belt);
                if (!command.enabled()) continue;
                var b = layout.route(command);
                register(b);
                plate(g,b,PANEL);
                button(g,b,hover);
                if (b.y() == layout.row(4)) actions = true;
            }
            if (actions) divider(g,layout,layout.row(4)-4);
            if (building && belt && !WorkshopPlan.preview().isEmpty()) {
                var tiles = WorkshopPlan.preview();
                var last = tiles.getLast().state();
                if (last.is(ContentRegistry.BELT.get())) {
                    String side = TransportBlock.output(last).getSerializedName();
                    value(g,layout,1,label("toward"),ModulePlanner.text("side."+side).getString(),MINT);
                }
                if (tiles.size() > 1 && !BeltTurnDraft.active())
                    value(g,layout,2,Component.empty(),label(BeltDrawing.backwards() ? "reversed" : "forward").getString(),TEXT);
            } else if (building && !WorkshopPlan.confirmed()) {
                if (CanopyDraft.active()) {
                    value(g,layout,2,Component.empty(),CanopyDraft.wide() ? "5×5" : "3×3",TEXT);
                } else if (WorkshopPlan.loom()) {
                    if (Tool.PEG.enabled()) pegPicker(g,layout,hover);
                } else if (!WorkshopPlan.fixedSpacing())
                    value(g,layout,2,label("pitch"),Integer.toString(WorkshopPlan.spacing()),TEXT);
            }
            if (stats != null) {
                var panel = stats.panel();
                protect(panel);
                plate(g,panel,PANEL);
                text(g,stats.total(),panel.x()+5,panel.y()+4,panel.w()-10,TEXT);
                if (panel.h()>15) text(g,stats.detail(),panel.x()+5,panel.y()+16,panel.w()-10,AMBER);
            }
            if (receipt != null) notice(g,layout,receipt,MINT,null,MINT);
        }
        hoverTip(g,layout);
    }

    static void divider(GuiGraphicsExtractor g, Layout l, int y) {
        g.fill(5,y,3+l.rail(),y+1,0xBD739095);
    }

    /// Compact, fixed version of the cross-section shown at the cursor.
    /// Snapping is optional. An unlit board leaves the full run on automatic.
    private static void pegPicker(GuiGraphicsExtractor g, Layout layout, Button hover) {
        var sketch = LoomDraft.sketch();
        int peg = LoomDraft.peg();
        for (int i = 0; i < 9; i++) {
            Button b = layout.peg(i);
            register(b);
            boolean picked = i == peg;
            boolean hot = b.equals(hover);
            boolean surveyed = sketch != null && sketch.snap() >= 0;
            int ink = !surveyed ? DIM : (sketch.choices() & 1 << i) != 0 ? MINT : 0xffe49162;
            int x = b.x(), y = b.y(), w = b.w(), h = b.h();
            int core = picked || hot ? 4 : 2;
            int u = x + (w - core)/2, v = y + (h - core)/2;
            g.fill(x,y,x+w,y+h,PANEL);
            if (hot || picked) {
                g.fill(x,y,x+w,y+h,hot ? TEXT : LoomDraft.locked() ? AMBER : MINT);
                g.fill(x+1,y+1,x+w-1,y+h-1,0xff1b3440);
            }
            g.fill(u,v,u+core,v+core,surveyed || !picked ? ink : AMBER);
        }
    }

    /// A live, non-clickable readout between its two adjustments. In a
    /// tiny viewport stack the caption and digits instead of losing digits.
    static void value(GuiGraphicsExtractor g, Layout l, int row, Component id, String current, int ink) {
        value(g,l.readout(row),id,current,ink);
    }

    static void value(GuiGraphicsExtractor g, Button panel, Component id, String current, int ink) {
        int span = panel.w(), x = panel.x(), y = panel.y();
        protect(panel);
        g.fill(x,y+1,x+span,y+panel.h()-1,WorkshopTrim.PANEL);
        var font = Minecraft.getInstance().font;
        int n = font.width(current), w = font.width(id), middle = y+panel.h()/2;
        if (w == 0 || w+n+2 <= span-2) {
            int left = x+(span-n-(w == 0 ? 0 : w+2))/2;
            if (w > 0) g.text(font,id,left,middle-4,DIM,false);
            g.text(font,current,left+(w == 0 ? 0 : w+2),middle-4,ink,false);
        } else {
            text(g,id,x+Math.max(1,(span-w)/2),middle-8,span-1,DIM);
            g.text(font,current,x+(span-n)/2,middle,ink,false);
        }
    }

    private static void hoverTip(GuiGraphicsExtractor g, Layout l) {
        var h = l.pick(CameraController.cursorX(), CameraController.cursorY());
        WorkshopTrim.hover(h);
        if (h == null) return;
        if (h.module() != null)
            hint(g,h,h.module().label(ModulePlanner.current()),Component.empty(),MINT);
        else if (h.tool() != Tool.PANEL) tooltip(g,h);
        else if (l.plan()) parameterTip(g,l,h);
    }

    private static Component heightCaption(Layout layout) {
        var name = label("height");
        return Minecraft.getInstance().font.width(name) < layout.readout(0).w() ? name : label("height_short");
    }

    /// Readouts stay non-interactive. Show the unit, then the actions
    /// actually painted next to the value, with the player's own bindings.
    private static void parameterTip(GuiGraphicsExtractor g, Layout l, Button chip) {
        var m = ModulePlanner.current();
        if (chip.equals(l.readout(0))) {
            int y = CameraController.layer();
            boolean survey = m != null && m.origin != null && m.source == null;
            int from = survey ? m.origin.getY() : y;
            var name = survey ? label("measure",Math.abs(y-from)+1,Math.min(y,from),Math.max(y,from))
                    : label("level",y);
            hint(g,chip,name,label(survey ? "tip.measure" : "tip.level"),MINT);
            return;
        }
        if (m != null) {
            if (m.source == null) return;
            if (chip.equals(ModuleHud.bay(l,1,0))) {
                hint(g,chip,label("group_count",m.built),label("tip.groups"),MINT);
            } else if (chip.equals(ModuleHud.bay(l,2,0))) {
                hint(g,chip,label("bearing",m.turns*90),neighbors(l,chip),AMBER);
            } else if (chip.equals(ModuleHud.bay(l,3,0))) {
                hint(g,chip,label("aisle",m.gap),neighbors(l,chip),MINT);
            } else if (chip.equals(ModuleHud.bay(l,4,0))) {
                hint(g,chip,ModulePlanner.text("row.count",m.copies,m.limit()),ModulePlanner.text("row.tip"),MINT);
            }
        } else if (WorkshopPlan.belt()) {
            var cells = WorkshopPlan.preview();
            if (cells.isEmpty()) return;
            if (chip.equals(l.readout(1))) {
                var last = cells.getLast().state();
                if (!last.is(ContentRegistry.BELT.get())) return;
                var face = TransportBlock.output(last).getSerializedName();
                var side = Component.translatable("machine_ports.veilmatics.world."+face);
                hint(g,chip,label("outlet",side),neighbors(l,chip),MINT);
            } else if (chip.equals(l.readout(2))) {
                hint(g,chip,label(BeltDrawing.backwards() ? "to_first" : "to_last"),neighbors(l,chip),MINT);
            }
        } else if (chip.equals(l.readout(2))) {
            int step = WorkshopPlan.spacing();
            var title = CanopyDraft.active() ? label("apron_size")
                    : step == 1 ? label("continuous") : label("stride",step);
            hint(g,chip,title,neighbors(l,chip),MINT);
        }
    }

    private static Component neighbors(Layout l, Button chip) {
        var detail = Component.empty();
        int y = chip.y()+chip.h()/2;
        for (int x : new int[]{chip.x()-1,chip.x()+chip.w()}) {
            var neighbor = l.controls(x,y);
            if (neighbor == null) continue;
            if (!detail.getSiblings().isEmpty()) detail.append(" · ");
            if (neighbor.module() != null) detail.append(neighbor.module().label(ModulePlanner.current()));
            else {
                detail.append(neighbor.tool().caption());
                var binding = neighbor.tool().binding();
                if (binding != null && !binding.isUnbound())
                    detail.append(" [").append(binding.getTranslatedKeyMessage()).append("]");
            }
        }
        return detail;
    }

    static void notice(GuiGraphicsExtractor g, Layout l, Component title, int ink, @Nullable Component sub, int tint) {
        notice(g,l,title,ink,sub,tint,null);
    }

    /// A short copy of the heading keeps both paid counts intact. In a
    /// narrow slot, shorten the words rather than ellipsizing the total.
    static void notice(GuiGraphicsExtractor g, Layout l, Component title, int ink,
                       @Nullable Component sub, int tint, @Nullable Component compact) {
        var font = Minecraft.getInstance().font;
        int h = sub == null ? 18 : 30;
        int titleWidth = font.width(title);
        int w = Math.max(titleWidth,sub == null ? 0 : font.width(sub))+14;
        int minimum = compact == null ? 82 : Math.max(82,font.width(compact)+14);
        var room = FactoryLabels.space(l,FactoryLabels.jade());
        room.reserve(4,30,l.rail(),l.after()-32);
        var focus = FactoryLabels.header(l.width()).focus();
        if (focus != null) room.reserve(focus.x()-focus.radius(),focus.y()-focus.radius(),
                2*focus.radius()+1,2*focus.radius()+1);
        if (CameraController.worldPointer())
            room.reserve((int)CameraController.cursorX()-9,(int)CameraController.cursorY()-9,19,19);
        int mark = avoidDrawing(g,room);
        var box = l.notice(room,w,h,minimum);
        if (box == null) {
            // When the entire site is on screen there may be no edge beyond
            // it. Keep all HUD reservations, the pointer and the live pivot.
            room.rollback(mark);
            box = l.notice(room,w,h,minimum);
        }
        if (box == null) return;
        protect(box);
        plate(g,box,PANEL);
        int x = box.x(), y = box.y();
        g.fill(x+2,y+4,x+3,y+h-4,ink);
        if (compact != null && titleWidth > box.w()-12) title = compact;
        text(g,title,x+7,y+5,box.w()-12,ink);
        if (sub != null) text(g,sub,x+7,y+17,box.w()-12,tint);
    }

    /// Never trade the live anchor for a longer hint. When a large site
    /// fills the window, secondary bounds can be relaxed independently.
    private static int avoidDrawing(GuiGraphicsExtractor g, FactorySpace room) {
        if (!CameraController.planning()) return room.mark();
        var m = ModulePlanner.current();
        if (m == null) {
            var cells = WorkshopPlan.preview();
            if (cells.isEmpty()) return room.mark();
            var view = PlantProjection.current(g);
            if (view == null) return room.mark();
            var first = cells.getFirst().pos();
            var last = cells.getLast().pos();
            // Reversing flow swaps the delivery ends, not the editable pin.
            var end = WorkshopPlan.belt() && BeltDrawing.backwards() ? first : last;
            int mark = anchor(view,room,end);
            footprint(view,room,first,first);
            if (!last.equals(first)) footprint(view,room,last,last);
            var joint = detail(cells);
            if (joint != null) footprint(view,room,joint,joint);
            return mark;
        }
        var a = m.anchor();
        if (a == null || (m.source == null && m.origin == null)) return room.mark();
        var view = PlantProjection.current(g);
        if (view == null) return room.mark();
        var b = m.origin;
        int mark = anchor(view,room,m.source == null ? a : a.offset(m.pivotOffset()));
        if (m.source != null) {
            var size = m.source.span().turn(m.turns);
            a = m.quotePin();
            b = a.offset(size.x(),size.y(),size.z()).offset(m.stride().multiply(m.copies - 1));
        }
        footprint(view,room,a,b);
        return mark;
    }

    private static int anchor(PlantProjection view, FactorySpace room, BlockPos pos) {
        var p = view.project(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if (p != null) room.reserve(p.x()-9,p.y()-9,19,19);
        return room.mark();
    }

    /// Bound the number of projected obstacles on a long path. One failed
    /// tile matters more than a bend or a ramp; straight runs need neither.
    private static @Nullable BlockPos detail(List<WorkshopPlan.Cell> cells) {
        BlockPos bend = null;
        for (int i=1; i+1<cells.size(); i++) {
            var cell = cells.get(i);
            if (cell.status() == Status.BLOCKED || cell.status() == Status.MISSING
                    || cell.status() == Status.FAR || cell.status() == Status.PENDING) return cell.pos();
            if (bend != null) continue;
            var before = cells.get(i-1).pos();
            var after = cells.get(i+1).pos();
            if (before.getY() != after.getY() || before.getX() != after.getX() && before.getZ() != after.getZ())
                bend = cell.pos();
        }
        return bend;
    }

    private static void footprint(PlantProjection view, FactorySpace room, BlockPos a, BlockPos b) {
        var area = view.footprint(a, b);
        if (area != null) room.reserve(area);
    }

    private static int noteX(Layout layout) {
        return layout.plan() ? layout.rail()+7 : 4;
    }

    private static void plate(GuiGraphicsExtractor g, Button b, int color) {
        WorkshopTrim.plate(g, b, color, 0);
    }

    private static int headerRight(Layout layout, int y) {
        int width = layout.width(), left = DemoQuest.left(width);
        int right = FactoryLabels.header(width).limit(y, left, left < width ? DemoQuest.height(width) : 0);
        return WorkshopNotices.limit(right, y);
    }

    /// Multi-level runs can pass under both fixed top-left captions. Use the same
    /// projected deck edges as the belt legend, before it chooses positions for its tags.
    private static @Nullable FactorySpace beltNotes(GuiGraphicsExtractor g, Layout l, @Nullable Stats stats) {
        if (!l.plan() || !WorkshopPlan.belt() || WorkshopPlan.preview().isEmpty()) return null;
        var view = PlantProjection.current(g);
        if (view == null) return null;
        var room = FactoryLabels.space(l, FactoryLabels.jade());
        room.reserve(4, 30, l.rail(), l.after()-32);
        if (stats != null) {
            var b = stats.panel();
            room.reserve(b.x(), b.y(), b.w(), b.h());
        }
        if (CameraController.worldPointer())
            room.reserve((int)CameraController.cursorX()-9, (int)CameraController.cursorY()-9, 19, 19);
        BeltGhost.protect(view, room);
        return room;
    }

    private static @Nullable Button note(Layout l, int x, int y, int width, @Nullable FactorySpace deck) {
        if (deck == null) {
            int w = Math.min(headerRight(l,y)-x, width);
            if (w < 22) return null;
            var box = l.panel(x,y,w,18);
            if (l.coversAim(box, CameraController.cursorX(), CameraController.cursorY())) return null;
            protect(box);
            return box;
        }
        var at = new FactorySpace.Rect(x, y, width, 18);
        if (!deck.free(at)) at = deck.place(x+width/2, y+9, width, 18, 0);
        if (at == null) return null;
        // A moving hint may not intercept a click or interrupt a drag through the world.
        deck.reserve(at);
        annotation(at);
        return l.panel(at.x(), at.y(), at.w(), at.h());
    }

    private static void chip(GuiGraphicsExtractor g, Layout layout, int x, int y, Component c, int color) {
        chip(g, layout, x, y, c, color, null);
    }

    private static void chip(GuiGraphicsExtractor g, Layout l, int x, int y, Component c, int color,
                             @Nullable FactorySpace deck) {
        var b = note(l, x, y, Minecraft.getInstance().font.width(c)+14, deck);
        if (b == null) return;
        plate(g, b, PANEL);
        g.fill(b.x()+2,b.y()+5,b.x()+3,b.y()+13,color);
        text(g,c,b.x()+7,b.y()+5,b.w()-12,color);
    }

    private static @Nullable Component itemHint(ItemStack stack, @Nullable Component fallback) {
        if (stack.is(ContentRegistry.MOON_CELL.get())) return label("cell_empty");
        if (stack.is(ContentRegistry.CHARGED_MOON_CELL.get())) return label("cell_charged");
        boolean drive = stack.is(ContentRegistry.MOON_DRIVE.get());
        if (!drive && !stack.is(ContentRegistry.MOON_STEEL.get())) return fallback;
        var use = Minecraft.getInstance().options.keyUse;
        return use.isUnbound() ? fallback : label(drive ? "drive" : "retrofit_press", use.getTranslatedKeyMessage());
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
            facing = label(state.getValue(TransportBlock.Lift.GEARED) ? "relay_up" : "upward");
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
            chip(g,layout,noteX(layout),y,facing == null ? name : name.copy().append("   ").append(facing),MINT);
            return;
        }
        float max = mob.getMaxHealth(), hp = Math.clamp(mob.getHealth(),0f,max);
        String value = health(hp)+"/"+health(max);
        int left = noteX(layout);
        int room = headerRight(layout,y)-left;
        if (room < 55) return;
        int number = mc.font.width(value)+5;
        if (number+128 > room) number = 0;
        int title = Math.min(mc.font.width(name),room-52-number);
        var box = layout.panel(left,y,title+52+number,18);
        if (layout.coversAim(box,CameraController.cursorX(),CameraController.cursorY())) return;
        protect(box);
        plate(g,box,PANEL);
        g.fill(left+2,y+5,left+3,y+13,MINT);
        text(g,name,left+7,y+5,title,MINT);
        int x = left+title+13;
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

    private static void target(GuiGraphicsExtractor g, Layout layout, int y, int ceiling,
                               boolean inspecting, @Nullable FactorySpace deck) {
        var mc = Minecraft.getInstance();
        // An aerial end pin can be perfectly valid while the floor under
        // the cursor is out of hand reach. Quote the pin, not the floor.
        var loom = LoomDraft.sketch();
        if (layout.plan() && WorkshopPlan.loom() && loom != null && loom.world() == mc.level) {
            var end = loom.path().getLast();
            var point = Component.literal("X " + end.getX() + "  Y " + end.getY() + "  Z " + end.getZ());
            chip(g, layout, noteX(layout), y, point, loom.inReach() && loom.clear() ? MINT : AMBER, deck);
            return;
        }
        if (mc.crosshairPickEntity != null) {
            chip(g,layout,noteX(layout),y,mc.crosshairPickEntity.getDisplayName(),TEXT,deck);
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
        int x = noteX(layout);
        if (deck == null && headerRight(layout,y)-x < 28) return;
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
            if (!layout.plan() && reachable && !mc.options.keyUse.isUnbound() && block == ContentRegistry.SPLITTER.get()
                    && mc.player.getMainHandItem().isEmpty() && !mc.player.getOffhandItem().isEmpty()
                    && mc.player.mayBuild() && mc.level.mayInteract(mc.player, pos)) {
                var use = mc.options.keyUse;
                var action = use.isDefault() ? label("right_short") : use.getTranslatedKeyMessage();
                var offhand = mc.player.getOffhandItem();
                if (!state.getValue(TransportBlock.OCCUPIED) && !mc.options.keyShift.isUnbound()) {
                    var sample = offhand.getItem().getDefaultInstance();
                    target = label("splitter_sample", mc.options.keyShift.getTranslatedKeyMessage(), action, sample.getHoverName());
                } else if (state.getValue(TransportBlock.OCCUPIED) && !mc.player.isSecondaryUseActive() && offhand.is(Items.SHEARS)
                        && offhand.getComponentsPatch().isEmpty()) {
                    target = label("splitter_recover", action);
                }
            }
            if (!layout.plan() && reachable && !needs && !FactoryLabels.reports(pos)) {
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
                int width = mc.font.width(name)+27;
                if (deck == null) width = Math.min(width,headerRight(layout,y)-x-2);
                var box = note(layout,x,y,width,deck);
                if (box == null) return;
                plate(g,box,PANEL);
                g.item(item,box.x()+2,box.y()+1);
                text(g,name,box.x()+21,box.y()+5,box.w()-26,TEXT);
                if (deck != null) y += 20;
                else if (x+box.w()+mc.font.width(target)+16 > headerRight(layout,y)) {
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
        chip(g,layout,x,y,target,color,deck);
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
        var reserve = WorkshopPlan.pipeReserve();
        if (reserve.segments() > 0) {
            var gauge = reserve.split() != null ? hud("pipe_excess", PipeReserve.LIMIT)
                    : hud(reserve.partial() ? "pipe_survey" : "pipe_span", reserve.segments(), PipeReserve.LIMIT);
            int color = reserve.segments() >= PipeReserve.LIMIT ? AMBER : reserve.partial() ? LILAC : MINT;
            total = gauge.copy().withColor(color & 0xffffff).append("   ").append(total.withColor(TEXT & 0xffffff));
        }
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
        var key = Tool.BUILD.cue();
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
        else if (WorkshopPlan.invalidTrack()) detail = WorkshopPlan.track().hint();
        else if (WorkshopPlan.invalidPipe())
            detail = hud("pipe_" + WorkshopPlan.pipeFault().name().toLowerCase(java.util.Locale.ROOT))
                    .copy().withColor(AMBER & 0xffffff);
        else if (WorkshopPlan.timedOut()) detail = hud("timeout", key);
        else if (WorkshopPlan.turned()) detail = hud("turned", key);
        else if (WorkshopPlan.waiting() || WorkshopPlan.running()) detail = hud(WorkshopPlan.waiting() ? "waiting" : "running");
        else if (warnings.getSiblings().isEmpty() && reserve.split() != null)
            detail = hud("pipe_divide");
        else if (warnings.getSiblings().isEmpty() && WorkshopPlan.track() != null)
            detail = WorkshopPlan.track().hint();
        else if (warnings.getSiblings().isEmpty() && WorkshopPlan.pipeCrossings() > 0)
            detail = hud("pipe_crossed", WorkshopPlan.pipeCrossings());
        else if (warnings.getSiblings().isEmpty() && EqualizerGuide.hint() != null) detail = EqualizerGuide.hint();
        else if (warnings.getSiblings().isEmpty() && shaftTurn()) detail = hud("shaft_turn").copy().withColor(AMBER & 0xffffff);
        if (WorkshopPlan.loom() && LoomDraft.sketch() != null && !LoomDraft.submitted()
                && detail == warnings && warnings.getSiblings().isEmpty() && CameraController.worldPointer())
            return null; // The cursor already quotes new stock versus retained pieces.
        int w = Math.min(layout.width()-80, Math.max(mc.font.width(total), mc.font.width(detail))+10);
        int h = detail.getString().isEmpty() ? 15 : 27;
        int y = layout.height()-Math.max(61,layout.statusHeight()+2)-h;
        int x = Math.max(layout.rail()+7,layout.width()/2-w/2);
        int fit = Math.min(w,headerRight(layout,y)-x);
        if (y < 53 || fit < 28) return null;
        var strip = layout.panel(x,y,fit,h);
        if (layout.coversAim(strip,CameraController.cursorX(),CameraController.cursorY())) {
            strip = layout.tally(FactoryLabels.space(layout,FactoryLabels.jade()),strip,
                    (int)CameraController.cursorX(),(int)CameraController.cursorY());
            if (strip == null) return null;
        }
        return new Stats(strip,total,detail);
    }

    private static void button(GuiGraphicsExtractor g, Button b, Button hover) {
        var t = b.tool();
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
        String badge = badge(t.binding(),b);
        int lift = down && !WorkshopMotion.reduced() ? 1 : 0;
        WorkshopGlyph.draw(g,t,x+(w-13)/2-(badge.isEmpty() ? 0 : 2),y+(h-13)/2+lift,ink);
        if (!badge.isEmpty()) drawBadge(g,b,badge);
    }

    static String badge(@Nullable KeyMapping binding, Button b) {
        if (binding == null || binding.isUnbound() || b.w() < 24) return "";
        String key = binding.getTranslatedKeyMessage().getString();
        return Minecraft.getInstance().font.width(key) <= 7 ? key : "";
    }

    static void drawBadge(GuiGraphicsExtractor g, Button b, String key) {
        var font = Minecraft.getInstance().font;
        int corner = b.x()+b.w();
        g.fill(corner-9,b.y()+1,corner-1,b.y()+11,0xCE0C1B21);
        g.text(font,key,corner-5-font.width(key)/2,b.y()+2,0xFFC5DAD9,false);
    }

    private static void tooltip(GuiGraphicsExtractor g, Button b) {
        var mc = Minecraft.getInstance();
        var t = b.tool();
        var key = t.binding() == null || t.binding().isUnbound() ? null : t.binding().getTranslatedKeyMessage();
        Component name = t.caption();
        Component help = label("tip."+t.name().toLowerCase(java.util.Locale.ROOT));
        if (t == Tool.SLOT) {
            var stack = mc.player.getInventory().getItem(b.slot());
            name = stack.isEmpty() ? label("empty") : stack.getHoverName();
            help = WorkshopPlan.refillSource(mc.player.getInventory(), b.slot()) >= 0
                    ? label("tip.refill") : itemHint(stack, help);
            var binding = mc.options.keyHotbarSlots[b.slot()];
            if (!binding.isUnbound()) key = binding.getTranslatedKeyMessage();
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
        } else if (t == Tool.BUILD && WorkshopPlan.belt() && !WorkshopPlan.confirmed() && BeltDrawing.single()) {
            help = label("tip.single");
        } else if (t == Tool.BEND && WorkshopPlan.singleLine()) {
            help = LoomDraft.word("turn_hint");
        } else if (t == Tool.BEND && WorkshopPlan.riser()) {
            help = LoomDraft.word("riser_hint");
        } else if (t == Tool.BEND && WorkshopPlan.belt() && BeltDrawing.single()) {
            help = label("tip.rotate");
        } else if (t == Tool.BEND && WorkshopPlan.bridgeKey()) {
            help = label(WorkshopPlan.raised() ? "tip.flatten" : "tip.span");
        } else if (t == Tool.LATCH && WorkshopPlan.latched()) {
            help = ClientEntry.ANCHOR.isUnbound() ? label("tip.unlatch")
                    : label("tip.release", ClientEntry.ANCHOR.getTranslatedKeyMessage());
        } else if (t == Tool.PIN) {
            help = mc.options.keyUse.isUnbound() ? label("tip.pin_click")
                    : label(WorkshopPlan.belt() ? "tip.pin_belt" : "tip.pin",mc.options.keyUse.getTranslatedKeyMessage());
        } else if (WorkshopPlan.loom() && (t == Tool.LESS || t == Tool.MORE || t == Tool.PEG)) {
            help = LoomDraft.word(t == Tool.PEG && LoomDraft.locked() && LoomDraft.peg() == b.slot()
                    ? "unpin_hint" : "pin_hint");
        } else if ((t == Tool.LESS || t == Tool.MORE) && WorkshopPlan.fixedSpacing()) {
            help = label("fixed");
        }
        if (b.h() == 24 && b.y() > 51 && !t.enabled() && !(mc.player.getMainHandItem().getItem() instanceof BlockItem)) {
            help = itemHint(mc.player.getMainHandItem(), label("choose"));
        }
        if (key != null) name = name.copy().append("   [").append(key).append("]");
        int accent = t == Tool.STANCE && WorkshopMode.combat() ? AMBER : MINT;
        hint(g,b,name,help,accent);
    }

    private static void hint(GuiGraphicsExtractor g, Button b, Component name, Component help, int accent) {
        var l = current(g.guiWidth(),g.guiHeight());
        var room = FactoryLabels.space(l,FactoryLabels.jade());
        boolean rail = b.x() < l.rail()+5 && b.y() < l.after();
        if (rail) room.reserve(0,0,l.rail()+6,l.height());
        int mark = avoidDrawing(g,room);
        // A wide, shallow hint fits below an expanded guide much better
        // than fitting a paragraph into the slit between guide and tools.
        var full = Hint.of(name,help,215);
        if (full.draw(g,l,room,b,accent)) return;
        var action = full.body.isEmpty() ? full : Hint.of(name,Component.empty(),215);
        if (action != full && action.draw(g,l,room,b,accent)) return;
        // Prefer a wrapped name + the real binding over hiding either
        // behind a quest panel, the projected ghost, toast or hotbar.
        int slit = Math.clamp(DemoQuest.left(l.width())-l.rail()-11,58,88);
        var compact = slit < action.width ? Hint.of(name,Component.empty(),slit) : action;
        if (compact != action && compact.draw(g,l,room,b,accent)) return;
        if (mark != room.mark()) {
            room.rollback(mark);
            if (!action.draw(g,l,room,b,accent) && compact != action) compact.draw(g,l,room,b,accent);
        }
    }

    private record Hint(int width, List<FormattedCharSequence> head, List<FormattedCharSequence> body) {
        static Hint of(Component name, Component help, int cap) {
            var font = Minecraft.getInstance().font;
            int detail = font.width(help);
            int width = Math.min(cap, Math.max(font.width(name),detail)+14);
            return new Hint(width,font.split(name,width-12),detail == 0 ? List.of() : font.split(help,width-12));
        }

        boolean draw(GuiGraphicsExtractor g, Layout l, FactorySpace room, Button anchor, int accent) {
            int h = 10+(head.size()+body.size())*11;
            var tip = l.tip(room,anchor,width,h);
            if (tip == null) return false;
            g.nextStratum();
            protect(tip);
            WorkshopTrim.tip(g,tip);
            var font = Minecraft.getInstance().font;
            int x = tip.x()+6, y = tip.y()+6;
            for (var line : head) {
                g.text(font,line,x,y,accent,false);
                y += 11;
            }
            for (var line : body) {
                g.text(font,line,x,y,TEXT,false);
                y += 11;
            }
            return true;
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
