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
import net.minecraft.world.item.Item;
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
    /** A corpse gives this much leather and beef, or one more when Minecraft rolls its highest amount. */
    private static final int LEAST = 3;
    /** The highest amounts that Minecraft rolls without Looting. */
    private static final int MOST_LEATHER = 2;
    private static final int MOST_BEEF = 3;
    /** Minecraft removes a dead animal at 20. */
    private static final int LAST_MOMENT = 19;
    /** Falling out of the world hurts the living only, so a corpse would never stop. */
    private static final int DEPTH_OF_THE_VOID = 64;

    /** What is still in the corpse, and the game time at which it is gone. */
    private record Corpse(List<ItemStack> pieces, long rotsAt) {
    }

    /** One player can skin while another cuts the meat. */
    private record Harvest(Cutting hide, Cutting meat) {
        Harvest() {
            this(new Cutting(), new Cutting());
        }
    }

    private static final Codec<Corpse> CODEC = RecordCodecBuilder.create(corpse -> corpse.group(
            ItemStack.CODEC.listOf().fieldOf("pieces").forGetter(Corpse::pieces),
            Codec.LONG.fieldOf("rots_at").forGetter(Corpse::rotsAt)
    ).apply(corpse, Corpse::new));
    private static final AttachmentType<Corpse> CORPSE = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "corpse"), CODEC);

    /** The loaded corpses. */
    private final Map<Cow, Harvest> corpses = new HashMap<>();

    public void register() {
        LootTableEvents.MODIFY_DROPS.register(this::keepInside);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Cow cow && cow.isDeadOrDying() && cow.hasAttached(CORPSE)) {
                corpses.put(cow, new Harvest());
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
        corpses.put(cow, new Harvest());
        drops.clear();
    }

    /** Harvesting with care gives three or four of each, and one more for every extra piece that Looting gave. */
    private static List<ItemStack> enrich(List<ItemStack> drops) {
        int hide = 0;
        List<ItemStack> meat = new ArrayList<>();
        for (ItemStack drop : drops) {
            if (drop.is(Items.LEATHER)) {
                hide += drop.getCount();
            } else if (drop.is(Items.BEEF) || drop.is(Items.COOKED_BEEF)) {
                meat.add(drop.copyWithCount(Math.max(LEAST, drop.getCount() + LEAST + 1 - MOST_BEEF)));
            } else if (!drop.isEmpty()) {
                meat.add(drop.copy());
            }
        }
        List<ItemStack> pieces = new ArrayList<>();
        // Minecraft's own roll for leather can be zero.
        pieces.add(new ItemStack(Items.LEATHER, Math.max(LEAST, hide + LEAST + 1 - MOST_LEATHER)));
        pieces.addAll(meat);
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
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        boolean holdsTool = isTool(player.getItemInHand(hand));
        // The game window does not know what is in the corpse, but it can show the stroke.
        if (cow.level() instanceof ServerLevel level && corpses.containsKey(cow)) {
            if (holdsTool) {
                // With a tool in each hand, the other one takes over when this one is done.
                if (!cut(level, cow, player, hand) && !cut(level, cow, player, other)) {
                    explain(player, cow);
                }
            } else if (hand == InteractionHand.MAIN_HAND && !isTool(player.getItemInHand(other))) {
                explain(player, cow);
            }
        }
        return holdsTool ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    private static void explain(Player player, Cow cow) {
        boolean hide = next(cow, HarvestTools.SKINNING_KNIFE) >= 0;
        boolean meat = next(cow, HarvestTools.BUTCHER_BLADE) >= 0;
        if (hide || meat) {
            player.sendOverlayMessage(Component.literal("Hold use with "
                    + (hide ? "a skinning knife for the leather" : "") + (hide && meat ? " or " : "")
                    + (meat ? "a butcher blade for the meat" : "")));
        }
    }

    /** Returns whether there was something to cut for the tool in this hand. */
    private boolean cut(ServerLevel level, Cow cow, Player player, InteractionHand hand) {
        ItemStack tool = player.getItemInHand(hand);
        int index = next(cow, tool.getItem());
        if (index < 0) {
            return false;
        }
        Corpse corpse = cow.getAttached(CORPSE);
        ItemStack next = corpse.pieces.get(index);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, next.getItem()),
                cow.getX(), cow.getY() + 0.5, cow.getZ(), 4, 0.3, 0.2, 0.3, 0.03);
        Harvest harvest = corpses.get(cow);
        Cutting cutting = tool.is(HarvestTools.SKINNING_KNIFE) ? harvest.hide : harvest.meat;
        if (!cutting.stroke(level.getServer().getTickCount())) {
            level.playSound(null, cow.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.8F);
            return true;
        }
        level.playSound(null, cow.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1, 0.8F);
        List<ItemStack> left = new ArrayList<>(corpse.pieces);
        if (next.getCount() > 1) {
            left.set(index, next.copyWithCount(next.getCount() - 1));
        } else {
            left.remove(index);
        }
        cow.setAttached(CORPSE, new Corpse(List.copyOf(left), corpse.rotsAt));
        cow.spawnAtLocation(level, next.copyWithCount(1));
        tool.hurtAndBreak(1, player, hand);
        return true;
    }

    /** Which piece this tool takes next, or -1. The knife takes the leather and the blade everything else. */
    private static int next(Cow cow, Item tool) {
        Corpse corpse = cow.getAttached(CORPSE);
        if (corpse != null && (tool == HarvestTools.SKINNING_KNIFE || tool == HarvestTools.BUTCHER_BLADE)) {
            for (int i = 0; i < corpse.pieces.size(); i++) {
                if (corpse.pieces.get(i).is(Items.LEATHER) == (tool == HarvestTools.SKINNING_KNIFE)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean isTool(ItemStack stack) {
        return stack.is(HarvestTools.SKINNING_KNIFE) || stack.is(HarvestTools.BUTCHER_BLADE);
    }
}
