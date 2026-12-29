package io.github.terrorthomaz.ecology.corpse;

import com.mojang.serialization.MapCodec;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.Feature;
import io.github.terrorthomaz.ecology.core.Species;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The tools for harvesting a corpse. They always exist, so that players with different settings can still join each other. */
public final class HarvestTools {
    /** As much as Minecraft's iron tools. */
    private static final int DURABILITY = 250;

    /** Takes the hide. */
    public static final Item SKINNING_KNIFE = create("skinning_knife");
    /** Takes the meat. */
    public static final Item BUTCHER_BLADE = create("butcher_blade");

    private static final ResourceConditionType<HarvestingIsOn> CONDITION = ResourceConditionType.create(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "harvesting"), MapCodec.unit(new HarvestingIsOn()));

    /** Keeps the recipes away when there is nothing to harvest. */
    private record HarvestingIsOn() implements ResourceCondition {
        @Override
        public ResourceConditionType<?> getType() {
            return CONDITION;
        }

        @Override
        public boolean test(HolderGetter.Provider registries) {
            return isOn();
        }
    }

    private HarvestTools() {
    }

    public static boolean isOn() {
        return EcologyMod.settings().isEnabled(Feature.HARVESTING, Species.COW);
    }

    public static void register() {
        ResourceConditions.register(CONDITION);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(
                tab -> tab.insertAfter(Items.SHEARS, SKINNING_KNIFE, BUTCHER_BLADE));
    }

    private static Item create(String name) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, name));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties()
                .durability(DURABILITY).repairable(Items.IRON_INGOT).enchantable(14).setId(key)));
    }
}
