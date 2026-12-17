package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.ModuleService;
import io.github.tki_sor.veilmatics.server.ModuleService.Job;
import io.github.tki_sor.veilmatics.server.ModuleService.Quote;
import io.github.tki_sor.veilmatics.server.ModuleService.Result;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/// Repair an existing line. Nothing in this screen refers to the relocated
/// preview. A service request has no target field and cannot edit a saved card.
public final class ModuleServiceScreen extends Screen implements WorkshopSurface {
    private static final int W = 302, H = 214, PLOT = 100, ROWS = 4;
    private static final int DRIVE = 0, SALVAGE = 1, BACK = 2, RECHECK = 3, HOLD = 4, PREV = 5, NEXT = 6, GRIP = 7;
    private static final int[] REGULAR = {DRIVE, SALVAGE}, WITH_ARMS = {DRIVE, GRIP, SALVAGE};
    private static final int INK = 0xff101e26, SHADE = 0xff14262f, FACE = 0xff1d3440, HOT = 0xff294855;
    private static final int RIM = 0xff42606d, WHITE = 0xffe4eeeb, PALE = 0xff9eb6c0;
    private static final int MINT = 0xff72e8c7, AMBER = 0xffffbe6e, RED = 0xffff956d;
    private static int serial;

    private final ModuleLedgerScreen back;
    private final ModulePlanner desk;
    private final Report survey;
    private final List<BlockPos> offsets;
    private final int scale, left, top;
    private final int[] tabs;
    private final boolean[] straight;
    private final int skipped;
    private int age, page, task, sent, received, pressed = -1;
    private Job job = Job.DRIVES;
    private @Nullable Quote invoice;
    private boolean signing, timeout, done, armed;
    private long began;

    ModuleServiceScreen(ModuleLedgerScreen back, ModulePlanner desk, Report survey) {
        super(text("service.work"));
        this.back = back;
        this.desk = desk;
        this.survey = survey;
        var size = survey.span();
        offsets = survey.cells().stream().map(i -> i.offset(size,Rotation.NONE)).toList();
        // Match the port map on the surveyed plan, not the cosmetic facing
        // of the base. A re-routed elbow can look like a through arm.
        straight = new boolean[offsets.size()];
        int arms = 0, elbows = 0;
        for (int i = 0; i < offsets.size(); i++) {
            var cell = survey.cells().get(i);
            if (!(cell.shape().getBlock() instanceof PickerArmBlock)) continue;
            arms++;
            for (var side : Direction.Plane.HORIZONTAL) {
                if ((cell.rolesOn(side, Rotation.NONE) & (1 << Role.FEED.ordinal())) != 0
                        && (cell.rolesOn(side.getOpposite(), Rotation.NONE) & (1 << Role.PRODUCT.ordinal())) != 0) {
                    straight[i] = true;
                    break;
                }
            }
            if (!straight[i]) elbows++;
        }
        tabs = arms > 0 ? WITH_ARMS : REGULAR;
        skipped = elbows;
        if (arms > 0 && survey.cells().stream().noneMatch(cell ->
                cell.shape().getBlock() instanceof MechanicalPressBlock
                || cell.shape().getBlock() instanceof TransportBlock.Belt
                || cell.shape().getBlock() instanceof TransportBlock.Splitter)) job = Job.GRIPPERS;
        scale = Math.min(18, (PLOT - 4)/Math.max(size.width(),size.depth()));
        left = (PLOT - scale*size.width())/2 - Math.min(0, size.x())*scale;
        top = (PLOT - scale*size.depth())/2 - Math.min(0, size.z())*scale;
    }

    @Override protected void init() {
        pressed = -1;
        if (task == 0 && invoice == null && !timeout) request(0);
    }

    @Override public boolean isPauseScreen() { return false; }

    private void request(int accept) {
        if (task != 0 || done || desk != ModulePlanner.current() || desk.source != survey || desk.origin == null) return;
        if (++serial <= 0) serial = 1;
        task = serial;
        signing = accept != 0;
        sent = age;
        timeout = false;
        page = 0;
        invoice = null;
        pressed = -1;
        ClientPacketDistributor.sendToServer(new ModuleService.Ask(task,survey.ticket(),job,accept));
    }

