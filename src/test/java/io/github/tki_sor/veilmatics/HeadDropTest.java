package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.TowerHead;

import java.util.Random;

public final class HeadDropTest {
    public static void main(String[] args) {
        var random = new Random(0x1616);
        int units = 0;
        for (int n = 0; n < 90_000; n++) {
            int stock = random.nextInt(TowerHead.MAX_MB + 1);
            int delta = -88 + random.nextInt(127);
            int available = random.nextInt(1_001);
            int room = random.nextInt(1_001);
            var pass = HeadDrop.pass(stock, available, room, delta);
            int sum = 0, amount = 0;
            for (int i = 0; i < Math.min(Math.min(500, room), Math.min(stock, available)); i++) {
                int head = HeadDrop.steps(stock - i, delta);
                if (head == 0) break;
                sum += head;
                amount++;
            }
            check(amount == pass.movedMb() && sum == pass.sixteenths());
            check(pass.sixteenths() <= 16 * amount);
            int bill = pass.store(units / 16, units % 16);
            check(bill == Math.min(64_000, units + sum));
            units = random.nextInt(bill + 1);
        }
        check(HeadDrop.pass(48_000, 1_000, 2_000, -8).sixteenths() == 8_000);
        check(HeadDrop.pass(16_000, 500, 1_000, -13).movedMb() == 0);
        check(HeadDrop.pass(16_000, 500, 1_000, -8).movedMb() == 500);
        check(HeadDrop.pass(16_000, 0, 800, 8).movedMb() == 0);
        check(HeadDrop.pass(16_000, 800, 0, 8).movedMb() == 0);
        check(HeadDrop.pass(16_001, 500, 500, -8).sixteenths() == 501);
        System.out.println("HeadDrop: 90000 falling columns and saddle, cap, reserve, partial-delivery edges passed");
    }

    private static void check(boolean success) {
        if (!success) throw new AssertionError();
    }
}
