package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

public final class FrontierOrdersTest {
    private FrontierOrdersTest() {}

    public static void main(String[] args) {
        var goals = FrontierOrders.GOALS;
        var pos = BlockPos.ZERO;
        for (int mask=0; mask<(1<<goals.size()); mask++) {
            List<Integer> amounts = new ArrayList<>();
            int first = goals.size();
            for (int i=0; i<goals.size(); i++) {
                boolean done = (mask & (1<<i))!=0;
                if (!done) first = Math.min(first,i);
                amounts.add(goals.get(i)+(done ? i : -1));
            }
            var saved = new FrontierOrders.Progress(pos,pos,pos,pos,List.copyOf(amounts));
            if (saved.current()!=first) throw new AssertionError(mask);
        }
        System.out.println("FrontierOrdersTest OK: "+(1<<goals.size())+" completion patterns");
    }
}
