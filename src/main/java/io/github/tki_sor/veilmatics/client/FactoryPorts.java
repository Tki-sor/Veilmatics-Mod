package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.FactorySpace.Focus;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortReadout;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.WorkshopMeter.Reading;
import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.world.item.Item;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The selection is local. Face bindings are server data and are never guessed
/// from a default diagram. Selecting a pin opens the real menu on that role;
/// the normal serial check there still guards every edit.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
final class FactoryPorts {
    private static final int POLL = 12, MAX_AGE = 30;
    private static final int PANEL = 0xE00A171F, PAPER = 0xFFE3ECE7;
    private static final EnumMap<Direction, Component> SIDES = new EnumMap<>(Direction.class);
    static {
        for (Direction side : Direction.values()) {
            SIDES.put(side, Component.translatable("factory.veilmatics.side." + side.getName()));
        }
    }

    private static @Nullable Target selected;
    private static final int ALERT = 0xFFFFB475, MINT = 0xFF96EDDF;
    private static final Caption SOCKETS = new Caption(-1,null,false,line("sockets"),null,null);
    private static @Nullable InspectorLayout previous;
    private static boolean previousPlan;
    private static @Nullable Role previousFocus;
    private static int ticket, requestAt = -100, previousWidth, previousHeight;
    private static final class Target {
        final ClientLevel level;
        final BlockPos pos;
        final PortStencil type;
        final Component[] labels;
        final @Nullable PressWatch press;
        @Nullable MachinePorts wiring;
        Reading reading = Reading.NONE;
        boolean pinned;
        boolean reported;
        int refreshed;
        boolean configuring;
        @Nullable Component product, power, output;
        @Nullable Caption caption;
        WorkcellLabels.@Nullable Indicator station;
        int dwell;
        int program = -1;

        Target(ClientLevel level, BlockPos pos, PortStencil type) {
            this.level = level;
            this.pos = pos.immutable();
            this.type = type;
            press = type == PortStencil.PRESS ? new PressWatch() : null;
            labels = new Component[type.roles().size()];
            refreshLabels();
        }

        void refreshLabels() {
            if (type == PortStencil.JIG || type == PortStencil.LOCATOR || type == PortStencil.PICKER) {
                var next = WorkcellLabels.read(level, pos, wiring);
                if (!java.util.Objects.equals(next, station)) caption = null;
                station = next;
            }
            int next = (type == PortStencil.ELECTROLYSIS || type == PortStencil.ASSEMBLER
                    || type == PortStencil.INFUSER || type == PortStencil.LADLE)
                    && level.getBlockEntity(pos) instanceof ProcessBuffer machine ? machine.recipe() : 0;
            if (next == program) return;
            program = next;
            caption = null;
            for (int i = 0; i < labels.length; i++)
                labels[i] = MachineRoleLabels.name(type, type.roles().get(i), program);
        }

        /// The server decides what product is running. A recipe picture is not
        /// a production count; and a negative wattage is not a stopped grid.
        void reading(Reading next) {
            if (reading.equals(next)) return;
            reading = next;
            caption = null;
            product = next.itemId() <= 0 ? null : Item.byId(next.itemId()).getDefaultInstance().getHoverName();
            power = next.watts() < 0 ? null : line(
                    type.roles().contains(Role.POWER_OUT) && !type.roles().contains(Role.POWER)
                            ? "delivering" : "drawing", EngineeringUnits.power(next.watts()));
            // A finished plate every three seconds must not alternate between
            // 15/min and 30/min as receipts enter and leave a four-second bin.
            output = next.milliItemsPerMinute() > 0
                    ? Component.literal(EngineeringUnits.perMinute(next.milliItemsPerMinute() / 1000.0))
                    : next.items() > 0 ? line("made", next.items()) : null;
        }