    void receive(Quote reply) {
        if (desk != ModulePlanner.current() || reply.serial() != task
                || reply.ticket() != survey.ticket() || job != reply.job()) return;
        task = 0;
        received = age;
        invoice = reply;
        done = reply.result() == Result.DONE || reply.result() == Result.REDRAW;
        if (done) desk.completeService(survey);
        signing = false;
    }

    @Override public void tick() {
        age++;
        var mc = Minecraft.getInstance();
        if (ModulePlanner.current() != desk || !done && desk.source != survey) {
            mc.gui.setScreen(null);
            return;
        }
        if (!mc.isWindowActive()) pressed = -1;
        if (task != 0 && age - sent > 120) {
            // A late acknowledgement of a mutation is never an invitation
            // to repeat it. Discard the old cut; ask for a fresh survey.
            task = 0;
            timeout = true;
            if (signing) {
                done = true;
                desk.completeService(survey);
            }
            signing = false;
        }
    }

    @Override public void onClose() {
        pressed = -1;
        if (!signing) Minecraft.getInstance().gui.setScreen(done || ModulePlanner.current() != desk ? null : back);
    }

    private boolean current() {
        return task == 0 && !done && invoice != null && invoice.result() == Result.READY && age-received <= 255;
    }
    private int pages() {
        return invoice == null ? 1 : Math.max(1, Math.ceilDiv(invoice.parts().size(), ROWS));
    }

    private int tabX(int i) { return 8 + i * (W-16) / tabs.length; }

    private static Job jobFor(int action) {
        return switch (action) {
            case DRIVE -> Job.DRIVES;
            case GRIP -> Job.GRIPPERS;
            case SALVAGE -> Job.RECOVER;
            default -> throw new IllegalArgumentException("Unknown service tab");
        };
    }

    private int hit(double mouseX, double mouseY) {
        double u = mouseX - (width-W)/2, v = mouseY - (height-H)/2;
        if (u >= W-24 && u < W-4 && v >= 3 && v < 21) return BACK;
        if (u >= 8 && u < W-8 && v >= H-28 && v < H-6) {
            if (done) return BACK;
            if (u < 97 && task == 0) return RECHECK;
            if (u >= 100 && current()) return HOLD;
        }
        if (task != 0) return -1;
        if (!done && v >= 23 && v < 41) {
            for (int i = 0; i < tabs.length; i++)
                if (u >= tabX(i) && u < tabX(i+1)-1) return tabs[i];
        }
        if (v >= 139 && v < 157) {
            if (page > 0 && u >= W-66 && u < W-48) return PREV;
            if (page+1 < pages() && u >= W-28 && u < W-8) return NEXT;
        }
        return -1;
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        pressed = -1;
        if (!e.isLeftMouse()) return super.mouseClicked(e,twice);
        int target = hit(e.x(), e.y());
        if (target == HOLD && twice) return true;
        pressed = target;
        armed = false;
        began = Util.getMillis();
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (pressed >= 0 && hit(e.x(),e.y()) != pressed) pressed = -1;
        return true;
    }

    @Override public void mouseMoved(double x, double y) {
        trackHold(x,y);
    }

    /// The renderer coalesces pointer events. Latch a cancellation even if
    /// the pointer leaves and comes back during one slow frame.
    public void trackHold(double x, double y) {
        if (pressed == HOLD && hit(x,y) != HOLD) pressed = -1;
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        int action = pressed;
        pressed = -1;
        if (action < 0 || !e.isLeftMouse() || action != hit(e.x(),e.y())) return true;
        switch (action) {
            case BACK -> onClose();
            case DRIVE, GRIP, SALVAGE -> {
                job = jobFor(action);
                request(0);
            }
            case PREV -> page--;
            case NEXT -> page++;
            case RECHECK -> request(0);
            case HOLD -> {
                long elapsed = Util.getMillis() - began;
                if (armed && elapsed >= 1000 && elapsed <= 6000 && current() && Minecraft.getInstance().isWindowActive())
                    request(invoice.serial());
            }
        }
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        pressed = -1;
        if (Minecraft.getInstance().options.keyInventory.matches(e)) { onClose(); return true; }
        if (e.key() == InputConstants.KEY_LEFT) { page = Math.max(0,page-1); return true; }
        if (e.key() == InputConstants.KEY_RIGHT) { page = Math.min(pages()-1,page+1); return true; }
        return super.keyPressed(e);
    }

