package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

import io.github.tki_sor.veilmatics.server.CaseRollerEntity;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/** GUI coordinates, independent of the physical framebuffer scale. */
public final class WorkshopDockTest {
    private WorkshopDockTest() {}

    private static void checkPress() {
        var watch = new PressWatch();
        // Initial observation is not evidence of rotation. Repeated frames
        // in one tick and time resets cannot produce a false positive either.
        check(watch.observe(3, 100) == PressWatch.Phase.BILLET);
        check(watch.observe(3, 100) == PressWatch.Phase.BILLET);
        check(watch.observe(3, 112) == PressWatch.Phase.BILLET);
        check(watch.observe(3, 113) == PressWatch.Phase.STILL);
        check(watch.observe(4, 115) == PressWatch.Phase.STROKE);
        check(watch.observe(4, 12) == PressWatch.Phase.BILLET);
        check(watch.observe(4, 25) == PressWatch.Phase.STILL);
        check(watch.observe(9, 30) == PressWatch.Phase.PLATE);
        check(watch.observe(9, 3000) == PressWatch.Phase.PLATE);
        check(watch.current().mode == ProcessBuffer.IDLE);
        check(watch.observe(9, 3000, true) == PressWatch.Phase.JAM);
        check(MachineRoleLabels.focused(PortStencil.PRESS, watch.current().mode, Role.PRODUCT) == Role.PRODUCT);
        check(watch.observe(9, 3001, false) == PressWatch.Phase.PLATE);
        check(watch.observe(0, 3002) == PressWatch.Phase.EMPTY);
        check(watch.observe(0, 5000) == PressWatch.Phase.EMPTY);
        check(watch.observe(5, 5002) == PressWatch.Phase.STROKE);
        check(watch.observe(5, 5014) == PressWatch.Phase.STROKE);
        check(watch.observe(5, 5015) == PressWatch.Phase.STILL);
        for (var phase : PressWatch.Phase.values())
            check(MachineRoleLabels.focused(PortStencil.PRESS, phase.mode, null) == null);
    }

