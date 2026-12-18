package io.github.tki_sor.veilmatics.server;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Static collider sections for the native portal assembly. Horizontal X
/// means an east-west crown span; only the actual accepted members receive
/// a derived section. Players and pipes retain the open clearances between
/// the two chords and upright guide faces rather than hitting a solid hull.
final class PortalPressSkin {
    private PortalPressSkin() {}
    enum Contour implements StringRepresentable {
        RAW, POST_X, POST_Z, POST_XZ, TOOL_X, TOOL_Z,
        BED_X, BED_Z, BED_XZ, BED_N, BED_E, BED_S, BED_W,
        CROWN_X, CROWN_Z, CROWN_XZ, CROWN_N, CROWN_E, CROWN_S, CROWN_W,
        CROWN_SLOT_X, CROWN_SLOT_Z, CROWN_JOURNAL_X, CROWN_JOURNAL_Z,
        C_BED_N, C_BED_E, C_BED_S, C_BED_W,
        C_HEAD_N, C_HEAD_E, C_HEAD_S, C_HEAD_W,
        C_HEAD_SLOT_N, C_HEAD_SLOT_E, C_HEAD_SLOT_S, C_HEAD_SLOT_W,
        C_BACK_FOOT_N, C_BACK_FOOT_E, C_BACK_FOOT_S, C_BACK_FOOT_W,
        C_BACK_BEAM_N, C_BACK_BEAM_E, C_BACK_BEAM_S, C_BACK_BEAM_W,
        C_BACK_CAP_GUIDE_N, C_BACK_CAP_GUIDE_E, C_BACK_CAP_GUIDE_S, C_BACK_CAP_GUIDE_W,
        C_BACK_POST_N, C_BACK_POST_E, C_BACK_POST_S, C_BACK_POST_W,
        C_BACK_POST_FOOT_N, C_BACK_POST_FOOT_E, C_BACK_POST_FOOT_S, C_BACK_POST_FOOT_W,
        C_BACK_POST_BEAM_N, C_BACK_POST_BEAM_E, C_BACK_POST_BEAM_S, C_BACK_POST_BEAM_W,
        C_BACK_GUIDE_N, C_BACK_GUIDE_E, C_BACK_GUIDE_S, C_BACK_GUIDE_W,
        C_BACK_GUIDE_BASE_N, C_BACK_GUIDE_BASE_E, C_BACK_GUIDE_BASE_S, C_BACK_GUIDE_BASE_W,
        C_BACK_GUIDE_TOP_N, C_BACK_GUIDE_TOP_E, C_BACK_GUIDE_TOP_S, C_BACK_GUIDE_TOP_W,
        ART_FRONT_FOOT_N, ART_FRONT_FOOT_E, ART_FRONT_FOOT_S, ART_FRONT_FOOT_W,
        ART_FRONT_RAM_N, ART_FRONT_RAM_E, ART_FRONT_RAM_S, ART_FRONT_RAM_W,
        ART_BACK_FOOT_N, ART_BACK_FOOT_E, ART_BACK_FOOT_S, ART_BACK_FOOT_W,
        ART_BACK_LOW_N, ART_BACK_LOW_E, ART_BACK_LOW_S, ART_BACK_LOW_W,
        ART_BACK_MID_N, ART_BACK_MID_E, ART_BACK_MID_S, ART_BACK_MID_W,
        ART_BACK_HIGH_N, ART_BACK_HIGH_E, ART_BACK_HIGH_S, ART_BACK_HIGH_W,
        ART_BACK_HEAD_N, ART_BACK_HEAD_E, ART_BACK_HEAD_S, ART_BACK_HEAD_W,
        ART_FRONT_HEAD_N, ART_FRONT_HEAD_E, ART_FRONT_HEAD_S, ART_FRONT_HEAD_W,
        ART_FRONT_FOOT_L_N, ART_FRONT_FOOT_L_E, ART_FRONT_FOOT_L_S, ART_FRONT_FOOT_L_W,
        ART_FRONT_FOOT_R_N, ART_FRONT_FOOT_R_E, ART_FRONT_FOOT_R_S, ART_FRONT_FOOT_R_W,
        ART_FRONT_FOOT_LR_N, ART_FRONT_FOOT_LR_E, ART_FRONT_FOOT_LR_S, ART_FRONT_FOOT_LR_W,
        ART_BACK_FOOT_L_N, ART_BACK_FOOT_L_E, ART_BACK_FOOT_L_S, ART_BACK_FOOT_L_W,
        ART_BACK_FOOT_R_N, ART_BACK_FOOT_R_E, ART_BACK_FOOT_R_S, ART_BACK_FOOT_R_W,
        ART_BACK_FOOT_LR_N, ART_BACK_FOOT_LR_E, ART_BACK_FOOT_LR_S, ART_BACK_FOOT_LR_W,
        ART_BEARING_N, ART_BEARING_E, ART_BEARING_S, ART_BEARING_W,
        VOID_FRONT_HEAD_N, VOID_FRONT_HEAD_E, VOID_FRONT_HEAD_S, VOID_FRONT_HEAD_W,
        VOID_BACK_LOW_N, VOID_BACK_LOW_E, VOID_BACK_LOW_S, VOID_BACK_LOW_W,
        VOID_BACK_MID_N, VOID_BACK_MID_E, VOID_BACK_MID_S, VOID_BACK_MID_W,
        VOID_BACK_HIGH_N, VOID_BACK_HIGH_E, VOID_BACK_HIGH_S, VOID_BACK_HIGH_W,
        VOID_BACK_HEAD_N, VOID_BACK_HEAD_E, VOID_BACK_HEAD_S, VOID_BACK_HEAD_W;
        @Override public String getSerializedName(){return name().toLowerCase(java.util.Locale.ROOT);}
    }
    static final EnumProperty<Contour> PORTAL=EnumProperty.create("portal_section",Contour.class);
    private static final Map<Direction,VoxelShape> BED=Shapes.rotateHorizontal(bed(false));
    private static final Map<Direction,VoxelShape> FOOT=Shapes.rotateHorizontal(bed(true));
    private static final Map<Direction,VoxelShape> CROWN=Shapes.rotateHorizontal(chords(false,false));
    private static final Map<Direction,VoxelShape> WINDOW=Shapes.rotateHorizontal(chords(false,true));
    private static final Map<Direction,VoxelShape> JOURNAL=Shapes.rotateHorizontal(Shapes.or(
        chords(false,false),journal()).optimize());
    private static final Map<Direction,VoxelShape> SEAT=Shapes.rotateHorizontal(crown(true));
    private static final Map<Direction,VoxelShape> POST=Shapes.rotateHorizontal(Shapes.or(
        b(.257,0,.217,.343,1,.783),b(.657,0,.217,.743,1,.783),
        b(.277,0,.396,.723,1,.604)).optimize());
    private static final VoxelShape CROWN_CROSS=Shapes.or(CROWN.get(Direction.NORTH),CROWN.get(Direction.EAST)).optimize();
    private static final VoxelShape BED_CROSS=Shapes.or(BED.get(Direction.NORTH),BED.get(Direction.EAST)).optimize();
    private static final VoxelShape POST_CROSS=Shapes.or(POST.get(Direction.NORTH),POST.get(Direction.EAST)).optimize();