    private int tint(BlockState state, int shade, int index) {
        if (job == Job.GRIPPERS) {
            if (!straight[index]) return RIM;
            return state.getValue(PickerArmBlock.ROTARY) || invoice != null && invoice.result() == Result.DONE
                    ? MINT : shade;
        }
        if (job == Job.RECOVER) return shade;
        if (state.getBlock() instanceof MechanicalPressBlock)
            return state.getValue(MechanicalPressBlock.UPGRADED) ? MINT : shade;
        if (state.getBlock() instanceof TransportBlock.Belt || state.getBlock() instanceof TransportBlock.Splitter)
            return state.getValue(TransportBlock.UPGRADED) ? MINT : shade;
        return RIM;
    }

    private boolean pinpoint() {
        if (invoice == null) return false;
        return switch (invoice.result()) { case BUSY, ATTACHED, RANGE, DENIED -> true; default -> false; };
    }

    private void plot(GuiGraphicsExtractor g, int x, int y, int ink) {
        g.fill(x,y,x+PLOT,y+PLOT,SHADE);
        int step = scale < 5 ? scale*4 : scale;
        for (int i = left % step; i < PLOT; i+=step)
            for (int j = top % step; j < PLOT; j+=step) g.fill(x+i,y+j,x+i+1,y+j+1,RIM);
        int dot = Math.max(1,scale-1);
        int bad = -1;
        // Draw arms last so an overhead rail cannot mask the active site.
        for (int layer = 0; layer < (job == Job.GRIPPERS ? 2 : 1); layer++) {
            for (int i = 0; i < offsets.size(); i++) {
                var state = survey.cells().get(i).shape();
                boolean arm = job == Job.GRIPPERS && state.getBlock() instanceof PickerArmBlock;
                if (arm != (layer == 1)) continue;
                var v = offsets.get(i);
                var p = survey.pin().offset(v);
                if (pinpoint() && p.equals(invoice.problem())) bad = i;
                int xx = x + left + v.getX()*scale, yy = y + top + v.getZ()*scale;
                boolean hover = g.mouseX() >= xx && g.mouseX() < xx+scale && g.mouseY() >= yy && g.mouseY() < yy+scale;
                int color = tint(state,ink,i);
                g.fill(xx,yy,xx+dot,yy+dot,hover ? WHITE : color);
                if (hover) {
                    var label = state.getBlock().getName();
                    var position = Component.literal(p.toShortString());
                    List<Component> tip = arm ? List.of(label, position, text(!straight[i] ? "service.grip_pass"
                            : color == MINT ? "service.grip_has" : "service.grip_add")) : List.of(label, position);
                    g.setComponentTooltipForNextFrame(font, tip, g.mouseX(), g.mouseY());
                }
            }
        }
        if (bad >= 0) {
            var p = offsets.get(bad);
            int xx = x+left+p.getX()*scale, yy = y+top+p.getZ()*scale;
            g.fill(xx-1,yy-1,xx+dot+1,yy+dot+1,WHITE);
            g.fill(xx,yy,xx+dot,yy+dot,RED);
        }
    }

    private void center(GuiGraphicsExtractor g, Component label, int x, int y, int w, int hue) {
        int at = Math.max(2,(w-font.width(label))/2);
        WorkshopHud.text(g,label,x+at,y,w-at-1,hue);
    }

