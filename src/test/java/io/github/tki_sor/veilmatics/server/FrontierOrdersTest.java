package io.github.tki_sor.veilmatics.server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

public final class FrontierOrdersTest {
    private FrontierOrdersTest() {}

    public static void main(String[] args) throws IOException {
        if (!FrontierOrders.GOALS.equals(List.of(4,16,4,15,5,2,8,1,4,1,24,16,4,2,2,2))) {
            throw new AssertionError("existing workshop totals changed");
        }
        checkChapter(false);
        checkChapter(true);
        checkTrial();
        checkParallelTrial();
        System.out.println("FrontierOrdersTest OK: 65536 workshop + 32 industry patterns, parallel trials and NBT reload");
    }

    private static void checkChapter(boolean industry) {
        var goals = industry ? FrontierOrders.INDUSTRY_GOALS : FrontierOrders.GOALS;
        var pos = BlockPos.ZERO;
        for (int mask=0; mask<(1<<goals.size()); mask++) {
            List<Integer> amounts = new ArrayList<>();
            int first = goals.size();
            for (int i=0; i<goals.size(); i++) {
                boolean done = (mask & (1<<i))!=0;
                if (!done) first = Math.min(first,i);
                amounts.add(goals.get(i)+(done ? i : -1));
            }
            var saved = new FrontierOrders.Progress(pos,pos,pos,pos,
                    industry ? FrontierOrders.GOALS : amounts,industry ? amounts : FrontierOrders.INDUSTRY_GOALS);
            if (saved.current()!=(industry ? 16 : first) || saved.industrialStep()!=(industry ? first : 5)) {
                throw new AssertionError(mask);
            }
        }
    }

    private static void checkTrial() throws IOException {
        var data = new CompoundTag();
        var machine = new BlockPos(-19,75,3);
        var other = machine.east();
        FrontierOrders.chargeCell(data);
        FrontierOrders.dischargeCell(data,machine);
        FrontierOrders.steel(data,machine);
        expect(data,0);
        data.putInt("assembledCells",2);
        FrontierOrders.dischargeCell(data,machine);
        expect(data,0);
        FrontierOrders.chargeCell(data);
        FrontierOrders.steel(data,machine);
        expect(data,1);
        FrontierOrders.dischargeCell(data,machine);
        data = reload(data);
        FrontierOrders.chargeCell(data);
        FrontierOrders.steel(data,other);
        expect(data,2);
        FrontierOrders.steel(data,machine);
        FrontierOrders.dischargeCell(data,other);
        expect(data,3);
        if (data.contains("trialInfuser") || data.getIntOr("steel",0)!=4
                || data.getIntOr("chargedCells",0)!=3 || data.getIntOr("dischargedCells",0)!=4) {
            throw new AssertionError("workshop ledger");
        }
    }

    private static void checkParallelTrial() throws IOException {
        var first = new BlockPos(-19,75,3);
        var second = first.east();
        var data = new CompoundTag();
        data.putInt("assembledCells",2);
        FrontierOrders.chargeCell(data);
        FrontierOrders.dischargeCell(data,first);
        FrontierOrders.dischargeCell(data,second);
        FrontierOrders.steel(data,second.east());
        expect(data,2);
        for (var machine : List.of(first,second)) {
            var saved = reload(data);
            FrontierOrders.steel(saved,machine);
            expect(saved,3);
            if (saved.contains("trialInfuser")) throw new AssertionError("completed trial retained sites");
        }

        data.putLong("trialInfuser",first.asLong());
        var legacy = reload(data);
        FrontierOrders.steel(legacy,first);
        expect(legacy,3);
        data = reload(data);
        FrontierOrders.dischargeCell(data,second);
        FrontierOrders.steel(data,first);
        expect(data,3);

        data.putInt("cellTrial",1);
        for (int i=0; i<FrontierOrders.MAX_TRIAL_INFUSERS; i++) FrontierOrders.dischargeCell(data,first.east(i));
        FrontierOrders.dischargeCell(data,first);
        FrontierOrders.dischargeCell(data,first.north());
        data = reload(data);
        if (data.getListOrEmpty("trialInfuser").size()!=FrontierOrders.MAX_TRIAL_INFUSERS)
            throw new AssertionError("trial site history not bounded");
        FrontierOrders.steel(data,second);
        expect(data,2);
        FrontierOrders.steel(data,first);
        expect(data,3);
    }

    private static CompoundTag reload(CompoundTag data) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(data,new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void expect(CompoundTag data, int step) {
        if (data.getIntOr("cellTrial",0)!=step) throw new AssertionError("expected trial step "+step);
    }
}