        /// A plate can remain on-screen for thousands of frames. Rebuild the
        /// display only on a change of program, lamp, reading or Jade target.
        Caption describe(int mode, @Nullable Role fault, boolean identified) {
            boolean shown = FactoryLabels.reports(pos);
            if (shown != reported) {
                caption = null;
                reported = shown;
            }
            if (caption != null && caption.mode == mode && caption.fault == fault
                    && caption.identified == identified) return caption;
            if (reported) {
                // Jade has already painted the name and lamp. Keep the
                // clickable inspector, its port direction and metered output.
                Component head = fault == null || wiring == null || !type.roles().contains(fault)
                        ? line("sockets") : join(MachineRoleLabels.name(type, fault), SIDES.get(wiring.side(fault)));
                // An output name under a stopped auxiliary port reads as
                // the missing input. Keep the batch details for inspection.
                Component work = !pinned ? null : station != null ? station.work(true) : join(product, output);
                return caption = new Caption(mode, fault, identified, head, work,
                        pinned ? station != null ? station.draw() : power : null);
            }
            Component name = level.getBlockState(pos).getBlock().getName();
            if (station != null) {
                var state = station.status(pinned);
                return caption = new Caption(mode, fault, identified, identified ? state : join(name, state),
                        station.work(pinned), pinned ? station.draw() : null);
            }
            Component state = press != null ? press.current().label
                    : mode >= 0 ? FactoryInspection.reason(type, mode, fault, program) : null;
            Component head = identified ? state != null ? state : line("sockets") : join(name,state);
            Component lower = product;
            Component meter = null;
            if (pinned) {
                lower = product == null ? null : join(product,output);
                meter = power;
            }
            return caption = new Caption(mode,fault,identified,head,lower,meter);
        }

        private static @Nullable Component join(@Nullable Component left, @Nullable Component right) {
            if (left == null) return right;
            if (right == null) return left;
            return left.copy().append("  ·  ").append(right);
        }

        int mode() {
            if (station != null) return station.mode();
            if (press != null) {
                var before = press.current();
                var stage = level.getBlockState(pos).getValue(MechanicalPressBlock.PROGRESS);
                var phase = press.observe(stage, level.getGameTime(), PressWorks.stoppedAt(level, pos) != null);
                if (phase != before) caption = null;
                return phase.mode;
            }
            if (type == PortStencil.PUMP && level.getBlockEntity(pos) instanceof HydraulicDrive pump) return pump.mode();
            if (!FactoryInspection.announces(type)) return -1;
            if (!(level.getBlockEntity(pos) instanceof ProcessBuffer machine)) return -1;
            return machine.mode();
        }

        @Nullable Role faultPort(int mode) {
            if (station != null) return station.fault();
            if (press != null) return mode == ProcessBuffer.JAMMED ? Role.PRODUCT : null;
            if (mode != ProcessBuffer.NO_STOCK && mode != ProcessBuffer.JAMMED && mode != ProcessBuffer.DRY
                    && !(type == PortStencil.KILN && mode == ProcessBuffer.UNPOWERED))
                return null;
            return level.getBlockEntity(pos) instanceof ProcessBuffer unit ? unit.faultPort() : null;
        }

        boolean present(Minecraft mc) {
            return mc.level == level && mc.player != null && WorkshopPicking.loaded(level, pos)
                    && PortStencil.of(level.getBlockState(pos)) == type
                    && mc.player.isWithinBlockInteractionRange(pos, 0);
        }
    }

    private FactoryPorts() {}

    @SubscribeEvent
    static void network(RegisterClientPayloadHandlersEvent event) {
        event.register(PortReadout.Wiring.TYPE, (msg, ctx) -> {
            var target = selected;
            if (target == null || msg.ticket() != ticket || !target.pos.equals(msg.pos())
                    || target.type.ordinal() != msg.machine()) return;
            var mc = Minecraft.getInstance();
            if (!target.present(mc)) return;
            var state = target.level.getBlockState(target.pos);
            var front = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            var wiring = new MachinePorts(target.type, front, msg.overrides());
            if (!wiring.valid()) return;
            target.refreshed = mc.player.tickCount;
            if (!wiring.equals(target.wiring)) {
                previous = null;
                target.caption = null;
            }
            target.wiring = wiring;
            target.reading(msg.reading());
        });
    }