    private enum CastKind { BED,HEAD,HEAD_SLOT,BACK_FOOT,BACK_BEAM,BACK_CAP_GUIDE,
        BACK_POST,BACK_POST_FOOT,BACK_POST_BEAM,BACK_GUIDE,BACK_GUIDE_BASE,BACK_GUIDE_TOP }
    private static final Map<Contour,VoxelShape> C_CAST=castShapes();

    enum ArtCell {
        FRONT_FOOT(-1,0),FRONT_RAM(2,0),FRONT_HEAD(3,0),
        BACK_FOOT(-1,1),BACK_LOW(0,1),BACK_MID(1,1),BACK_HIGH(2,1),BACK_HEAD(3,1),TABLE(0,0);
        final int y,z;
        ArtCell(int y,int z){this.y=y;this.z=z;}
    }
    private record Section(ArtCell cell,boolean active,int sides) {}
    private static final Map<Section,Map<Direction,VoxelShape>> ART=artShapes();

    private static boolean footing(ArtCell cell){return cell==ArtCell.FRONT_FOOT||cell==ArtCell.BACK_FOOT;}
    private static Section section(ArtCell cell,boolean active,int sides){
        return new Section(cell,footing(cell)||active,footing(cell)?sides:0);
    }
    private static Map<Section,Map<Direction,VoxelShape>> artShapes(){
        var result=new HashMap<Section,Map<Direction,VoxelShape>>();
        for(var cell:ArtCell.values())for(boolean station:new boolean[]{false,true})for(int i=0;i<4;i++){
            if(!station&&(cell==ArtCell.TABLE||cell==ArtCell.FRONT_RAM))continue;
            var key=section(cell,station,i);if(result.containsKey(key))continue;
            var shape=Shapes.empty();
            if(cell==ArtCell.TABLE){
                for(var part:ArtPressToolBed.profile())shape=Shapes.or(shape,Shapes.create(part.box().move(.5,0,.5)));
            }else{
                var model=PortalPressArtProfile.solids(PortalPressArtSample.variant(),key.active(),
                    (key.sides()&1)!=0,(key.sides()&2)!=0);
                for(var part:model)if(part.ownerY()==cell.y&&part.ownerZ()==cell.z)
                    shape=Shapes.or(shape,Shapes.create(part.box().move(.5,-cell.y,.5-cell.z)));
            }
            result.put(key,Shapes.rotateHorizontal(shape.optimize()));
        }
        return Map.copyOf(result);
    }
    static VoxelShape art(ArtCell cell,Direction front){return art(cell,front,true);}
    static VoxelShape art(ArtCell cell,Direction front,boolean active){return ART.get(section(cell,active,0)).get(front);}
    private static Contour artTag(Section key,Direction front){
        String ends=switch(key.sides()){case 1->"_L";case 2->"_R";case 3->"_LR";default->"";};
        return Contour.valueOf((key.active()?"ART_":"VOID_")+key.cell()+ends+"_"+front.name().charAt(0));
    }
    private static final Map<Contour,VoxelShape> ART_PARTS=artParts();
    private static Map<Contour,VoxelShape> artParts(){
        var result=new java.util.EnumMap<Contour,VoxelShape>(Contour.class);
        for(var e:ART.entrySet()){
            if(e.getKey().cell()==ArtCell.TABLE)continue;
            e.getValue().forEach((front,shape)->result.put(artTag(e.getKey(),front),shape));
        }
        // The same real hanger chosen for the visible long shaft owns
        // its split cradle and sleeved bearing, never the open central bore.
        var bearing=Shapes.rotateHorizontal(Shapes.or(art(ArtCell.FRONT_HEAD,Direction.NORTH,false),journal()).optimize());
        bearing.forEach((front,shape)->result.put(bearingTag(front),shape));
        return Map.copyOf(result);
    }
    private static Contour bearingTag(Direction front){return Contour.valueOf("ART_BEARING_"+front.name().charAt(0));}

