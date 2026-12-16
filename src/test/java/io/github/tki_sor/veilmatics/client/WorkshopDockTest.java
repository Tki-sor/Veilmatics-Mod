package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import net.minecraft.network.chat.Component;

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
                }
                if (plan) {
                    for (int status : new int[]{39,49,59,69,79,89}) {
                        Layout small = new Layout(w,180,true,status);
                        for (int i=0; i<BUILDERS.length; i++) {
                            var button = small.build(i);
                            checkButton(small,button);
                            check(button.y()+button.h() <= small.height()-Math.max(59,status)-5);
                        }
                    }
                }
                Layout layout = new Layout(w, 240, plan);
                for (var tool : VIEW) {
                    var b = layout.view(tool);
                    if (!plan && (tool == Tool.DOWN || tool == Tool.UP)) {
                        check(b == null);
                        var planButton = new Layout(w, 240, true).view(tool);
                        check(layout.controls(planButton.x()+10,planButton.y()+10) == null);
                    } else checkButton(layout,b);
                }
                for (int i = 0; i < BUILDERS.length; i++) {
                    var b = layout.build(i);
                    if (plan) checkButton(layout,b);
                    else check(layout.controls(b.x()+12,b.y()+12) == null);
                }
                check(layout.controls(w/2,120) == null);
                if (plan) check(layout.controls(layout.start()+50,layout.base()+10).tool() == Tool.PANEL);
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
        for (int width : new int[]{320, 456, 854}) for (int height : new int[]{240, 276, 280, 480}) {
            for (int status : new int[]{39, 63, 78}) {
                var layout = new Layout(width, height, true, status);
                // A drag ending on the old left rail keeps its full pick
                // rectangle. The floating tape never covers the end point.
                for (int x : new int[]{0, 71, width/2, width-1}) for (int y=0; y<height; y++) {
                    var tape = ModuleHud.ruler(layout, x, y, 112);
                    check(!tape.hit(x+.5,y+.5));
                    check(tape.x() >= 4 && tape.x()+tape.w() <= width-4);
                    check(tape.y() > 51 && tape.y()+tape.h() <= height-Math.max(59,status));
                }
                var note = ModuleHud.annotation(layout);
                check(note.x() >= 4 && note.x() + note.w() < width/2);
                check(note.y() + note.h() <= height - Math.max(59, status) + 1);
                for (var tool : ModuleHud.Tool.values()) {
                    var b = tool.button(layout);
                    check(b.x() >= 4 && b.y() > 51 && b.x()+b.w() <= 78 && b.y()+b.h() <= note.y());
                    for (int x=b.x(); x<b.x()+b.w(); x++) for (int y=b.y(); y<b.y()+b.h(); y++) {
                        check(b.hit(x+.5,y+.5));
                        for (var other : ModuleHud.Tool.values())
                            if (tool != other) check(!other.button(layout).hit(x+.5,y+.5));
                    }
                }
            }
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
