package io.github.terrorthomaz.ecology.beekeeping;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.beekeeping.BeeGoods;
import io.github.terrorthomaz.ecology.core.beekeeping.Larder;
import io.github.terrorthomaz.ecology.core.beekeeping.Rounds;
import io.github.terrorthomaz.ecology.herd.Herds;
import io.github.terrorthomaz.ecology.villager.Job;
import io.github.terrorthomaz.ecology.villager.StockOffer;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Villagers who empty the beehives around their workstation, and sell what the bees made. */
public final class Beekeepers {
    /** Not the hive itself, because then every hive would claim a villager of its own. */
    public static final Block STATION = Blocks.HONEYCOMB_BLOCK;
    static final Job JOB = new Job("beekeeper", STATION);
    public static final ResourceKey<VillagerProfession> PROFESSION = JOB.profession();
    private static final int PRICE = 1;
    private static final int EXPERIENCE = 2;

    private static final Codec<Larder> LARDER_CODEC = RecordCodecBuilder.create(larder -> larder.group(
            Codec.INT.optionalFieldOf("honeycombs", 0).forGetter(saved -> saved.count(BeeGoods.HONEYCOMB)),
            Codec.INT.optionalFieldOf("honey", 0).forGetter(saved -> saved.count(BeeGoods.HONEY))
    ).apply(larder, Larder::new));
    private static final AttachmentType<Larder> LARDER = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "beekeeper_stock"), LARDER_CODEC);

    private final boolean isOn;
    private final Herds herds;
    private Rounds<GlobalPos> rounds = new Rounds<>();

    public Beekeepers(boolean isOn, Herds herds) {
        this.isOn = isOn;
        this.herds = herds;
    }

    public void register() {
        JOB.register(isOn, SoundEvents.BEEHIVE_WORK);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> rounds = new Rounds<>());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Villager villager) {
                updateOffers(villager);
                if (JOB.isDoneBy(villager)) {
                    // It was saved in the middle of its work.
                    villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                }
                if (isOn) {
                    villager.getGoalSelector().addGoal(Job.WORK, new HarvestGoal(villager, this));
                }
            }
        });
        // Before the trading window opens, because a cured or newly employed beekeeper still has other offers.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!level.isClientSide() && entity instanceof Villager villager) {
                updateOffers(villager);
            }
            return InteractionResult.PASS;
        });
    }

    /** What this villager has harvested. */
    public static Larder larder(Entity villager) {
        return villager.getAttachedOrCreate(LARDER, Larder::new);
    }

    /** Puts up for sale what there is. Not while someone is choosing, because the list would shift under their mouse. */
    void updateOffers(Villager villager) {
        if (!JOB.isDoneBy(villager) || villager.isTrading()) {
            return;
        }
        MerchantOffers offers = new MerchantOffers();
        if (isOn) {
            Larder larder = larder(villager);
            for (BeeGoods goods : BeeGoods.values()) {
                if (larder.sales(goods) > 0) {
                    offers.add(new StockOffer(PRICE, bottle(goods), goods.item(), goods.amount(), larder.sales(goods), EXPERIENCE,
                            () -> larder.sold(goods)));
                }
            }
        }
        villager.setOffers(offers);
    }

    private static Optional<ItemCost> bottle(BeeGoods goods) {
        return goods.needsBottle() ? Optional.of(new ItemCost(Items.GLASS_BOTTLE)) : Optional.empty();
    }

    Rounds<GlobalPos> rounds() {
        return rounds;
    }

    /** Looking for work counts for the time that all of the ecology may use. */
    void charge(long nanos) {
        herds.charge(nanos);
    }
}
