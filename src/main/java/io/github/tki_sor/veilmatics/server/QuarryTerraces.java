package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WireQuarry.text;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import org.jspecify.annotations.Nullable;

/// Four real staffs and an unbroken pair of side rails define a survey strip.
/// Varying the endpoint heights steps the grade between them. Nothing uses a
/// flood fill or treats arbitrary coordinates saved in a sheet as edit rights.
final class QuarryTerraces{
    static final String BEGIN="veilmatics:grade_start", END="veilmatics:grade_end";
    static final class Permit{
        final List<BlockPos> corners;
        private VoxelPlant.@Nullable Snapshot cached;private Map<Integer,QuarryGradePost.Bay> fields=Map.of();
        Permit(List<BlockPos> corners){this.corners=List.copyOf(corners);}
        boolean has(BlockPos p){return corners.contains(p);}
        Map<Integer,QuarryGradePost.Bay> rows(VoxelPlant.Snapshot g){
            if(cached==g)return fields;cached=g;fields=Map.of();
            if(!g.formed()||corners.size()!=4)return fields;
            var markers=QuarryGradePost.markers(g);var first=markers.get(corners.get(0));var end=markers.get(corners.get(2));
            if(first==null||end==null||!first.second().equals(corners.get(1))||!end.second().equals(corners.get(3))||
              !first.first().equals(corners.get(0))||!end.first().equals(corners.get(2)))return fields;
            var home=first.line();var other=end.line();int span=other.offset()-home.offset();
            if(span<=0||!home.owner().equals(other.owner())||!home.homeEnd().equals(other.homeEnd())||Math.abs(end.grade()-first.grade())>span)return fields;
            var lines=new HashMap<Integer,WireQuarry.Span>();for(var r:WireQuarry.spans(g))if(r.owner().equals(home.owner()))lines.put(r.offset(),r);
            var result=new LinkedHashMap<Integer,QuarryGradePost.Bay>();
            for(int i=0;i<=span;i++){
                var r=lines.get(i+home.offset());if(r==null||!r.homeEnd().equals(home.homeEnd()))return fields;
                int grade=first.grade()+Math.floorDiv((end.grade()-first.grade())*i,span);int down=r.start().getY()-grade-1;
                if(down<0||down>=r.depth())return fields;
                var a=r.start().relative(r.along().getOpposite()).below(down);var b=r.end().relative(r.along()).below(down);
                result.put(r.offset(),new QuarryGradePost.Bay(a,b,r));
            }
            fields=Collections.unmodifiableMap(result);return fields;
        }
        QuarryGradePost.@Nullable Bay at(VoxelPlant.Snapshot g,BlockPos p){
            var rs=rows(g);if(rs.isEmpty())return null;var first=rs.values().iterator().next().line();return rs.get(first.offsetOf(p));
        }
    }
    static @Nullable Permit between(QuarryGradePost.Bay a,QuarryGradePost.Bay b){
        if(a.line().offset()==b.line().offset())return null;
        if(a.line().offset()>b.line().offset()){var t=a;a=b;b=t;}
        return new Permit(List.of(a.first(),a.second(),b.first(),b.second()));
    }
    record Plan(Permit permit,VoxelPlant.Part port,List<QuarryEarthwork.Bill> bills,List<QuarryLedger.Cut> cuts,
            List<BlockPos> bank,int useful,int water,int joules,int untouched,String stamp){}
    static @Nullable Plan plan(ServerLevel l,VoxelPlant.Snapshot g,QuarryLedger motor,Permit allow,ServerPlayer actor){
        var rows=allow.rows(g);if(rows.isEmpty()||!QuarryLedger.permitted(l,actor,motor.getBlockPos()))return null;
        for(var p:allow.corners)if(!QuarryLedger.permitted(l,actor,p))return null;
        var first=rows.values().iterator().next();var port=motor.fill.chute(g,first);
        if(port==null||!QuarryLedger.permitted(l,actor,port.pos())||!(l.getBlockEntity(first.line().owner()) instanceof QuarrySheave wheel))return null;
        var bills=new ArrayList<QuarryEarthwork.Bill>();var cuts=new ArrayList<QuarryLedger.Cut>();var bank=new ArrayList<BlockPos>();
        int stock=0,water=0,work=0,skipped=0,last=wheel.cross();var signed=new StringBuilder("terrace/v1");
        for(var bay:rows.values()){
            var b=QuarryEarthwork.bill(l,g,bay,actor);bills.add(b);cuts.addAll(b.cuts());stock+=b.useful();water+=b.water();skipped+=b.bank().omitted();
            for(var c:b.cuts())work+=c.stone().joules+100*(bay.line().start().getY()-c.at().getY()-1);
            if(!b.cuts().isEmpty()){work+=Math.abs(last-bay.line().offset())*QuarryLedger.TRAVEL_J;last=bay.line().offset();}
            signed.append('/').append(QuarryEarthwork.fingerprint(l,motor.getBlockPos(),port.pos(),b));
        }
        // Return on the other track without empty shuttles. Each row's own
        // compacted layers still go down from the bottom up.
        for(var b:bills.reversed())if(!b.bank().cells().isEmpty()){
            work+=Math.abs(last-b.bay().line().offset())*QuarryLedger.TRAVEL_J;last=b.bay().line().offset();
            bank.addAll(b.bank().cells());work+=b.bank().cells().size()*QuarryBackfill.PRICE;
        }
        if(cuts.size()+bank.size()>QuarryBackfill.CAPACITY)return null;
        try{return new Plan(allow,port,List.copyOf(bills),List.copyOf(cuts),List.copyOf(bank),stock,water,work,skipped,
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(signed.toString().getBytes(StandardCharsets.UTF_8))));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    /// Returning null defers to the original single-pair receipt.
    static @Nullable InteractionResult link(ServerLevel l,VoxelPlant.Snapshot g,QuarryLedger motor,
        QuarryGradePost.Bay touched,ServerPlayer user,InteractionHand hand,String stamp){
        var held=user.getItemInHand(hand);var data=held.get(DataComponents.CUSTOM_DATA);if(data==null)return null;
        var tag=data.copyTag();var left=tag.getLong(BEGIN);if(left.isEmpty())return null;var first=motor.fill.pair(g,BlockPos.of(left.get()));
        var endTag=tag.getLong(END);boolean whole=endTag.isPresent();
        if(!whole&&first!=null&&first.equals(touched))return null;
        var last=whole?motor.fill.pair(g,BlockPos.of(endTag.get())):touched;
        if(first==null||last==null||whole&&!touched.equals(first)&&!touched.equals(last)){user.sendOverlayMessage(text("area_edge"));return InteractionResult.SUCCESS;}
        if(!whole){var oldPort=motor.fill.chute(g,first);
            if(oldPort==null||!stamp.equals(QuarryEarthwork.fingerprint(l,motor.getBlockPos(),oldPort.pos(),QuarryEarthwork.bill(l,g,first,user)))){
                user.sendOverlayMessage(text("quote_changed"));return InteractionResult.SUCCESS;}}
        var permit=between(first,last);var result=permit==null?null:plan(l,g,motor,permit,user);
        if(result==null){user.sendOverlayMessage(text("area_edge"));return InteractionResult.SUCCESS;}
        if(whole){
            if(!stamp.equals(result.stamp()))user.sendOverlayMessage(text("quote_changed"));
            else user.sendOverlayMessage(motor.startArea(l,result));return InteractionResult.SUCCESS;
        }
        if(held.getCount()!=1){user.sendOverlayMessage(text("area_single_sheet"));return InteractionResult.SUCCESS;}
        var sheet=held.copy();var bills=result.bills();var low=bills.getFirst().bay();var high=bills.getLast().bay();var lore=new ArrayList<Component>();
        lore.add(text("area_size",low.line().reach(),bills.size(),low.grade(),high.grade()));lore.add(text("bill_parts",result.cuts().size(),result.bank().size(),result.useful()));
        int balance=result.useful()-result.bank().size(),local=motor.fill.stock(l,result.port(),false),reserve=motor.fill.stock(l,result.port(),true);
        lore.add(text(balance<0?"bill_short":"bill_spare",Math.abs(balance),local,reserve));lore.add(text("area_budget",result.joules(),result.water(),result.untouched()));
        lore.add(text("area_consent"));sheet.set(DataComponents.CUSTOM_NAME,text("area_name"));sheet.set(DataComponents.LORE,new ItemLore(lore));
        CustomData.update(DataComponents.CUSTOM_DATA,sheet,n->{n.putLong(BEGIN,low.first().asLong());n.putLong(END,high.first().asLong());n.putString(QuarryEarthwork.KEY,result.stamp());});
        user.setItemInHand(hand,sheet);user.getInventory().setChanged();
        // An outline shows what was signed without flooding a large scene with markers.
        for(int i=0;i<bills.size();i++)if(i==0||i==bills.size()-1||i%3==0)QuarryEarthwork.preview(l,user,bills.get(i));
        user.sendOverlayMessage(text("area_measured",bills.size(),result.cuts().size(),result.bank().size()));return InteractionResult.SUCCESS;
    }
}