    private static void checkPortWarnings() {
        checkPress();
        float edge = WorkshopTrim.paperAlpha(0, false);
        check(edge >= 0.80F && edge < 1 && edge == WorkshopTrim.paperAlpha(-1, false));
        check(WorkshopTrim.paperAlpha(0, true) == 1 && WorkshopTrim.paperAlpha(100, false) == 1);
        for (int ms = 1; ms <= 120; ms++) {
            float opacity = WorkshopTrim.paperAlpha(ms, false);
            check(opacity >= edge && opacity <= 1 && WorkshopTrim.paperAlpha(ms, true) == 1);
            edge = opacity;
        }
        check(WorkshopNotes.keepUnits("32 kJ，125 mB/s；约 3.75 B / 4 B").equals(
                "32\u00a0kJ，125\u00a0mB/s；约 3.75\u00a0B / 4\u00a0B"));
        check(WorkshopNotes.keepUnits("0.5 s · 4 kW · 3 Belts · 4 Steel").equals(
                "0.5\u00a0s · 4\u00a0kW · 3 Belts · 4 Steel"));
        // Jade and the clickable fallback must agree, with no dependency
        // on a Jade runtime or a registry lookup when the recipe is unknown.
        check(FactoryInspection.announces(PortStencil.ELECTROLYSIS));
        check(!FactoryInspection.announces(PortStencil.TANK));
        check(!FactoryInspection.announces(PortStencil.PICKER));
        check(FactoryInspection.reason(PortStencil.ELECTROLYSIS, ProcessBuffer.NO_STOCK, Role.FEED, 0)
                .equals(Component.translatable("factory.veilmatics.feed")));
        check(FactoryInspection.reason(PortStencil.ELECTROLYSIS, ProcessBuffer.NO_STOCK, Role.REAGENT, 0)
                .equals(Component.translatable("factory.veilmatics.check_reagent")));
        check(FactoryInspection.reason(PortStencil.ELECTROLYSIS, ProcessBuffer.JAMMED, Role.BYPRODUCT, 1)
                .equals(Component.translatable("factory.veilmatics.residue_jam")));
        check(FactoryInspection.reason(PortStencil.INFUSER, ProcessBuffer.NO_STOCK, Role.FEED, MoonInfuserBlock.FILL_CELL)
                .equals(Component.translatable("factory.veilmatics.missing",
                        Component.translatable("machine_ports.veilmatics.role.empty_cell"))));
        check(FactoryInspection.reason(PortStencil.CRANK, ProcessBuffer.NO_STOCK, Role.HEAT_IN, 0)
                .equals(Component.translatable("status.veilmatics.impulse_turbine.empty")));
        check(FactoryInspection.reason(PortStencil.PUMP, ProcessBuffer.UNPOWERED, Role.POWER, 0)
                .equals(Component.translatable("machine_ports.veilmatics.gauge.no_drive")));
        // A cached delivery with an expired pulse must not report motion.
        check(FactoryInspection.runner(HeadRunnerBlock.Stage.FLOW, 0, true).head()
                .equals(HeadRunnerBlock.Stage.IDLE.label()));
        check(FactoryInspection.runner(HeadRunnerBlock.Stage.SPILL, 125, true).mode() == ProcessBuffer.RUNNING);
        for (var stage : new WeirBlock.Stage[]{WeirBlock.Stage.TOP, WeirBlock.Stage.BOTH,
                WeirBlock.Stage.OVER, WeirBlock.Stage.PRIME}) {
            check(FactoryInspection.weir(stage, 0, 0, true).head().equals(WeirBlock.Stage.IDLE.label()));
            check(FactoryInspection.weir(stage, 125, 125, false).readout() == null);
            check(FactoryInspection.weir(stage, 125, 125, true).readout() != null);
        }
        var rewired = FactoryInspection.roller(CaseRollerEntity.Phase.IDLE, CaseRollerEntity.Job.OPEN, 8);
        check(rewired.mode() == ProcessBuffer.IDLE && rewired.head().equals(Component.translatable("factory.veilmatics.hold")));
        check(FactoryInspection.roller(CaseRollerEntity.Phase.POWER, CaseRollerEntity.Job.SEAL, 8).head()
                .equals(Component.translatable("factory.veilmatics.power")));
        MeterReadoutTest.run();
        // Never rely exclusively on the tint for sockets that may sit on
        // the same face. Every live role has a distinct geometric stamp.
        for (var machine : PortStencil.values()) {
            var used = java.util.EnumSet.noneOf(SocketGlyph.class);
            for (var role : machine.roles()) check(used.add(SocketGlyph.of(machine,role)));
        }
        check(SocketGlyph.of(PortStencil.MOON,Role.FUEL) == SocketGlyph.BYPRODUCT);
        check(SocketGlyph.of(PortStencil.ASSEMBLER,Role.MEDIUM) == SocketGlyph.CELL);
        check(SocketGlyph.of(PortStencil.PUMP,Role.MEDIUM) == SocketGlyph.INTAKE);
        check(SocketGlyph.of(PortStencil.ELECTROLYSIS,Role.MEDIUM) == SocketGlyph.WATER);
        for (var machine : PortStencil.values()) {
            for (var checked : machine.roles()) {
                for (int warning : new int[]{ProcessBuffer.JAMMED, ProcessBuffer.DRY, ProcessBuffer.NO_STOCK})
                    check(MachineRoleLabels.focused(machine, warning, checked) == checked);
                check(MachineRoleLabels.focused(machine, ProcessBuffer.RUNNING, checked) == null);
                for (var shown : machine.roles()) {
                    for (int mode : new int[]{ProcessBuffer.JAMMED, ProcessBuffer.DRY, ProcessBuffer.NO_STOCK})
                        check(MachineRoleLabels.fault(machine, mode, shown, checked) == (shown == checked));
                    check(!MachineRoleLabels.fault(machine,ProcessBuffer.RUNNING,shown,null));
                }
            }
        }
        // An empty jig can be waiting on its neighbour. A locator can
        // take any material at any one of three mouths. Neither case
        // permits guessing a local bad socket from the colour of a label.
        for (var station : new PortStencil[]{PortStencil.JIG, PortStencil.LOCATOR, PortStencil.PICKER}) {
            for (int warning : new int[]{ProcessBuffer.UNPOWERED, ProcessBuffer.JAMMED, ProcessBuffer.NO_STOCK}) {
                check(MachineRoleLabels.focused(station, warning, null) == null);
                for (var port : station.roles()) check(!MachineRoleLabels.fault(station, warning, port, null));
            }
            check(MachineRoleLabels.focused(station, ProcessBuffer.UNPOWERED, Role.POWER) == Role.POWER);
            check(MachineRoleLabels.fault(station, ProcessBuffer.UNPOWERED, Role.POWER, Role.POWER));
        }
        check(MachineRoleLabels.focused(PortStencil.PUMP, ProcessBuffer.UNPOWERED, null) == null);
        check(MachineRoleLabels.focused(PortStencil.STEAM, ProcessBuffer.DRY, null) == null);
        check(MachineRoleLabels.focused(PortStencil.STEAM, ProcessBuffer.DRY, Role.MEDIUM) == null);
        check(MachineRoleLabels.focused(PortStencil.ELECTROLYSIS, ProcessBuffer.DRY, null) == Role.MEDIUM);
        check(MachineRoleLabels.focused(PortStencil.ELECTROLYSIS, ProcessBuffer.JAMMED, null) == null);
        check(MachineRoleLabels.focused(PortStencil.ASSEMBLER, ProcessBuffer.NO_STOCK, null) == null);
        check(MachineRoleLabels.focused(PortStencil.FURNACE, ProcessBuffer.JAMMED, null) == Role.PRODUCT);
        for (var machine : new PortStencil[]{PortStencil.ELECTROLYSIS, PortStencil.ASSEMBLER, PortStencil.FURNACE})
            check(MachineRoleLabels.focused(machine, ProcessBuffer.UNPOWERED, null) == Role.POWER);
        check(MachineRoleLabels.status(PortStencil.STEAM, ProcessBuffer.DRY, Role.COOLING)
                .equals(Component.translatable("factory.veilmatics.cold_end")));
        check(MachineRoleLabels.status(PortStencil.STEAM, ProcessBuffer.DRY, Role.WATER)
                .equals(Component.translatable("factory.veilmatics.water")));
        check(MachineRoleLabels.status(PortStencil.ELECTROLYSIS, ProcessBuffer.JAMMED, Role.BYPRODUCT)
                .equals(Component.translatable("factory.veilmatics.residue_jam")));
        check(MachineRoleLabels.status(PortStencil.ELECTROLYSIS, ProcessBuffer.JAMMED, Role.PRODUCT)
                .equals(Component.translatable("factory.veilmatics.full")));
        check(MachineRoleLabels.status(PortStencil.ELECTROLYSIS, ProcessBuffer.JAMMED, null)
                .equals(Component.translatable("factory.veilmatics.full")));
        check(MachineRoleLabels.status(PortStencil.ASSEMBLER, ProcessBuffer.JAMMED, Role.BYPRODUCT)
                .equals(Component.translatable("factory.veilmatics.return_jam")));
        check(MachineRoleLabels.status(PortStencil.ASSEMBLER, ProcessBuffer.NO_STOCK, Role.MEDIUM)
                .equals(Component.translatable("factory.veilmatics.cell_wait")));
        check(MachineRoleLabels.status(PortStencil.ASSEMBLER, ProcessBuffer.NO_STOCK, Role.REAGENT)
                .equals(Component.translatable("factory.veilmatics.check_reagent")));
        check(MachineRoleLabels.status(PortStencil.STEAM, ProcessBuffer.NO_STOCK, Role.FUEL)
                .equals(Component.translatable("factory.veilmatics.check_fuel")));
        check(MachineRoleLabels.status(PortStencil.ELECTROLYSIS, ProcessBuffer.NO_STOCK, Role.FEED)
                .equals(Component.translatable("factory.veilmatics.feed")));
        check(MachineRoleLabels.status(PortStencil.ELECTROLYSIS, ProcessBuffer.RUNNING, Role.BYPRODUCT)
                .equals(Component.translatable("factory.veilmatics.active")));
        check(MachineRoleLabels.fault(PortStencil.PUMP, ProcessBuffer.UNPOWERED, Role.SHAFT, null));
        check(MachineRoleLabels.fault(PortStencil.PUMP, ProcessBuffer.UNPOWERED, Role.POWER, null));
        check(MachineRoleLabels.symbol(PortStencil.MOON, Role.FUEL) == Role.BYPRODUCT);
        check(MachineRoleLabels.symbol(PortStencil.ASSEMBLER, Role.MEDIUM) == Role.CELL);
        for (var machine : new PortStencil[]{PortStencil.ASSEMBLER, PortStencil.INFUSER}) {
            check(MachineRoleLabels.name(machine, Role.BYPRODUCT)
                    .equals(Component.translatable("machine_ports.veilmatics.role.return_cell")));
            check(MachineRoleLabels.status(machine, ProcessBuffer.JAMMED, Role.BYPRODUCT)
                    .equals(Component.translatable("factory.veilmatics.return_jam")));
        }
        check(MachineRoleLabels.status(PortStencil.INFUSER, ProcessBuffer.JAMMED, Role.CELL)
                .equals(Component.translatable("factory.veilmatics.return_jam")));
        check(MachineRoleLabels.status(PortStencil.INFUSER, ProcessBuffer.JAMMED, Role.FEED)
                .equals(Component.translatable("factory.veilmatics.charged_jam")));
        check(MachineRoleLabels.name(PortStencil.INFUSER, Role.FEED, MoonInfuserBlock.FILL_CELL)
                .equals(Component.translatable("machine_ports.veilmatics.role.empty_cell")));
        for (int recipe : new int[]{MoonInfuserBlock.MAKE_STEEL, MoonInfuserBlock.DRAW_CELL})
            check(MachineRoleLabels.name(PortStencil.INFUSER, Role.FEED, recipe)
                    .equals(Component.translatable("item.veilmatics.iron_plate")));
        check(MachineRoleLabels.name(PortStencil.INFUSER, Role.FEED, 0)
                .equals(Component.translatable("machine_ports.veilmatics.role.feed")));
        check(MachineRoleLabels.name(PortStencil.ELECTROLYSIS, Role.BYPRODUCT)
                .equals(Component.translatable("machine_ports.veilmatics.role.byproduct")));
    }