    private static Contour cast(CastKind kind,Direction front){
        return Contour.valueOf("C_"+kind.name()+"_"+front.name().charAt(0));
    }
    private static Map<Contour,VoxelShape> castShapes(){
        var out=new java.util.EnumMap<Contour,VoxelShape>(Contour.class);
        for(var kind:CastKind.values()){
            var box=castAtNorth(kind);
            Shapes.rotateHorizontal(box).forEach((front,world)->out.put(cast(kind,front),world));
        }
        return Map.copyOf(out);
    }
    private static VoxelShape castAtNorth(CastKind kind){
        var body=switch(kind){
            case BED->PortalCPressCastProfile.bed(0,1,0,.5);
            case HEAD,HEAD_SLOT->PortalCPressCastProfile.head(0,1,0,.5,
                kind==CastKind.HEAD_SLOT?java.util.List.of(.5):java.util.List.of());
            default->{
                var rearKind=switch(kind){
                    case BACK_FOOT->PortalCPressCastProfile.RearKind.FOOT;
                    case BACK_BEAM,BACK_CAP_GUIDE->PortalCPressCastProfile.RearKind.BEAM;
                    default->PortalCPressCastProfile.RearKind.POST;
                };
                yield PortalCPressCastProfile.rear(new PortalCPressCastProfile.Rear(.5,0,.5,rearKind),
                    kind==CastKind.BACK_POST_FOOT?0:-3,
                    kind==CastKind.BACK_POST_BEAM||kind==CastKind.BACK_GUIDE_TOP?1:3);
            }
        };
        var shape=Shapes.empty();
        for(var c:body)shape=Shapes.or(shape,Shapes.create(c.box()));
        if(kind==CastKind.BACK_CAP_GUIDE||kind==CastKind.BACK_GUIDE||
                kind==CastKind.BACK_GUIDE_BASE||kind==CastKind.BACK_GUIDE_TOP){
            double bed=kind==CastKind.BACK_GUIDE_BASE?-1:-3;
            double crown=kind==CastKind.BACK_CAP_GUIDE?0:kind==CastKind.BACK_GUIDE_TOP?1:2;
            // Each guide slice is owned by this exact back cell. Its
            // forward surface extends at most .233 into the neighbour;
            // an absent back cell can never contribute an invisible rail.
            for(var c:PortalCPressCastProfile.guideSlice(.5,bed,crown,-.5,0,1))
                shape=Shapes.or(shape,Shapes.create(c.box()));
        }
        return shape.optimize();
    }

