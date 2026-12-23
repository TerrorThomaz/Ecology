package io.github.terrorthomaz.ecology;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.github.terrorthomaz.ecology.core.EcologySettings;
import io.github.terrorthomaz.ecology.core.Feature;
import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.herd.Herds;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** {@code /ecology} shows what is switched on and how busy the herds are. */
final class EcologyCommand {
    private EcologyCommand() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal(EcologyMod.MOD_ID).executes(EcologyCommand::showStatus);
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
        context.getSource().sendSuccess(() -> Component.literal(
                "Ecology features: " + features + "\nSpecies: " + species + "\nNow: " + load), false);
        return 1;
    }

    private static String onOff(boolean on) {
        return on ? "on" : "off";
    }
}