    public static void main(String[] args) {
        checkModuleTray();
        checkPacking();
        check(Tool.LESS.context(true) == Tool.FLIP && Tool.MORE.context(true) == Tool.LATCH);
        check(Tool.LESS.context(false) == Tool.LESS && Tool.MORE.context(false) == Tool.MORE);
        for (var tool : BUILDERS) if (tool != Tool.LESS && tool != Tool.MORE)
            check(tool.context(true) == tool.context(false));
        FactorySpaceTest.main(args);
        InspectorLayoutTest.main(args);
        checkPortWarnings();
        check(!WorkshopHud.showTerrain(false, true, false, false));
        check(WorkshopHud.showTerrain(false, false, false, false));
        check(WorkshopHud.showTerrain(false, true, true, false));
        check(WorkshopHud.showTerrain(true, true, false, false));
        check(WorkshopHud.showTerrain(false, true, false, true));
        check(WorkshopHud.health(1f).equals("1"));
        check(WorkshopHud.health(9.5f).equals("9.5"));
        check(WorkshopHud.health(.01f).equals("<0.1"));
        for (int w : new int[]{320, 321, 379, 380, 427, 480, 640, 1280}) {
            for (boolean plan : new boolean[]{true, false}) {
                checkHotbar(new Layout(w,180,plan));
                for (int h : new int[]{180, 216, 240, 480}) {
                    var dock = new Layout(w,h,plan);
                    beginFrame(dock);
                    checkFormerDial(dock);
                    checkHints(dock);
                    if (plan) checkNotices(dock);
                }
                Layout layout = new Layout(w,240,plan);
                beginFrame(layout);
                for (var tool : VIEW) {
                    var b = layout.view(tool);
                    if (!plan && (tool == Tool.DOWN || tool == Tool.UP)) check(b == null);
                    else {
                        register(b);
                        checkButton(layout,b);
                    }
                }
                if (plan) {
                    for (int status : new int[]{39,49,59,69,79,89}) {
                        for (boolean belt : new boolean[]{false,true}) {
                            var small = new Layout(w,180,true,status);
                            beginFrame(small);
                            for (var tool : BUILDERS) {
                                var b = small.route(tool.context(belt));
                                check(small.controls(b.x()+1,b.y()+1) == null);
                                register(b);
                                checkButton(small,b);
                                check(b.x()+b.w() < small.start() && b.y()+b.h() <= small.height()-23);
                            }
                            check(small.controls(small.start()+50,small.base()+10) == null);
                        }
                    }
                }
                check(layout.controls(w/2,120) == null);
                beginFrame(layout);
                var status = layout.panel(4,53,100,18);
                protect(status);
                check(layout.pick(103.99,70.99) == status);
                check(layout.pick(104,71) == null);
                beginFrame(layout);
                check(layout.pick(103,70) == null);
            }
        }
    }