    private static VoxelShape b(double a,double y,double d,double e,double h,double f){return Shapes.box(a,y,d,e,h,f);}
    private static VoxelShape bed(boolean outer){
        // From the shown casting: .403 deep metal near the middle; relieved
        // bevels at the actual base/top and a narrow cap beneath work level.
        double x=outer?.12:0;
        var line=Shapes.or(b(x,.051,.136,1,.842,.864),
            b(x,.136,.097,1,.733,.903),
            b(x,.815,.101,1,.988,.899),
            b(x,.962,.097,1,.995,.130),b(x,.962,.870,1,.995,.903));
        if(outer)line=Shapes.or(line,b(.10,.047,.094,.90,.234,.906),
            b(.134,.217,.110,.866,.736,.890),b(.186,.704,.126,.814,.994,.874));
        return line.optimize();
    }
    private static VoxelShape chords(boolean outer,boolean window){
        var skin=Shapes.empty();
        for(var chord:PortalPressFrameProfile.chords(outer?-.395:-.5,.5,0,0,
                window?java.util.List.of(0d):java.util.List.of())){
            skin=Shapes.or(skin,Shapes.create(chord.box().move(.5,0,.5)));
        }
        return skin.optimize();
    }
    private static VoxelShape crown(boolean outer){
        var rails=chords(outer,false);
        if(outer)rails=Shapes.or(rails,b(.145,.237,.098,.855,.383,.902),
            b(.195,.380,.201,.805,.747,.330),b(.195,.380,.670,.805,.747,.799),
            b(.131,.738,.073,.869,.877,.927),bearing(.165,.091,.322));
        return rails.optimize();
    }
    private static VoxelShape journal(){
        var frame=Shapes.empty();
        for(var brace:PortalPressFrameProfile.journalCradle(.5,0,.5))
            frame=Shapes.or(frame,Shapes.create(brace));
        return Shapes.or(frame,bearing(PortalPressFrameProfile.JOURNAL_OUTER,
            PortalPressFrameProfile.JOURNAL_HOLE,PortalPressFrameProfile.JOURNAL_WIDTH)).optimize();
    }
    private static VoxelShape bearing(double outer,double inner,double widthX){
        // A real round journal has a bore. A small conservative set of
        // strips leaves that inner opening open instead of hiding a cube.
        VoxelShape ring=Shapes.empty();
        for(int i=0;i<16;i++){
            double a=outer*(i/8d-1),d=outer*((i+1)/8d-1);
            double edge=Math.max(Math.abs(a),Math.abs(d));
            double close=a<=0&&d>=0?0:Math.min(Math.abs(a),Math.abs(d));
            double width=Math.sqrt(Math.max(0,outer*outer-edge*edge));
            double voidHalf=Math.sqrt(Math.max(0,inner*inner-close*close));
            if(width<=voidHalf)continue;
            ring=Shapes.or(ring,b(.5-widthX,.5+a,.5-width,.5+widthX,.5+d,.5-voidHalf),
                b(.5-widthX,.5+a,.5+voidHalf,.5+widthX,.5+d,.5+width));
        }
        return ring.optimize();
    }

