package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.client.planner.ProductionPlanner;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.ModuleNet;
import io.github.tki_sor.veilmatics.server.PowerProbeItem;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// Bridge the cost of a cut (or a saved drawing) to a real picking bench.
/// This screen can only pin quantities. It has no packet, crafting, inventory
/// or world-edit authority; the normal bench still handles every withdrawal.
final class ModulePackScreen extends Screen implements WorkshopSurface {
    private static final int W = 302, H = 216;
    private static final int INK = 0xff101c22, BASE = 0xff18282e, ROW = 0xff1b2f39, HOT = 0xff294751;
    private static final int PALE = 0xffa2b8bc, WHITE = 0xffe8eee5, RIM = 0xff425c66;
    private static final int MINT = 0xff7de5c8, GOLD = 0xffffc277;
    private static final int LESS = 0, MORE = 1, EXIT = 2, PREV = 3, NEXT = 4, OTHER = 5, FILE = 6;
    private record Clip(ModulePacking list, int copies, int page, List<KitOrder> active) {}
    private static final WeakHashMap<ClientPacketListener, Clip> CLIPS = new WeakHashMap<>();

    private final Screen back;
    private final ModulePacking book;
    private final @Nullable KitScreen bench;
    private int page, copies, pressed = -1;

    /// Identity is intentional. Unfolding a printed slip, editing a line, or
    /// adopting an identically priced but unrelated layout detaches this book.
    private static @Nullable Clip clip(List<KitOrder> active) {
        var key = Minecraft.getInstance().getConnection();
        var binding = CLIPS.get(key);
        return binding != null && binding.active == active ? binding : null;
    }

    static int batch(List<KitOrder> active) {
        var c = clip(active);
        return c == null ? 0 : c.copies;
    }

    static void open(KitScreen desk, List<KitOrder> active) {
        var c = clip(active);
        if (c != null) Minecraft.getInstance().gui.pushScreenLayer(new ModulePackScreen(desk, c.list, c.copies, c.page));
    }

    static void open(ModuleLedgerScreen bill, ModuleNet.Report cut, int copies) {
        var list = ModulePacking.from(cut);
        var c = clip(ProductionPlanner.equipment());
        var same = c != null && c.list.pages.equals(list.pages);
        Minecraft.getInstance().gui.setScreen(new ModulePackScreen(bill, list, same && copies == 1 ? c.copies : copies, same ? c.page : 0));
    }

    private ModulePackScreen(Screen back, ModulePacking list, int copies, int page) {
        super(text("kit.title"));
        this.back = back;
        this.book = list;
        this.bench = back instanceof KitScreen desk ? desk : null;
        this.copies = copies;
        this.page = page;
    }

    private boolean current() {
        var c = clip(ProductionPlanner.equipment());
        return c != null && c.copies == copies && c.page == page && c.list.pages.equals(book.pages);
    }