    private static void checkPacking() {
        for (int direct = 0; direct <= 25; direct++) for (int manual = 0; manual <= 25; manual++) {
            if (direct + manual == 0) continue;
            var source = new java.util.ArrayList<ModulePacking.Part>();
            // Deliberately reverse catalogue entries and interleave manual parts.
            for (int i = 0; i < Math.max(direct,manual); i++) {
                if (i < manual) source.add(new ModulePacking.Part(100+i, i+1, -1));
                if (i < direct) source.add(new ModulePacking.Part(1+i, 2, direct-1-i));
            }
            var book = new ModulePacking(source);
            check(book.handKinds == manual && book.handCount == manual*(manual+1)/2);
            check(book.benchPages == Math.ceilDiv(direct,12));
            check(book.pages.size() == book.benchPages + Math.ceilDiv(manual,12));
            int sequence = 0, seen = 0;
            for (var page : book.pages) {
                check(!page.entries().isEmpty() && page.entries().size() <= 12);
                if (!page.bench()) check(page.order(1).isEmpty());
                for (var p : page.entries()) {
                    check(page.bench() ? p.code() == sequence++ : p.code() == -1 && sequence == direct);
                    seen += p.count(32);
                }
            }
            check(book.count == direct*2 + book.handCount && seen == book.count*32);
        }
    }

