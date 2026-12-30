package io.github.terrorthomaz.ecology.villager;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/**
 * Makes a copper golem the help of a working villager. A golem without this is an ordinary one, and we leave it alone.
 *
 * @param station where the villager works
 * @param job the name of the job, which is also the name of the hat
 */
public record Helper(GlobalPos station, String job) {
    private static final Codec<Helper> CODEC = RecordCodecBuilder.create(helper -> helper.group(
            GlobalPos.CODEC.fieldOf("station").forGetter(Helper::station),
            Codec.STRING.fieldOf("job").forGetter(Helper::job)
    ).apply(helper, Helper::new));
    /** Players see the hat, so their game has to know. */
    private static final AttachmentType<Helper> HELPER = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "helper"), helper -> helper.persistent(CODEC).syncWith(
                    StreamCodec.composite(GlobalPos.STREAM_CODEC, Helper::station, ByteBufCodecs.STRING_UTF8, Helper::job, Helper::new),
                    AttachmentSyncPredicate.all()));

    /** Null for an ordinary golem. */
    public static Helper of(Entity golem) {
        return golem.getAttached(HELPER);
    }

    static void hire(Entity golem, GlobalPos station, Job job) {
        golem.setAttached(HELPER, new Helper(station, job.name()));
    }

    static void dismiss(Entity golem) {
        golem.removeAttached(HELPER);
    }

    /** Before anything asks for it, because Minecraft reads saved golems early. */
    static void register() {
        // Loading this class is enough.
    }
}
