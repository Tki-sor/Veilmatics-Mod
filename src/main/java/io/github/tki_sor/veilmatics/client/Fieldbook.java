package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.FieldbookDiagrams.FixedSort;
import io.github.tki_sor.veilmatics.client.FieldbookDiagrams.Link;
import io.github.tki_sor.veilmatics.client.FieldbookDiagrams.Ports;
import io.github.tki_sor.veilmatics.client.FieldbookDiagrams.RecipeLock;
import io.github.tki_sor.veilmatics.server.AmethystCollectorBlock;
import io.github.tki_sor.veilmatics.server.DeepLodes;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.FrontierOrders;
import io.github.tki_sor.veilmatics.server.FrontierOrders.Progress;
import io.github.tki_sor.veilmatics.server.FrontierSession;
import io.github.tki_sor.veilmatics.server.MeteredFeederBlock;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid="veilmatics",value=Dist.CLIENT)
public final class Fieldbook {
    private static final KeyMapping KEY=new KeyMapping("key.veilmatics.fieldbook",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYBOARD,InputConstants.KEY_K,ClientEntry.TOGGLE.getCategory());
    private static final int MINT=0xff71efce,GOLD=0xffffbd7e,WHITE=0xffecf5ff,PALE=0xffaccbd9;
    private static final int END=FrontierOrders.GOALS.size();
    private static final int INDUSTRY=END+2;
    private static final int ETCHING_ORDER=2;
    private static final int COMPLETE=INDUSTRY+FrontierOrders.INDUSTRY_GOALS.size();
    private static final int LINE_KIT=COMPLETE+1;
    private static final int LOWER_PLAN=LINE_KIT+1;
    private record Reading(Progress orders,FrontierOrders.FieldProjects projects) {
        int completed() {
            return ((projects.mineDelivered() || projects.sortedDelivered()) ? 1 : 0)+(projects.chipDelivered() ? 1 : 0)+(projects.sensorUpgraded() ? 1 : 0);
        }

        FieldbookKit nextKit() {
            if (!(projects.mineDelivered() || projects.sortedDelivered())) return FieldbookKit.MINE;
            if (!projects.chipDelivered()) return FieldbookKit.CHIP;
            if (!projects.sensorUpgraded()) return FieldbookKit.SENSOR;
            return null;
        }

        String optionalHint() {
            return switch (nextKit()) {
                case MINE -> "advance.hud_mine";
                case CHIP -> "advance.hud_chip";
                case SENSOR -> "advance.hud_sensor";
                case null -> "advance.hud_done";
            };
        }
    }
    private static volatile Reading snapshot;
    private static final FirstEtchingFeedback FIRST_ETCHING=new FirstEtchingFeedback();
    private record ProbeHelp(int guide,String note,int tick,ItemStack probe) {
        boolean current(Minecraft mc) {
            int age=mc.gui.hud.getGuiTicks()-tick;
            return age>=0 && age<60 && probing(mc) && mc.player.getMainHandItem()==probe;
        }
    }
    private static ProbeHelp recentProbe;
    private static boolean started;

