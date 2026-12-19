package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import net.minecraft.world.item.ItemStack;

/// The recipe browser uses the same rig, block states, moving parts and bounds as the research display.
public final class MetalworkExhibit {
    private final ItemStack part;
    private ResearchScene rig;
    public MetalworkExhibit(ItemStack part){this.part=part.copyWithCount(1);rig=make();}
    private ResearchScene make(){return new ResearchScene("",part,true);}
    private ResearchScene current(){if(!rig.displays(part))rig=make();return rig;}
    public float yaw(){return current().layout().yaw();}
    public float pitch(){return current().layout().pitch();}
    public float fit(int width,int height,float yaw,float pitch){return current().layout().fit(width,height,yaw,pitch);}
    public void draw(BenchRenderer.Canvas canvas,float tick){current().draw(canvas,tick);}
}