    private static void checkModuleTray() {
        var from = new BlockPos(-3,0,-2);
        var to = new BlockPos(2,0,0);
        check(ModuleCaption.dimensions(from,to).equals("6 × 3 × 1"));
        check(ModuleCaption.dimensions(to,from).equals("6 × 3 × 1"));
        check(ModuleCaption.dimensions(to,from.above(2)).equals("6 × 3 × 3"));
        check(ModuleCaption.dimensions(to,to).equals("1 × 1 × 1"));
        // At the right edge the nearest top corner is still technically
        // visible, but only a sliver of its cap clears the screen.
        var narrow = new FactorySpace(320,240);
        var edge = new PlantProjection(320,240,new Vec3(1,4,1),
                new Matrix4f().translation(.79f,0,0).scale(.1f,.1f,.1f).rotateX(.78f));
        var sliver = edge.project(3,1,1);
        check(sliver.x() >= 316 && sliver.x() < 320);
        var rim = ModuleCaption.frame(edge,narrow,from,to);
        check(rim != null && rim.corner().x() < 315);
        var label = ModuleCaption.panel(narrow,rim.corner(),88,0,0,rim.bounds(),true);
        check(label != null && narrow.free(label) && !label.touches(rim.bounds(),0));
        narrow.reserve(0,0,315,240);
        var last = ModuleCaption.frame(edge,narrow,from,to);
        check(last != null && last.corner().equals(sliver));
        check(ModuleCaption.panel(narrow,last.corner(),88,0,0,last.bounds(),true) == null);
        check(narrow.mark() == 1);
        for (int width : new int[]{320, 456, 854}) for (int height : new int[]{240, 276, 280, 480}) {
            for (int status : new int[]{39, 63, 78}) {
                var layout = new Layout(width, height, true, status);
                var space = new FactorySpace(width,height);
                space.reserve(0,0,78,120);
                space.reserve(width/2-90,0,180,36);
                space.reserve(0,height-status,width,status);
                var view = new PlantProjection(width,height,new Vec3(1,4,1),
                        new Matrix4f().scale(.1f,.1f,.1f).rotateX(.78f));
                var frame = ModuleCaption.frame(view,space,from,to);
                var preferred = frame.corner();
                check(preferred != null && preferred.equals(view.project(3,1,1)));
                check(frame.equals(ModuleCaption.frame(view,space,to,from)));
                int initial = space.mark();
                for (int x : new int[]{0,71,preferred.x(),width-1}) for (int y=0; y<height; y+=3) {
                    var tape = ModuleCaption.panel(space,preferred,88,x,y,frame.bounds(),true);
                    check(tape != null && space.free(tape));
                    check(!tape.touches(x-6,y-6,13,13,0));
                    check(space.mark()==initial);
                }
                var cell = new BlockPos(0,2,0);
                var fault = view.project(.5,3.03,.5);
                for (var axis : new Direction[]{Direction.SOUTH,Direction.EAST}) {
                    var lane = ModuleCaption.lane(view, fault, cell, axis);
                    var note = ModuleCaption.panel(space,fault,52,0,0,lane,false);
                    check(note != null && space.free(note) && !note.touches(lane,0));
                    if (width == 854 && height == 480) {
                        if (axis == Direction.SOUTH) check(note.right() <= lane.x() || note.x() >= lane.right());
                        else check(note.bottom() <= lane.y() || note.y() >= lane.bottom());
                    }
                    check(space.mark()==initial);
                }
                space.reserve(preferred.x()+2,preferred.y()-2,5,5);
                check(space.visible(preferred.x(),preferred.y()));
                check(!ModuleCaption.frame(view,space,from,to).corner().equals(preferred));
                space.rollback(initial);
                space.reserve(preferred.x()-2,preferred.y()-2,5,5);
                var alternate = ModuleCaption.frame(view,space,to,from).corner();
                check(alternate != null && !alternate.equals(preferred));
                space.reserve(0,0,width,height);
                check(ModuleCaption.frame(view,space,from,to)==null);
                beginFrame(layout);
                for (var tool : ModuleHud.Tool.values()) {
                    var b = tool.button(layout).forModule(tool);
                    check(b.x() >= 4 && b.y() >= 4 && b.x()+b.w() < layout.start() && b.y()+b.h() < layout.height()-22);
                    register(b);
                    checkButton(layout,b);
                }
                sameSeat(layout,Tool.BUILD,ModuleHud.Tool.BUILD);
                sameSeat(layout,Tool.BACK,ModuleHud.Tool.BACK);
                sameSeat(layout,Tool.CANCEL,ModuleHud.Tool.END);
            }
        }
    }