    static VoxelShape link(Direction facing){return link(facing,true);}
    static VoxelShape link(Direction facing,boolean crank){return C_CAST.get(cast(crank?CastKind.HEAD_SLOT:CastKind.HEAD,facing));}

    /// Called from the normal cabinet's formation path, not from a block
    /// collision, lookup, renderer or neighbor tick.
    static void apply(ServerLevel level,VoxelPlant.Snapshot body,PortalPressPlan accepted){
        if(!body.formed())return;
        var tags=sections(accepted);
        var dies=dieAxes(accepted);
        var artDies=artDies(accepted);
        var mount=cabinetMount(accepted,body.core());
        for(var member:body.parts().values()){
            var at=member.pos();var old=PowerCableBlock.loaded(level,at);
            if(old==null)continue;
            BlockState fitted=old;
            if(old.getBlock() instanceof PressHallPart)fitted=old.setValue(PORTAL,tags.getOrDefault(at,Contour.RAW));
            else if(old.getBlock() instanceof PressHallController&&at.equals(body.core()))
                fitted=PressHallController.artMount(old,mount);
            else if(old.getBlock() instanceof PressHallBed){
                var art=artDies.get(at);
                boolean forming=TransportBlockEntity.present(level,at) instanceof PressBayEntity bed&&bed.hasFormingDie();
                fitted=art!=null?PressHallBed.fittedArt(old,art,forming):PressHallBed.fitted(old,dies.get(at),forming);
            }
            if(fitted!=old)level.setBlock(at,fitted,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
    }

    static Map<BlockPos,Direction.Axis> dieAxes(PortalPressPlan accepted){
        var dies=new HashMap<BlockPos,Direction.Axis>();
        for(var bridge:accepted.bridges())for(var station:bridge.stations())
            dies.put(station.die(),bridge.front().getClockWise().getAxis());
        return Map.copyOf(dies);
    }

    static PressHallController.ArtMount cabinetMount(PortalPressPlan plan,@org.jspecify.annotations.Nullable BlockPos cabinet){
        if(cabinet!=null)for(var bridge:plan.bridges()){
            int side=PortalPressArtSample.cabinetSide(bridge,cabinet);
            if(side!=0)return PressHallController.ArtMount.fitted(bridge.front(),side);
        }
        return PressHallController.ArtMount.NONE;
    }

    static Map<BlockPos,Direction> artDies(PortalPressPlan accepted){
        var dies=new HashMap<BlockPos,Direction>();
        for(var bridge:accepted.bridges())if(PortalPressArtSample.isArtLine(bridge))
            for(var bay:bridge.stations())dies.put(bay.die(),bridge.front());
        return Map.copyOf(dies);
    }

    private static final ArtCell[] ART_BACK={ArtCell.BACK_FOOT,ArtCell.BACK_LOW,ArtCell.BACK_MID,
        ArtCell.BACK_HIGH,ArtCell.BACK_HEAD};

    /// One deterministic steel contour map for a real machine and its quote.
    static Map<BlockPos,Contour> sections(PortalPressPlan accepted){
        var tags=new HashMap<BlockPos,Contour>();
        for(var bridge:accepted.bridges()){
            if(PortalPressArtSample.isArtLine(bridge)){
                var front=bridge.front();var right=front.getClockWise();var left=right.getOpposite();
                var dies=new java.util.HashSet<BlockPos>();
                for(var bay:bridge.stations()){
                    dies.add(bay.die());
                    put(tags,bay.ram(),artTag(section(ArtCell.FRONT_RAM,true,0),front));
                }
                var camCells=bridge.stations().stream().map(bay->bay.ram().above()).toList();
                var bearings=java.util.Set.copyOf(PortalPressFrameProfile.intermediate(bridge.crown(),bridge.link(),camCells));
                for(var cap:bridge.crown())if(!cap.equals(bridge.link()))
                    put(tags,cap,bearings.contains(cap)?bearingTag(front)
                        :artTag(section(ArtCell.FRONT_HEAD,dies.contains(cap.atY(bridge.bedY())),0),front));
                var floor=java.util.Set.copyOf(bridge.bedLine());var rear=java.util.Set.copyOf(bridge.rear());
                for(var foot:floor){
                    int ends=(floor.contains(foot.relative(left))?1:0)|(floor.contains(foot.relative(right))?2:0);
                    put(tags,foot,artTag(section(ArtCell.FRONT_FOOT,true,ends),front));
                }
                for(var back:rear){
                    var type=ART_BACK[back.getY()-bridge.bedY()+1];
                    int ends=(rear.contains(back.relative(left))?1:0)|(rear.contains(back.relative(right))?2:0);
                    var die=back.relative(front).atY(bridge.bedY());
                    put(tags,back,artTag(section(type,dies.contains(die),ends),front));
                }
                continue;
            }
            Direction side=bridge.front().getClockWise();
            boolean acrossX=side.getAxis()==Direction.Axis.X;
            var cranks=bridge.stations().stream().map(bay->bay.ram().above()).toList();
            var rearDirection=bridge.front().getOpposite();
            for(var cell:bridge.crown()){
                if(cell.equals(bridge.link()))continue;
                put(tags,cell,cast(cranks.contains(cell)?CastKind.HEAD_SLOT:CastKind.HEAD,bridge.front()));
            }
            for(var cell:bridge.bedLine())put(tags,cell,cast(CastKind.BED,bridge.front()));
            for(var cell:bridge.rear()){
                int y=cell.getY(),bed=bridge.bedY(),top=bridge.link().getY();
                var axis=cell.relative(rearDirection.getOpposite()).atY(top);
                boolean guided=cranks.contains(axis);
                var kind=y==bed-1?CastKind.BACK_FOOT
                        :y==top?(guided?CastKind.BACK_CAP_GUIDE:CastKind.BACK_BEAM)
                        :y==bed?CastKind.BACK_POST_FOOT
                        :guided?(y==bed+1?CastKind.BACK_GUIDE_BASE:y==top-1?CastKind.BACK_GUIDE_TOP:CastKind.BACK_GUIDE)
                        :y==top-1?CastKind.BACK_POST_BEAM:CastKind.BACK_POST;
                put(tags,cell,cast(kind,bridge.front()));
            }
            for(var bay:bridge.stations())
                put(tags,bay.ram(),acrossX?Contour.TOOL_X:Contour.TOOL_Z);
        }
        return Map.copyOf(tags);
    }
    private static void put(Map<BlockPos,Contour> tags,BlockPos pos,Contour newSkin){
        tags.merge(pos,newSkin,PortalPressSkin::combined);
    }
    private static Contour combined(Contour a,Contour b){
        if(a==b)return a;
        if(ART_PARTS.containsKey(a)||ART_PARTS.containsKey(b)||C_CAST.containsKey(a)||C_CAST.containsKey(b))return a;
        if(post(a)&&post(b))return Contour.POST_XZ;
        if(bed(a)&&bed(b)){
            int axis=axes(a)|axes(b);
            return axis==1?Contour.BED_X:axis==2?Contour.BED_Z:Contour.BED_XZ;
        }
        if(crown(a)&&crown(b)){
            int axis=axes(a)|axes(b);
            return axis==1?Contour.CROWN_X:axis==2?Contour.CROWN_Z:Contour.CROWN_XZ;
        }
        // A mixed bed and crown are two actual distinct load-bearing roles.
        // Keep the first recognized physical section, not an enlarged cube.
        return a;
    }
    private static int axes(Contour token){
        return switch(token){
            case BED_X,BED_E,BED_W,CROWN_X,CROWN_E,CROWN_W,CROWN_SLOT_X,CROWN_JOURNAL_X -> 1;
            case BED_Z,BED_N,BED_S,CROWN_Z,CROWN_N,CROWN_S,CROWN_SLOT_Z,CROWN_JOURNAL_Z -> 2;
            default -> 3;
        };
    }
    private static boolean post(Contour a){return a==Contour.POST_X||a==Contour.POST_Z||a==Contour.POST_XZ;}
    private static boolean bed(Contour a){return a.ordinal()>=Contour.BED_X.ordinal()&&a.ordinal()<=Contour.BED_W.ordinal();}
    private static boolean crown(Contour a){return a.ordinal()>=Contour.CROWN_X.ordinal();}
    private static Contour end(boolean high,Direction out){
        return switch(out){
            case NORTH -> high?Contour.CROWN_N:Contour.BED_N;
            case EAST -> high?Contour.CROWN_E:Contour.BED_E;
            case SOUTH -> high?Contour.CROWN_S:Contour.BED_S;
            case WEST -> high?Contour.CROWN_W:Contour.BED_W;
            default -> Contour.RAW;
        };
    }

    static VoxelShape shape(Contour role,VoxelShape fallback){
        var art=ART_PARTS.get(role);
        if(art!=null)return art;
        var c=C_CAST.get(role);
        if(c!=null)return c;
        return switch(role){
            case POST_X -> POST.get(Direction.NORTH);
            case POST_Z -> POST.get(Direction.EAST);
            case POST_XZ -> POST_CROSS;
            // The actual accepted upper tool moves with the crosshead.
            // Its old fixed hanger has no visible or physical counterpart.
            case TOOL_X,TOOL_Z -> Shapes.empty();
            case BED_X -> BED.get(Direction.NORTH);
            case BED_Z -> BED.get(Direction.EAST);
            case BED_XZ -> BED_CROSS;
            case BED_N -> FOOT.get(Direction.EAST);
            case BED_E -> FOOT.get(Direction.SOUTH);
            case BED_S -> FOOT.get(Direction.WEST);
            case BED_W -> FOOT.get(Direction.NORTH);
            case CROWN_X -> CROWN.get(Direction.NORTH);
            case CROWN_Z -> CROWN.get(Direction.EAST);
            case CROWN_XZ -> CROWN_CROSS;
            case CROWN_SLOT_X -> WINDOW.get(Direction.NORTH);
            case CROWN_SLOT_Z -> WINDOW.get(Direction.EAST);
            case CROWN_JOURNAL_X -> JOURNAL.get(Direction.NORTH);
            case CROWN_JOURNAL_Z -> JOURNAL.get(Direction.EAST);
            case CROWN_N -> SEAT.get(Direction.EAST);
            case CROWN_E -> SEAT.get(Direction.SOUTH);
            case CROWN_S -> SEAT.get(Direction.WEST);
            case CROWN_W -> SEAT.get(Direction.NORTH);
            default -> fallback;
        };
    }
}
