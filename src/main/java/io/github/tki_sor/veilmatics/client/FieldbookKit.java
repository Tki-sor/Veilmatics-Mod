package io.github.tki_sor.veilmatics.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// 工位备料与流程图共用一份工作台排列。只在打开清单或切换项目时读背包。
enum FieldbookKit {
    MINE("DEDCKCMSM"),
    CHIP("DEDC C M "),
    SENSOR("GCGDED Z ");

    final String recipe;

    FieldbookKit(String recipe) { this.recipe=recipe; }

    Item station() {
        return switch (this) {
            case MINE -> POWERED_MINE_ITEM.get();
            case CHIP -> ARCANE_ASSEMBLER_ITEM.get();
            case SENSOR -> STOCK_SENSOR_ITEM.get();
        };
    }

    Item icon() { return this==CHIP ? ARCANE_CHIP.get() : station(); }

    record Need(Item item,int have,int required) {}
    record Pack(boolean hasMachine,List<Need> build,List<Need> inputs) {}
    record Line(List<Need> blocks,List<Need> ingredients) {}

    /// 两层清单沿用工作台图的产量；木桶按成品备，不递归拆零件。
    enum LineRecipe {
        ASSEMBLER(CHIP::station,CHIP.recipe),
        RESONATOR(MOON_RESONATOR_ITEM::get,"DVDMSMDCD"),
        INFUSER(MOON_INFUSER_ITEM::get," A TBTRRR"),
        GENERATOR(STEAM_GENERATOR_ITEM::get,"DMDCFC S "),
        CELL(ELECTROLYSIS_CELL_ITEM::get,"D DCBC M "),
        BELT(BELT_ITEM::get,"PPPSCS   ",6),
        CABLE(POWER_CABLE_ITEM::get,"   CTC   ",8);

        final Supplier<Item> item;
        final String recipe;
        final int amount;

        LineRecipe(Supplier<Item> item,String recipe) {
            this(item,recipe,1);
        }

        LineRecipe(Supplier<Item> item,String recipe,int amount) {
            this.item=item;
            this.recipe=recipe;
            this.amount=amount;
        }
    }

    private record Stock(Map<Item,Integer> plain,Map<Item,Integer> modified) {
        /// 先留安装用普通件。按物品匹配的工作台格才计入带额外组件的材料。
        int forCraft(Item item,int slots,int installed) {
            // 同一包东西：先拿储箱占安装位，余下的木桶才可做机器。不能反过来拿储箱合成。
            if (item==Items.BARREL) installed=Math.max(0,installed-plain.getOrDefault(WORKS_CRATE_ITEM.get(),0));
            int spare=Math.max(0,plain.getOrDefault(item,0)-installed);
            return spare+Math.min(slots,modified.getOrDefault(item,0));
        }

        /// 带配方的橡木图标代表木板标签，三格允许混用不同木种。
        private static int planks(Map<Item,Integer> stock) {
            int count=0;
            for (var entry:stock.entrySet()) {
                if (entry.getKey().builtInRegistryHolder().is(ItemTags.PLANKS)) count+=entry.getValue();
            }
            return count;
        }

        int forPlanks(int slots) {
            return planks(plain)+Math.min(slots,planks(modified));
        }
    }

    private static Stock carried(Inventory inventory) {
        var plain=new HashMap<Item,Integer>();
        var modified=new HashMap<Item,Integer>();
        for (int slot=0;slot<36;slot++) {
            var stack=inventory.getItem(slot);
            if (stack.isEmpty()) continue;
            var item=stack.getItem();
            var stock=ItemStack.isSameItemSameComponents(stack,item.getDefaultInstance()) ? plain : modified;
            stock.merge(item,stack.getCount(),Integer::sum);
        }
        return new Stock(plain,modified);
    }

    private static void addRecipe(Map<Item,Integer> parts,String recipe,int batches) {
        for (int i=0;i<recipe.length();i++) {
            Item item=FieldbookDiagrams.ingredient(recipe.charAt(i));
            if (item!=Items.AIR) parts.merge(item,batches,Integer::sum);
        }
    }

    static Line lineParts(Inventory inventory) {
        var stock=carried(inventory);
        var blocks=FieldbookLayout.lineParts();
        var ingredients=new LinkedHashMap<Item,Integer>();
        for (var line:LineRecipe.values()) {
            Item item=line.item.get();
            int missing=blocks.getOrDefault(item,0)-stock.plain().getOrDefault(item,0);
            if (missing>0) addRecipe(ingredients,line.recipe,Math.ceilDiv(missing,line.amount));
        }
        var spare=new HashMap<Item,Integer>();
        ingredients.forEach((item,n)->spare.put(item,item==Items.OAK_PLANKS
                ? stock.forPlanks(n) : stock.forCraft(item,n,blocks.getOrDefault(item,0))));
        return new Line(fixtures(blocks,stock.plain()),needs(ingredients,spare));
    }

    Pack read(Inventory inventory) {
        var stock=carried(inventory);
        var plain=stock.plain();
        var build=new LinkedHashMap<Item,Integer>();
        var inputs=new LinkedHashMap<Item,Integer>();
        var available=new HashMap<>(plain);
        boolean hasMachine=plain.containsKey(station());
        if (hasMachine) build.put(station(),1);
        else {
            addRecipe(build,recipe,1);
            build.forEach((item,slots)->available.put(item,stock.forCraft(item,slots,0)));
        }
        switch (this) {
            case MINE -> {
                build.merge(SHAFT_ITEM.get(),2,Integer::sum);
                build.put(Items.BARREL,1);
            }
            case CHIP -> {
                build.put(Items.BARREL,3);
                inputs.put(MOON_STEEL.get(),1);
                inputs.put(ETCHED_CRYSTAL.get(),1);
            }
            case SENSOR -> {
                build.put(Items.BARREL,1);
                inputs.put(ARCANE_CHIP.get(),1);
            }
        }
        inputs.forEach((item,n)->build.merge(item,n,Integer::sum));
        var supply=this==MINE ? steamSupply(plain) : needs(inputs,plain);
        return new Pack(hasMachine,fixtures(build,available),supply);
    }

    /// 给已有井试产的一段铜缆示例。矿井前桶已经在位，电源的两桶另算。
    private static List<Need> steamSupply(Map<Item,Integer> plain) {
        var kit=new LinkedHashMap<Item,Integer>();
        kit.put(STEAM_GENERATOR_ITEM.get(),1);
        kit.put(POWER_CABLE_ITEM.get(),1);
        kit.put(Items.BARREL,2);
        kit.put(Items.WATER_BUCKET,1);
        kit.put(Items.COAL,1);

        var fuelAlternatives=new HashMap<>(plain);
        fuelAlternatives.merge(Items.COAL,plain.getOrDefault(Items.CHARCOAL,0),Integer::sum);
        return fixtures(kit,fuelAlternatives);
    }

    /// 图上的木桶表示可摆放的仓位，合成表内则必须用原版木桶。
    private static List<Need> fixtures(Map<Item,Integer> parts,Map<Item,Integer> carried) {
        int crates=carried.getOrDefault(WORKS_CRATE_ITEM.get(),0);
        if (crates==0) return needs(parts,carried);
        var storage=new HashMap<>(carried);
        storage.merge(Items.BARREL,crates,Integer::sum);
        return needs(parts,storage);
    }

    private static List<Need> needs(Map<Item,Integer> parts,Map<Item,Integer> carried) {
        return parts.entrySet().stream().map(entry -> new Need(entry.getKey(),
                carried.getOrDefault(entry.getKey(),0),entry.getValue())).toList();
    }
}
