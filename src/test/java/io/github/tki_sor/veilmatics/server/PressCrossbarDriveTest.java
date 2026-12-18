package io.github.tki_sor.veilmatics.server;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

public final class PressCrossbarDriveTest {
    public static void main(String[] args){
        check(PressCrossbarDrive.strokeJ(3,PressDieWork.FLAT)==4200,"a real single mould pays its recipe");
        check(PressCrossbarDrive.strokeJ(3,PressDieWork.FLAT,PressDieWork.FLAT)==8400,"shared sweep charges two real moulds, not a wider bed");
        var d=new PressCrossbarDrive();
        var a=d.request(10,47,2400,true,()->true,n->3,j->500);
        check(a.state()==PressCrossbarDrive.State.CHARGING&&d.creditJ()==1100&&d.issuedJ()==0,"weak line pays but moves neither bed");
        check(d.rotor().measuredAt()==10&&d.rotor().settledAt()==14&&d.rotor().angle(14)==108f,
                "actual purchased teeth turn the flywheel even while the slide waits");
        var barred=d.request(10,47,2400,true,()->true,PressCrossbarDriveTest::touch,PressCrossbarDriveTest::touch);
        check(barred.state()==PressCrossbarDrive.State.WAIT_WINDOW,"repeat in the same world tick is never charged");
        var tag=TagValueOutput.createWithoutContext(ProblemReporter.DISCARDING);
        d.save(tag);var r=new PressCrossbarDrive();
        r.load(TagValueInput.create(ProblemReporter.DISCARDING,HolderLookup.Provider.create(Stream.empty()),tag.buildResult()));
        check(r.creditJ()==1100&&r.actualShaftJ()==600&&r.actualGridJ()==500,"part-paid common stroke restores exactly");
        check(r.rotor().equals(d.rotor()),"a true tooth timestamp and angle survive a reload");
        for(var alternative:new long[]{46,49}){
            var swap=r.request(20,alternative,1200,true,()->true,PressCrossbarDriveTest::touch,PressCrossbarDriveTest::touch);
            check(swap.state()==PressCrossbarDrive.State.STALE,"another batch cannot inherit committed input work");
        }
        var powerCut=r.request(22,47,2400,true,()->false,PressCrossbarDriveTest::touch,PressCrossbarDriveTest::touch);
        check(powerCut.state()==PressCrossbarDrive.State.DISCONNECTED&&r.creditJ()==1100,"disconnection never discards or repeats work");
        check(r.rotor().angle(200)==108f&&r.rotor().settledAt()==14,"the disconnected shaft has no clock-driven motion");
        var blocked=r.request(25,47,2400,false,()->true,PressCrossbarDriveTest::touch,PressCrossbarDriveTest::touch);
        check(blocked.state()==PressCrossbarDrive.State.LOCKED&&r.creditJ()==1100,"physical block or control stop spends no paid credit");
        var ready=r.request(30,47,2400,true,()->true,n->n,j->j);
        check(ready.advance()&&ready.shaftJ()==1600&&ready.gridJ()==800&&r.issuedJ()==2400,"one common permit after two complete bills");

        var fractional=new PressCrossbarDrive();
        fractional.request(0,3,200,true,()->true,n->0,j->75);
        check(fractional.rotor().measuredAt()==-1&&fractional.rotor().angle(777)==0f,"pure electric purchase does not spin an unfunded shaft");
        var rounded=fractional.request(10,3,200,true,()->true,n->1,PressCrossbarDriveTest::touch);
        check(rounded.advance()&&rounded.shaftJ()==125&&rounded.gridJ()==75&&fractional.flywheelJ()==75,
                "the last indivisible shaft tooth leaves only its genuinely paid tail");
        var used=fractional.request(20,4,200,true,()->true,n->1,PressCrossbarDriveTest::touch);
        check(used.advance()&&fractional.flywheelJ()==75&&fractional.actualShaftJ()+fractional.actualGridJ()
                ==fractional.issuedJ()+fractional.flywheelJ(),"rotary tail conserves work across actual cohorts");
        var west=new PressCrossbarDrive.Shaft(new BlockPos(-4,9,18),Direction.WEST);
        var east=new PressCrossbarDrive.Shaft(new BlockPos(6,9,18),Direction.EAST);
        check(PressCrossbarDrive.choose(List.of(east,west),west,false,s->true,s->true,east::equals).equals(east),
                "select a live fitted source over a dry existing one at rest");
        check(PressCrossbarDrive.choose(List.of(east,west),west,true,s->true,east::equals,east::equals).equals(west),
                "do not swap drive geometry under an accepted stroke");
        check(PressCrossbarDrive.choose(List.of(east,west),west,true,east::equals,east::equals,east::equals)==null,
                "a missing fitting cannot become a phantom connected source");
        check(PressCrossbarDrive.choose(List.of(west,east),null,false,s->true,s->true,s->true)
                .equals(PressCrossbarDrive.choose(List.of(east,west),null,false,s->true,s->true,s->true)),
                "equal live sources use stable physical ordering");
        System.out.println("PressCrossbarDrive: 4200J/8400J, weak-step restore, exact once permit, disconnected hold and real rotary tail passed");
    }
    private static int touch(int needed){throw new AssertionError("Unexpected physical debit of "+needed+"J");}
    private static void check(boolean ok,String explanation){if(!ok)throw new AssertionError(explanation);}
}
