package io.github.tki_sor.veilmatics.simulation;

/// Stock dimensions in sixteenths. The roughing outlet and finishing inlet
/// use the very same cross section. Each section encloses one billet's volume.
public enum RolledSection {
    INGOT(7.2F, 2.50F), BLANK(8.25F, 1.55F), PLATE(8.80F, 1.06F), COPPER_STRIP(5.15F, 1.55F);
    public final float width, height, length;
    RolledSection(float width,float height){
        this.width=width; this.height=height; this.length=5.4F*7.2F*2.50F/(width*height);
    }
    public static float bitten(float pass){ return Math.clamp(pass/.83F,0,1); }
    /// The incoming billet's center matches the belt seam. Once the tail clears
    /// the bite the whole finished piece travels freely to the next joint.
    public static float offset(float approach,float pass,RolledSection from,RolledSection to) {
        if(approach<1) return (8F-from.length*.5F)*(1-approach);
        return -Math.max(0,(pass-.83F)/.17F)*(8F-to.length*.5F);
    }
}
