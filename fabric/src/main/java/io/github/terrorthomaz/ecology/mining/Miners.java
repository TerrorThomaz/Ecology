package io.github.terrorthomaz.ecology.mining;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.mining.Goods;
import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.herd.Herds;
import io.github.terrorthomaz.ecology.villager.Job;
import io.github.terrorthomaz.ecology.villager.StockOffer;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Villagers who dig a mine on the level of their workstation, and sell what they find there. */
public final class Miners {
    /** The toolsmith gave it up, and works at an anvil instead. */
    public static final Block STATION = Blocks.SMITHING_TABLE;
    private static final List<Block> ANVILS = List.of(Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL);

    static final Job JOB = new Job("miner", STATION);
    public static final ResourceKey<VillagerProfession> PROFESSION = JOB.profession();

    private static final Codec<Stock> STOCK_CODEC = RecordCodecBuilder.create(stock -> stock.group(
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("items", Map.of()).forGetter(Stock::save)
    ).apply(stock, Stock::new));
    private static final AttachmentType<Stock> STOCK = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "miner_stock"), STOCK_CODEC);

    private final boolean isOn;
    private final Herds herds;

    public Miners(boolean isOn, Herds herds) {
        this.isOn = isOn;
        this.herds = herds;
    }

    /** Switched off, the smithing table stays with the toolsmith. */
    public void register() {
        JOB.register(isOn, SoundEvents.VILLAGER_WORK_TOOLSMITH);
        if (isOn) {
            ANVILS.forEach(anvil -> Job.assign(anvil, PoiTypes.TOOLSMITH));
        }
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Villager villager) {
                updateOffers(villager);
                if (isMiner(villager)) {
                    // It was saved in the middle of its work.
                    villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                }
                if (isOn) {
                    villager.getGoalSelector().addGoal(Job.WORK, new MineGoal(villager, this));
                    villager.getGoalSelector().addGoal(Job.WORK, new StayNearGoal(villager));
                }
            }
        });
        // Before the trading window opens, because a cured or newly employed miner still has other offers.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!level.isClientSide() && entity instanceof Villager villager) {
                updateOffers(villager);
            }
            return InteractionResult.PASS;
        });
    }

    static boolean isMiner(Villager villager) {
        return JOB.isDoneBy(villager);
    }

    /** What this villager has dug up. */
    public static Stock stock(Entity villager) {
        return villager.getAttachedOrCreate(STOCK, Stock::new);
    }

    /** Puts up for sale what there is. Not while someone is choosing, because the list would shift under their mouse. */
    void updateOffers(Villager villager) {
        if (!isMiner(villager) || villager.isTrading()) {
            return;
        }
        MerchantOffers offers = new MerchantOffers();
        if (isOn) {
            Stock stock = stock(villager);
            for (Goods goods : stock.forSale()) {
                offers.add(new StockOffer(goods.emeralds(), Optional.empty(), goods.item(), goods.amount(), stock.sales(goods),
                        goods.experience(), () -> stock.sold(goods)));
            }
        }
        villager.setOffers(offers);
    }

    /** Looking for work counts for the time that all of the ecology may use. */
    void charge(long nanos) {
        herds.charge(nanos);
    }
}
