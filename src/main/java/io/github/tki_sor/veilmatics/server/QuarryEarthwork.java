package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.server.WireQuarry.text;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/// A folded print is a receipt for a measured strip, not a transferable list
/// of block-edit commands. The server surveys again and checks the new
/// signer's permissions. It never excavates coordinates taken from paper.
final class QuarryEarthwork{
    static final String KEY="veilmatics:grade_survey";
    record Bill(QuarryGradePost.Bay bay,List<QuarryLedger.Cut> cuts,QuarryGradePost.Survey bank,
                int useful,int water,int joules,int ticks){
        int difference(){return useful-bank.cells().size();}
    }
    private static boolean clearHeight(ServerLevel l,WireQuarry.Span row){
        for(int x=1;x<=row.reach();x++){var top=PowerCableBlock.loaded(l,row.stone(x,0));if(top==null||!top.isAir())return false;}
        return true;
    }
    static Bill bill(ServerLevel l,VoxelPlant.Snapshot g,QuarryGradePost.Bay bay,@Nullable ServerPlayer u){
        var cuts=new ArrayList<QuarryLedger.Cut>();var removed=new HashSet<BlockPos>();var row=bay.line();
        boolean wet=QuarryCoolant.of(g,row)!=null;
        int useful=0,water=0,energy=0,ticks=0;
        var dock=QuarryScraper.dock(g,row);
        if(dock!=null){
            int depth=row.start().getY()-bay.grade()-1;
            for(var c:QuarryScraper.survey(l,row,dock.pos(),depth,u)){
                // Separate soil discharge never goes into the automatic rock-return bin.
                cuts.add(c);removed.add(c.at());
                int j=c.stone().joules+100*(row.start().getY()-c.at().getY()-1);energy+=j;ticks+=10*Math.ceilDiv(j,QuarryLedger.CUT_BUDGET);
            }
        }
        if(clearHeight(l,row))for(int d=1;d<=row.depth()&&row.start().getY()-d>bay.grade();d++){
            var layer=new ArrayList<QuarryLedger.Cut>();boolean blocked=false;
            for(int x=1;x<=row.reach();x++){
                var p=row.stone(x,d);if(removed.contains(p))continue;var s=PowerCableBlock.loaded(l,p);
                if(s==null||!l.isInWorldBounds(p)||!l.getWorldBorder().isWithinBounds(p)||(u!=null&&!QuarryLedger.permitted(l,u,p))||
                        s.hasBlockEntity()||!s.getFluidState().isEmpty()){blocked=true;break;}
                if(s.isAir())continue;var material=QuarryLedger.Stone.of(s);if(material==null){blocked=true;break;}
                layer.add(new QuarryLedger.Cut(row.owner(),row.homeEnd(),p,material,wet&&material.intactable()));
            }
            // The wire is continuous: it cannot pass through a pipe, a vein
            // or a cellar just because rock beyond it would balance the bill.
            if(blocked)break;
            for(var c:layer){cuts.add(c);removed.add(c.at());
                var rock=c.stone();Item product=c.wet()?rock.block.asItem():rock.output;int n=c.wet()?1:rock.count;
                if(QuarryBackfill.useful(product))useful+=n;if(c.wet())water+=2*QuarryCoolant.DOSE;
                int j=rock.joules+100*(d-1);energy+=j;ticks+=10*Math.ceilDiv(j,QuarryLedger.CUT_BUDGET);
            }
        }
        var bank=QuarryGradePost.measure(l,bay,u,removed);energy+=QuarryBackfill.PRICE*bank.cells().size();ticks+=10*bank.cells().size();
        if((!cuts.isEmpty()||!bank.cells().isEmpty())&&l.getBlockEntity(row.owner()) instanceof QuarrySheave wheel){
            int steps=Math.abs(row.offset()-wheel.cross());energy+=steps*QuarryLedger.TRAVEL_J;ticks+=steps*10;
        }
        // The first work pulse is immediate; we don't charge the quiet delay
        // after the last product as part of the lower-bound time.
        return new Bill(bay,List.copyOf(cuts),bank,useful,water,energy,Math.max(0,ticks-10));
    }
    static Bill recommend(ServerLevel l,VoxelPlant.Snapshot g,Bill given,ServerPlayer player){
        var best=given;var row=given.bay().line();int y=given.bay().first().getY();
        for(int band=0;band<row.depth();band++){
            int dy=row.start().getY()-band-y;if(dy==0)continue;
            var virtual=new QuarryGradePost.Bay(given.bay().first().above(dy),given.bay().second().above(dy),row);var b=bill(l,g,virtual,player);
            if(b.bank().finished().size()<given.bank().finished().size()||b.bank().finished().isEmpty())continue;
            if(Math.abs(b.difference())<Math.abs(best.difference())||Math.abs(b.difference())==Math.abs(best.difference())&&b.joules()<best.joules())best=b;
        }return best;
    }
    static String fingerprint(ServerLevel l,BlockPos core,BlockPos port,Bill b){
        var buf=new StringBuilder().append(l.dimension().identifier()).append('/').append(BiomeManager.obfuscateSeed(l.getSeed())).append('/')
            .append(core.asLong()).append('/').append(port.asLong()).append('/').append(b.bay().first().asLong()).append('/').append(b.bay().second().asLong())
            .append('/').append(b.bay().line().owner().asLong()).append('/').append(b.bay().line().depth());
        for(var c:b.cuts())buf.append("|-").append(c.at().asLong()).append(':').append(c.stone().name()).append(c.wet()?'w':'d').append(':').append(c.dock().map(BlockPos::asLong).orElse(0L));
        for(var p:b.bank().cells())buf.append("|+").append(p.asLong());
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(buf.toString().getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static @Nullable String check(ItemStack stack){
        if(!stack.is(Items.PAPER))return null;var data=stack.get(DataComponents.CUSTOM_DATA);
        return data==null?null:data.copyTag().getString(KEY).orElse(null);
    }
    static boolean handled(ItemStack s){return PaperCopy.plain(s)||check(s)!=null;}
    private static final DustParticleOptions COPPER=new DustParticleOptions(0xcf8d55,.7f);
    static void preview(ServerLevel l,ServerPlayer u,Bill b){
        QuarryGradePost.show(l,u,b.bank());
        for(var c:b.cuts())l.sendParticles(u,COPPER,false,false,c.at().getX()+.5,c.at().getY()+.94,c.at().getZ()+.5,2,.12,.04,.12,0);
    }
    static InteractionResult use(ServerLevel l,QuarryLedger b,BlockPos post,ServerPlayer u,InteractionHand hand){
        var g=VoxelPlant.read(l,b.getBlockPos());var bay=b.fill.pair(g,post);var port=bay==null?null:b.fill.chute(g,bay);
        if(bay==null||port==null){u.sendOverlayMessage(text(bay==null?"grade_unpaired":"grade_chute"));return InteractionResult.SUCCESS;}
        var held=u.getItemInHand(hand);if(!QuarryLedger.permitted(l,u,bay.first())||!QuarryLedger.permitted(l,u,bay.second())
                ||!QuarryLedger.permitted(l,u,port.pos())||!QuarryLedger.permitted(l,u,b.getBlockPos())){u.sendOverlayMessage(text("protected"));return InteractionResult.SUCCESS;}
        var result=bill(l,g,bay,u);var key=fingerprint(l,b.getBlockPos(),port.pos(),result);var saved=check(held);
        if(saved!=null){
            var linked=QuarryTerraces.link(l,g,b,bay,u,hand,saved);if(linked!=null)return linked;
            if(!saved.equals(key)){u.sendOverlayMessage(text("quote_changed"));return InteractionResult.SUCCESS;}
            u.sendOverlayMessage(b.startEarthwork(l,result,port));return InteractionResult.SUCCESS;
        }
        if(!PaperCopy.plain(held))return InteractionResult.PASS;
        var output=new ItemStack(Items.PAPER);var alt=recommend(l,g,result,u);int local=b.fill.stock(l,port,false),reserve=b.fill.stock(l,port,true);
        var lore=new ArrayList<Component>();lore.add(text("bill_scope",bay.grade(),bay.line().reach(),result.bank.omitted()));
        lore.add(text("bill_parts",result.cuts().size(),result.bank().cells().size(),result.useful()));
        long topsoil=result.cuts().stream().filter(x->x.stone().soil).count();if(topsoil>0)lore.add(text("bill_soil",topsoil));
        if(result.difference()<0)lore.add(text("bill_short",-result.difference(),local,reserve));else lore.add(text("bill_spare",result.difference(),local,reserve));
        lore.add(text("bill_work",result.joules(),result.water(),Math.ceilDiv(result.ticks(),20)));
        if(alt.bay().grade()!=bay.grade())lore.add(text("bill_other",alt.bay().grade(),alt.cuts().size(),alt.bank().cells().size()));
        lore.add(text("bill_consent"));lore.add(text("area_link"));output.set(DataComponents.CUSTOM_NAME,text("bill_name"));output.set(DataComponents.LORE,new ItemLore(lore));
        CustomData.update(DataComponents.CUSTOM_DATA,output,n->{n.putString(KEY,key);n.putLong(QuarryTerraces.BEGIN,bay.first().asLong());});
        if(!PaperCopy.issue(u,hand,output)){u.sendOverlayMessage(text("bill_space"));return InteractionResult.SUCCESS;}
        preview(l,u,result);u.sendOverlayMessage(text("bill_made",result.cuts().size(),result.bank().cells().size()));return InteractionResult.SUCCESS;
    }
}