    private static void sameSeat(Layout l, Tool route, ModuleHud.Tool module) {
        var original = l.route(route);
        var replacement = module.button(l).forModule(module);
        check(original.forModule(module).equals(replacement));
        Object owner = new Object(), report = new Object();
        var belt = new Press(l,original,owner,null);
        var stamp = new Press(l,replacement,owner,report);
        check(!belt.accepts(l,replacement,owner,null));
        check(!stamp.accepts(l,replacement,new Object(),report));
        check(!stamp.accepts(l,replacement,owner,new Object()));
        check(!stamp.accepts(l,null,owner,report));
        check(stamp.accepts(l,replacement,owner,report));
        if (route == Tool.BUILD) {
            // Same button, same price, same number of pins, different cell.
            var p = new BlockPos(4, 2, 7);
            var line = new Press(l,original,owner,List.of(p));
            check(line.accepts(l,original,owner,List.of(new BlockPos(4, 2, 7))));
            check(!line.accepts(l,original,owner,List.of(p.east())));
            check(!line.accepts(l,original,owner,List.of(p,p.east())));
            check(!line.accepts(l,original,owner,List.of()));
            // A paid report is not interchangeable with a new, equal quote.
            var paid = new Press(l,replacement,owner,p);
            check(!paid.accepts(l,replacement,owner,new BlockPos(4, 2, 7)));
        }
    }

    private static void checkFormerDial(Layout layout) {
        int x = layout.width() - 35;
        int y = layout.height() - (layout.width() >= 380 ? 40
                : !layout.plan() && layout.height() >= 216 ? 106 : 65);
        // The former panel center, four buttons, and empty corner must not intercept the pointer.
        for (int[] offset : new int[][]{{0, 0}, {-19, 0}, {19, 0}, {0, -20}, {0, 14}, {18, 12}})
            check(layout.pick(x+offset[0],y+offset[1]) == null);
    }

    private static void checkHotbar(Layout layout) {
        var mode = layout.stance();
        check(mode.x() >= 0);
        check(layout.offhand().x()+layout.offhand().w() <= layout.width());
        for (int x=0; x<layout.width(); x++) {
            for (int y=layout.height()-22; y<layout.height(); y++) {
                var hit = layout.hotbar(x+.5,y+.5,true);
                int start = layout.width()/2-90;
                if (x >= start-1 && x < start+181) check(layout.slot(Math.clamp((x-start)/20,0,8)).equals(hit));
                else if (mode.hit(x,y)) check(mode.equals(hit));
                else if (layout.offhand().hit(x,y)) {
                    check(layout.offhand().equals(hit));
                    check(layout.hotbar(x,y,false) == null);
                } else check(hit == null);
                if (hit != null) check(layout.controls(x+.5,y+.5) == null);
            }
        }
        check(layout.hotbar(mode.x(),mode.y()-0.01,true) == null);
        check(layout.hotbar(mode.x(),layout.height(),true) == null);
    }