    @Override protected void init() { pressed = -1; }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (bench != null && !bench.atBench() || bench == null && !ModulePlanner.active()) onClose();
    }

    @Override public void onClose() {
        if (minecraft.gui.screen() != this) return;
        if (bench != null) minecraft.gui.popScreenLayer();
        else minecraft.gui.setScreen(ModulePlanner.active() ? back : null);
    }

    private void file() {
        var key = minecraft.getConnection();
        if (key == null || current()) return;
        var lines = book.pages.get(page).order(copies);
        if (lines.isEmpty()) return;
        if (bench != null) bench.file(lines);
        else ProductionPlanner.adopt(new KitDocketItem.Bill(lines));
        var ticket = ProductionPlanner.equipment();
        if (!ticket.equals(lines)) return;
        CLIPS.put(key, new Clip(book, copies, page, ticket));
        if (bench != null) onClose();
    }

    private int hit(double mouseX, double mouseY) {
        double x = mouseX - (width-W)/2, y = mouseY - (height-H)/2;
        if (y >= 4 && y < 23) {
            if (x >= W-25 && x < W-5) return EXIT;
            if (x >= 187 && x < 208 && copies > 1) return LESS;
            if (x >= 248 && x < 269 && copies < ModulePacking.MAX) return MORE;
        }
        if (y >= 192 && y < 212) {
            if (x >= 7 && x < 31 && page > 0) return PREV;
            if (x >= 69 && x < 93 && page+1 < book.pages.size()) return NEXT;
            if (x >= 96 && x < 171 && book.handKinds > 0 && book.benchPages > 0) return OTHER;
            if (x >= 174 && x < W-7 && page < book.benchPages && !current()) return FILE;
        }
        return -1;
    }

    private void move(int delta) {
        page = Math.clamp(page + delta, 0, book.pages.size() - 1);
    }

    private void change(int delta) {
        copies = Math.clamp(copies + delta, 1, ModulePacking.MAX);
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        pressed = e.isLeftMouse() ? hit(e.x(),e.y()) : -1;
        return pressed >= 0 || super.mouseClicked(e,twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        int target = pressed;
        pressed = -1;
        if (!e.isLeftMouse() || target < 0) return super.mouseReleased(e);
        if (target != hit(e.x(),e.y())) return true;
        switch (target) {
            case PREV, NEXT -> move(target == NEXT ? 1 : -1);
            case LESS, MORE -> change((target == MORE ? 1 : -1) * (e.hasShiftDown() ? 4 : 1));
            case EXIT -> onClose();
            case OTHER -> page = page >= book.benchPages ? 0 : book.benchPages;
            case FILE -> file();
            default -> {}
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double side, double amount) {
        if (amount == 0) return false;
        pressed = -1;
        double u = x - (width-W)/2, v = y - (height-H)/2;
        if (u >= 187 && u < 269 && v >= 4 && v < 23) change(amount > 0 ? 1 : -1);
        else move(amount < 0 ? 1 : -1);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        pressed = -1;
        if (minecraft.options.keyInventory.matches(e)) { onClose(); return true; }
        switch (e.key()) {
            case InputConstants.KEY_LEFT -> move(-1);
            case InputConstants.KEY_RIGHT -> move(1);
            case InputConstants.KEY_UP -> change(1);
            case InputConstants.KEY_DOWN -> change(-1);
            default -> { return super.keyPressed(e); }
        }
        return true;
    }

    private void center(GuiGraphicsExtractor g, Component label, int x, int y, int width, int color) {
        WorkshopHud.text(g,label,x+Math.max(1,(width-font.width(label))/2),y,width-2,color);
    }

    private void key(GuiGraphicsExtractor g, int action, int hover, int x, int y, int width,
                     Component label, int color, boolean enabled) {
        boolean lit = hover == action;
        g.fill(x,y,x+width,y+19,lit ? HOT : BASE);
        if (lit || action == FILE && enabled) g.fill(x+1,y+18,x+width-1,y+19,color);
        center(g,label,x,y+(pressed == action && lit ? 6 : 5),width,enabled ? color : RIM);
    }

    private int loose(ItemStack base) {
        var player = minecraft.player;
        if (player == null) return 0;
        int count = 0;
        for (int i = 0; i < 36; i++) {
            var stack = player.getInventory().getItem(i);
            if (ItemStack.isSameItemSameComponents(stack,base)) count += stack.getCount();
        }
        return count;
    }

    private List<Component> tip(ModulePacking.Part part, ItemStack base, int target, int ready) {
        var lines = new ArrayList<Component>();
        lines.add(base.getHoverName());
        lines.add(text("kit.target",part.unit(),copies,target));
        lines.add(text("kit.held",ready,Math.max(0,target-ready)));
        if (minecraft.player != null) {
            int sealed = SiteCaseItem.packed(minecraft.player.getInventory(), base.getItem());
            if (sealed > 0) lines.add(text("kit.sealed",sealed));
        }
        if (part.code() < 0) {
            var raw = PowerProbeItem.alternateCasing(base);
            if (raw != null && PowerProbeItem.alternateCasing(raw.getDefaultInstance()) == base.getItem())
                lines.add(text("kit.tool",raw.getDefaultInstance().getHoverName()));
            else lines.add(text("kit.manual"));
        }
        return lines;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2;
        int mx = g.mouseX(), my = g.mouseY(), hover = hit(mx,my);
        var leaf = book.pages.get(page);
        boolean blue = leaf.bench(), pinned = current();
        int tint = blue ? MINT : GOLD;
        g.fill(0,0,width,height,0x96051014);
        g.fill(x+3,y,x+W-3,y+H,INK);
        g.fill(x,y+3,x+W,y+H-3,INK);
        g.fill(x+4,y,x+53,y+2,tint);
        g.fill(x+54,y,x+W-4,y+1,RIM);
        WorkshopHud.text(g,title,x+10,y+9,85,WHITE);
        WorkshopHud.text(g,text("kit.total",book.count*copies),x+96,y+9,89,PALE);
        key(g,LESS,hover,x+187,y+4,21,Component.literal("−"),WHITE,copies>1);
        center(g,Component.literal("×"+copies),x+208,y+9,40,WHITE);
        key(g,MORE,hover,x+248,y+4,21,Component.literal("+"),WHITE,copies<ModulePacking.MAX);
        g.text(font,"×",x+W-18,y+9,hover==EXIT ? GOLD : PALE,false);
        g.fill(x+7,y+27,x+W-7,y+45,ROW);
        g.fill(x+7,y+27,x+9,y+45,tint);
        int local = blue ? page : page - book.benchPages;
        int span = blue ? book.benchPages : book.pages.size()-book.benchPages;
        WorkshopHud.text(g,text(blue ? "kit.equipment" : "kit.hand",local+1,span),x+13,y+32,147,tint);
        var balance = text("kit.column");
        g.text(font,balance,x+W-12-font.width(balance),y+32,PALE,false);

        List<Component> hint = null;
        for (int i = 0; i < leaf.entries().size(); i++) {
            var entry = leaf.entries().get(i);
            var stack = entry.item().getDefaultInstance();
            int need = entry.count(copies), held = loose(stack);
            int px = x + 7 + (i/6)*145, py = y + 48 + (i%6)*21;
            boolean over = mx >= px && mx < px+143 && my >= py && my < py+20;
            g.fill(px,py,px+143,py+20,over ? HOT : i%2==0 ? ROW : BASE);
            g.item(stack,px+3,py+2);
            String counts = held+"/"+need;
            int w = font.width(counts);
            WorkshopHud.text(g,stack.getHoverName(),px+22,py+6,112-w,WHITE);
            g.text(font,counts,px+139-w,py+6,held >= need ? MINT : GOLD,false);
            if (over) hint = tip(entry,stack,need,held);
        }
        g.fill(x+7,y+175,x+W-7,y+176,RIM);
        Component info = !blue ? text("kit.separate",book.handCount * copies)
                : pinned ? text("kit.next") : text("kit.whole");
        WorkshopHud.text(g,info,x+10,y+180,W-20,!blue ? GOLD : pinned ? MINT : PALE);
        key(g,PREV,hover,x+7,y+192,24,Component.literal("<"),WHITE,page>0);
        center(g,Component.literal((page+1)+"/"+book.pages.size()),x+31,y+197,38,WHITE);
        key(g,NEXT,hover,x+69,y+192,24,Component.literal(">"),WHITE,page+1<book.pages.size());
        if (book.handKinds>0 && book.benchPages>0)
            key(g,OTHER,hover,x+96,y+192,75,blue ? text("kit.other",book.handKinds)
                    : text("kit.return"),blue ? GOLD : MINT,true);
        if (pinned) center(g,text("kit.pinned"),x+174,y+197,W-181,MINT);
        else if (blue) key(g,FILE,hover,x+174,y+192,W-181,
                text(bench != null ? "kit.switch" : "kit.send",page+1),MINT,true);
        else center(g,text("kit.manual_short"),x+174,y+197,W-181,GOLD);
        if (hint != null) g.setComponentTooltipForNextFrame(font,hint,mx,my);
        else if (hover == FILE) g.setTooltipForNextFrame(text("kit.replace"),mx,my);
        else if (mx >= x+187 && mx < x+269 && my >= y+4 && my < y+23)
            g.setTooltipForNextFrame(text("kit.amount"),mx,my);
    }
}
