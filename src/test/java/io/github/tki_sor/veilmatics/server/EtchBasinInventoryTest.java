package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.EtchBathPlan.Cell;
import net.neoforged.neoforge.transfer.transaction.Transaction;

public final class EtchBasinInventoryTest {
    private static final Cell FIRST=new Cell(0,0,0),SECOND=new Cell(1,0,0),UPPER=new Cell(0,3,0);
    private static void check(boolean t){if(!t)throw new AssertionError("etching water moved without a paid connected transaction");}

    public static void main(String[] args) {
        var pipe=new EtchBasinInventory(()->{});
        pipe.fit(EtchBathLayout.read(new int[]{1,0,0,0,2,1,0,0,8,0,3,0,0}));
        check(pipe.capacity(FIRST)==2000&&pipe.capacity(UPPER)==1000);
        try(var tx=Transaction.openRoot()){
            check(pipe.insert(FIRST,1700,tx)==1700);
            check(pipe.insert(UPPER,211,tx)==211);
            try(var nested=Transaction.open(tx)){
                check(pipe.draw(FIRST,250,nested));nested.commit();
            }
            check(pipe.total()==1661);
        }
        check(pipe.total()==0&&pipe.amount(FIRST)==0&&pipe.amount(UPPER)==0);
        try(var tx=Transaction.openRoot()){
            check(pipe.insert(FIRST,1700,tx)==1700);
            check(pipe.insert(UPPER,211,tx)==211);
            check(!pipe.draw(UPPER,250,tx));check(pipe.amount(UPPER)==211&&pipe.amount(FIRST)==1700);
            check(pipe.draw(SECOND,250,tx));tx.commit();
        }
        check(pipe.total()==1661&&pipe.amount(FIRST)==1450&&pipe.amount(SECOND)==1450);
        var restored=new EtchBasinInventory(()->{});
        restored.load(pipe.save());
        restored.fit(EtchBathLayout.read(new int[]{1,0,0,0,0,1,0,0,0,0,3,0,0}));
        check(restored.total()==1661&&restored.amount(FIRST)==750&&restored.amount(SECOND)==700&&restored.amount(UPPER)==211);
        restored.fit(EtchBathLayout.read(new int[]{1,0,0,0,0,0,3,0,0}));
        restored.inspectEdits();
        check(restored.total()==1661&&restored.inService()==700&&restored.amount(FIRST)==750&&restored.amount(UPPER)==211);
        try(var tx=Transaction.openRoot()){check(restored.drainService(2000,tx)==700);}
        check(restored.inService()==700&&restored.total()==1661);
        try(var tx=Transaction.openRoot()){check(restored.drainService(400,tx)==400);tx.commit();}
        check(restored.inService()==300&&restored.total()==1261);
        restored.fit(EtchBathLayout.EMPTY);
        restored.inspectEdits();
        check(restored.inService()==1261&&restored.total()==1261&&restored.visible().length==0);
        System.out.println("ETCH_BASIN_LEDGER_PASS refill=1911mB localCharge=250mB poorUpperCannotBorrow=true split=750+700+211 rollback=true serviceDrain=400mB finalHeld=1261mB");
    }
}
