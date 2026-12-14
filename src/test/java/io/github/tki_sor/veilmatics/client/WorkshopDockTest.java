package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

/** GUI coordinates, independent of the physical framebuffer scale. */
public final class WorkshopDockTest {
    private WorkshopDockTest() {}

    public static void main(String[] args) {
        check(WorkshopHud.health(1f).equals("1"));
        check(WorkshopHud.health(9.5f).equals("9.5"));
        check(WorkshopHud.health(.01f).equals("<0.1"));
        for (int w : new int[]{320, 321, 379, 380, 427, 640, 1280}) {
            for (boolean plan : new boolean[]{true, false}) {
                Layout layout = new Layout(w, 240, plan);
                for (int i = 0; i < VIEW.length; i++) {
                    var b = layout.view(i);
                    if (!plan && (i == 5 || i == 6)) {
                        check(layout.controls(b.x()+10,b.y()+10) == null);
                    } else checkButton(layout,b);
                }
                for (int i = 0; i < BUILDERS.length; i++) {
                    var b = layout.build(i);
                    if (plan) checkButton(layout,b);
                    else check(layout.controls(b.x()+12,b.y()+12) == null);
                }
                check(layout.controls(w/2,120) == null);
                check(layout.controls(layout.cameraX(),layout.cameraY()).tool() == Tool.PANEL);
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

    private static void checkButton(Layout layout, Button button) {
        check(button.x() >= 0 && button.y() >= 0);
        check(button.x()+button.w() <= layout.width() && button.y()+button.h() <= layout.height());
        for (int x=button.x(); x<button.x()+button.w(); x++) {
            for (int y=button.y(); y<button.y()+button.h(); y++) {
                check(button.equals(layout.controls(x+.5,y+.5)));
                check(Math.abs(x-layout.width()/2) > 120 || y < layout.height()-55);
            }
        }
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
