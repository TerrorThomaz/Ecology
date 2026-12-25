package io.github.terrorthomaz.ecology;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.terrorthomaz.ecology.core.EcologySettings;
import io.github.terrorthomaz.ecology.core.Feature;
import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.Populations;
import io.github.terrorthomaz.ecology.herd.Herds;
import io.github.terrorthomaz.ecology.land.LivingLand;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /ecology} shows what is switched on and how busy the herds are.
 * {@code /ecology watch} keeps showing the needs of the animal the player looks at.
 */
final class EcologyCommand {
    private EcologyCommand() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal(EcologyMod.MOD_ID)
                .executes(EcologyCommand::showStatus)
                .then(Commands.literal("watch").executes(EcologyCommand::toggleWatch));
    }

    private static int showStatus(CommandContext<CommandSourceStack> context) {
        EcologySettings settings = EcologyMod.settings();
        String features = Stream.of(Feature.values())
                .map(feature -> feature.key() + " " + onOff(settings.features().contains(feature)))
                .collect(Collectors.joining(", "));
        String species = Stream.of(Species.values())
                .map(animal -> animal.key() + " " + onOff(settings.species().contains(animal)))
                .collect(Collectors.joining(", "));
        Herds herds = EcologyMod.herds();
        int animals = herds.worlds().stream().mapToInt(world -> world.animals().size()).sum();
        int groups = herds.worlds().stream().mapToInt(world -> world.herds().size()).sum();
        String load = String.format(Locale.ROOT, "%d animals in %d herd(s), %.2f ms per tick, %d waiting",
                animals, groups, herds.averageMillis(), herds.lastReport().waiting());
        String here = describePopulations(context.getSource()) + describeLand(context.getSource());
        context.getSource().sendSuccess(() -> Component.literal(
                "Ecology features: " + features + "\nSpecies: " + species + "\nNow: " + load + here), false);
        return 1;
    }

    private static String describePopulations(CommandSourceStack source) {
        Populations populations = EcologyMod.herds().populations(source.getLevel());
        if (populations == null) {
            return "";
        }
        return "\nWild animals in this region: " + Stream.of(Species.values())
                .map(animal -> animal.key() + " " + populations.count(animal, source.getPosition().x, source.getPosition().z))
                .collect(Collectors.joining(", "));
    }

    private static String describeLand(CommandSourceStack source) {
        if (EcologyMod.livingLand() == null) {
            return "";
        }
        LivingLand.Summary land = EcologyMod.livingLand().summary(source.getLevel());
        return "\nLand around the players: " + land.trails() + " blocks of animal trails, " + land.seedlings() + " wild young trees, "
                + land.trees() + " grown ones";
    }

    private static int toggleWatch(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        boolean on = EcologyMod.herdWatch().toggle(context.getSource().getPlayerOrException());
        context.getSource().sendSuccess(() -> Component.literal(
                on ? "Look at an animal to see its needs. Use /ecology watch again to stop." : "Stopped watching."), false);
        return 1;
    }

    private static String onOff(boolean on) {
        return on ? "on" : "off";
    }
}