    private void receipt(GuiGraphicsExtractor g, int x, int y, int hover, int ink) {
        int begin = x+116, end = x+W-8;
        if (invoice == null) return;
        int n = invoice.parts().size();
        for (int i=0; i<ROWS && page*ROWS+i<n; i++) {
            int t = y+57+21*i;
            var row = invoice.parts().get(page*ROWS+i);
            var stack = Item.byId(row.item()).getDefaultInstance();
            boolean hot = g.mouseX() >= begin && g.mouseX() < end && g.mouseY() >= t && g.mouseY() < t+20;
            g.fill(begin,t,end,t+20,hot ? HOT : (i & 1)==0 ? FACE : SHADE);
            g.item(stack, begin+3, t+2);
            var qty = Component.literal(job == Job.RECOVER || invoice.creative() ? "×"+row.count()
                    : row.held()+" / "+row.count());
            int rail = end-4-font.width(qty);
            WorkshopHud.text(g, stack.getHoverName(),begin+23,t+6,rail-begin-26,WHITE);
            g.text(font,qty,rail,t+6,job != Job.RECOVER && !invoice.creative() && row.held()<row.count() ? RED : PALE,false);
            if (hot) g.setTooltipForNextFrame(stack.getHoverName(),g.mouseX(),g.mouseY());
        }
        if (pinpoint()) {
            var v = invoice.problem().subtract(survey.pin());
            for (int i=0;i<offsets.size();i++)
                if (offsets.get(i).equals(v)) {
                    var state = survey.cells().get(i).shape();
                    var icon = state.getBlock().asItem().getDefaultInstance();
                    if (!icon.isEmpty()) g.item(icon,begin+5,y+75);
                    WorkshopHud.text(g,state.getBlock().getName(),begin+26,y+79,end-begin-28,WHITE);
                    break;
                }
            WorkshopHud.text(g,Component.literal(invoice.problem().toShortString()),begin+5,y+103,end-begin-8,RED);
        }
        if (job == Job.GRIPPERS && !pinpoint() && (current() || invoice.result() == Result.SHORT
                || invoice.result() == Result.DONE || invoice.result() == Result.FINISHED)) {
            gripperScale(g, begin+3, y+84, end-begin-6);
        }
        // A refused survey stops at the blocked site. Partial quantities
        // on such a quote are not an estimate for the rest of the line.
        if (job == Job.GRIPPERS && invoice.result() != Result.READY && invoice.result() != Result.DONE
                && invoice.result() != Result.SHORT && invoice.result() != Result.FINISHED) return;
        var count = job == Job.RECOVER ? text("service.group", offsets.size())
                : job == Job.GRIPPERS ? text("service.grip_fit",
                    invoice.result() == Result.DONE ? 0 : invoice.count(),
                    invoice.fitted() + (invoice.result() == Result.DONE ? invoice.count() : 0), skipped)
                : text("service.fit", invoice.count(), invoice.fitted());
        WorkshopHud.text(g,count,begin+2,y+144,pages()>1?107:end-begin-2,ink);
        if (pages()>1) {
            g.text(font,"<",end-53,y+144,page==0 ? RIM : hover==PREV ? MINT : WHITE,false);
            center(g,Component.literal((page+1)+"/"+pages()),end-42,y+144,25,PALE);
            g.text(font,">",end-14,y+144,page+1==pages() ? RIM : hover==NEXT ? MINT : WHITE,false);
        }
    }

