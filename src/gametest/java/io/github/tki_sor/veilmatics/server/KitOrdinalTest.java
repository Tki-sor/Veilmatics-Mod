package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class KitOrdinalTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"kit_reserved_ordinals");
    @SubscribeEvent public static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,KitOrdinalTest::verify));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),40,0,true)));
    }
    private static void original(GameTestHelper t,int id,Item item) {
        var expected=new KitOrder(item,17);
        int packet=id<12?0x4B000000|(id<<20)|17:0x50000000|((id-12)<<20)|17;
        t.assertValueEqual(expected.button(),packet,"canonical slot has not shifted");
        t.assertValueEqual(KitOrder.parse(packet),expected,"legacy packet still names the original machine");
    }
    private static void verify(GameTestHelper t) {
        original(t,0,ELECTROLYSIS_CELL_ITEM.get());
        original(t,11,SERVICE_DECK_ITEM.get());
        original(t,58,WIND_FOOT_ITEM.get());
        original(t,59,GRAVITY_WINCH_ITEM.get());
        original(t,60,WEIGHT_FRAME_ITEM.get());
        original(t,61,LINE_WINDING_ITEM.get());
        original(t,62,MOON_INFUSER_ITEM.get());
        original(t,229,CASTING_TAP_ITEM.get());
        var order = KitOrder.forEquipment(Map.of(SWITCHBOARD_ITEM.get(),1,STORAGE_BAY_ITEM.get(),2,
                INCOMING_FEEDER_ITEM.get(),3,OUTGOING_FEEDER_ITEM.get(),4,
                MACHINING_DRIVE_ITEM.get(),5,FOUNDRY_TUYERE_ITEM.get(),6));
        t.assertValueEqual(order.size(),6,"real station components can all be printed");
        for(var line:order) {
            t.assertTrue(line.catalogIndex()>=230,"new parts do not displace legacy slots");
            t.assertValueEqual(KitOrder.parse(line.button()),line,"new parts carry a valid registered ticket id");
        }
        t.assertValueEqual(KitOrder.quantityWord(267,1),0x5ff00001,"last device on the original page");
        t.assertValueEqual(KitOrder.quantityWord(268,33),0x70000021,"next page preserves full quantity");
        t.assertValueEqual(KitOrder.quantityWord(523,KitOrder.AMOUNT),0x7fffffff,"last valid device keeps full quantity");
        t.assertValueEqual(KitOrder.quantityWord(524,1),-1,"reject rather than alias a full page");
        for(int i=0;i<KitOrder.capacity();i++){
            var row=new KitOrder(KitOrder.catalog(i),KitOrder.AMOUNT);
            t.assertTrue(row.equals(KitOrder.parse(row.button())),"factory catalogue must round trip all real rows");
        }
        System.out.println("KIT_ORDINAL_PASS first, boundary and last legacy slots resolve; the 7 new rows append");
        t.succeed();
    }
}