    @SubscribeEvent
    static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        selected = null;
        previous = null;
        requestAt = -100;
        ++ticket;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (ModulePlanner.active() || !WorkshopDock.visible() || mc.level == null || mc.player == null) {
            selected = null;
            previous = null;
            return;
        }
        var player = mc.player;
        var pos = WorkshopTarget.blockPosition(mc);
        boolean pinned = pos != null;
        if (pos == null) pos = WorkshopPicking.target();
        if (pos != null && pos.getY() > WorkshopCutaway.ceiling()) {
            selected = null;
            previous = null;
            return;
        }
        var type = pos != null && WorkshopPicking.loaded(mc.level, pos)
                ? PortStencil.of(mc.level.getBlockState(pos)) : null;
        if (pos == null || type == null || !player.isWithinBlockInteractionRange(pos, 0)) {
            selected = null;
            previous = null;
            return;
        }
        if (selected == null || selected.type != type || !selected.pos.equals(pos) || selected.level != mc.level) {
            selected = new Target(mc.level, pos, type);
            previous = null;
            ++ticket;
        }
        selected.refreshLabels();
        if (selected.pinned != pinned) {
            selected.pinned = pinned;
            // Ignore a late hover-only answer after selection and vice versa.
            ++ticket;
            selected.reading(Reading.NONE);
            selected.caption = null;
            selected.configuring = false;
            selected.dwell = 0;
            previous = null;
        }
        // A sweep over a factory full of adjacent machines is not an inspection.
        // Pinning with Ctrl+click is immediate, pointing waits a fifth of a second.
        if (!pinned && selected.dwell < 4 && ++selected.dwell < 4) return;
        int now = player.tickCount;
        if (selected.wiring != null && now - selected.refreshed > MAX_AGE) {
            selected.wiring = null;
            previous = null;
        }
        boolean first = selected.wiring == null || selected.dwell == 0;
        if (now - requestAt < (first ? 4 : POLL) && now >= requestAt) return;
        selected.dwell = 4;
        requestAt = now;
        ClientPacketDistributor.sendToServer(new PortReadout.Probe(pos, ticket, type.ordinal(), 0, pinned));
    }

    private static int action(double x, double y) {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        if (previous == null || selected == null || !selected.pinned || selected.wiring == null
                || !WorkshopDock.visible() || previousPlan != CameraController.planning()
                || window.getGuiScaledWidth() != previousWidth || window.getGuiScaledHeight() != previousHeight
                || !selected.present(mc) || mc.player.tickCount - selected.refreshed > MAX_AGE
                || !selected.pos.equals(WorkshopTarget.blockPosition(mc))) return InspectorLayout.NONE;
        return previous.at(x,y);
    }

    static boolean contains(double x, double y) { return action(x,y) != InspectorLayout.NONE; }

    static boolean click(double x, double y) {
        int index = action(x,y);
        var target = selected;
        if (index == InspectorLayout.NONE || target == null) return false;
        if (index == InspectorLayout.SWITCH) {
            target.configuring = !target.configuring;
            previous = null;
            return true;
        }
        if (index == InspectorLayout.PANEL) {
            // Match the label the player clicked, even if the next batch has
            // just started. Redrawing a different target invalidates previous.
            index = previousFocus == null ? 0 : Math.max(0,target.type.roles().indexOf(previousFocus));
        }
        ClientPacketDistributor.sendToServer(new PortReadout.Probe(target.pos, ++ticket,
                target.type.ordinal(), index + 1));
        return true;
    }

    static boolean active() { return selected != null && selected.wiring != null; }

    static boolean targets(@Nullable BlockPos pos) {
        return selected != null && selected.wiring != null && selected.pos.equals(pos);
    }

    static @Nullable MachinePorts wiring(BlockPos pos) {
        var target = selected;
        var mc = Minecraft.getInstance();
        if (target == null || !target.pos.equals(pos) || !target.present(mc)
                || pos.getY() > WorkshopCutaway.ceiling() || mc.player.tickCount-target.refreshed > MAX_AGE) return null;
        return target.wiring;
    }

    static @Nullable Focus focus(GuiGraphicsExtractor g) {
        var target = selected;
        if (target == null || target.wiring == null || !WorkshopDock.visible()
                || !target.present(Minecraft.getInstance()) || target.pos.getY() > WorkshopCutaway.ceiling()) return null;
        var projection = PlantProjection.current(g);
        if (projection == null) return null;
        var anchor = projection.project(Vec3.atCenterOf(target.pos));
        if (anchor == null) return null;
        return new Focus(anchor.x(), anchor.y(), clearance(g.guiHeight(), anchor.distance()), g.guiHeight());
    }

    private static int clearance(int height, double distance) {
        return Math.clamp((int)Math.round(1.2 * height / Math.max(1, distance)), 12, 42);
    }

    private static Component line(String id, Object... args) {
        return Component.translatable("factory.veilmatics." + id,args);
    }

    private record Caption(int mode, @Nullable Role fault, boolean identified, Component head,
                           @Nullable Component product, @Nullable Component power) {
        int lines() { return 1 + (product == null ? 0 : 1) + (power == null ? 0 : 1); }

        int width(Font font, boolean pinned) {
            int title = font.width(head) + (pinned ? 19 : 0);
            return 11 + Math.max(title, Math.max(product == null ? 0 : font.width(product) + 11,
                    power == null ? 0 : font.width(power) + 11));
        }

        Component full() {
            var text = head.copy();
            if (product != null) text.append("\n").append(product);
            if (power != null) text.append("\n").append(power);
            return text;
        }
    }

    private static InspectorLayout.Pin[] pins(PlantProjection projection, Vec3 center,
                                             PlantProjection.Point anchor, Target target) {
        if (!target.configuring || !target.pinned || target.wiring == null) return InspectorLayout.CLOSED;
        var pins = new InspectorLayout.Pin[target.labels.length];
        for (int i=0; i<pins.length; ++i) {
            var side = target.wiring.side(target.type.roles().get(i));
            var face = projection.project(center.relative(side,.53));
            if (face == null) face = anchor;
            Vec3 eye = projection.eye();
            boolean front = (eye.x-center.x)*side.getStepX() + (eye.y-center.y)*side.getStepY()
                    + (eye.z-center.z)*side.getStepZ() > .5;
            pins[i] = new InspectorLayout.Pin(face.x(),face.y(),side.ordinal(),front);
        }
        return pins;
    }

    static void draw(GuiGraphicsExtractor g, FactorySpace space) {
        var target = selected;
        var old = previous;
        previous = null;
        var mc = Minecraft.getInstance();
        if (target == null || target.wiring == null || !target.present(mc)
                || target.pos.getY() > WorkshopCutaway.ceiling()
                || mc.player.tickCount - target.refreshed > MAX_AGE) return;
        var projection = PlantProjection.current(g);
        if (projection == null) return;
        var center = Vec3.atCenterOf(target.pos);
        var anchor = projection.project(center);
        if (anchor == null) return;
        int x = anchor.x(), y = anchor.y(), radius = clearance(g.guiHeight(),anchor.distance());
        int mode = target.mode();
        Role fault = target.faultPort(mode);
        boolean config = target.configuring;
        int ink = switch (mode) {
            case ProcessBuffer.IDLE, ProcessBuffer.PAUSED -> 0xFFB6CED1;
            case ProcessBuffer.NO_STOCK, ProcessBuffer.DRY, ProcessBuffer.UNPOWERED, ProcessBuffer.JAMMED -> ALERT;
            default -> MINT;
        };
        var caption = config ? SOCKETS : target.describe(mode,fault,FactoryLabels.identifies(target.pos));
        var points = pins(projection,center,anchor,target);
        double mx = CameraController.cursorX(), my = CameraController.cursorY();
        if (g.guiWidth()!=previousWidth || g.guiHeight()!=previousHeight || previousPlan!=CameraController.planning())
            old = null;
        var layout = InspectorLayout.arrange(space,x,y,radius,caption.width(mc.font,target.pinned),
                caption.lines(),target.pinned,points,old,mx,my);
        if (layout == null) return;
        int hover = layout.at(mx,my);
        if (layout.keys().length == 0) FactoryLabels.leader(g,space,layout.label(),x,y,ink);
        else for (int i=0; i<points.length; ++i) {
            var key = layout.keys()[i];
            var pin = points[i];
            if (key.hits(pin.x(),pin.y())) continue;
            // If the machine itself is beneath a toolbar avoid six long
            // crossing wires. Illuminate only the selected one at that scale.
            if (hover != i && !key.touches(pin.x(),pin.y(),1,1,46)) continue;
            var role = target.type.roles().get(i);
            FactoryLabels.leader(g,space,key,pin.x(),pin.y(),MachineRoleLabels.color(target.type,role));
        }
        plate(g,layout,caption,ink,hover,target.type);
        for (int i = 0; i < layout.keys().length; ++i) {
            var key = layout.keys()[i];
            var role = target.type.roles().get(i);
            int color = MachineRoleLabels.color(target.type,role);
            boolean front = points[i].front();
            boolean stopped = MachineRoleLabels.fault(target.type,mode,role,fault);
            int left = key.x(), top = key.y(), right = key.right(), bottom = key.bottom();
            g.fill(left,top+1,right,bottom-1,hover == i ? 0xFF285154 : PANEL);
            g.fill(left+1,top,right-1,top+1,hover == i ? PAPER : front ? color : 0xFF566D74);
            g.fill(left+1,bottom-1,right-1,bottom,front ? 0xFF172731 : color);
            SocketGlyph.of(target.type,role).draw(g, left+(key.w()-7)/2, top+(key.h()-7)/2, color);
            if (stopped) {
                g.fill(right-3,top,right,top+5,0xFF552F1E);
                g.fill(right-2,top,right,top+3,ALERT);
                g.fill(right-2,top+4,right,top+5,PAPER);
            }
        }
        previousWidth = g.guiWidth();
        previousHeight = g.guiHeight();
        previousPlan = CameraController.planning();
        previousFocus = config ? null : MachineRoleLabels.focused(target.type, mode, fault);
        previous = layout;
        Component detail = null;
        if (hover >= 0) {
            var role = target.type.roles().get(hover);
            var side = target.wiring.side(role);
            var local = PortPlan.local(target.wiring.front(),side);
            detail = target.labels[hover].copy().append("  ·  ").append(SIDES.get(side))
                    .append("\n").append(line("inspect",MachineRoleLabels.relative(local)));
            ink = MachineRoleLabels.color(target.type,role);
        } else if (hover == InspectorLayout.SWITCH) detail = line(config ? "close_ports" : "show_ports");
        else if (hover == InspectorLayout.PANEL) {
            var hint = previousFocus == null ? line("details") : line("focus",
                    MachineRoleLabels.name(target.type, previousFocus), SIDES.get(target.wiring.side(previousFocus)));
            detail = layout.label().w() < caption.width(mc.font,true) ? caption.full().copy().append("\n").append(hint) : hint;
        }
        if (detail != null) expanded(g,space,detail,ink,(int)mx,(int)my,x,y,radius);
    }

    private static void plate(GuiGraphicsExtractor g, InspectorLayout layout, Caption caption,
                              int ink, int hover, PortStencil machine) {
        var b = layout.label();
        var toggle = layout.toggle();
        int x = b.x(), y = b.y();
        g.fill(x,y,b.right(),b.bottom(),hover == InspectorLayout.PANEL ? 0xF622343A : PANEL);
        if (b.w() > 17) {
            g.fill(x,y+3,x+2,b.bottom()-3,ink);
            int width = b.w()-11-(toggle == null ? 0 : 19);
            WorkshopHud.text(g,caption.head,x+6,y+4,width,ink);
            if (caption.product != null) {
                y += 11;
                SocketGlyph.PRODUCT.draw(g,x+6,y+4,MINT);
                WorkshopHud.text(g,caption.product,x+17,y+4,b.w()-22,PAPER);
            }
            if (caption.power != null) {
                y += 11;
                var arrow = machine.roles().contains(Role.POWER_OUT) ? SocketGlyph.POWER_OUT : SocketGlyph.POWER;
                arrow.draw(g,x+6,y+4,ALERT);
                WorkshopHud.text(g,caption.power,x+17,y+4,b.w()-22,PAPER);
            }
        }
        if (toggle == null) return;
        int left = toggle.x(), top = toggle.y();
        boolean active = layout.keys().length > 0;
        int tone = active ? MINT : PAPER;
        g.fill(left,top,toggle.right(),toggle.bottom(),hover == InspectorLayout.SWITCH ? 0xFF315E5A : 0xFF25373F);
        // Three terminal studs attached to a busbar, not a text-only action.
        for (int i=0; i<3; ++i) {
            int row = top + 3 + 4*i;
            g.fill(left+4,row+1,left+13,row+2,0xFF94AEA9);
            int stud = left + ((i==1)^active ? 9 : 5);
            g.fill(stud,row,stud+3,row+3,tone);
        }
    }

    /// Hover, never a new permanent strip. This note has no hitbox and only
    /// appears in a vacant pocket next to the original, unchanged pin.
    private static void expanded(GuiGraphicsExtractor g, FactorySpace space, Component detail,
                                 int ink, int mx, int my, int x, int y, int gap) {
        var font = Minecraft.getInstance().font;
        int pixels = font.width(detail);
        for (int measure = Math.min(160, pixels); measure >= Math.min(64, pixels); measure -= 24) {
            var lines = font.split(detail, measure);
            if (lines.size() > 5) return;
            int width = 0;
            for (var line : lines) width = Math.max(width, font.width(line));
            var box = space.detail(mx, my, width+11, 6 + 11*lines.size(), x, y, gap);
            if (box == null || !box.touches(mx, my, 1, 1, 78)) continue;
            g.fill(box.x(),box.y(),box.right(),box.bottom(),0xFA101E26);
            g.fill(box.x(),box.y()+2,box.x()+2,box.bottom()-2,ink);
            int top = box.y()+4;
            for (var line : lines) {
                g.text(font,line,box.x()+6,top,PAPER,false);
                top += 11;
            }
            space.reserve(box);
            return;
        }
    }
}
