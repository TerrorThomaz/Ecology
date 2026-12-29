package io.github.terrorthomaz.ecology.corpse;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.corpse.Cutting;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * A killed cow stays on the ground with its leather and meat in it, until a player cuts them out or it rots away.
 * It is still Minecraft's own dead cow, kept from disappearing, so without the mod it is gone after a second.
 */
public final class Corpses {
    /** One in-game day. */
    private static final int ROTS_AFTER = 24_000;
    /** Harvesting with care gives more than Minecraft's 0 to 2 leather and 1 to 3 beef: about six of each. */
    private static final int EXTRA_LEATHER = 5;
    private static final int EXTRA_BEEF = 4;
    /** Minecraft removes a dead animal at 20. */
    private static final int LAST_MOMENT = 19;
    /** Falling out of the world hurts the living only, so a corpse would never stop. */
    private static final int DEPTH_OF_THE_VOID = 64;

    /** What is still in the corpse, in the order in which it comes out, and the game time at which it is gone. */
    private record Corpse(List<ItemStack> pieces, long rotsAt) {
    }

    private static final Codec<Corpse> CODEC = RecordCodecBuilder.create(corpse -> corpse.group(
            ItemStack.CODEC.listOf().fieldOf("pieces").forGetter(Corpse::pieces),
            Codec.LONG.fieldOf("rots_at").forGetter(Corpse::rotsAt)
    ).apply(corpse, Corpse::new));
    private static final AttachmentType<Corpse> CORPSE = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "corpse"), CODEC);

    /** The loaded corpses. */
    private final Map<Cow, Cutting> corpses = new HashMap<>();

    public void register() {
        LootTableEvents.MODIFY_DROPS.register(this::keepInside);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Cow cow && cow.isDeadOrDying() && cow.hasAttached(CORPSE)) {
                corpses.put(cow, new Cutting());
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> corpses.remove(entity));
        ServerTickEvents.END_SERVER_TICK.register(server -> corpses.keySet().removeIf(cow -> !keep(cow)));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> corpses.clear());
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> use(player, hand, entity));
    }

    /** Minecraft decides what a cow gives when it dies, with Looting and fire as always. That and more goes into the corpse. */
    private void keepInside(Holder<LootTable> table, LootContext context, List<ItemStack> drops) {
        if (drops.isEmpty() || !(context.getOptional(LootContextParams.THIS_ENTITY) instanceof Cow cow)
                || !cow.isDeadOrDying() || cow.isRemoved() || cow.hasAttached(CORPSE)
                || cow.getLootTable().filter(table::is).isEmpty()) {
            return;
        }
        cow.setAttached(CORPSE, new Corpse(enrich(drops), cow.level().getGameTime() + ROTS_AFTER));
        corpses.put(cow, new Cutting());
        drops.clear();
    }

    private static List<ItemStack> enrich(List<ItemStack> drops) {
        List<ItemStack> pieces = new ArrayList<>();
        // The hide comes off first. Minecraft's own roll for it can be zero.
        ItemStack leather = new ItemStack(Items.LEATHER, EXTRA_LEATHER);
        pieces.add(leather);
        for (ItemStack drop : drops) {
            if (ItemStack.isSameItemSameComponents(drop, leather)) {
                leather.grow(drop.getCount());
            } else if (!drop.isEmpty()) {
                boolean meat = drop.is(Items.BEEF) || drop.is(Items.COOKED_BEEF);
                pieces.add(drop.copyWithCount(drop.getCount() + (meat ? EXTRA_BEEF : 0)));
            }
        }
        return List.copyOf(pieces);
    }

    /** Stops Minecraft from clearing the body away, for as long as there is a reason to. */
    private static boolean keep(Cow cow) {
        Corpse corpse = cow.getAttached(CORPSE);
        boolean gone = corpse == null || corpse.pieces.isEmpty() || cow.level().getGameTime() >= corpse.rotsAt
                || cow.isInLava() || cow.getY() < cow.level().getMinY() - DEPTH_OF_THE_VOID;
        cow.deathTime = gone ? LAST_MOMENT : 1;
        if (gone) {
            cow.removeAttached(CORPSE);
        }
        return !gone;
    }

    private InteractionResult use(Player player, InteractionHand hand, Entity entity) {
        if (!(entity instanceof Cow cow) || !cow.isDeadOrDying() || player.isSpectator()) {
            return InteractionResult.PASS;
        }
        ItemStack shears = player.getItemInHand(hand);
        if (!shears.is(Items.SHEARS)) {
            if (player instanceof ServerPlayer && hand == InteractionHand.MAIN_HAND && corpses.containsKey(cow)
                    && !player.getOffhandItem().is(Items.SHEARS)) {
                player.sendOverlayMessage(Component.literal("Hold use with shears to harvest the corpse"));
            }
            return InteractionResult.PASS;
        }
        // The game window does not know what is in the corpse, but it can show the snip.
        if (cow.level() instanceof ServerLevel level && corpses.containsKey(cow)) {
            cut(level, cow, player, hand, shears);
        }
        return InteractionResult.SUCCESS;
    }

    private void cut(ServerLevel level, Cow cow, Player player, InteractionHand hand, ItemStack shears) {
        Corpse corpse = cow.getAttached(CORPSE);
        if (corpse == null || corpse.pieces.isEmpty()) {
            return;
        }
        ItemStack next = corpse.pieces.getFirst();
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, next.getItem()),
                cow.getX(), cow.getY() + 0.5, cow.getZ(), 4, 0.3, 0.2, 0.3, 0.03);
        if (!corpses.get(cow).stroke(level.getServer().getTickCount())) {
            level.playSound(null, cow.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.8F);
            return;
        }
        level.playSound(null, cow.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1, 0.8F);
        List<ItemStack> left = new ArrayList<>(corpse.pieces);
        if (next.getCount() > 1) {
            left.set(0, next.copyWithCount(next.getCount() - 1));
        } else {
            left.removeFirst();
        }
        cow.setAttached(CORPSE, new Corpse(List.copyOf(left), corpse.rotsAt));
        cow.spawnAtLocation(level, next.copyWithCount(1));
        shears.hurtAndBreak(1, player, hand);
    }
}
