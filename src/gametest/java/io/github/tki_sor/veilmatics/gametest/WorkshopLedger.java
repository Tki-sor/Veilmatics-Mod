package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.WorkshopMeter;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;

/// Independent end-to-end check: derive the two observation windows from
/// physical inventories and work in progress, not the meter's dispatch log.
/// A stopped belt can hold one item and the tray can hold the rest of a batch.
final class WorkshopLedger {
    private final Item product;
    private final int units;
    private final int joules;
    private final int[] grid = new int[10];
    private final int[] receipts = new int[80];
    private long last = -1;

    WorkshopLedger(Item product, int unitsPerBatch, int gridJoulesPerBatch) {
        this.product = product;
        units = unitsPerBatch;
        joules = gridJoulesPerBatch;
    }

    /// completed includes anything on the tray, on a belt or already delivered.
    int audit(GameTestHelper t, ProcessBuffer machine, int completed) {
        long now = t.getLevel().getGameTime();
        t.assertTrue(last == -1 || now == last + 1, "核对期间不漏采、不同一刻采两次");
        last = now;

        int p = (int) (now % grid.length);
        int r = (int) (now % receipts.length);
        int total = completed / units * joules + machine.joules();
        int watts = 2 * (total - grid[p]);
        int pieces = completed - receipts[r];
        grid[p] = total;
        receipts[r] = completed;

        t.assertValueEqual(completed % units, 0, "只计整批，不将逐件出带误当新增产出");
        var meter = WorkshopMeter.read(t.getLevel(), machine.getBlockPos());
        t.assertTrue(meter.sampleTicks() >= 0 && meter.sampleTicks() <= receipts.length, "样本时长不超过四秒");
        t.assertValueEqual(meter.items(), pieces, "四秒实产 = 终点、在途和出料盘增量");
        t.assertValueEqual(meter.batches(), pieces / units, "四秒批次数不把四联当四批");
        if (pieces > 0) {
            t.assertValueEqual(meter.itemId(), Item.getId(product), "生产机台上的实物和表显产物一致");
            t.assertTrue(meter.sampleTicks() > 0, "有出货凭据时有有效采样区间");
        }
        if (joules != 0) {
            t.assertValueEqual(meter.watts(), watts, "半秒实功 = 新完工与在制耗电差 × 2");
        } else {
            t.assertValueEqual(watts, 0, "整匣供能未向电网取电");
            if (pieces > 0) t.assertValueEqual(meter.watts(), -1, "整匣装配不展示待机电网功率");
        }
        return watts;
    }
}
