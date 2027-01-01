package io.github.terrorthomaz.ecology.mining;

import com.google.common.collect.ImmutableSet;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.mining.Goods;
import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.herd.Herds;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.village.poi.PoiType;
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

    private static final Identifier MINER = Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "miner");
    private static final ResourceKey<PoiType> WORKPLACE = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, MINER);
    public static final ResourceKey<VillagerProfession> PROFESSION = ResourceKey.create(Registries.VILLAGER_PROFESSION, MINER);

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

    /**
     * The profession always exists, so that players with other settings can still join. When it is switched off the
     * smithing table stays with the toolsmith, so nobody becomes a miner.
     */
    public void register() {
        Holder<PoiType> workplace = PoiTypes.register(WORKPLACE, Set.of(), 1, 1);
        if (isOn) {
            assign(STATION, workplace);
            ANVILS.forEach(anvil -> assign(anvil, PoiTypes.TOOLSMITH));
        }
        Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, PROFESSION, new VillagerProfession(
                Component.translatable("entity.ecology.villager.miner"), type -> type.is(WORKPLACE), type -> type.is(WORKPLACE),
                ImmutableSet.of(), ImmutableSet.of(), SoundEvents.VILLAGER_WORK_TOOLSMITH, Int2ObjectMaps.emptyMap()));
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Villager villager) {
                updateOffers(villager);
                if (isMiner(villager)) {
                    // It was saved in the middle of its work.
                    villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                }
                if (isOn) {
                    villager.getGoalSelector().addGoal(0, new MineGoal(villager, this));
                    villager.getGoalSelector().addGoal(0, new StayNearGoal(villager));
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

    private static void assign(Block block, Holder<PoiType> workplace) {
        block.getStateDefinition().getPossibleStates().forEach(state -> PoiTypes.TYPE_BY_STATE.put(state, workplace));
    }

    static boolean isMiner(Villager villager) {
        return villager.getVillagerData().profession().is(PROFESSION);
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
                offers.add(new MinerOffer(stock, goods));
            }
        }
        villager.setOffers(offers);
    }

    /** Looking for work counts for the time that all of the ecology may use. */
    void charge(long nanos) {
        herds.charge(nanos);
    }
}
