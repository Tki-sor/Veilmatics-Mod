package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import static io.github.tki_sor.veilmatics.server.PortalCPressCastProfile.Finish;
import static io.github.tki_sor.veilmatics.server.PortalCPressCastProfile.Finish.*;

/// The compact example's cast worktable and fitted lower flat die. X follows
/// the shaft and positive Z points toward the back; rotate this profile as
/// one assembly about the die center. Y is relative to the placed bed block.
/// Nothing crosses into an adjacent roller, floor, or arbitrary spare bay.
public final class ArtPressToolBed {
    private ArtPressToolBed() {}
    public static final double DIE_SURFACE=.400;
    public static final double ROLLER_SURFACE=PressBedRoute.STOCK_Y;
    public static final double MOUTH_HALF_WIDTH=.276;

    public record Part(String name,AABB box,Finish finish) {}
    private static final List<Part> TABLE=make(false), CHANNEL=make(true);

    /// Use these same shapes for the native steel and actual fitted collision.
    /// The iron/plate, moving stops, and tool above this do not belong here.
    public static List<Part> profile(){return TABLE;}

    /// The permanently installed table and transport mouths stay put when the
    /// player swaps a die. A channel tool changes only the fitted cassette face.
    public static List<Part> profile(boolean forming){return forming?CHANNEL:TABLE;}

    private static List<Part> make(boolean forming){
        var result=new ArrayList<Part>();
        // A continuous, visibly load-bearing bottom beneath the open recesses.
        add(result,"c_press_art_worktable_foot",DARK,-.492,0,-.495,.492,.073,.490);
        add(result,"c_press_art_worktable_cast",CAST,-.484,.073,-.485,.484,.166,.488);
        add(result,"c_press_art_worktable_apron",SHADOW,-.498,.123,-.499,.498,.246,.475);
        add(result,"c_press_art_worktable_wear_edge",MACHINED,-.496,.215,-.499,.496,.254,-.477);
        add(result,"c_press_art_worktable_wear_edge",MACHINED,.473,.218,-.476,.498,.254,.465);

        // The north intake and west side pusher meet at the actual mold
        // center. Only the two exposed cheeks rise around the slots, and
        // the slot floor itself remains part of the single heavy casting.
        double cut=MOUTH_HALF_WIDTH;
        add(result,"c_press_art_worktable_left_nose",CAST,-.489,.245,-.483,-cut,.281,-cut);
        add(result,"c_press_art_worktable_left_nose",EDGE,-.481,.279,-.471,-cut-.005,.298,-cut-.006);
        add(result,"c_press_art_worktable_right_cheek",CAST,cut,.238,-.484,.490,.302,.460);
        add(result,"c_press_art_worktable_right_cheek",MACHINED,cut+.004,.298,-.471,.482,.318,.457);
        add(result,"c_press_art_worktable_rear_key",CAST,-.487,.231,.290,.487,.280,.489);
        // Separate shoulders leave the real locator sleeves at +Z visible.
        add(result,"c_press_art_worktable_rear_key",MACHINED,-.483,.277,.300,-.247,.309,.481);
        add(result,"c_press_art_worktable_rear_key",MACHINED,.247,.277,.300,.483,.309,.481);

        add(result,"c_press_art_die_cassette",DARK,-.292,.230,-.288,.292,.313,.290);
        add(result,"c_press_art_die_cassette",CAST,-.284,.305,-.276,.284,.355,.277);
        for(int side:new int[]{-1,1}){
            double first=side<0?-.325:.276,last=side<0?-.276:.325;
            add(result,"c_press_art_die_retainer",OIL,first,.288,-.152,last,.352,.158);
            add(result,"c_press_art_die_retainer",BRONZE,first+.005,.348,-.112,last-.006,.374,.111);
        }
        if(forming){
            // Two raised shoulders support the stock, but the center is relieved
            // to the measured .382 tool web. The work table is not swapped out.
            add(result,"portal_press_lower_channel_die",MACHINED,-.287,.349,-.282,.287,.382,.282);
            add(result,"portal_press_lower_channel_die",SHADOW,-.285,.382,-.277,-.215,DIE_SURFACE,.277);
            add(result,"portal_press_lower_channel_die",SHADOW,.215,.382,-.277,.285,DIE_SURFACE,.277);
            return List.copyOf(result);
        }
        add(result,"portal_press_lower_flat_die",MACHINED,-.277,.349,-.281,.277,.388,.281);
        // Dark oiled working face, with the brighter lips only at the sides.
        // Keep the real center support flat at .400 and do not lift the plate.
        add(result,"portal_press_lower_flat_die",SHADOW,-.239,.385,-.267,.239,DIE_SURFACE,.267);
        add(result,"portal_press_lower_flat_die",MACHINED,-.273,.385,-.275,-.239,DIE_SURFACE,.275);
        add(result,"portal_press_lower_flat_die",MACHINED,.239,.385,-.275,.273,DIE_SURFACE,.275);
        return List.copyOf(result);
    }

    private static void add(List<Part> result,String name,Finish finish,
                            double x0,double y0,double z0,double x1,double y1,double z1){
        result.add(new Part(name,new AABB(x0,y0,z0,x1,y1,z1),finish));
    }
}
