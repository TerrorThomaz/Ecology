package io.github.terrorthomaz.ecology.mining;

import io.github.terrorthomaz.ecology.core.mining.Goods;
import io.github.terrorthomaz.ecology.core.mining.Stock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/** Sells from what the miner has really dug up. Unlike other trades it does not fill up again by itself. */
final class MinerOffer extends MerchantOffer {
    /** How much a good or bad name with villagers changes the price, as for their other cheap goods. */
    private static final float PRICE_MULTIPLIER = 0.05F;

    private final Stock stock;
    private final Goods goods;

    MinerOffer(Stock stock, Goods goods) {
        super(new ItemCost(Items.EMERALD, goods.emeralds()),
                new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(goods.item())), goods.amount()),
                stock.sales(goods), goods.experience(), PRICE_MULTIPLIER);
        this.stock = stock;
        this.goods = goods;
    }

    @Override
    public void increaseUses() {
        super.increaseUses();
        stock.sold(goods);
    }

    @Override
    public void resetUses() {
        // Only digging brings in more.
    }

    @Override
    public boolean needsRestock() {
        return false;
    }

    @Override
    public void updateDemand() {
        // What the ground gives does not depend on what people buy.
    }
}
