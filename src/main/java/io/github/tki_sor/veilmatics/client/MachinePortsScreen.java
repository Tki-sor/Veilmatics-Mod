package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MachinePortsScreen extends AbstractContainerScreen<MachinePortsMenu> implements WorkshopSurface {
    private static final int PAPER=0xFFF5E5BE, MARK=0xFF74DFC3, MUTED=0xFF92A8AD,
            DARK=0xFF0B141A, BODY=0xFF121D22, RIM=0xFF476069, RAISED=0xFF233941;
    private final List<Key> keys = new ArrayList<>();
    private @Nullable MachinePorts live;
    private @Nullable PortPlan previous;
    private @Nullable Key recall;
    private @Nullable Key example;
    private @Nullable PortPlan profile;
    private @Nullable Role picked;
    private final PressGauge pressGauge = new PressGauge();
    private int copied;
    private final int[] displayed = new int[4];
    private @Nullable Role offered;
    private boolean instruments;
    private int mark = -1, grabToken = -1;
    private int shownRecipe = -1;
    private final HydraulicBench bench = new HydraulicBench();

    public MachinePortsScreen(MachinePortsMenu menu, Inventory inventory, Component title) {
        super(menu,inventory,title,244,166);
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN,
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"machine_ports"),
                () -> (MenuScreens.ScreenConstructor<MachinePortsMenu,MachinePortsScreen>) MachinePortsScreen::new);
    }

    private static Component word(String key) {
        return Component.translatable("machine_ports.veilmatics."+key);
    }

    @Override protected void init() {
        super.init();
        offered = null;
        keys.clear();
        mark = -1;
        shownRecipe = -1;
        recall = example = null;
        profile = null;
        sync();
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (copied != 0) copied -= Integer.signum(copied);
        sync();
    }

    private void sync() {
        var ports = menu.ports();
        if (ports == null) return;
        live = ports;
        var type = ports.type();
        if (type == null) return;
        if (type == PortStencil.SALVAGE) bench.salvage.sync(menu);
        if (keys.isEmpty()) {
            if (picked == null) {
                instruments = HydraulicBench.supports(type) && !menu.directPort();
                int row = menu.initialRow();
                picked = type.roles().get(row < type.roles().size() ? row : 0);
            }
            if (HydraulicBench.supports(type)) {
                tab(131, true, "tab.instruments");
                tab(184, false, "tab.ports");
                if (type == PortStencil.SALVAGE) {
                    for (var pad : bench.salvage.controls()) {
                        var key = key(InstrumentArea.INSET_X + pad.x(), InstrumentArea.INSET_Y + pad.y(),
                                pad.width(), pad.height(), pad.name(), () -> {
                                    int token = bench.salvage.press(menu, pad);
                                    if (token >= 0 && minecraft.gameMode != null)
                                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, token);
                                    sync();
                                });
                        key.instrumentKey = true;
                        key.salvage = pad;
                        key.enabled = () -> menu.editable() && bench.salvage.enabled(pad);
                    }
                }
                if (type == PortStencil.BLAST) {
                    for (int j = 0; j < 2; ++j) {
                        int position = j;
                        var lever = key(InstrumentArea.INSET_X + 99 + j * 51,InstrumentArea.INSET_Y + 3,49,15,
                                word(j == 0 ? "blast.rated" : "blast.gentle"),() -> {
                                    int ticket = menu.requestBlast(position == 1);
                                    if (ticket >= 0 && minecraft.gameMode != null)
                                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,ticket);
                                });
                        lever.blast = j;
                        lever.instrumentKey = true;
                        lever.enabled = menu::editable;
                    }
                }
                if (type == PortStencil.RELAY) {
                    for (var gear : RelayGear.values()) {
                        var control = key(InstrumentArea.INSET_X + gear.ordinal() * RelayConsole.WIDTH,
                                InstrumentArea.INSET_Y + RelayConsole.TRACK, RelayConsole.WIDTH, 31,
                                RelayPumpBlock.rating(gear), () -> changeGear(gear));
                        control.instrumentKey = true;
                        control.gear = gear;
                        control.enabled = menu::editable;
                    }
                }
                if (type == PortStencil.TANK) {
                    var lower = key(11,142,19,17,word("lower"),() -> moveMark(menu.floorBuckets() - 1));
                    lower.instrumentKey = true;
                    lower.enabled = () -> menu.editable() && menu.floorBuckets() > 0;
                    var raise = key(73,142,19,17,word("raise"),() -> moveMark(menu.floorBuckets() + 1));
                    raise.instrumentKey = true;
                    raise.enabled = () -> menu.editable() && menu.floorBuckets() < ReserveValve.STEPS;
                }
            }
            int y = 29;
            for (var role : type.roles()) {
                var key = key(8,y,109,16,MachineRoleLabels.name(type,role), () -> picked = role);
                key.role = role;
                y += 17;
            }
            if (type == PortStencil.WEIR) {
                for (int i=0; i<4; i++) {
                    int target=i;
                    var k=key(9+27*i,113,26,16,WeirGauge.setting(i),() -> changeMark(target));
                    k.stop=i;
                    k.enabled=menu::editable;
                }
            }
            if (type == PortStencil.DRUM) {
                for (int mode=0;mode<3;mode++) {
                    int policy=mode;
                    var window=key(8+mode*37,107,35,18,DrumGauge.policy(policy),() -> {
                        int ticket=menu.requestPolicy(policy);
                        if (ticket>=0 && minecraft.gameMode!=null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,ticket);
                    });
                    window.valve=policy;
                    window.enabled=menu::editable;
                }
            }
            if (type == PortStencil.VALVE) {
                var swap = key(8, 113, 109, 17, word("valve.swap"),
                        () -> submit(PortPlan.of(ShuttleValveBlock.reverse(live))));
                swap.enabled = () -> menu.editable() && live.side(Role.PRODUCT) != live.side(Role.BYPRODUCT);
            }
            face(151,38,Direction.UP);
            face(124,65,Direction.WEST);
            face(151,65,Direction.NORTH);
            face(178,65,Direction.EAST);
            face(205,65,Direction.SOUTH);
            face(151,92,Direction.DOWN);
            // Bind to the armed drawing at open, not to the nearest block; the user
            // explicitly chooses this one machine. The copied plan is never replaced.
            profile = BankProjection.profile(type);
            boolean survey = profile != null;
            int width = survey ? 43 : 53;
            key(8,139,width,19,word("save"),() -> copied = PortNotebook.keep(PortPlan.of(live)) ? 35 : -35);
            recall = key(survey ? 54 : 64,139,width,19,word("apply"),() -> submit(PortNotebook.get(type)));
            recall.enabled = () -> menu.editable() && PortNotebook.get(type) != null;
            if (survey) {
                example = key(100,139,width,19,word("example"),() -> submit(profile));
                example.enabled = () -> menu.editable() && profile != null && !profile.equals(PortPlan.of(live));
            }
            var undo = key(survey ? 146 : 124,139,width,19,word("undo"),() -> submit(previous));
            undo.enabled = () -> menu.editable() && previous != null && !previous.equals(PortPlan.of(live));
            var reset = key(survey ? 192 : 180,139,survey ? 44 : 56,19,word("reset"),() -> submit(PortPlan.of(new MachinePorts(type,live.front(),0))));
            reset.enabled = () -> menu.editable() && live.overrides() != 0;
        }
        for (var key : keys) {
            if (key.role != null && menu.recipe() != shownRecipe)
                key.setMessage(MachineRoleLabels.name(type, key.role, menu.recipe()));
            key.refresh();
        }
        shownRecipe = menu.recipe();
        if (!menu.editable() || mark >= 0 && menu.requestFloor(0) != grabToken) mark = -1;
    }

    public boolean showingInstruments() { return instruments; }
    public boolean draggingFloat() { return mark >= 0; }

    private void tab(int x, boolean instrumentKey, String label) {
        var button = key(x,3,51,20,word(label),() -> {
            instruments = instrumentKey;
            bench.salvage.open = false;
            mark = -1;
            copied = 0;
            sync();
        });
        button.isTab = true;
        button.instrumentKey = instrumentKey;
    }

    private void changeGear(RelayGear next) {
        if (minecraft.gameMode == null || menu.relayGear() == next.ordinal()) return;
        int token = menu.requestGear(next.ordinal());
        if (token >= 0) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,token);
    }

    private void moveMark(int next) {
        if (minecraft.gameMode == null || !menu.editable() || next == menu.floorBuckets()) return;
        int token = menu.requestFloor(next);
        if (token >= 0) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,token);
    }

    private void changeMark(int target) {
        if (minecraft.gameMode == null || target == menu.weirMark()) return;
        int command = menu.requestMark(target);
        if (command >= 0) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,command);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!instruments && clickPocket(event)) return true;
        if (instruments && event.isLeftMouse() && live != null && !bench.salvage.open) {
            var site = ForgingBench.target(live.type(), event.x() - leftPos - InstrumentArea.INSET_X,
                    event.y() - topPos - InstrumentArea.INSET_Y);
            if (site != null) {
                picked = site;
                instruments = false;
                copied = 0;
                sync();
                return true;
            }
        }
        if (instruments && menu.machine() == PortStencil.TANK && menu.editable() && event.isLeftMouse()
                && HydraulicBench.overGauge(event.x() - leftPos,event.y() - topPos)) {
            grabToken = menu.requestFloor(0);
            mark = HydraulicBench.markAt(event.y() - topPos);
            return true;
        }
        return super.mouseClicked(event,twice);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (mark < 0 || !event.isLeftMouse()) return super.mouseDragged(event,dx,dy);
        mark = HydraulicBench.markAt(event.y() - topPos);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (mark < 0 || !event.isLeftMouse()) return super.mouseReleased(event);
        mark = -1;
        // Dragging paints a local preview. Releasing over the glass issues one checked command.
        if (instruments && menu.requestFloor(0) == grabToken
                && HydraulicBench.overGauge(event.x() - leftPos,event.y() - topPos))
            moveMark(HydraulicBench.markAt(event.y() - topPos));
        return true;
    }

    private void submit(@Nullable PortPlan next) {
        if (next == null || live == null || !menu.editable() || minecraft.gameMode == null) return;
        var current = PortPlan.of(live);
        if (current.equals(next)) return;
        previous = current;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,menu.request(next));
    }

    // A loose valve has no built-in front. Use the same cardinal letters as
    // the sighting overlay instead of pretending the room has a fixed front.
    private static Component faceLabel(PortStencil machine, Direction side) {
        return machine == PortStencil.VALVE ? Component.translatable("factory.veilmatics.side." + side.getName())
                : MachineRoleLabels.relative(side);
    }

    private void face(int x,int y,Direction local) {
        var key = key(x,y,26,26,faceLabel(live.type(),local),
                () -> submit(PortPlan.of(live.with(picked,PortPlan.world(live.front(),local)))));
        key.side = local;
        key.enabled = menu::editable;
    }

    private Key key(int x,int y,int w,int h,Component caption,Runnable action) {
        var button = new Key(leftPos+x,topPos+y,w,h,caption,action);
        keys.add(addRenderableWidget(button));
        return button;
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        offered = null;
        super.extractBackground(g);
        int x = leftPos, y = topPos;
        g.fill(x+2,y+3,x+246,y+169,0x66000000);
        g.fill(x,y,x+244,y+166,BODY);
        g.outline(x,y,244,166,RIM);
        g.fill(x+1,y+1,x+243,y+23,RAISED);
        g.fill(x+2,y+23,x+242,y+24,DARK);
        g.item(menu.displayItem(),x+7,y+4);
        WorkshopHud.text(g,title,x+26,y+8,95,PAPER);
        if (live == null) return;
        if (instruments) {
            bench.draw(g,menu,x,y,mark);
            return;
        }
        g.fill(x+7,y+134,x+237,y+135,RIM);
        g.fill(x+120,y+27,x+121,y+131,DARK);
        g.fill(x+124,y+29,x+235,y+129,DARK);
        for (int line=128;line<234;line+=6) for (int j=32;j<129;j+=6)
            g.fill(x+line,y+j,x+line+1,y+j+1,0xFF23383E);
        var status = !menu.editable() ? word("locked") : copied != 0 ? word(copied > 0 ? "copied" : "failed") : word("headline");
        if (!HydraulicBench.supports(live.type()))
            g.text(font,status,x+235-font.width(status),y+8,copied < 0 ? 0xFFF48B66 : MARK,false);
        if (live.type() == PortStencil.VALVE) valve(g, live, x + 8, y + 81);
        if (live.type() == PortStencil.LADLE) LadleGauge.draw(g, font, menu, x + 8, y + 67);
        if (live.type() == PortStencil.GRAVITY) WeightGauge.draw(g, menu, x + 8, y + 66);
        if (live.type() == PortStencil.RUNNER) RunnerGauge.draw(g, font, menu, x + 8, y + 81);
        if (live.type() == PortStencil.WEIR) WeirGauge.draw(g,font,menu,x+8,y+81);
        if (live.type() == PortStencil.SOLAR) SolarGauge.draw(g, font, menu, x + 8, y + 66);
        if (live.type() == PortStencil.DRUM) DrumGauge.draw(g,font,menu,x+8,y+50);
        if (live.type() == PortStencil.CRANK) CrankGauge.draw(g, font, menu, x + 8, y + 66);
        if (live.type() == PortStencil.THROTTLE) ImpulseGauge.draw(g, font, menu, x + 8, y + 66);
        if (live.type() == PortStencil.EXHAUST) ImpulseGauge.bank(g, font, menu, x + 8, y + 66);
        if (live.type() == PortStencil.PRESS && menu.editable())
            pressGauge.draw(g, font, menu.programCode(), x + 8, y + 66);
        if (live.type().roles().contains(Role.POWER) || live.type().roles().contains(Role.POWER_OUT)) {
            int demand = menu.demandW();
            var power = EngineeringUnits.power(menu.watts());
            g.text(font,power,x+127,y+119,demand > menu.watts() ? 0xFFF2AB59 : MUTED,false);
            if (g.mouseX() >= x+124 && g.mouseX() < x+173 && g.mouseY() >= y+117 && g.mouseY() < y+130) {
                var readout = new ArrayList<Component>();
                readout.add(Component.translatable("machine_ports.veilmatics.actual",power));
                if (demand > 0) readout.add(Component.translatable("machine_ports.veilmatics.demand",EngineeringUnits.power(demand)));
                if (menu.storedJ() > 0) readout.add(Component.translatable("machine_ports.veilmatics.buffer",EngineeringUnits.energy(menu.storedJ())));
                g.setComponentTooltipForNextFrame(font,readout,g.mouseX(),g.mouseY());
            }
        }
        if (picked != null) {
            var watch = picked;
            for (var key : keys) if (key.role != null && key.isHovered()) watch = key.role;
            if (menu.occupied(watch)) showHatch(g,watch,x+181,y+31);
            var side = live.side(picked);
            var cardinal = word("world."+side.getName());
            g.text(font,cardinal,x+231-font.width(cardinal),y+119,MachineRoleLabels.color(live.type(), picked),false);
        }
    }

    /// The switch-contact drawing is driven by the same pilot bit as the in-world plunger.
    /// Port previews don't move the physical contact before the server accepts the edit.
    private void valve(GuiGraphicsExtractor g, MachinePorts ports, int x, int y) {
        boolean shifted = menu.programCode() != 0;
        Role active = shifted ? Role.BYPRODUCT : Role.PRODUCT;
        int a = MachineRoleLabels.color(PortStencil.VALVE, Role.PRODUCT);
        int b = MachineRoleLabels.color(PortStencil.VALVE, Role.BYPRODUCT);
        boolean shut = ports.side(active) == ports.side(Role.WATER);
        int steel = 0xFF405760, link = shut ? steel : shifted ? b : a;
        g.fill(x, y, x + 109, y + 30, DARK);
        g.text(font, Component.literal("C"), x + 4, y + 11, PAPER, false);
        g.fill(x + 13, y + 13, x + 31, y + 17, shut ? steel : 0xFFDFDBB5);
        for (int branch = 0; branch < 2; branch++) {
            int ink = branch == 0 ? a : b;
            int line = y + 8 + 14 * branch;
            boolean in = (branch != 0) == shifted;
            g.fill(x + 53, line - 2, x + 64, line + 2, in ? link : steel);
            g.text(font, Component.literal(branch == 0 ? "A" : "B"), x + 67, line - 4, ink, false);
            if (in) {
                Component label = word(shut ? "valve.closed" : "valve.open");
                WorkshopHud.text(g, label, x + 76, line - 4, 31, shut ? 0xFFFF8265 : ink);
            }
        }
        for (int i = 0; i <= 7; i++) {
            int centre = y + 15 + (shifted ? i : -i);
            g.fill(x + 30 + 3*i, centre - 2, x + 34 + 3*i, centre + 2, link);
        }
        if (shut) {
            g.fill(x + 19, y + 10, x + 25, y + 20, 0xFF171D22);
            g.fill(x + 21, y + 10, x + 23, y + 20, 0xFFFF8265);
        }
        g.fill(x + 27, y + 11, x + 35, y + 19, 0xFFAE6443);
        g.fill(x + 28, y + 11, x + 34, y + 17, 0xFFF2BF76);
        if (g.mouseX() >= x && g.mouseX() < x + 109 && g.mouseY() >= y && g.mouseY() < y + 30) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    word(shifted ? "valve.powered" : "valve.spring"), word("valve.shutoff")), g.mouseX(), g.mouseY());
        }
    }

    /// Tapping a role already controls the socket map. Use the gap above
    /// its east/south tiles for the *actual* goods waiting at that socket.
    private void showHatch(GuiGraphicsExtractor g, Role role, int x, int y) {
        offered = role;
        java.util.Arrays.fill(displayed, -1);
        for (int slot = 0; slot < MachinePortsMenu.stagedSlots(role); ++slot) {
            var stack = menu.staged(role,slot);
            if (stack.isEmpty()) continue;
            // Physical pockets do not jump under the pointer if a neighbouring
            // item leaves the machine between drawing and clicking.
            int u = x + 27 * (slot % 2), v = y + 16 * (slot / 2);
            boolean pointed = g.mouseX() >= u && g.mouseX() < u + 27 && g.mouseY() >= v && g.mouseY() < v + 16;
            if (pointed && picked == role && minecraft.player != null) {
                boolean fits = MachinePortsMenu.hasRoom(minecraft.player, stack);
                int color = fits ? MARK : 0xFFF2AB59;
                g.fill(u,v,u+26,v+16,RAISED);
                g.fill(u,v+15,u+26,v+16,color);
                var label = pocketLabel(role,slot,stack.getCount());
                var lines = List.<Component>of(
                        stack.getHoverName().copy().append(" × " + stack.getCount()),
                        label,
                        word(fits ? "take_slot" : "bag_full").copy().withColor(color & 0xFFFFFF));
                g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
            }
            g.item(stack,u,v);
            g.text(font,Integer.toString(stack.getCount()),u+16,v+4,PAPER,false);
            displayed[slot] = menu.pickup(role,slot);
        }
    }

    private Component pocketLabel(Role role, int slot, int count) {
        if (live == null) return Component.empty();
        var side = word("world."+live.side(role).getName());
        var label = side.copy().append(" · ");
        boolean alert;
        if (role == Role.PRODUCT || role == Role.BYPRODUCT) {
            var state = menu.outletWait(role);
            alert = state != MachinePortsMenu.OutletWait.QUEUED;
            label.append(Component.translatable(state.label()));
        } else {
            int limit = menu.inputLimit(role,slot);
            alert = limit == 0;
            if (alert) label.append(word("old_stock"));
            else if (limit == 1) label.append(word("in_reserve"));
            else label.append(Component.translatable("machine_ports.veilmatics.staged", count,limit));
        }
        return label.withColor(alert ? 0xF2AB59 : MUTED & 0xFFFFFF);
    }

    private boolean clickPocket(MouseButtonEvent event) {
        int x = (int) Math.floor(event.x()) - leftPos - 181;
        int y = (int) Math.floor(event.y()) - topPos - 31;
        if (event.isLeftMouse() && offered != null && offered == picked && x >= 0 && x < 54 && y >= 0 && y < 32) {
            int i = x / 27 + 2 * (y / 16);
            int receipt = displayed[i];
            if (receipt >= 0 && receipt == menu.pickup(offered, i) && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,receipt);
                displayed[i] = -1;
            }
            return true;
        }
        return false;
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}

    private MachinePorts preview() {
        if (live != null && profile != null && example != null && example.active && example.isHovered())
            return profile.facing(live.front());
        if (live != null && recall != null && recall.active && recall.isHovered()) {
            var plan = PortNotebook.get(live.type());
            if (plan != null) return plan.facing(live.front());
        }
        return live;
    }

    private final class Key extends Button.Plain {
        BooleanSupplier enabled = () -> true;
        boolean isTab, instrumentKey;
        int stop = -1;
        int valve=-1, blast=-1;
        SalvagePicker.@Nullable Pad salvage;
        @Nullable RelayGear gear;
        @Nullable Direction side;
        @Nullable Role role;

        Key(int x,int y,int w,int h,Component message,Runnable action) {
            super(x,y,w,h,message,ignored -> action.run(),DEFAULT_NARRATION);
        }

        void refresh() {
            visible = isTab || instrumentKey == instruments && (salvage == null || bench.salvage.visible(salvage));
            active = visible && enabled.getAsBoolean();
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            var ports = preview();
            if (ports == null) return;
            int x=getX(), y=getY(), w=getWidth(), h=getHeight();
            if (salvage != null) {
                bench.salvage.draw(g, menu, salvage, x, y, isHovered() || isFocused());
                return;
            }
            if (stop >= 0) {
                WeirGauge.detent(g,font,x,y,stop,stop==menu.weirMark(),isHovered()||isFocused());
                return;
            }
            if (valve>=0) {
                DrumGauge.key(g,font,valve,x,y,w,h,menu.drumPolicy()==valve,isHovered() || isFocused(),active);
                return;
            }
            if (gear != null) {
                RelayConsole.detent(g,x,y,gear,gear.ordinal() == menu.relayGear(),isHovered() || isFocused(),active);
                return;
            }
            if (isTab) {
                boolean chosen = instruments == instrumentKey;
                if (isHovered() || isFocused()) g.fill(x,y,x+w,y+h,0xFF355059);
                var label = !instrumentKey && !menu.editable() ? word("tab.locked")
                        : !instrumentKey && chosen && copied != 0 ? word(copied > 0 ? "tab.saved" : "tab.failed") : getMessage();
                int ink = !instrumentKey && copied < 0 ? 0xFFF48B66 : chosen ? MARK : MUTED;
                g.text(font,font.plainSubstrByWidth(label.getString(),w-2),
                        x + Math.max(1,(w-font.width(label))/2), y + 5,ink,false);
                if (chosen) g.fill(x+3,y+h-2,x+w-3,y+h,ink);
                return;
            }
            boolean selected = blast >= 0 ? menu.blastGentle() == (blast == 1)
                    : role != null ? picked == role
                    : side != null && picked != null && PortPlan.local(ports.front(),ports.side(picked)) == side;
            int ink = !active ? MUTED : selected ? MARK : PAPER;
            int color = role == null ? MARK : MachineRoleLabels.color(ports.type(), role);
            boolean pointed = isHovered() || isFocused();
            g.fill(x,y,x+w,y+h,pointed && active ? 0xFF37555D : selected ? 0xFF224344 : role == null ? RAISED : DARK);
            if (selected || pointed && active) g.outline(x,y,w,h,selected ? color : RIM);
            if (role != null) {
                var checked = menu.faultPort();
                boolean stopped = MachineRoleLabels.fault(ports.type(),menu.mode(),role,checked);
                SocketGlyph.of(ports.type(),role).draw(g,x+5,y+4,color);
                if (stopped) {
                    g.fill(x+1,y+3,x+3,y+9,0xFFFFB475);
                    g.fill(x+1,y+11,x+3,y+13,0xFFFFB475);
                }
                if (menu.occupied(role)) g.fill(x+5,y+12,x+12,y+14,color);
                var mark = faceLabel(ports.type(), PortPlan.local(ports.front(),ports.side(role)));
                int span = Math.min(39, font.width(mark)), room = w-23-span;
                WorkshopHud.text(g,getMessage(),x+15,y+4,room,ink);
                WorkshopHud.text(g,mark,x+w-span-4,y+4,span,ports.side(role) != live.side(role) ? MARK : MUTED);
                boolean paired = (role == Role.FEED || role == Role.REAGENT)
                        && (ports.type() == PortStencil.ELECTROLYSIS || ports.type() == PortStencil.ASSEMBLER)
                        && ports.side(Role.FEED) == ports.side(Role.REAGENT);
                if (isHovered() && (stopped || paired || font.width(getMessage()) > room || font.width(mark) > span)) {
                    var lines = new ArrayList<Component>();
                    if (stopped) {
                        var cause = menu.outletWait(role);
                        // Preview arrows can differ from the last real handoff.
                        // Never label a proposed face with the old blockage.
                        if (cause != MachinePortsMenu.OutletWait.QUEUED && live.side(role) == ports.side(role))
                            lines.add(Component.translatable(cause.label()).withColor(0xFFB475));
                        else lines.add(MachineRoleLabels.status(ports.type(),menu.mode(),checked)
                                .copy().withColor(0xFFB475));
                    }
                    lines.add(getMessage().copy().append(" · ").append(mark));
                    if (paired) lines.add(word("paired_inlet").copy().withColor(0x8ADED0));
                    g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
                }
            } else {
                if (this == example && isHovered()) {
                    var line = word(!menu.editable() ? "locked" : active ? "example.use" : "example.same");
                    g.setComponentTooltipForNextFrame(font, List.of(line), g.mouseX(), g.mouseY());
                }
                var label = getMessage();
                g.text(font,label,x+(w-font.width(label))/2,y+(h-8)/2-(side == null ? 0 : 2),ink,false);
                if (side == null) return;
                int pos=x+3;
                for (var r : ports.type().roles()) {
                    if (PortPlan.local(ports.front(),ports.side(r)) != side) continue;
                    g.fill(pos,y+19,pos+3,y+22,MachineRoleLabels.color(ports.type(), r));
                    pos += 3;
                }
            }
        }
    }
}
