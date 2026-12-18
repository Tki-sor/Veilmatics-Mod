package io.github.tki_sor.veilmatics.server;

import java.util.List;
import java.util.Map;
import java.util.Set;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Existing fitted roller parts use the real installed contacts for collision.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PressBedTransferProfileTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"press_fitted_bed_transfer");
    private static final Identifier STACKED=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"press_stacked_quote_collision");
    @SubscribeEvent public static void register(RegisterEvent event){
        event.register(Registries.TEST_FUNCTION,r->{
            r.register(ID,PressBedTransferProfileTest::run);
            r.register(STACKED,PressBedTransferProfileTest::stackedQuote);
        });
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent event){
        for(var id:List.of(ID,STACKED))
            event.registerTest(id,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,id),
                    new TestData<>(event.registerEnvironment(id),
                            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),40,0,true)));
    }
    private static final AABB ARM=new AABB(4.26/16,3.76/16,.44/16,4.38/16,4.3/16,.55/16);
    private static final AABB OLD_SOUTH_RAIL=new AABB(2.9/16,4.1/16,14.2/16,3.1/16,4.3/16,14.3/16);

    private static void run(GameTestHelper t){
        var level=t.getLevel();
        var p=t.absolutePos(new BlockPos(3,3,3));
        var units=List.of(ContentRegistry.HALL_PRESS_INTAKE.get(),ContentRegistry.HALL_PRESS_PUSHER.get(),
                ContentRegistry.HALL_PRESS_ROLLOUT.get());
        for(var unit:units){
            var loose=unit.defaultBlockState();
            check(t,present(collision(loose,level,p),OLD_SOUTH_RAIL),
                    "the loose part retains its original placement contour");
            var fitted=loose.setValue(VoxelPlantBlock.FORMED,true).setValue(PressBedTransferBlock.FITTED,true);
            for(var face:Direction.Plane.HORIZONTAL)for(int entries=0;entries<8;entries++){
                var state=fitted.setValue(PressBedTransferBlock.FACING,face).setValue(PressBedTransferBlock.ENTRY,entries);
                var shape=collision(state,level,p);
                check(t,present(shape,turn(ARM,face)),"continuous leading contact");
                check(t,present(shape,turn(ARM,face.getOpposite()))==((entries&1)!=0),"rear contact follows the fitted mask");
                check(t,present(shape,turn(ARM,face.getCounterClockWise()))==((entries&2)!=0),"left contact follows the fitted mask");
                check(t,present(shape,turn(ARM,face.getClockWise()))==((entries&4)!=0),"right contact follows the fitted mask");
                check(t,!present(shape,turn(OLD_SOUTH_RAIL,face)),"there is no invisible old straight railing");
                check(t,shape.bounds().maxY<=PressSideClearance.DECK,"no static contour impedes a real parcel above the deck");
                check(t,collision(state,level,p)==shape,"read the cached form, not freshly clipped boxes");
            }
        }
        System.out.println("PRESS_FITTED_COLLISION: fitted_states=96 real_arms=true phantom_railing=false deck_clear=true cached=true");
        t.succeed();
    }

    private static void stackedQuote(GameTestHelper t){
        var shaft=t.absolutePos(new BlockPos(3,3,3));
        // Lower press's west flywheel reaches the cell just south of it.
        // The upper press turns its real westward discharge south in that
        // neighboring cell, so the pusher has no real north arm to hit it.
        var pusher=shaft.south();var die=pusher.east();var out=pusher.south();
        var loose=ContentRegistry.HALL_PRESS_PUSHER.get().defaultBlockState()
                .setValue(PressBedTransferBlock.FACING,Direction.SOUTH);
        var roller=ContentRegistry.HALL_PRESS_ROLLOUT.get().defaultBlockState()
                .setValue(PressBedTransferBlock.FACING,Direction.SOUTH);
        var body=new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,die,PressHallPlan.FAMILY,
                Map.of(pusher,member(pusher,loose,PressBedRoute.PUSHER,Direction.EAST,Direction.SOUTH),
                       die,member(die,ContentRegistry.HALL_PRESS_BED.get().defaultBlockState(),PressHallPlan.BED,Direction.WEST),
                       out,member(out,roller,PressBedRoute.ROLLER,Direction.NORTH)),
                new VoxelPlant.Bounds(shaft,die.south()),Set.of());
        var dispatch=PressBedDispatch.compile(body,List.of(new PressBedRoute.Die(die,Direction.EAST,Direction.WEST)));
        var seat=dispatch.plan().seats().get(pusher);
        check(t,seat!=null&&seat.joinedBack().equals(Set.of(Direction.EAST)),"model the actual elbow with no north contact");
        var projected=ModulePlacement.projectPressTransfer(body,seat,loose,()->null);
        check(t,projected!=null&&projected.getValue(PressBedTransferBlock.FITTED),"quote the actual newly connected pusher");
        check(t,projected==ModulePlacement.projectPressTransfer(body,seat,null,()->loose),"quote a retained pusher identically");
        check(t,ModulePlacement.projectPressTransfer(body,seat,null,Blocks.AIR::defaultBlockState)==null,
                "a removed retained part must not be replaced in the quote");
        check(t,ModulePlacement.projectPressTransfer(body,seat,null,
                ()->loose.setValue(PressBedTransferBlock.FACING,Direction.NORTH))==null,
                "a turned retained part must keep its actual unprojected collision");
        var wheel=PressCrossbarDrive.wheelSweep(new PressCrossbarDrive.Shaft(shaft,Direction.WEST));
        var raw=collision(loose,t.getLevel(),pusher);
        var fitted=collision(projected,t.getLevel(),pusher);
        check(t,wheel.stream().anyMatch(span->present(raw,span.box().move(-pusher.getX(),-pusher.getY(),-pusher.getZ()))),
                "the loose press guide would incorrectly block the adjacent wheel");
        check(t,wheel.stream().noneMatch(span->present(fitted,span.box().move(-pusher.getX(),-pusher.getY(),-pusher.getZ()))),
                "the actual projected north side remains open to the fitted wheel");
        System.out.println("PORTAL_STACKED_QUOTE: real_elbow=true raw_wheel_overlap=true fitted_wheel_overlap=false retained_no_ghost=true");
        t.succeed();
    }

    private static VoxelPlant.Part member(BlockPos pos,BlockState state,String role,Direction... joined){
        int mask=63;
        for(var contact:joined)mask&=~(1<<contact.get3DDataValue());
        return new VoxelPlant.Part(pos,state,role,mask);
    }

    private static VoxelShape collision(BlockState state,BlockGetter level,BlockPos at){
        return state.getCollisionShape(level,at);
    }
    private static boolean present(VoxelShape shape,AABB box){
        return shape.toAabbs().stream().anyMatch(b->b.intersects(box));
    }
    private static AABB turn(AABB box,Direction direction){
        return switch(direction){
            case NORTH->box;
            case EAST->new AABB(1-box.maxZ,box.minY,box.minX,1-box.minZ,box.maxY,box.maxX);
            case SOUTH->new AABB(1-box.maxX,box.minY,1-box.maxZ,1-box.minX,box.maxY,1-box.minZ);
            case WEST->new AABB(box.minZ,box.minY,1-box.maxX,box.maxZ,box.maxY,1-box.minX);
            default->throw new IllegalArgumentException("A bed contact must be horizontal");
        };
    }
    private static void check(GameTestHelper t,boolean condition,String message){t.assertTrue(condition,message);}
}