    private Fieldbook() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) { event.register(KEY); }

    @SubscribeEvent
    public static void observe(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount%10!=0) return;
        var server=player.level().getServer();
        if (FrontierSession.active(server) && player.level()==server.overworld()
                && server.isSingleplayerOwner(player.nameAndId())) {
            snapshot=new Reading(FrontierOrders.progress(player),FrontierOrders.projects(player));
        }
    }

    @SubscribeEvent
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        snapshot=null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        started=false;
        clearReading();
    }

    @SubscribeEvent
    public static void respawn(ClientPlayerNetworkEvent.Clone event) {
        clearReading();
    }

    private static void clearReading() {
        snapshot=null;
        recentProbe=null;
        FIRST_ETCHING.reset();
    }

    static boolean active(Minecraft mc) {
        return mc.player!=null && mc.level!=null && mc.level.dimension()==Level.OVERWORLD
                && FrontierSession.active(mc.getSingleplayerServer());
    }

    private static boolean probing(Minecraft mc) {
        return snapshot!=null && active(mc) && CameraController.inGame() && !mc.player.isSpectator()
                && !WorkshopMode.combat() && !CameraController.planning() && !KEY.getKey().equals(InputConstants.UNKNOWN)
                && mc.player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get());
    }

    /// 只接测电笔的独立读数。组合提示中的备选线路不代表当前故障。
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void probeReading(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay()) return;
        recentProbe=null;
        var mc=Minecraft.getInstance();
        if (!probing(mc)) return;
        var line=event.getMessage();
        if (!(line.getContents() instanceof TranslatableContents key) || key.getArgs().length!=0
                || key.getFallback()!=null || !line.getSiblings().isEmpty()) return;
        int tick=mc.gui.hud.getGuiTicks();
        var probe=mc.player.getMainHandItem();
        recentProbe=switch (key.getKey()) {
            case "status.veilmatics.power_probe.open_switch" -> new ProbeHelp(Journal.POWER,"probe.open_switch",tick,probe);
            case "status.veilmatics.power_probe.steam_only" -> new ProbeHelp(Journal.POWER,"probe.steam_only",tick,probe);
            case "status.veilmatics.power_probe.shared_cell_box" -> new ProbeHelp(Journal.CELLS,"probe.shared_cell_box",tick,probe);
            case "status.veilmatics.power_probe.furnace_chip" -> new ProbeHelp(Journal.HEAT,"probe.furnace_chip",tick,probe);
            default -> null;
        };
    }

    /// 目标栏和手册共用当前命中。切换视角后，先等新投影就绪。
    private static BlockPos inspectedBlock(Minecraft mc) {
        var player=mc.player;
        if (!CameraController.inGame() || !CameraController.projectionReady()
                || player.isSpectator() || WorkshopMode.combat() || CameraController.planning()
                || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()
                || mc.crosshairPickEntity!=null
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) return null;
        var pos=hit.getBlockPos();
        if (CameraController.controlsActive() && (!CameraController.worldPointer()
                || !WorkshopPicking.reachable() || !pos.equals(WorkshopPicking.target()))) return null;
        if (!WorkshopPicking.inReach(player.getEyePosition(),hit.getLocation(),player.blockInteractionRange())
                || !mc.level.getWorldBorder().isWithinBounds(pos)) return null;
        return pos;
    }

    /// 只用目标栏已经命中的设备，原有坐标和状态优先占位。
    static Component targetHint(Minecraft mc,BlockState state,Component status,int room) {
        if (snapshot==null || !active(mc) || KEY.getKey().equals(InputConstants.UNKNOWN)) return status;
        if (!SluiceBlock.usesTopInput(state) && Journal.topic(state.getBlock().asItem(),false)==0) return status;
        if (inspectedBlock(mc)==null) return status;
        var key=Component.literal("  [").append(KEY.getTranslatedKeyMessage()).append("]");
        int free=room-mc.font.width(status)-mc.font.width(key);
        if (free<0) return status;
        var label=Component.literal(" ").append(msg("book"));
        if (mc.font.width(label)<=free) key.append(label);
        return status.copy().append(key.withColor(GOLD & 0xffffff));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (!started && active(mc)) {
            started=true;
            WorkshopMode.startBuilding();
        }
        if (recentProbe!=null && !recentProbe.current(mc)) recentProbe=null;
        var reading=snapshot;
        if (reading!=null && active(mc)) {
            var progress=reading.orders();
            if (FIRST_ETCHING.observe(progress.industry().get(ETCHING_ORDER),mc.gui.hud.getGuiTicks())
                    && current(progress)>=INDUSTRY && mc.gui.screen()==null && !mc.gui.hud.isHidden()) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME),1.13f,0.38f));
            }
        } else FIRST_ETCHING.reset();
        while (KEY.consumeClick()) {
            if (ValleyJournal.open(mc, KEY)) continue;
            var p=snapshot;
            if (p!=null && active(mc) && mc.gui.screen()==null) {
                WorkshopMode.interrupt(mc);
                var book=new Journal(p,recentProbe);
                mc.gui.setScreen(book.guide==0 && book.page==COMPLETE && current(p.orders())==COMPLETE
                        ? new PlantRoute(KEY,book,false) : book);
                recentProbe=null;
            } else if (mc.level!=null && mc.player!=null && mc.gui.screen()==null) {
                WorkshopMode.interrupt(mc);
                mc.gui.setScreen(new PlantRoute(KEY,null,false));
            }
        }
    }

    private static int cardWidth(int width) {
        return Math.min(width<490 ? 130 : 176,width-140);
    }

    static int left(int width) {
        var mc=Minecraft.getInstance();
        return snapshot!=null && active(mc) && !mc.gui.hud.isHidden() && mc.gui.screen()==null
                ? width-cardWidth(width)-5 : width;
    }

    private static boolean tucked(int width) {
        return FactoryPorts.active() || width < 490 && CameraController.planning();
    }

    static int cardHeight(int width) {
        if (tucked(width)) return 18;
        int room = WorkshopNotices.guideRoom(width, width-cardWidth(width)-5);
        return room < 38 ? 18 : room < 51 || width < 490 ? 38 : 51;
    }

    static boolean contains(double x,double y) {
        int width=Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int left=left(width), top=FactoryLabels.header(width).guideY(left);
        return y>=top && y<top+cardHeight(width) && x>=left && x<width-5;
    }

    private static Component msg(String key) { return Component.translatable("frontier.veilmatics."+key); }
    private static String name(int i) { return msg(i+".0").getString(); }
    private static int current(Progress p) {
        int page=p.current();
        return page==END ? INDUSTRY+p.industrialStep() : page;
    }
    private static int first(int page) { return page>=INDUSTRY ? INDUSTRY : 0; }
    private static int end(int page) { return page>=INDUSTRY ? COMPLETE : END; }
    private static int amount(Progress p,int i) {
        return i>=INDUSTRY ? p.industry().get(i-INDUSTRY) : p.amounts().get(i);
    }
    private static int goal(int i) {
        return i>=INDUSTRY ? FrontierOrders.INDUSTRY_GOALS.get(i-INDUSTRY) : FrontierOrders.GOALS.get(i);
    }
    private static String count(Progress p,int i) {
        return i>=end(i) ? "✓" : amount(p,i)+" / "+goal(i);
    }
    private static String number(int page) {
        int start=first(page);
        return Math.min(page+1-start,end(page)-start)+"/"+(end(page)-start);
    }
    private static boolean done(Progress p,int i) {
        return amount(p,i)>=goal(i);
    }
    private static int taskAt(int page,int x,int y,int width,double mouseX,double mouseY) {
        if (mouseX<x || mouseY<y-4 || mouseY>=y+8) return -1;
        int start=first(page), total=end(page)-start;
        for (int j=0;j<total;j++) {
            if (mouseX<x+(j+1)*width/total) return start+j;
        }
        return -1;
    }
    private static void bar(GuiGraphicsExtractor g,Progress p,int page,int x,int y,int width,boolean journal) {
        int start=first(page), total=end(page)-start;
        int hover=journal ? taskAt(page,x,y,width,g.mouseX(),g.mouseY()) : -1;
        for (int j=0;j<total;j++) {
            int a=x+j*width/total,b=x+(j+1)*width/total-2;
            int i=start+j;
            boolean selected=page==i;
            int color=done(p,i) ? MINT : 0xff395468;
            int extra=journal && (selected || i==hover) ? 1 : 0;
            g.fill(a,y-extra,b,y+3+extra,selected ? GOLD : i==hover ? WHITE : color);
        }
        if (hover>=0) g.setTooltipForNextFrame(Component.literal(
                number(hover)+"  "+name(hover)+"  "+count(p,hover)),g.mouseX(),g.mouseY());
    }
    private static String hint(Progress p,int i,boolean compact) {
        if (compact && (i==1 || i==2 || i==7)) return site(p,i).toShortString().replace(", ",",");
        if (i==COMPLETE-1 && !done(p,i)) {
            return msg(amount(p,i-1)>0 ? "trial."+amount(p,i) : "trial.assembled").getString();
        }
        if (i==11) {
            for (int next=12;next<END;next++) {
                if (!done(p,next)) return msg("ahead."+(next+1)).getString();
            }
        }
        return msg(i+".1").getString();
    }
    private static BlockPos site(Progress p,int i) {
        if (i==1 || i==INDUSTRY) return p.iron();
        if (i==2 || i==INDUSTRY+1) return p.copper();
        if (i==7 || i==INDUSTRY+2) return p.crystal();
        return p.camp();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hud(RenderHudEvent.Post event) {
        var mc=Minecraft.getInstance();
        var reading=snapshot;
        if (reading==null || !active(mc) || mc.gui.hud.isHidden() || mc.gui.screen()!=null) return;
        var p=reading.orders();
        var g=event.getGuiGraphics();
        var f=mc.font;
        int i=current(p), w=cardWidth(g.guiWidth()),x=g.guiWidth()-w-5,y=FactoryLabels.header(g.guiWidth()).guideY(x);
        g.nextStratum();
        int height=cardHeight(g.guiWidth());
        boolean compact=height<51;
        boolean firstCrystal=i>=INDUSTRY && i<=INDUSTRY+ETCHING_ORDER+1
                && FIRST_ETCHING.visible(mc.gui.hud.getGuiTicks());
        int bottom=y+height;
        WorkshopNotices.taskPaper(g,new WorkshopDock.Button(WorkshopDock.Tool.PANEL,x,y,w,height,-1),
                i+1,firstCrystal ? WorkshopTrim.CYAN : WorkshopTrim.COPPER);
        String key="["+f.plainSubstrByWidth(KEY.getTranslatedKeyMessage().getString(),32)+"]";
        if (recentProbe!=null && recentProbe.current(mc)) key+=" "+msg("probe.help").getString();
        else if (!compact) key+=" "+msg(i>=INDUSTRY ? "industry" : "book").getString();
        // A long probe legend must not push its own key or order off the plate.
        if (f.width(key)>w-51) key=f.plainSubstrByWidth(key,w-51-f.width("…"))+"…";
        int room=w-f.width(key)-15;
        String title=firstCrystal ? ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance().getHoverName().getString() : name(i);
        String numbered=firstCrystal ? title : number(i)+"  "+title;
        WorkshopHud.text(g,Component.literal(f.width(numbered)<=room ? numbered : title),x+6,y+5,room,WorkshopTrim.CYAN);
        g.text(f,key,x+w-6-f.width(key),y+5,PALE,false);
        if (height==18) return;
        boolean projects=i==COMPLETE && (!compact || reading.completed()<3);
        boolean trail=SurveyTrailHint.draw(mc,g,x+6,y+(compact ? 19 : 32),w-12,PALE);
        if (firstCrystal && (!compact || !trail)) {
            g.text(f,f.plainSubstrByWidth(msg("first_etching.pickup").getString(),w-12),x+6,y+19,WHITE,false);
        } else if (!compact || !projects && !trail) {
            String amount=count(p,i);
            g.text(f,f.plainSubstrByWidth(hint(p,i,compact),w-16-f.width(amount)),x+6,y+19,WHITE,false);
            g.text(f,amount,x+w-6-f.width(amount),y+19,GOLD,false);
        }
        if (projects && !trail) {
            int row=y+(compact ? 19 : 32);
            String amount=reading.completed()+"/3";
            g.text(f,f.plainSubstrByWidth(msg(reading.optionalHint()).getString(),w-16-f.width(amount)),x+6,row,PALE,false);
            g.text(f,amount,x+w-6-f.width(amount),row,MINT,false);
        } else if (!compact && !trail) {
            var place = msg("site").getString()+"  "+site(p,i).toShortString();
            g.text(f,f.plainSubstrByWidth(place,w-12),x+6,y+32,PALE,false);
        }
        bar(g,p,i,x+6,bottom-7,w-11,false);
    }

    /// Publish the hovered drawing, not a list of invisible slots. JEI remains optional.
    public record Symbol(ItemStack stack, Rect2i bounds) {
        public boolean contains(double x, double y) {
            return x>=bounds.getX() && x<bounds.getX()+bounds.getWidth()
                    && y>=bounds.getY() && y<bounds.getY()+bounds.getHeight();
        }
    }

    public static Symbol symbol() {
        var screen=Minecraft.getInstance().gui.screen();
        if (screen instanceof PlantRoute board) return board.symbol();
        return screen instanceof Journal book ? book.symbol : null;
    }

    private static Supplier<Component> keys;

    static Component ingredientHint() { return keys==null ? null : keys.get(); }

    public static void ingredientKeys(Supplier<Component> hint) {
        keys=hint;
    }

    static void icon(GuiGraphicsExtractor g,ItemStack stack,int x,int y) {
        g.item(stack,x,y);
        if (g.mouseX()>=x-1 && g.mouseX()<x+17 && g.mouseY()>=y-1 && g.mouseY()<y+17)
            mark(stack,x-1,y-1);
    }

    static void mark(ItemStack stack,int left,int top) {
        if (keys!=null && !stack.isEmpty() && Minecraft.getInstance().gui.screen() instanceof Journal book)
            book.symbol=new Symbol(stack,new Rect2i(left,top,18,18));
    }

    private static final class Journal extends Screen implements WorkshopSurface {
        private Symbol symbol;
        private static final int PROJECTS=1;
        private static final int SMELT=3;
        private static final int LIFT=END+1;
        private static final int STEAM=INDUSTRY+1;
        private static final int ETCHING=INDUSTRY+ETCHING_ORDER;
        private static final int SURVEY=27, MINE=28, REFINE=29, RECOVER=30, LOCK=31, STOCK=32, POWER=33, CELLS=34;
        private static final int HEAT=35,FEED=36,MOTOR=37;
        private static final int GUIDE_COUNT=MOTOR-SURVEY+1;
        private static final String[] TRIAL_STEPS={"trial.assembled","trial.charged","trial.swapped","trial.steel"};
        private record Project(String label,String help,FieldbookKit kit,boolean done,int reference) {
            Component title() { return msg(label+(done ? ".delivered" : ".pending")); }
        }
        private final Progress p;
        private final List<Project> projects;
        private final Project chip;
        private final Project suggested;
        private final String suggestion;
        private final FrontierOrders.FieldProjects history;
        private final int completed;
        private int page;
        private int guide;
        private Project detail;
        private FieldbookKit.Pack pack;
        private enum Panel { FLOW,BUILD,INPUTS,HARVEST,CATALYST,FACTORY,INGREDIENTS }
        private Panel panel=Panel.FLOW;
        /// 从出料桶返回时只记图示，不保留井位。
        private record MineLayout(boolean rear,boolean sorting) {
            static final MineLayout BASIC=new MineLayout(false,false);
        }

        /// 从备料表跳到配方再返回时，仍用打开这张表时的物料数。
        private record Visit(int page,boolean supplyPlan,int guide,Project detail,Panel panel,FieldbookKit.Pack pack,
                             Item source,MineLayout mine,FieldbookKit.Line parts) {
            Visit(int page,boolean supplyPlan,int guide,Project detail,Panel panel) {
                this(page,supplyPlan,guide,detail,panel,null,null,MineLayout.BASIC,null);
            }
        }
        private final ArrayDeque<Visit> trail=new ArrayDeque<>();
        private Visit inlineRecipe;
        private Button entry, chapter, factoryButton, plant;
        private final List<Button> cards=new ArrayList<>();
        private final Map<Integer,Button> routes=new HashMap<>();
        private final Map<Item,GuideButton> sources=new HashMap<>();
        private Button referenceButton,harvestButton,minePowerButton,surveyButton,loopButton,catalystButton,partsButton;
        private Button kitButton,buildButton,inputsButton,liftButton,supplyButton,layoutButton,unpackButton,billetButton;
        private boolean motorLift;
        private boolean sharedLoop;
        private Direction elbowPort;
        private boolean supplyPlan;
        private FieldbookKit.Line lineParts;
        private boolean alternateLayout;
        private boolean recoveryPlan;
        private boolean waterUnpack;
        private boolean hangingCollector;
        private boolean billetPlan;
        private record BoreView(BlockPos selected,BlockPos other,FixedSort fixed) {}
        private BoreView inspectedMine;
        private MineLayout mineLayout=MineLayout.BASIC;
        private Ports inspectedPorts;
        private RecipeLock inspectedLock;
        private Item feederNugget;
        private ProbeHelp help;
        private Link wireLink,mineLink,outletLink,chipLink,feederLink,lineLink;
        private int x,y,w,h;
        // One group above and, on utility cards, one below the drawing.
        private final FieldbookLeaf firstLeaf=new FieldbookLeaf(), lastLeaf=new FieldbookLeaf();
        private int paragraphs;

        Journal(Reading reading,ProbeHelp help) {
            super(Component.translatable("key.veilmatics.fieldbook"));
            p=reading.orders();
            history=reading.projects();
            chip=new Project("advance.chip","advance.chip",FieldbookKit.CHIP,history.chipDelivered(),LOCK);
            projects=List.of(
                    new Project("survey","advance.mine",FieldbookKit.MINE,(history.mineDelivered() || history.sortedDelivered()),MINE),
                    chip,
                    new Project("advance.sensor","advance.sensor",FieldbookKit.SENSOR,history.sensorUpgraded(),STOCK));
            completed=reading.completed();
            var next=reading.nextKit();
            suggested=projects.stream().filter(project->project.kit()==next).findFirst().orElse(null);
            suggestion=suggested==null ? "factory.open" : reading.optionalHint();
            page=current(p);
            if (help!=null) {
                this.help=help;
                guide=help.guide();
                return;
            }
            var mc=Minecraft.getInstance();
            var hand=mc.player.getMainHandItem();
            if (hand.is(ContentRegistry.ELECTROLYSIS_CELL_ITEM.get())
                    && mc.player.getOffhandItem().is(ContentRegistry.ARCANE_ASSEMBLER_ITEM.get())) {
                guide=FEED;
                recoveryPlan=true;
                return;
            }
            var hit=inspectedBlock(mc);
            var item=hand.getItem();
            if (hand.is(ContentRegistry.SHAFT_ELBOW_ITEM.get())) elbowPort=Direction.NORTH;
            if (hit!=null && WorkshopPicking.loaded(mc.level,hit)) {
                var block=mc.level.getBlockState(hit);
                feederNugget=MeteredFeederBlock.nuggetSampleForGuide(block);
                if (feederNugget!=null) {
                    guide=RECOVER;
                    return;
                }
                if (SluiceBlock.usesTopInput(block)) {
                    if (block.getValue(SluiceBlock.UNPACK)) {
                        guide=FEED;
                        alternateLayout=true;
                        waterUnpack=true;
                    } else {
                        page=END;
                        supplyPlan=true;
                    }
                    return;
                }
                item=block.getBlock().asItem();
                hangingCollector=block.is(ContentRegistry.AMETHYST_COLLECTOR.get())
                        && block.getValue(AmethystCollectorBlock.INTAKE)==Direction.UP;
                if (block.is(ContentRegistry.SHAFT_ELBOW.get())) elbowPort=block.getValue(ShaftElbowBlock.FACING);
                if (block.is(ContentRegistry.POWERED_MINE.get())) {
                    var selected=PoweredMineBlock.activeBore(hit,block);
                    var other=PoweredMineBlock.activeBore(hit,block.cycle(PoweredMineBlock.REAR_BORE));
                    mineLayout=new MineLayout(block.getValue(PoweredMineBlock.REAR_BORE),block.getValue(PoweredMineBlock.SORTING));
                    FixedSort fixed=mineLayout.sorting() ? switch (block.getValue(PoweredMineBlock.SORTING_ROUTE)) {
                        case DEFAULT -> null;
                        case IRON_FRONT -> new FixedSort(Items.IRON_NUGGET,Items.COPPER_NUGGET);
                        case COPPER_FRONT -> new FixedSort(Items.COPPER_NUGGET,Items.IRON_NUGGET);
                    } : null;
                    inspectedMine=new BoreView(selected.immutable(),other.immutable(),fixed);
                }
                if (block.getBlock() instanceof ElectricWorkshopBlock machine) {
                    boolean assembler=block.is(ContentRegistry.ARCANE_ASSEMBLER.get());
                    var sample=machine.lockedSample(block);
                    if (sample==null && ((page==ETCHING && block.is(ContentRegistry.ELECTROLYSIS_CELL.get()))
                            || (page==ETCHING+1 && assembler))) return;
                    var front=block.getValue(ElectricWorkshopBlock.FACING);
                    inspectedPorts=new Ports(front,assembler ? front.getClockWise() : front.getCounterClockWise());
                    if (sample!=null) inspectedLock=new RecipeLock(item,sample,machine.recipeLabel(block));
                }
            }
            int target=topic(item,!hand.isEmpty());
            if (inspectedLock!=null && !inspectedLock.iron() && !inspectedLock.copper()) target=LOCK;
            if (target==STEAM || target==END || target==LIFT) {
                page=target;
                supplyPlan=target!=LIFT;
            } else guide=target;
            alternateLayout=guide==HEAT || item==ContentRegistry.RIDGE_TURBINE_ITEM.get()
                    || (guide==FEED && item==Items.CRAFTER);
            if (hand.is(ContentRegistry.RESONANT_FLUX.get())) panel=Panel.CATALYST;
            if (item==ContentRegistry.AMETHYST_COLLECTOR_ITEM.get()) {
                detail=chip;
                panel=Panel.HARVEST;
            }
        }

        private static int topic(Item item,boolean held) {
            if (item==ContentRegistry.ARCANE_CHIP.get() || item==ContentRegistry.AMETHYST_COLLECTOR_ITEM.get()) return PROJECTS;
            if (item==ContentRegistry.GEOLOGIC_SAMPLER.get()) return SURVEY;
            if (item==ContentRegistry.POWERED_MINE_ITEM.get() || item==ContentRegistry.RIDGE_TURBINE_ITEM.get()) return MINE;
            if (!held && item==ContentRegistry.ELECTROLYSIS_CELL_ITEM.get()) return REFINE;
            if (!held && item==ContentRegistry.ARCANE_ASSEMBLER_ITEM.get()) return RECOVER;
            if (item==ContentRegistry.STOCK_SENSOR_ITEM.get()) return STOCK;
            if (item==ContentRegistry.POWER_DISCONNECT_ITEM.get() || item==ContentRegistry.FEEDER_GOVERNOR_ITEM.get()
                    || item==ContentRegistry.SUPPLY_YOKE_ITEM.get() || item==ContentRegistry.SPAN_MAST_ITEM.get()
                    || item==ContentRegistry.LINE_WINDING_ITEM.get()
                    || item==ContentRegistry.GRAVITY_WINCH_ITEM.get() || item==ContentRegistry.WEIGHT_FRAME_ITEM.get()
                    || item==ContentRegistry.SUNWELL_ITEM.get() || item==ContentRegistry.HELIOSTAT_ITEM.get()
                    || item==ContentRegistry.SUN_CROWN_ITEM.get() || item==ContentRegistry.SUN_RISER_ITEM.get()
                    || item==ContentRegistry.DUSK_GLASS_ITEM.get()
                    || item==ContentRegistry.DEMAND_WATCH_ITEM.get()
                    || item==ContentRegistry.MOON_LENS_ITEM.get()
                    || item==ContentRegistry.MOON_CAROUSEL_ITEM.get()
                    || item==ContentRegistry.THERMAL_BREAKER_ITEM.get() || item==ContentRegistry.FOLDWING_TURBINE_ITEM.get()
                    || item==ContentRegistry.WIRE_BRIDGE_ITEM.get()
                    || item==ContentRegistry.YARD_LIGHT_ITEM.get() || item==ContentRegistry.YARD_LENS_ITEM.get()
                    || item==ContentRegistry.POWER_ACCUMULATOR_ITEM.get()) return POWER;
            if (item==ContentRegistry.MOON_CELL_GENERATOR_ITEM.get()) return CELLS;
            if (item==ContentRegistry.METERED_FEEDER_ITEM.get()
                    || held && (item==Items.CRAFTER || item==ContentRegistry.RESONANT_FLUX.get())) return FEED;
            if (item==ContentRegistry.ELECTRIC_MOTOR_ITEM.get()
                    || item==ContentRegistry.FLYWHEEL_STARTER_ITEM.get()) return MOTOR;
            if (item==ContentRegistry.MECHANICAL_LIFT_ITEM.get() || item==ContentRegistry.MOON_RESONATOR_ITEM.get()
                    || item==ContentRegistry.SHAFT_FORK_ITEM.get()
                    || item==ContentRegistry.SHAFT_CLUTCH_ITEM.get() || item==ContentRegistry.SHAFT_ELBOW_ITEM.get()) return LIFT;
            if (item==ContentRegistry.ROCK_CONDENSER_ITEM.get()) return END;
            if (item==ContentRegistry.RIVER_PUMP_ITEM.get()) return STEAM;
            if (item==ContentRegistry.HEAT_BRIDGE_ITEM.get()) return HEAT;
            return 0;
        }

        private int chapterPage() {
            return page>=INDUSTRY ? INDUSTRY+p.industrialStep() : p.current();
        }

        private void leaveStation() {
            help=null;
            if (panel==Panel.CATALYST || panel==Panel.FACTORY || panel==Panel.INGREDIENTS) panel=Panel.FLOW;
            sharedLoop=false;
            elbowPort=null;
            lineParts=null;
            inlineRecipe=null;
            waterUnpack=false;
            hangingCollector=false;
            billetPlan=false;
            inspectedMine=null;
            mineLayout=MineLayout.BASIC;
            inspectedPorts=null;
            inspectedLock=null;
            feederNugget=null;
        }

        private void clearRoute() {
            trail.clear();
            recoveryPlan=false;
        }

        private static boolean trialStation(int page) {
            return page==ETCHING || page==ETCHING+1;
        }

        /// 从试产里的电缆打开时，只翻备料、下层和上层，保留原工序来路。
        private boolean linePreview() {
            var origin=trail.peek();
            return guide==0 && page>=LINE_KIT && origin!=null && origin.guide()==0 && trialStation(origin.page());
        }

        private void turn(int step) {
            leaveStation();
            boolean preview=linePreview();
            if (!preview) clearRoute();
            if (detail!=null) {
                detail=projects.get(Math.floorMod(projects.indexOf(detail)+step,projects.size()));
                if (pack!=null) pack=detail.kit().read(minecraft.player.getInventory());
                if (panel==Panel.HARVEST) panel=Panel.FLOW;
                syncControls();
                return;
            }
            if (guide!=0) {
                int index=guide==PROJECTS ? 0 : guide-SURVEY+1;
                int next=Math.floorMod(index+step,GUIDE_COUNT+1);
                guide=next==0 ? PROJECTS : SURVEY+next-1;
                alternateLayout=false;
                syncControls();
                return;
            }
            int start=first(page), last=end(page);
            if (start==0 && (p.current()==END || page==LIFT)) last=LIFT;
            if (start==INDUSTRY) last=preview || chapterPage()==COMPLETE ? LOWER_PLAN+1 : COMPLETE-1;
            if (preview) start=LINE_KIT;
            page=start+Math.floorMod(page-start+step,last-start+1);
            supplyPlan=false;
            syncControls();
        }

        private Component otherChapter() {
            return msg(page>=INDUSTRY ? "workshop" : "industry");
        }

        private Component entryLabel() {
            if (inlineRecipe!=null || !trail.isEmpty()) return Component.translatable("gui.back");
            if (detail!=null) return msg("advance.back");
            return msg(guide==0 ? "survey.guide" : "book");
        }

        private void syncControls() {
            symbol=null;
            firstLeaf.reset();
            lastLeaf.reset();
            entry.setMessage(entryLabel());
            plant.setVisible(guide==0);
            loopButton.setVisible(guide==0 && page==LIFT);
            loopButton.setMessage(msg(sharedLoop ? "lift.back" : "lift.loop"));
            liftButton.setVisible(loopButton.isVisible() && !sharedLoop);
            liftButton.setMessage(msg(motorLift ? "lift.water" : "lift.motor"));
            /// 不抢装匣所需的前两片；手册入口与直接查看取样器仍可提前走。
            boolean early=page>=ETCHING && page<COMPLETE && done(p,ETCHING+1) && !(history.mineDelivered() || history.sortedDelivered());
            surveyButton.setVisible(guide==0 && (early || page==COMPLETE && current(p)==COMPLETE));
            surveyButton.setMessage(msg(page==COMPLETE ? suggestion : "survey.early"));
            supplyButton.setVisible(guide==0 && (page==SMELT || page==END || page==STEAM || page==LINE_KIT));
            partsButton.setVisible(lineParts!=null && !lineParts.ingredients().isEmpty());
            partsButton.setMessage(msg(panel==Panel.INGREDIENTS ? "layout.blocks" : "layout.craft"));
            if (page==LINE_KIT) supplyButton.setMessage(lineParts==null ? msg("advance.kit") : Component.translatable("gui.back"));
            else {
                String supply=page==SMELT ? "charcoal." : page==END ? "rock." : "pump.";
                supplyButton.setMessage(msg(supply+(supplyPlan ? "back" : "open")));
            }
            boolean lockPlan=guide==LOCK && (inspectedLock==null || inspectedLock.sample()==ContentRegistry.MOON_DRIVE.get()
                    || inspectedLock.belts() || chipLock());
            boolean recoveryLayout=guide==RECOVER && (fromSorting() ||
                    inspectedLock!=null && inspectedLock.sample()==Items.IRON_NUGGET);
            if (recoveryLayout && !alternateLayout) layoutButton.setPosition(x+11,y+h-53);
            else layoutButton.setPosition(x+w-112,y+37);
            layoutButton.setVisible(guide==MINE || recoveryLayout || lockPlan || guide==CELLS || guide==HEAT || guide==FEED || guide==MOTOR);
            layoutButton.setMessage(msg((mineOutlet() ? "outlet." : layoutKey())+(alternateLayout ? "back" : "open")));
            unpackButton.setVisible(guide==FEED && alternateLayout);
            unpackButton.setMessage(msg(waterUnpack ? "freight.table" : "freight.water"));
            billetButton.setVisible(guide==HEAT && alternateLayout);
            billetButton.setMessage(msg(billetPlan ? "heat.furnaces" : "heat.billet"));
            boolean list=guide==PROJECTS && detail==null;
            boolean factory=panel==Panel.FACTORY;
            factoryButton.setVisible(list);
            factoryButton.setMessage(msg(factory ? "advance.back" : "factory.open"));
            for (var card:cards) card.setVisible(list && !factory);
            for (var route:routes.values()) route.setVisible(list && factory);
            kitButton.setVisible(detail!=null);
            kitButton.setMessage(msg(panel==Panel.FLOW ? "advance.kit" : "advance.flow"));
            referenceButton.setVisible(detail!=null);
            if (detail!=null) {
                referenceButton.setMessage(Component.translatable("frontier.veilmatics.advance.open",msg(reference()+".0")));
            }
            harvestButton.setVisible(detail==chip && panel==Panel.FLOW);
            minePowerButton.setVisible(mineProject() && panel==Panel.FLOW);
            buildButton.setVisible(pack!=null);
            inputsButton.setVisible(pack!=null);
            inputsButton.setMessage(msg(mineProject() ? "advance.mine_power" : "advance.feed"));
            layoutSources();
            boolean oreLine=guide==FEED && !alternateLayout;
            catalystButton.setVisible(oreLine);
            catalystButton.setMessage(msg(panel==Panel.CATALYST ? "catalyst.back" : "catalyst.open"));
            wireLink.setVisible(oreLine);
            mineLink.setVisible(oreLine);
            outletLink.setVisible(guide==MINE && !alternateLayout);
            if (outletLink.isVisible()) outletLink.describe(msg(mineLayout.sorting() ? "survey.sort_title" : "outlet.link"),
                    msg((mineLayout.sorting() ? RECOVER : FEED)+".0"));
            chipLink.setVisible(guide==HEAT && !alternateLayout);
            feederLink.setVisible(panel==Panel.HARVEST && !hangingCollector);
            lineLink.setVisible(guide==0 && trialStation(page));
            if (getFocused() instanceof Button button && !button.isVisible()) setFocused(entry);
        }

        private boolean chipLock() {
            return inspectedLock!=null && inspectedLock.machine()==ContentRegistry.ARCANE_ASSEMBLER_ITEM.get()
                    && inspectedLock.sample()==ContentRegistry.MOON_STEEL.get();
        }

        /// 只有从分选井口或工厂的分选目标进入回锭图时，才给出另一种铁粒用法。
        private boolean fromSorting() {
            var origin=trail.peek();
            return guide==RECOVER && origin!=null && (origin.panel()==Panel.FACTORY
                    || origin.guide()==MINE && origin.mine().sorting());
        }

        private String layoutKey() {
            return switch (guide) {
                case MINE -> "ridge.";
                case RECOVER -> fromSorting() ? "cold_press." : "iron_line.";
                case LOCK -> chipLock() ? "quad." : "restock.";
                case CELLS -> "cell_route.";
                case FEED -> "freight.";
                case MOTOR -> "stack.";
                default -> "heat.";
            };
        }

        private void visit(Visit destination) {
            leaveStation();
            page=destination.page();
            supplyPlan=destination.supplyPlan();
            detail=destination.detail();
            panel=destination.panel();
            guide=destination.guide();
            alternateLayout=false;
            pack=destination.pack();
            mineLayout=destination.mine();
            lineParts=destination.parts();
            chapter.setMessage(otherChapter());
            syncControls();
        }

        private boolean mineOutlet() {
            return guide==FEED && !trail.isEmpty() && trail.peek().guide()==MINE;
        }

        private boolean quenchPlan() {
            return guide==HEAT && !trail.isEmpty() && trail.peek().panel()==Panel.FACTORY;
        }

        private boolean fromFactory() {
            for (var parent:trail) if (parent.panel()==Panel.FACTORY) return true;
            return false;
        }

        private void follow(int target) {
            follow(target,null);
        }

        private Visit origin(Item source) {
            return new Visit(page,supplyPlan,guide,detail,panel,pack,source,mineLayout,lineParts);
        }

        private void follow(int target,Item source) {
            if (target==MINE && mineOutlet() || target==LINE_KIT && !trail.isEmpty() && trail.peek().parts()!=null) {
                back();
                return;
            }
            if (target==LINE_KIT && lineParts!=null) {
                inlineRecipe=origin(source);
                lineParts=null;
                syncControls();
                setFocused(supplyButton);
                return;
            }
            trail.push(origin(source));
            if (target==STEAM || target==ETCHING || target==LINE_KIT || source!=null && target!=PROJECTS) {
                visit(new Visit(target,false,0,null,Panel.FLOW));
            } else {
                var view=panel==Panel.FACTORY && target==FEED ? Panel.CATALYST : Panel.FLOW;
                visit(new Visit(page,supplyPlan,target,target==PROJECTS ? chip : null,view));
            }
            setFocused(entry);
        }

        private void back() {
            if (inlineRecipe!=null || !trail.isEmpty()) {
                boolean preview=inlineRecipe==null && linePreview();
                var previous=inlineRecipe!=null ? inlineRecipe : trail.pop();
                int child=guide;
                var route=previous.panel()==Panel.FACTORY ? routes.get(child) : null;
                boolean viaFeeder=child==FEED && previous.panel()==Panel.HARVEST;
                visit(previous);
                if (minecraft.getLastInputType().isKeyboard()) {
                    if (preview) setFocused(lineLink);
                    else if (route!=null) setFocused(route);
                    else if (previous.source()!=null) setFocused(sources.get(previous.source()));
                    else if (detail!=null) setFocused(viaFeeder ? feederLink : referenceButton);
                    else if (guide==MINE) setFocused(outletLink);
                    else if (guide==FEED) setFocused(child==POWER ? wireLink : mineLink);
                    else if (guide==HEAT) setFocused(chipLink);
                    else if (surveyButton.isVisible()) setFocused(surveyButton);
                }
            } else {
                int card=detail==null ? -1 : projects.indexOf(detail);
                showGuide(guide==0 || card>=0 ? PROJECTS : 0);
                if (card>=0 && minecraft.getLastInputType().isKeyboard()) setFocused(cards.get(card));
            }
        }

        private void showGuide(int target) {
            clearRoute();
            visit(new Visit(page,supplyPlan,target,null,Panel.FLOW));
        }

        private void showTask(int target) {
            page=target;
            supplyPlan=false;
            showGuide(0);
        }

        private int tabX(int index) {
            return x+144+index*(w-154)/GUIDE_COUNT;
        }

        private int guideAt(double mouseX,double mouseY) {
            if (mouseY<y+23 || mouseY>=y+35 || mouseX<x+10) return -1;
            if (mouseX<tabX(0)) return PROJECTS;
            for (int j=0;j<GUIDE_COUNT;j++) {
                if (mouseX<tabX(j+1)) return SURVEY+j;
            }
            return -1;
        }

        private Button card(int i,int total,Item icon,boolean done,Component title,Component body,
                            Component destination,Runnable open) {
            int top=y+41+i*(h-68)/total;
            int bottom=y+41+(i+1)*(h-68)/total-5;
            var label=title.copy().append(" · ").append(body);
            var link=Component.translatable("frontier.veilmatics.advance.open",destination);
            return addRenderableWidget(new GuideButton(x+10,top,w-20,bottom-top,label,open) {
                @Override protected void paint(GuiGraphicsExtractor g) {
                    Journal.this.drawCard(g,icon,done,title,body,link,getY(),getBottom(),isHighlighted());
                }
            });
        }

        /// 标题只记这道工序的首次交付，不代表已经跑完下游示例。
        private void factoryRoute(int target,Item icon,String key,boolean first) {
            routes.put(target,card(routes.size(),3,icon,first,msg(first ? key+".first" : key),msg(key+".note"),
                    msg(target==HEAT ? key : target+".0"),()->follow(target)));
        }

        private void openProject(Project project) {
            detail=project;
            syncControls();
            if (minecraft.getLastInputType().isKeyboard()) setFocused(kitButton);
        }

        /// 联线完成页沿用 HUD 的选做建议；工厂列表仍可自由挑选路线。
        private void openSuggestion() {
            if (page!=COMPLETE) {
                follow(SURVEY);
                return;
            }
            trail.push(origin(null));
            visit(new Visit(page,false,PROJECTS,suggested,suggested==null ? Panel.FACTORY : Panel.FLOW));
            if (minecraft.getLastInputType().isKeyboard()) setFocused(suggested==null ? routes.get(FEED) : kitButton);
        }

        private void toggleKit() {
            boolean fromHarvest=panel==Panel.HARVEST;
            hangingCollector=false;
            pack=panel==Panel.FLOW ? detail.kit().read(minecraft.player.getInventory()) : null;
            panel=pack==null ? Panel.FLOW : Panel.BUILD;
            syncControls();
            if (minecraft.getLastInputType().isKeyboard()) {
                if (pack!=null) setFocused(buildButton);
                else if (fromHarvest) setFocused(harvestButton);
            }
        }

        private void showList(Panel list) {
            panel=list;
            syncControls();
        }

        private int materialWidth() { return (w-20)/2-2; }
        private int materialLeft(int index) { return x+10+(index%2)*(materialWidth()+2); }
        private int materialTop(int index) { return y+(panel==Panel.INGREDIENTS ? 87 : 99)+(index/2)*20; }

        private void source(Item item,int target) {
            var label=Component.translatable("frontier.veilmatics.advance.open",item.getDefaultInstance().getHoverName());
            sources.put(item,addRenderableWidget(new GuideButton(0,0,materialWidth(),18,label,()->follow(target,item)) {
                @Override protected void paint(GuiGraphicsExtractor g) {
                    g.text(font,"›",getX()+20,getY()+5,MINT,false);
                    if (isHighlighted()) g.outline(getX(),getY(),getWidth(),getHeight(),MINT);
                }
            }));
        }

        private List<FieldbookKit.Need> needs() {
            if (lineParts!=null) return panel==Panel.INGREDIENTS ? lineParts.ingredients() : lineParts.blocks();
            return panel==Panel.INPUTS ? pack.inputs() : pack.build();
        }

        /// 只把清单上缺少且有具体做法的物料变成入口。
        private void layoutSources() {
            for (var button:sources.values()) button.setVisible(false);
            if (pack==null && lineParts==null) return;
            var needs=needs();
            for (int i=0;i<needs.size();i++) {
                var need=needs.get(i);
                var button=sources.get(need.item());
                if (button==null || need.have()>=need.required()) continue;
                button.setPosition(materialLeft(i),materialTop(i));
                button.setVisible(true);
            }
        }

        private boolean mineProject() {
            return detail!=null && detail.kit()==FieldbookKit.MINE;
        }

        private int reference() {
            if (panel==Panel.HARVEST) return ETCHING;
            return mineProject() && panel==Panel.INPUTS ? STEAM : detail.reference();
        }

        private void openMinePower() {
            pack=detail.kit().read(minecraft.player.getInventory());
            showList(Panel.INPUTS);
            if (minecraft.getLastInputType().isKeyboard()) setFocused(referenceButton);
        }

        private void openHarvest() {
            panel=Panel.HARVEST;
            syncControls();
            if (minecraft.getLastInputType().isKeyboard()) setFocused(kitButton);
        }

        @Override public boolean mouseScrolled(double u,double v,double dx,double dy) {
            return firstLeaf.scroll(u,v,dy) || lastLeaf.scroll(u,v,dy) || super.mouseScrolled(u,v,dx,dy);
        }

        @Override public boolean keyPressed(KeyEvent event) {
            int step=switch (event.input()) {
                case InputConstants.KEY_PAGEUP -> -1;
                case InputConstants.KEY_PAGEDOWN -> 1;
                default -> 0;
            };
            if (step!=0 && (firstLeaf.isVisible() || lastLeaf.isVisible())) {
                // Scroll both halves in reading order, unless the player has
                // focused a particular half with Tab or the mouse.
                if (getFocused() instanceof FieldbookLeaf leaf && leaf.isVisible()) leaf.turn(step);
                else if (step>0) {
                    if (!firstLeaf.turn(step)) lastLeaf.turn(step);
                } else if (!lastLeaf.turn(step)) firstLeaf.turn(step);
                return true;
            }
            return super.keyPressed(event);
        }

        @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick) {
            if (event.isLeftMouse()) {
                int target=guide==0 ? taskAt(page,x+10,y+26,w-20,event.x(),event.y())
                        : guideAt(event.x(),event.y());
                if (target>=0) {
                    if (guide==0) showTask(target);
                    else showGuide(target);
                    return true;
                }
            }
            return super.mouseClicked(event,doubleClick);
        }

        @Override protected void init() {
            w=Math.min(width-12,420);
            h=Math.min(height-8,248);
            x=(width-w)/2;
            y=(height-h)/2;
            int bottom=y+h-26;
            // Reserve enough space for the full chapter labels at 320×240.
            int closeWidth=Math.clamp(w-257,51,72);
            int entryWidth=Math.min(92,w-225);
            plant=addRenderableWidget(new GuideButton(x+6,y+4,97,17,Component.translatable("plant.veilmatics.title"),
                    ()->minecraft.gui.setScreen(new PlantRoute(KEY,this,true))));
            entry=addRenderableWidget(Button.builder(entryLabel(),b->back()).bounds(x+108,y+4,entryWidth,17).build());
            addRenderableWidget(Button.builder(Component.literal("<"),b->turn(-1)).bounds(x+8,bottom,24,19).build());
            addRenderableWidget(Button.builder(Component.literal(">"),b->turn(1)).bounds(x+36,bottom,24,19).build());
            addRenderableWidget(Button.builder(msg("now"),b->showTask(guide==0 && trail.isEmpty() && !supplyPlan && page!=LIFT
                            ? chapterPage() : current(p)))
                    .bounds(x+64,bottom,75,19).build());
            chapter=addRenderableWidget(Button.builder(otherChapter(),
                    b->showTask(page>=INDUSTRY ? p.current() : INDUSTRY+p.industrialStep()))
                    .bounds(x+143,bottom,Math.min(106,w-155-closeWidth),19).build());
            addRenderableWidget(Button.builder(msg("close"),b->onClose()).bounds(x+w-8-closeWidth,bottom,closeWidth,19).build());
            factoryButton=addRenderableWidget(new GuideButton(x+w-113,y+4,103,17,msg("factory.open"),()->{
                if (panel==Panel.FACTORY) showGuide(PROJECTS);
                else {
                    panel=Panel.FACTORY;
                    syncControls();
                }
            }));
            cards.clear();
            for (int i=0;i<projects.size();i++) {
                var project=projects.get(i);
                cards.add(card(i,projects.size(),project.kit().icon(),project.done(),project.title(),
                        msg(project.help()+".short"),msg("advance.materials"),()->openProject(project)));
            }
            routes.clear();
            factoryRoute(FEED,ContentRegistry.RESONANT_FLUX.get(),"factory.flux",history.fluxDelivered());
            factoryRoute(RECOVER,ContentRegistry.POWERED_MINE_ITEM.get(),"factory.sort",history.sortedDelivered());
            factoryRoute(HEAT,Items.WATER_BUCKET,"factory.quench",history.steelQuenched());
            kitButton=addRenderableWidget(new GuideButton(x+10,y+h-51,91,19,msg("advance.kit"),this::toggleKit));
            referenceButton=addRenderableWidget(new GuideButton(x+104,y+h-51,w-114,19,Component.empty(),
                    ()->follow(reference())));
            var harvest=Component.literal(history.shardsDelivered() ? "✓ " : "").append(msg("advance.crystals"));
            harvestButton=addRenderableWidget(new GuideButton(x+w-101,y+38,91,15,harvest,this::openHarvest) {
                @Override protected void paint(GuiGraphicsExtractor g) {
                    super.paint(g);
                    if (isHighlighted()) {
                        boolean key=isFocused() && minecraft.getLastInputType().isKeyboard();
                        g.setTooltipForNextFrame(harvestStatus(),key ? getX()+8 : g.mouseX(),key ? getY()+7 : g.mouseY());
                    }
                }
            });
            minePowerButton=addRenderableWidget(new GuideButton(x+w-111,y+38,101,15,
                    msg("advance.mine_power"),this::openMinePower));
            buildButton=addRenderableWidget(new GuideButton(x+10,y+55,w/2-11,16,
                    msg("advance.build"),()->showList(Panel.BUILD)));
            inputsButton=addRenderableWidget(new GuideButton(x+w/2+1,y+55,w-w/2-11,16,
                    msg("advance.feed"),()->showList(Panel.INPUTS)));
            sources.clear();
            source(Items.COPPER_INGOT,2);
            source(ContentRegistry.SHAFT_ITEM.get(),4);
            source(Items.BARREL,5);
            source(Items.AMETHYST_SHARD,7);
            source(ContentRegistry.IRON_PLATE.get(),7);
            source(ContentRegistry.MOON_STEEL.get(),8);
            source(ContentRegistry.STEEL_PLATE.get(),12);
            source(ContentRegistry.ETCHED_CRYSTAL.get(),ETCHING);
            source(ContentRegistry.ARCANE_CHIP.get(),PROJECTS);
            source(ContentRegistry.BELT_ITEM.get(),5);
            source(ContentRegistry.MOON_INFUSER_ITEM.get(),8);
            source(ContentRegistry.STEAM_GENERATOR_ITEM.get(),STEAM);
            source(ContentRegistry.POWER_CABLE_ITEM.get(),STEAM);
            source(ContentRegistry.ELECTROLYSIS_CELL_ITEM.get(),ETCHING);
            source(ContentRegistry.ARCANE_ASSEMBLER_ITEM.get(),ETCHING+1);
            source(ContentRegistry.MOON_RESONATOR_ITEM.get(),LINE_KIT);
            source(ContentRegistry.MOON_DRIVE.get(),13);
            source(Items.FURNACE,SMELT);
            source(Items.WATER_BUCKET,STEAM);
            liftButton=addRenderableWidget(new GuideButton(x+w-112,y+37,102,15,msg("lift.motor"),()->{
                motorLift=!motorLift;
                syncControls();
            }));
            loopButton=addRenderableWidget(new GuideButton(x+w/2+35,y+h-45,102,15,msg("lift.loop"),()->{
                sharedLoop=!sharedLoop;
                syncControls();
            }));
            surveyButton=addRenderableWidget(new GuideButton(x+w-112,y+37,102,15,msg("survey.early"),this::openSuggestion) {
                @Override protected void paint(GuiGraphicsExtractor g) {
                    super.paint(g);
                    if (page==COMPLETE || !isHighlighted()) return;
                    boolean key=isFocused() && minecraft.getLastInputType().isKeyboard();
                    g.setComponentTooltipForNextFrame(Journal.this.font,List.of(msg("survey.reserve")),
                            key ? getX()+8 : g.mouseX(),key ? getY()+7 : g.mouseY());
                }
            });
            supplyButton=addRenderableWidget(new GuideButton(x+w-112,y+37,102,15,msg("pump.open"),()->{
                if (inlineRecipe!=null) {
                    back();
                    return;
                }
                if (page==LINE_KIT) {
                    lineParts=lineParts==null ? FieldbookKit.lineParts(minecraft.player.getInventory()) : null;
                    panel=Panel.FLOW;
                } else supplyPlan=!supplyPlan;
                syncControls();
            }));
            partsButton=addRenderableWidget(new GuideButton(x+w-196,y+37,80,15,msg("layout.craft"),
                    ()->showList(panel==Panel.INGREDIENTS ? Panel.FLOW : Panel.INGREDIENTS)));
            layoutButton=addRenderableWidget(new GuideButton(x+w-112,y+37,102,15,msg("heat.open"),()->{
                alternateLayout=!alternateLayout;
                billetPlan=false;
                syncControls();
            }));
            catalystButton=addRenderableWidget(new GuideButton(x+w/2-139,y+h-49,76,15,msg("catalyst.open"),()->{
                panel=panel==Panel.CATALYST ? Panel.FLOW : Panel.CATALYST;
                syncControls();
            }));
            unpackButton=addRenderableWidget(new GuideButton(x+w/2+85,y+h-48,54,15,msg("freight.water"),()->{
                waterUnpack=!waterUnpack;
                syncControls();
            }));
            billetButton=addRenderableWidget(new GuideButton(x+w-77,y+h-51,63,15,msg("heat.billet"),()->{
                billetPlan=!billetPlan;
                syncControls();
            }));
            wireLink=addRenderableWidget(new Link(ContentRegistry.POWER_CABLE_ITEM.get(),false,
                    msg("advance.link.wire"),msg(POWER+".0"),()->follow(POWER)));
            mineLink=addRenderableWidget(new Link(ContentRegistry.POWERED_MINE_ITEM.get(),false,
                    msg("advance.mine.short"),msg(MINE+".0"),()->follow(MINE)));
            outletLink=addRenderableWidget(new Link(Items.BARREL,false,
                    msg("outlet.link"),msg(FEED+".0"),()->follow(mineLayout.sorting() ? RECOVER : FEED)));
            chipLink=addRenderableWidget(new Link(ContentRegistry.ARCANE_CHIP.get(),true,
                    msg("advance.link.chip"),msg("advance.chip.pending"),()->follow(PROJECTS)));
            feederLink=addRenderableWidget(new Link(ContentRegistry.METERED_FEEDER_ITEM.get(),false,
                    msg("advance.link.feeder"),msg(FEED+".0"),()->follow(FEED)));
            lineLink=addRenderableWidget(new Link(ContentRegistry.POWER_CABLE_ITEM.get(),false,
                    msg("layout.preview"),msg(LINE_KIT+".0"),()->follow(LINE_KIT),msg("layout.link")));
            addRenderableWidget(firstLeaf);
            addRenderableWidget(lastLeaf);
            syncControls();
        }

        private class GuideButton extends Button.Plain {
            GuideButton(int left,int top,int width,int height,Component label,Runnable press) {
                super(left,top,width,height,label,b->press.run(),DEFAULT_NARRATION);
                setTabOrderGroup(1);
            }

            @Override public boolean shouldTakeFocusAfterInteraction() { return isVisible(); }

            @Override protected void extractContents(GuiGraphicsExtractor g) {
                paint(g);
                if (isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
                    g.outline(getX(),getY(),getWidth(),getHeight(),WHITE);
                }
            }

            protected void paint(GuiGraphicsExtractor g) {
                Journal.this.action(g,getX(),getRight(),getY(),getHeight(),getMessage(),isHighlighted());
                if (this==buildButton && panel==Panel.BUILD || this==inputsButton && panel==Panel.INPUTS) {
                    g.fill(getX(),getBottom()-2,getRight(),getBottom(),GOLD);
                }
            }
        }

        private String direction(String dir,int blocks) {
            return Component.translatable("hud.veilmatics."+dir).getString()+" "+Math.abs(blocks);
        }

        private String pageLabel() {
            if (panel==Panel.HARVEST) return msg("advance.crystals").getString();
            if (detail!=null) return msg(pack==null ? "advance.materials" : "advance.kit").getString()+"  "
                    +(projects.indexOf(detail)+1)+" / "+projects.size();
            if (guide==PROJECTS) return msg("advance.optional").getString();
            if (sharedLoop || alternateLayout && (guide==HEAT || guide==LOCK || guide==RECOVER)) return msg("layout.compass").getString();
            if (guide!=0) return msg(guide+".1").getString()+"  "+(guide-SURVEY+1)+" / "+GUIDE_COUNT;
            if (supplyPlan) return msg(page==STEAM ? "layout.compass" : "advance.optional").getString();
            if (page==END) return p.current()==END ? msg("options").getString() : "";
            if (page==COMPLETE) return msg("layout.next").getString();
            if (page==LIFT || page>COMPLETE) return msg(page+".1").getString();
            if (page==COMPLETE-1 && !done(p,page)) return hint(p,page,false)+"  "+count(p,page);
            return count(p,page);
        }

        private FixedSort fixedSort() {
            return inspectedMine==null ? null : inspectedMine.fixed();
        }

        private Component instructions(int topic,int n,boolean pair) {
            if (pair) return msg((billetPlan ? "heat.billet_" : "heat.")+(n==2 ? "setup" : "rule"));
            if (quenchPlan() && n==2) return msg("factory.quench.note");
            if (topic==MINE && mineLayout.sorting()) {
                if (n==2) return msg("survey.sort_mount");
                var fixed=fixedSort();
                return fixed==null ? msg("survey.sort_yield") : fixed.label();
            }
            if (topic==MINE && n==2 && mineLayout.rear()) return msg("survey.rear_mount");
            if (help!=null) {
                if (n==2) return msg(help.note());
                n=2;
            }
            if (topic==FEED && panel==Panel.CATALYST) return msg(n==2 ? "catalyst.feed" : "catalyst.output");
            if (topic==FEED && n==2 && recoveryPlan && trail.isEmpty()) return msg("feed.plan");
            if (mineOutlet() && n==2) return msg("outlet.local");
            if (topic==LOCK && n==2 && inspectedLock!=null) {
                var machine=inspectedLock.machine();
                var sample=inspectedLock.sample();
                String process=RecipeLock.manual(machine,sample);
                if (process!=null) return inspectedPorts.note(process,inspectedLock);
                if (machine==ContentRegistry.ELECTROLYSIS_CELL_ITEM.get() && sample==Items.COPPER_INGOT) {
                    return inspectedPorts.note("etch",inspectedLock);
                }
                if (machine==ContentRegistry.ARCANE_ASSEMBLER_ITEM.get()) {
                    if (sample==ContentRegistry.STEEL_PLATE.get()) return inspectedPorts.note("cells",inspectedLock);
                    if (sample==ContentRegistry.MOON_STEEL.get()) return inspectedPorts.note("chip",inspectedLock);
                }
            }
            if (inspectedPorts!=null && (topic==REFINE || topic==RECOVER)) {
                if (n==2) return inspectedPorts.note(topic==REFINE ? "refine" : "recover",inspectedLock);
                return inspectedPorts.note(topic==REFINE ? "chain" : "batch",null);
            }
            return Component.translatable("frontier.veilmatics."+topic+"."+n,
                    ClientEntry.TOGGLE.getTranslatedKeyMessage(),ClientEntry.MODE.getTranslatedKeyMessage(),
                    minecraft.options.keyUse.getTranslatedKeyMessage());
        }

        @Override public void extractRenderState(GuiGraphicsExtractor g) {
            paragraphs=0;
            g.fill(x,y,x+w,y+h,0xfc102232);
            g.fill(x,y,x+w,y+2,MINT);
            var section=guide!=0 ? msg("survey.guide") : page>=INDUSTRY ? msg("industry") : title;
            var hint=keys!=null && symbol!=null && symbol.contains(g.mouseX(),g.mouseY()) ? keys.get() : null;
            symbol=null;
            if (plant.isVisible()) {
                plant.setMessage(hint!=null && font.width(hint)<=89 ? hint : Component.translatable("plant.veilmatics.title"));
            } else if (hint!=null && font.width(hint)<=95) g.text(font,hint,x+11,y+10,MINT,false);
            else g.text(font,font.plainSubstrByWidth(section.getString(),95),x+11,y+10,GOLD,false);
            if (!factoryButton.isVisible()) {
                String progress=font.plainSubstrByWidth(pageLabel(),x+w-entry.getRight()-16);
                g.text(font,progress,x+w-11-font.width(progress),y+10,MINT,false);
            }
            int line=y+26;
            if (guide==0) bar(g,p,page,x+10,line,w-20,true);
            else guideTabs(g,line);
            if (guide==PROJECTS) {
                if (detail!=null) projectFlow(g,detail);
                super.extractRenderState(g);
                return;
            }
            if (guide==0 && supplyPlan) {
                if (page==SMELT) {
                    heading(g,msg("charcoal.title").getString(),y+40,x+w-11);
                    paragraph(g,Component.translatable("frontier.veilmatics.charcoal.steps",
                            minecraft.options.keyUse.getTranslatedKeyMessage()),y+54,WHITE,3);
                    FieldbookDiagrams.charcoal(g,x+w/2-139,y+h-140);
                } else if (page==END) {
                    heading(g,msg("rock.title").getString(),y+40,x+w-11);
                    paragraph(g,msg("rock.steps"),y+54,WHITE,5);
                    FieldbookDiagrams.rockSift(g,x+w/2-139,y+h-122);
                } else {
                    var status=msg(history.waterDelivered() ? "pump.delivered" : "pump.pending");
                    int badge=supplyButton.getX()-6-font.width(status);
                    heading(g,msg("pump.title").getString(),y+40,badge-5);
                    g.text(font,status,badge,y+40,history.waterDelivered() ? MINT : GOLD,false);
                    paragraph(g,msg("pump.steps"),y+54,WHITE,4);
                    FieldbookLayout.pump(g,x+w/2-139,y+h-124);
                }
                super.extractRenderState(g);
                return;
            }
            if (alternateLayout && (guide==MINE || guide==RECOVER || guide==LOCK || guide==CELLS || guide==FEED || guide==MOTOR)) {
                boolean belts=guide==LOCK && inspectedLock!=null && inspectedLock.belts();
                String plan=belts ? "restock.belt_" : layoutKey();
                heading(g,msg(plan+"title").getString(),y+40,x+w-11);
                String steps=waterUnpack ? "freight.water_steps" : mineOutlet() ? "outlet.steps" : plan+"steps";
                paragraph(g,msg(steps),y+54,WHITE,5);
                int left=x+w/2-139,top=y+h-122;
                switch (guide) {
                    case MINE -> FieldbookDiagrams.windMine(g,left,top);
                    case RECOVER -> {
                        if (fromSorting()) FieldbookDiagrams.coldPress(g,left,top);
                        else FieldbookDiagrams.ironLine(g,left,top);
                    }
                    case LOCK -> {
                        if (chipLock()) FieldbookDiagrams.quadChips(g,left,top);
                        else FieldbookDiagrams.restock(g,left,top,belts);
                    }
                    case CELLS -> FieldbookDiagrams.cellRoute(g,left,top);
                    case FEED -> FieldbookDiagrams.oreFreight(g,left,top,mineOutlet(),waterUnpack);
                    case MOTOR -> FieldbookDiagrams.minePress(g,left,top);
                }
                super.extractRenderState(g);
                return;
            }
            int topic=guide==0 ? page : guide;
            String heading=guide==0 && page==END && p.current()<END ? msg("loop_preview").getString() : name(topic);
            boolean pair=guide==HEAT && alternateLayout;
            if (pair) heading=msg(billetPlan ? "heat.billet_title" : "heat.title").getString();
            else if (quenchPlan()) heading=msg("factory.quench").getString();
            else if (guide==MINE && mineLayout.sorting()) heading=msg("survey.sort_title").getString();
            else if (help!=null) heading=msg("probe.recent").getString()+" · "+msg(guide+".1").getString();
            if (inspectedLock!=null)
                heading=Component.translatable("frontier.veilmatics.lock.selected",inspectedLock.label()).getString();
            int edge=x+w-11;
            if ((guide==RECOVER || pair) && !fromFactory()) {
                boolean reached=pair ? history.oreReduced() : history.ingotRecovered();
                var status=msg((pair ? "heat." : "recovery.")+(reached ? "delivered" : "pending"));
                int badge=(pair ? layoutButton.getX()-6 : x+w-11)-font.width(status);
                edge=badge-5;
                g.text(font,status,badge,y+38,reached ? MINT : GOLD,false);
            }
            if (guide==0 && page<end(page)) heading=number(page)+"    "+heading;
            heading(g,heading,y+38,edge);
            if (lineParts!=null) {
                paragraph(g,msg(panel==Panel.INGREDIENTS ? "layout.craft_note" : "layout.parts"),y+55,PALE,3);
                materialRows(g,needs());
                super.extractRenderState(g);
                return;
            }
            if (guide==0 && page==LIFT) {
                paragraph(g,msg(sharedLoop ? "lift.loop_top" : motorLift ? "17.motor" : "17.2"),y+55,WHITE,3);
                var note=sharedLoop ? msg("lift.loop_return") : elbowPort!=null
                        ? FieldbookDiagrams.elbowNote(elbowPort) : msg("17.3");
                paragraph(g,note,y+88,PALE,3);
                line=y+h-109;
                g.fill(x+7,line-4,x+w-7,line-3,0xff375665);
                if (sharedLoop) FieldbookDiagrams.sharedCellLoop(g,x+w/2-139,line);
                else FieldbookDiagrams.liftDrive(g,x+w/2-139,line,motorLift,elbowPort);
                super.extractRenderState(g);
                return;
            }
            int diagramHeight=guide==MINE ? (mineLayout.sorting() ? 90 : 72) : 54;
            boolean floorPlan=guide==0 && page>=LOWER_PLAN;
            int top=y+53;
            int paperEnd=y+h-(floorPlan ? 126 : guide==FEED ? 113 : 41+diagramHeight);
            firstLeaf.print(g,font,x+11,top,w-22,paperEnd-top-1,
                    instructions(topic,2,pair),WHITE,instructions(topic,3,pair),PALE);
            if (floorPlan) {
                FieldbookLayout.draw(g,page-LOWER_PLAN,x+w/2-143,y+h-126);
                super.extractRenderState(g);
                return;
            }
            if (guide==FEED) {
                line=y+h-109;
                g.fill(x+7,line-4,x+w-7,line-3,0xff375665);
                FieldbookDiagrams.feederLine(g,x+w/2-139,line,wireLink,mineLink,panel==Panel.CATALYST);
                super.extractRenderState(g);
                return;
            }
            line=y+h-36-diagramHeight;
            int diagram=guide==CELLS ? x+w/2-57 : x+w-169;
            if (guide==LOCK) diagram-=18;
            g.fill(x+7,line-5,x+w-7,line-4,0xff375665);
            g.fill(diagram-6,line,diagram-5,line+diagramHeight-1,0xff375665);
            if (guide!=0) {
                switch (guide) {
                    case SURVEY,MINE -> {
                        surveyGrid(g,x+11,line+(diagramHeight-54)/2,diagram-18-x);
                        FieldbookDiagrams.prospecting(g,guide==MINE,diagram,line,outletLink,
                                mineLayout.rear(),mineLayout.sorting(),fixedSort());
                    }
                    case REFINE,RECOVER -> FieldbookDiagrams.processing(g,guide==RECOVER,x+11,diagram,line,
                            inspectedPorts==null ? Ports.EXAMPLE : inspectedPorts,inspectedLock,feederNugget);
                    case LOCK -> FieldbookDiagrams.recipeLock(g,x+11,diagram,line,inspectedLock);
                    case STOCK -> FieldbookDiagrams.stockControl(g,x+11,diagram,line);
                    case POWER -> FieldbookDiagrams.powerControl(g,x+11,diagram,line);
                    case CELLS -> FieldbookDiagrams.cellPower(g,diagram,line);
                    case HEAT -> {
                        if (pair) FieldbookDiagrams.heatBridge(g,x+11,diagram,line,billetPlan);
                        else FieldbookDiagrams.electricHeat(g,x+11,diagram,line,chipLink,quenchPlan());
                    }
                    case MOTOR -> FieldbookDiagrams.motorDrive(g,x+11,diagram,line);
                }
                super.extractRenderState(g);
                return;
            }
            FieldbookDiagrams.draw(g,page,diagram,line,lineLink);
            if (page==COMPLETE-1) {
                trialHistory(g,x+11,line,diagram-22-x);
                super.extractRenderState(g);
                return;
            }
            var target=site(p,page);
            var here=minecraft.player.blockPosition();
            int dx=target.getX()-here.getX(),dz=target.getZ()-here.getZ();
            String route=(dx==0?"":direction(dx>0?"east":"west",dx))
                    +(dz==0?"":"   "+direction(dz>0?"south":"north",dz));
            if (route.isEmpty()) route="✓";
            int available=diagram-18-x;
            g.text(font,font.plainSubstrByWidth(route,available),x+11,line+1,GOLD,false);
            String[] labels={"site","home","here"};
            BlockPos[] points={target,p.camp(),here};
            for (int i=0;i<3;i++) {
                var coords=points[i].toShortString();
                String label=msg(labels[i]).getString();
                if (font.width(label)+font.width(coords)+6>available) coords=coords.replace(", ",",");
                int color=i==0 ? MINT : PALE;
                g.text(font,label,x+11,line+16+i*13,color,false);
                g.text(font,coords,diagram-10-font.width(coords),line+16+i*13,color,false);
            }
            super.extractRenderState(g);
        }

        /// 装配交货是前置项，后三行只反映本次试产保留到哪一步。
        private void trialHistory(GuiGraphicsExtractor g,int left,int top,int width) {
            boolean assembled=amount(p,COMPLETE-2)>0;
            int phase=amount(p,COMPLETE-1);
            int next=assembled ? phase+1 : 0;
            for (int row=0;row<TRIAL_STEPS.length;row++) {
                boolean recorded=row==0 ? assembled : phase>=row;
                int color=recorded ? MINT : row==next ? GOLD : PALE;
                int baseline=top+(row==0 ? 1 : 3+row*13);
                g.text(font,recorded ? "✓" : row==next ? "›" : "·",left,baseline,color,false);
                String title=msg(TRIAL_STEPS[row]).getString();
                g.text(font,font.plainSubstrByWidth(title,width-12),left+12,baseline,color,false);
            }
            g.fill(left,top+12,left+width,top+13,0xff375665);
            if (g.mouseX()>=left && g.mouseX()<left+width && g.mouseY()>=top && g.mouseY()<top+54)
                FieldbookDiagrams.diagramTip(g,msg("trial.history"));
        }

        private void guideTabs(GuiGraphicsExtractor g,int line) {
            int hover=guideAt(g.mouseX(),g.mouseY());
            String label=msg(panel==Panel.FACTORY ? "factory.title" : "advance.title").getString();
            if (panel!=Panel.FACTORY && !fromFactory()) label+="   "+completed+" / "+projects.size();
            g.fill(x+10,line-3,tabX(0)-2,line+9,hover==PROJECTS ? 0xff436676 : 0xff223e50);
            if (guide==PROJECTS) g.fill(x+10,line+8,tabX(0)-2,line+9,GOLD);
            g.centeredText(font,label,x+76,line-1,guide==PROJECTS ? GOLD : MINT);
            for (int j=0;j<GUIDE_COUNT;j++) {
                int left=tabX(j),right=tabX(j+1),id=SURVEY+j;
                g.fill(left,line-3,right-1,line+9,id==hover ? 0xff436676 : 0xff223e50);
                if (id==guide) g.fill(left,line+8,right-1,line+9,GOLD);
                g.centeredText(font,Integer.toString(j+1),(left+right)/2,line-1,id==guide ? GOLD : WHITE);
            }
            if (hover>=SURVEY) g.setTooltipForNextFrame(msg(hover+".0"),g.mouseX(),g.mouseY());
        }

        private void drawCard(GuiGraphicsExtractor g,Item icon,boolean done,Component title,Component body,
                              Component link,int top,int bottom,boolean hover) {
            int left=x+10,right=x+w-10;
            int color=done ? MINT : GOLD;
            boolean compact=w<365 || bottom-top<55;
            g.fill(left,top,right,bottom,hover ? 0xff294658 : 0xff1b3547);
            g.fill(left,top,left+2,bottom,color);
            if (!compact) Fieldbook.icon(g,icon.getDefaultInstance(),left+7,top+5);
            String badge=done && panel!=Panel.FACTORY ? "✓ "+msg("advance.done").getString() : "›";
            int badgeX=right-8-font.width(badge);
            int titleX=left+(compact ? 8 : 29),titleY=top+(compact ? 5 : 9);
            g.text(font,font.plainSubstrByWidth(title.getString(),badgeX-titleX-6),titleX,titleY,color,false);
            g.text(font,badge,badgeX,titleY,color,false);
            int row=top+(compact ? 17 : 24);
            for (var text:font.split(body,right-left-16)) {
                if (row+9>bottom-2) break;
                g.text(font,text,left+8,row,WHITE,false);
                row+=10;
            }
            if (row+14<=bottom) {
                g.text(font,link,left+8,bottom-13,hover ? MINT : PALE,false);
            } else if (hover) {
                FieldbookDiagrams.diagramTip(g,body,link);
            }
        }

        private Component harvestStatus() {
            return msg(history.shardsDelivered() ? "advance.collector.delivered" : "advance.collector.pending");
        }

        private void projectFlow(GuiGraphicsExtractor g,Project card) {
            int left=x+11,top=y+42;
            if (panel==Panel.HARVEST) {
                var status=harvestStatus();
                int badge=x+w-11-font.width(status);
                var machine=ContentRegistry.AMETHYST_COLLECTOR_ITEM.get().getDefaultInstance().getHoverName();
                g.text(font,font.plainSubstrByWidth(machine.getString(),badge-left-5),left,y+39,WHITE,false);
                g.text(font,status,badge,y+39,history.shardsDelivered() ? MINT : GOLD,false);
                if (hangingCollector) {
                    FieldbookDiagrams.hangingHarvest(g,left,y+55,w-22);
                    return;
                }
                paragraph(g,msg("advance.collector"),y+50,WHITE,3);
                FieldbookDiagrams.crystalHarvest(g,x+w/2-128,y+81,feederLink);
                paragraph(g,msg("advance.collector.note"),y+156,PALE,2);
                return;
            }
            var title=card.title();
            if (minePowerButton.isVisible()) {
                var label=font.plainSubstrByWidth(title.getString(),minePowerButton.getX()-left-5);
                g.text(font,label,left,top,card.done() ? MINT : GOLD,false);
                if (font.width(title)>font.width(label) && g.mouseX()>=left && g.mouseX()<minePowerButton.getX()
                        && g.mouseY()>=top && g.mouseY()<top+10) FieldbookDiagrams.diagramTip(g,title);
            } else g.text(font,title,left,top,card.done() ? MINT : GOLD,false);
            if (pack!=null) {
                materials(g);
                return;
            }
            boolean mine=card.kit()==FieldbookKit.MINE;
            int row=top+(mine ? 42 : 46),diagram=x+w/2-133;
            int bottom=row+(mine ? 72 : 54);
            paragraph(g,msg(card.help()),row-32,WHITE,3);
            g.fill(x+10,row-3,x+w-10,bottom+3,0xff192f41);
            switch (card.kit()) {
                case MINE -> FieldbookDiagrams.mineDelivery(g,diagram,row);
                case CHIP -> FieldbookDiagrams.chipAssembly(g,diagram,row);
                case SENSOR -> FieldbookDiagrams.sensorUpgrade(g,diagram,row);
            }
            paragraph(g,msg(card.help()+".note"),bottom+(mine ? 4 : 8),PALE,mine ? 2 : 3);
        }

        private void action(GuiGraphicsExtractor g,int left,int right,int top,int height,Component text,boolean hover) {
            g.fill(left,top,right,top+height,hover ? 0xff38596b : 0xff223e50);
            String label=font.plainSubstrByWidth(text.getString(),right-left-6);
            g.centeredText(font,label,(left+right)/2,top+(height-8)/2,hover ? WHITE : MINT);
            if (hover && font.width(text)>right-left-6) g.setTooltipForNextFrame(text,g.mouseX(),g.mouseY());
        }

        private void materials(GuiGraphicsExtractor g) {
            int mid=x+w/2;
            boolean feedOnly=panel==Panel.INPUTS;
            var needs=needs();
            if (needs.isEmpty()) {
                paragraph(g,msg("advance.no_feed"),y+78,WHITE,3);
                FieldbookDiagrams.mineOutput(g,mid-73,y+107);
                return;
            }
            String mode=feedOnly ? (mineProject() ? "mine_power_note" : "inputs") : pack.hasMachine() ? "ready" : "craft";
            paragraph(g,msg("advance."+mode),y+76,PALE,2);
            materialRows(g,needs);
        }

        private void materialRows(GuiGraphicsExtractor g,List<FieldbookKit.Need> needs) {
            for (int i=0;i<needs.size();i++) {
                material(g,needs.get(i),materialLeft(i),materialTop(i),materialWidth());
            }
        }

        private void material(GuiGraphicsExtractor g,FieldbookKit.Need need,int left,int top,int width) {
            var stack=need.item().getDefaultInstance();
            var label=panel==Panel.INGREDIENTS && need.item()==Items.OAK_PLANKS ? msg("layout.planks")
                    : panel!=Panel.INGREDIENTS && need.item()==Items.BARREL ? msg("layout.storage")
                    : panel==Panel.INPUTS && mineProject() && need.item()==Items.COAL ? msg("advance.mine_fuel")
                    : stack.getHoverName();
            String amount=need.have()+" / "+need.required();
            var button=sources.get(need.item());
            boolean linked=button!=null && button.isVisible();
            boolean key=linked && button.isFocused() && minecraft.getLastInputType().isKeyboard();
            boolean hover=g.mouseX()>=left && g.mouseX()<left+width && g.mouseY()>=top && g.mouseY()<top+18;
            g.fill(left,top,left+width,top+18,hover || key ? 0xff38596b : 0xff192f41);
            Fieldbook.icon(g,stack,left+1,top+1);
            int start=left+width-4-font.width(amount);
            int text=left+(linked ? 28 : 20);
            g.text(font,font.plainSubstrByWidth(label.getString(),start-text-4),text,top+5,WHITE,false);
            g.text(font,amount,start,top+5,need.have()>=need.required() ? MINT : GOLD,false);
            if (hover || key) {
                var tip=(linked ? button.getMessage() : label).copy().append(" · "+amount);
                g.setTooltipForNextFrame(tip,key ? left+9 : g.mouseX(),key ? top+9 : g.mouseY());
            }
        }

        private void heading(GuiGraphicsExtractor g,String full,int top,int edge) {
            int left=x+11;
            for (var child:children()) {
                if (child instanceof Button b && b.isVisible() && b.getY()<top+9 && b.getBottom()>top
                        && b.getX()>left) edge=Math.min(edge,b.getX()-5);
            }
            boolean clip=font.width(full)>edge-left;
            String label=clip ? font.plainSubstrByWidth(full,Math.max(0,edge-left-font.width("…")))+"…" : full;
            g.text(font,label,left,top,WHITE,false);
            if (clip && g.mouseX()>=left && g.mouseX()<edge && g.mouseY()>=top && g.mouseY()<top+10)
                g.setTooltipForNextFrame(Component.literal(full),g.mouseX(),g.mouseY());
        }

        private void paragraph(GuiGraphicsExtractor g,Component text,int top,int color,int limit) {
            var leaf=paragraphs++==0 ? firstLeaf : lastLeaf;
            leaf.print(g,font,x+11,top,w-22,10*limit,text,color,null,color);
        }

        /// 看井时按打开手册那一刻选择的钻位定格；普通浏览仍以脚下为准。
        private void surveyGrid(GuiGraphicsExtractor g,int left,int top,int room) {
            var here=inspectedMine==null ? minecraft.player.blockPosition() : inspectedMine.selected();
            int gridX=DeepLodes.cell(here.getX()),gridZ=DeepLodes.cell(here.getZ());
            String key=inspectedMine==null ? "grid" : mineLayout.rear() ? "rear_grid" : "mine_grid";
            var label=Component.translatable("frontier.veilmatics.survey."+key,gridX,gridZ);
            boolean compact=font.width(label)>room;
            g.text(font,compact ? gridX+", "+gridZ : label.getString(),left,top,MINT,false);
            if (compact && g.mouseX()>=left && g.mouseX()<left+room && g.mouseY()>=top && g.mouseY()<top+10)
                g.setTooltipForNextFrame(label,g.mouseX(),g.mouseY());
            int row=top+14;
            g.fill(left,row,left+38,row+38,0xff223e50);
            for (int i=10;i<38;i+=9) {
                g.fill(left+i,row+1,left+i+1,row+37,0xff385868);
                g.fill(left+1,row+i,left+37,row+i+1,0xff385868);
            }
            int size=DeepLodes.CELL_SIZE;
            int dx=Math.floorMod(here.getX(),size)*34/size,dz=Math.floorMod(here.getZ(),size)*34/size;
            g.fill(left+dx+1,row+dz+1,left+dx+4,row+dz+4,GOLD);
            g.text(font,msg("layout.compass"),left+45,row,PALE,false);
            g.text(font,"X  "+here.getX(),left+45,row+14,WHITE,false);
            g.text(font,"Z  "+here.getZ(),left+45,row+27,WHITE,false);
            if (inspectedMine==null) return;
            var other=inspectedMine.other();
            int otherX=DeepLodes.cell(other.getX()),otherZ=DeepLodes.cell(other.getZ());
            if (gridX==otherX && gridZ==otherZ) return;

            /// 只标两列之间的格界，不读相邻井柱或推断矿量。
            int edgeX=left+(otherX>gridX ? 37 : 0),edgeZ=row+(otherZ>gridZ ? 37 : 0);
            g.fill(edgeX,edgeZ,edgeX+(otherX==gridX ? 38 : 1),edgeZ+(otherZ==gridZ ? 38 : 1),PALE);
            g.centeredText(font,"?",left+19,row+15,PALE);
            if (g.mouseX()>=left && g.mouseX()<left+38 && g.mouseY()>=row && g.mouseY()<row+38) {
                FieldbookDiagrams.diagramTip(g,label,
                        Component.translatable("frontier.veilmatics.survey.other_grid",otherX,otherZ));
            }
        }
    }
}
