package io.github.terrorthomaz.ecology.villager;

import io.github.terrorthomaz.ecology.core.selling.Purchase;
import io.github.terrorthomaz.ecology.land.Nature;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/**
 * The chests that touch a workstation. The goods go in the copper chest. Customers pay there too, or in an ordinary
 * chest, where hoppers and ordinary golems that empty the copper chest cannot take the payment.
 *
 * @param place where the copper chest stands
 * @param payments the ordinary chests first
 */
record Shop(BlockPos place, Container goods, List<Container> payments) {
    /** As much as a copper golem takes along in Minecraft. */
    static final int ONE_LOAD = 16;

    /** Null when there is no copper chest. */
    static Shop at(ServerLevel level, BlockPos station) {
        // The other half of a double chest can be two blocks away.
        if (!Nature.isReady(level, station, 2)) {
            return null;
        }
        BlockPos place = null;
        Container goods = null;
        List<BlockPos> seen = new ArrayList<>();
        List<Container> payments = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos pos = station.relative(side);
            BlockState block = level.getBlockState(pos);
            boolean isCopper = block.is(BlockTags.COPPER_CHESTS);
            boolean isOrdinary = block.is(Blocks.CHEST) || block.is(Blocks.TRAPPED_CHEST);
            if (!(block.getBlock() instanceof ChestBlock chest) || seen.contains(pos) || !isCopper && !isOrdinary || isCopper && goods != null) {
                continue;
            }
            Container container = ChestBlock.getContainer(chest, block, level, pos, true);
            if (container == null) {
                continue;
            }
            if (block.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                // Both halves are one chest, and its emeralds count once.
                seen.add(ChestBlock.getConnectedBlockPos(pos, block));
            }
            if (isCopper) {
                place = pos;
                goods = container;
            } else {
                payments.add(container);
            }
        }
        if (goods == null) {
            return null;
        }
        payments.add(goods);
        return new Shop(place, goods, payments);
    }

    /** Whether the payment is enough for something that the villager has, and that fits in the chest. */
    boolean canBuyFrom(Villager villager) {
        return choose(villager) != null;
    }

    /** Takes the payment and returns what was bought. Nothing is paid when nothing can be bought. */
    ItemStack buyFrom(Villager villager) {
        Purchase purchase = choose(villager);
        if (purchase == null) {
            return ItemStack.EMPTY;
        }
        StockOffer offer = offers(villager).get(purchase.sale());
        ItemStack bought = bought(offer, purchase);
        take(Items.EMERALD, offer.sale().emeralds() * purchase.times());
        if (offer.sale().needsBottle()) {
            take(Items.GLASS_BOTTLE, purchase.times());
        }
        for (int i = 0; i < purchase.times(); i++) {
            offer.increaseUses();
        }
        return bought;
    }

    /** Returns what doesn't fit. */
    ItemStack put(ItemStack stack) {
        ItemStack left = HopperBlockEntity.addItem(null, goods, stack, null);
        goods.setChanged();
        return left;
    }

    private Purchase choose(Villager villager) {
        List<StockOffer> offers = offers(villager);
        Purchase purchase = Purchase.choose(offers.stream().map(StockOffer::sale).toList(),
                count(Items.EMERALD), count(Items.GLASS_BOTTLE), ONE_LOAD);
        return purchase != null && hasRoom(bought(offers.get(purchase.sale()), purchase)) ? purchase : null;
    }

    private static List<StockOffer> offers(Villager villager) {
        return villager.getOffers().stream().filter(StockOffer.class::isInstance).map(StockOffer.class::cast).toList();
    }

    private static ItemStack bought(StockOffer offer, Purchase purchase) {
        return offer.getResult().copyWithCount(offer.getResult().getCount() * purchase.times());
    }

    private boolean hasRoom(ItemStack stack) {
        int room = 0;
        for (ItemStack there : goods) {
            room += there.isEmpty() ? stack.getMaxStackSize()
                    : ItemStack.isSameItemSameComponents(there, stack) ? there.getMaxStackSize() - there.getCount() : 0;
        }
        return room >= stack.getCount();
    }

    private int count(Item item) {
        return payments.stream().mapToInt(chest -> chest.countItem(item)).sum();
    }

    private void take(Item item, int count) {
        int left = count;
        for (Container chest : payments) {
            for (int slot = 0; slot < chest.getContainerSize() && left > 0; slot++) {
                if (chest.getItem(slot).is(item)) {
                    left -= chest.removeItem(slot, left).getCount();
                }
            }
            chest.setChanged();
        }
    }
}