    /// Each paid double stroke still transfers one piece at the same energy
    /// cost. These are the single-arm limits, never a promised line cadence.
    private void gripperScale(GuiGraphicsExtractor g, int x, int y, int w) {
        WorkshopHud.text(g,text("service.grip_limit", EngineeringUnits.energy(2 * AssemblyClock.ARM_HALF_J)),x,y,w,PALE);
        int max = 1200 / AssemblyClock.armTicks(true);
        for (int i = 0; i < 2; i++) {
            int value = 1200 / AssemblyClock.armTicks(i == 1);
            int yy = y + 14 + i * 18;
            var metric = text(i == 0 ? "service.grip_single" : "service.grip_pair",
                    value, EngineeringUnits.power(AssemblyClock.armWatts(i == 1)));
            WorkshopHud.text(g,metric,x,yy,w,WHITE);
            g.fill(x,yy+10,x+w,yy+12,FACE);
            g.fill(x,yy+10,x+w*value/max,yy+12,i == 0 ? RIM : MINT);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2;
        int ink = job == Job.RECOVER ? RED : AMBER;
        int hover = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+4,y,x+W-4,y+H,INK);
        g.fill(x,y+4,x+W,y+H-4,INK);
        g.fill(x+5,y,x+85,y+2,ink);
        g.fill(x+86,y,x+W-5,y+1,RIM);
        WorkshopHud.text(g,text("service.at",survey.pin().toShortString()),x+9,y+8,W-37,WHITE);
        g.text(font,"×",x+W-17,y+8,hover==BACK ? AMBER : PALE,false);
        for (int k=0;k<tabs.length;k++) {
            int a = x + tabX(k), w = tabX(k+1) - tabX(k) - 1;
            boolean selected = jobFor(tabs[k]) == job;
            g.fill(a,y+23,a+w,y+41,hover == tabs[k] ? HOT : selected ? FACE : SHADE);
            if (selected) g.fill(a+2,y+40,a+w-2,y+41,ink);
            var title = switch (jobFor(tabs[k])) {
                case DRIVES -> tabs == REGULAR ? "service.drives" : "service.drive_short";
                case GRIPPERS -> "service.grippers";
                case RECOVER -> tabs == REGULAR ? "service.recover" : "service.pickup";
            };
            center(g,text(title),a,y+28,w,selected ? ink : PALE);
        }
        center(g, text("service.north"),x+9,y+45,PLOT,PALE);
        var heading = text(pinpoint() ? "service.check" : job==Job.RECOVER ? "service.return" : "service.pay");
        WorkshopHud.text(g,heading,x+118,y+45,W-128,PALE);
        plot(g,x+9,y+57,ink);
        receipt(g,x,y,hover,ink);
        g.fill(x+8,y+160,x+W-8,y+161,RIM);
        Component line;
        if (timeout) line = text(done ? "service.late" : "service.timeout");
        else if (invoice == null) line = text(signing ? "service.commit" : "service.query");
        else if (invoice.result()==Result.READY && !current()) line = text("service.expired");
        else if (invoice.creative() && (current() || done)) line = text("service.free");
        else if (current() && job==Job.RECOVER) line = text("service.empty");
        else if (job == Job.GRIPPERS) line = switch (invoice.result()) {
            case READY -> text("service.grip_ready");
            case BUSY -> text("service.grip_busy");
            case FINISHED -> text("service.grip_finished");
            case DONE -> text("service.grip_done", invoice.count());
            default -> Component.translatable(invoice.result().title());
        };
        else line = Component.translatable(invoice.result().title());
        WorkshopHud.text(g,line,x+9,y+169,W-18,done || current() ? WHITE : AMBER);
        if (done) {
            g.fill(x+8,y+H-28,x+W-8,y+H-6,hover==BACK ? HOT : FACE);
            center(g,text("service.back"),x+8,y+H-21,W-16,MINT);
            return;
        }
        g.fill(x+8,y+H-28,x+97,y+H-6,hover==RECHECK ? HOT : FACE);
        center(g,text("service.retry"),x+8,y+H-21,89,task==0 ? WHITE : PALE);
        int x1 = x+100, x2 = x+W-8;
        boolean hold = current() && pressed==HOLD && hover==HOLD;
        long elapsed = hold ? Util.getMillis()-began : 0;
        if (elapsed > 6000 || pressed==HOLD && !hold) { pressed = -1; elapsed = 0; }
        g.fill(x1,y+H-28,x2,y+H-6,current() && hover==HOLD ? HOT : SHADE);
        if (current()) {
            int progress = (int)Math.min(1000,elapsed)*(x2-x1)/1000;
            g.fill(x1,y+H-8,x2,y+H-6,RIM);
            g.fill(x1,y+H-8,x1+progress,y+H-6,ink);
        }
        // A blocked render thread must not turn a short click into an
        // unseen confirmation. Actually draw the release prompt first.
        armed = hold && elapsed >= 1000;
        var confirm = text(armed ? "service.release" : switch (job) {
            case DRIVES -> "service.up";
            case GRIPPERS -> "service.grip_hold";
            case RECOVER -> "service.down";
        });
        center(g,confirm,x1,y+H-21,x2-x1,current() ? ink : RIM);
    }
}
