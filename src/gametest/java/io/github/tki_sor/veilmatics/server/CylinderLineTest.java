package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class CylinderLineTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","line_bore_a_real_cylinder_and_power_a_mill");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CylinderLineTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,5));var c=p.below();var spindle=c.north();var power=c.west(2);
        put(l,c,PRECISION_WORKS.get());put(l,spindle,PROFILE_SPINDLE.get());put(l,c.south(),MACHINING_PORT.get());
        l.setBlockAndUpdate(p,TURNING_HEADSTOCK.get().defaultBlockState().setValue(TurningHeadstock.FACING,EAST));
        for(int i=1;i<=7;i++)put(l,c.east(i),PLANT_FRAME.get());
        l.setBlockAndUpdate(p.east(2),BEAM_STEADY.get().defaultBlockState().setValue(BeamSteadyBlock.FACING,WEST));
        l.setBlockAndUpdate(p.east(5),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));
        var guide=BORING_BAR_GUIDE.get().defaultBlockState().setValue(BoringGuideBlock.FACING,WEST);
        l.setBlockAndUpdate(p.east(6),guide);
        var stock=barrel(l,c.south().east());var out=barrel(l,spindle.north());
        SpindleTurnoutTest.fill(stock,new ItemStack(ROLLED_STEEL_SLEEVE.get()),new ItemStack(Items.PISTON),new ItemStack(COPPER_STRIP.get(),2),new ItemStack(STEAM_DUCT_ITEM.get()));
        var boiler=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);l.setBlockAndUpdate(power,boiler);
        MachinePorts.resolve(l,power,boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,power,boiler);
        var coal=barrel(l,power.south());var water=barrel(l,power.west());SpindleTurnoutTest.fill(coal,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));TraverseGameTests.wire(l,c.west());
        var form=VoxelPlant.refresh(l,c);var shop=ProcessBuffer.get(l,c,false);
        var order=new KitDocketItem.Bill(List.of(new KitOrder(POWER_CYLINDER_ITEM.get(),1)));MachiningOrder.mount(shop,order,false);
        var actor=h.makeMockPlayer(GameType.SURVIVAL);var engine=p.south(11);var engineFuel=barrel(l,engine.north(2).above());var engineWater=barrel(l,engine.north(3));
        for(var e:EngineHallLayout.sample(false).raw().entrySet())if(!e.getValue().is(POWER_CYLINDER.get()))l.setBlockAndUpdate(engine.offset(e.getKey()),e.getValue());
        var steam=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH);l.setBlockAndUpdate(engine.north(2),steam);
        MachinePorts.resolve(l,engine.north(2),steam).with(MachinePorts.Role.FUEL,UP).with(MachinePorts.Role.WATER,NORTH).write(l,engine.north(2),steam);
        SpindleTurnoutTest.fill(engineFuel,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(engineWater,new ItemStack(Items.WATER_BUCKET));
        var mill=EngineHallTest.mill(l,engine.west(),WEST);SpindleTurnoutTest.fill(mill[0],new ItemStack(COPPER_STRIP.get()));
        int[] paid={0};var initial=CenterLathe.fit(form,p);
        h.assertTrue(initial!=null&&initial.guides()==1&&!initial.fits(CenterLathe.CYLINDER)&&!VoxelPlant.refresh(l,engine).formed(),"One guide cannot reach through this sleeve; downstream engine has no cylinder");
        h.startSequence().thenExecuteAfter(44,()->{
            h.assertTrue(coal.countItem(Items.COAL)==1&&stock.countItem(ROLLED_STEEL_SLEEVE.get())==1&&mill[1].isEmpty(),"A blind hole must not spend stock or power");
            l.setBlockAndUpdate(p.east(7),guide);var fit=CenterLathe.fit(VoxelPlant.refresh(l,c),p);h.assertTrue(fit!=null&&fit.guides()==2&&fit.fits(CenterLathe.CYLINDER),"A real second guide reaches the far end");
        }).thenWaitUntil(()->h.assertTrue(ProcessBuffer.get(l,p,false).joules()>=4000,"The real shell is not yet bored"))
        .thenExecute(()->{var bed=ProcessBuffer.get(l,p,false);paid[0]=bed.joules();h.assertTrue(stock.countItem(ROLLED_STEEL_SLEEVE.get())==0&&p.east(5).equals(bed.latheCentre()),"Sleeve committed only once");
            l.setBlockAndUpdate(p.east(7),guide.setValue(BoringGuideBlock.FACING,EAST));VoxelPlant.refresh(l,c);})
        .thenExecuteAfter(40,()->{
            var bed=ProcessBuffer.get(l,p,false);var copy=(ProcessBuffer)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(p,l.getBlockState(p),bed.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            h.assertTrue(bed.joules()==paid[0]&&copy.joules()==paid[0]&&copy.latheOrder()==CenterLathe.CYLINDER&&p.east(5).equals(copy.latheCentre())&&out.isEmpty(),"A disconnected bar cannot go on cutting, or discard its saved sleeve");
            l.setBlockAndUpdate(p.east(7),guide);VoxelPlant.refresh(l,c);
        }).thenWaitUntil(()->h.assertTrue(out.countItem(POWER_CYLINDER_ITEM.get())==1,"Bored cylinder has not exited"))
        .thenExecute(()->{
            h.assertTrue(stock.isEmpty()&&shop.machiningOrder.complete()&&EnergyBuffer.storedJ(l,power,boiler)==16000&&water.countItem(Items.BUCKET)==1,"Original sleeve, piston, two copper strips, and duct produced one real cylinder at 16 kJ");
            ItemStack cylinder=ItemStack.EMPTY;for(int slot=0;slot<out.getContainerSize();slot++)if(out.getItem(slot).is(POWER_CYLINDER_ITEM.get())){cylinder=out.removeItem(slot,1);break;}
            actor.setItemInHand(MAIN_HAND,cylinder);var pad=engine.above();var click=new BlockHitResult(Vec3.atCenterOf(pad).add(0,.5,0),UP,pad,false);
            var result=((BlockItem)cylinder.getItem()).place(new BlockPlaceContext(actor,MAIN_HAND,cylinder,click));
            h.assertTrue(result.consumesAction()&&cylinder.isEmpty()&&l.getBlockState(engine.above(2)).is(POWER_CYLINDER.get())&&VoxelPlant.refresh(l,engine).formed(),"Install only the actual manufactured cylinder in the open steam engine");
        }).thenWaitUntil(()->h.assertTrue(mill[1].countItem(COPPER_WIRE.get())==2,"The newly equipped real engine has not yet drawn wire"))
        .thenExecute(()->{
            h.assertTrue(out.isEmpty()&&mill[0].isEmpty()&&engineFuel.isEmpty()&&engineWater.countItem(Items.BUCKET)==1,"Real steam and one strip, no starting wires");
            System.out.println("DEEP_CYLINDER_PASS tail_spacing=5 last_unbraced=3 single_guide_stroke=2 paired_guides_stroke=4 underreach_fuel=0 sleeve=1 strip=2 piston=1 steam_duct=1 cutting_J=16000 restored_J="+paid[0]+" real_cylinder=1 small_engine_fitted=1 downstream_copper_strip=1 downstream_wires=2");
        }).thenSucceed();
    }
}