    /// Simultaneous measured Jade panel, a toast, a compact hotbar and
    /// a blueprint. A second line for reserved ports must remain legible.
    private static void checkNotices(Layout layout) {
        int w=layout.width(), h=layout.height();
        var chip=layout.panel(layout.rail()+7,53,89,18);
        check(layout.coversAim(chip,chip.x()+77,69));
        check(!layout.coversAim(chip,chip.x()+77,112));
        check(!layout.coversAim(layout.readout(1),layout.readout(1).x()+1,layout.row(1)+1));
        check(!layout.coversAim(layout.commit(Tool.BUILD,0),5,layout.row(4)+3));
        var room = new FactorySpace(w,h);
        room.reserve(4,4,49,24);
        room.reserve(w-28,4,24,24);
        room.reserve(w/2-28,0,56,30);
        room.reserve(w-119,34,119,32);
        room.reserve(4,30,layout.rail(),layout.after()-32);
        room.reserve(0,h-23,w,23);
        room.reserve(w/2-112,h-60,224,60);
        for (int rows : new int[]{15,27}) {
            var strip = layout.panel(w/2-46,h-61-rows,92,rows);
            for (int dx : new int[]{-44,0,44}) {
                int mark = room.mark(), mx=w/2+dx, my=strip.y()+4;
                var next = layout.tally(room,strip,mx,my);
                check(next != null && room.mark()==mark && !layout.coversAim(next,mx,my));
                check(room.free(new FactorySpace.Rect(next.x(),next.y(),next.w(),next.h())));
            }
        }
        for (int offset : new int[]{-60,0,60}) {
            int mark = room.mark();
            room.reserve(w/2-44+offset,h/2-29,88,57);
            for (int lines : new int[]{18,30}) {
                var notice = layout.notice(room,176,lines);
                check(notice != null && notice.w() >= 82 && notice.h()==lines);
                check(room.free(new FactorySpace.Rect(notice.x(),notice.y(),notice.w(),notice.h())));
                check(notice.equals(layout.notice(room,176,lines)));
            }
            room.rollback(mark);
        }
    }

    /// Keep a real shortcut readable beside the widest tutorial card.
    /// With Jade above the card only a 62 px slit is left at 320×180.
    private static void checkHints(Layout layout) {
        int w=layout.width(), h=layout.height();
        for (boolean jade : new boolean[]{false,true}) {
            int x = w-Math.min(w-140,215)-5;
            var room = new FactorySpace(w,h);
            room.reserve(0,0,layout.rail()+6,h);
            room.reserve(w-28,4,24,24);
            room.reserve(x,jade ? 60 : 30,w-x,47);
            if (jade) room.reserve(w/2-104,0,208,58);
            room.reserve(0,h-23,w,23);
            room.reserve(w/2-112,h-60,224,60);
            var mode = layout.view(Tool.MODE);
            var full = layout.tip(room,mode,215,65);
            if (h >= 240) check(full != null);
            int slit = Math.clamp(x-layout.rail()-11,58,88);
            var tip = full != null ? full : layout.tip(room,mode,slit,43);
            check(tip != null && tip.x() >= layout.rail()+8);
            check(room.free(new FactorySpace.Rect(tip.x(),tip.y(),tip.w(),tip.h())));
            check(!tip.hit(mode.x()+9,mode.y()+9));
        }
    }

    private static void checkButton(Layout layout, Button button) {
        check(button.x() >= 0 && button.y() >= 0);
        check(button.x()+button.w() <= layout.width() && button.y()+button.h() <= layout.height());
        for (int x=button.x(); x<button.x()+button.w(); x++) {
            for (int y=button.y(); y<button.y()+button.h(); y++) {
                check(button.equals(layout.controls(x+.5,y+.5)));
                check(Math.abs(x-layout.width()/2) > 91 || y < layout.height()-55);
            }
        }
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
