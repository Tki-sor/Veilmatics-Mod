package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/// Each forming tool has a real bill of materials. The folded crown is the
/// same piece the player can fit back onto the press, not a visual token.
public enum PressDieWork{
    FLAT, CROWN;
    public List<Item> lot(){
        return this==FLAT?List.of(Items.IRON_INGOT):List.of(PLANT_FRAME_ITEM.get(),STEEL_PLATE.get(),IRON_PLATE.get());
    }
    public Item product(){return this==FLAT?IRON_PLATE.get():HALL_PRESS_BEAM_ITEM.get();}
    public int count(){return this==FLAT?1:2;}
    public int workJ(int span){return (this==FLAT?3600:6800)+600*Math.max(0,span-2);}
    public int minimumSpan(){return this==CROWN?3:0;}
    public boolean fits(int span){return this==FLAT||span>=minimumSpan();}
    public static PressDieWork saved(int i){return i==CROWN.ordinal()?CROWN:FLAT;}
}
