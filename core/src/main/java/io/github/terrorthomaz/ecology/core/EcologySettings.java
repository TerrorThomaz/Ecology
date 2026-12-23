package io.github.terrorthomaz.ecology.core;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Which features and species are switched on. Everything is on by default. */
public record EcologySettings(Set<Feature> features, Set<Species> species) {
    public EcologySettings {
        features = immutableCopy(features, Feature.class);
        species = immutableCopy(species, Species.class);
    }

    public static EcologySettings defaults() {
        return new EcologySettings(EnumSet.allOf(Feature.class), EnumSet.allOf(Species.class));
    }

    public boolean isEnabled(Feature feature) {
        return features.contains(feature);
    }

    /** True only when both the feature and the species are switched on. */
    public boolean isEnabled(Feature feature, Species animal) {
        return features.contains(feature) && species.contains(animal);
    }

    private static <E extends Enum<E>> Set<E> immutableCopy(Set<E> values, Class<E> type) {
        EnumSet<E> copy = EnumSet.noneOf(type);
        copy.addAll(values);
        return Collections.unmodifiableSet(copy);
    }
}
