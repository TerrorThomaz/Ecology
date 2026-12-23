package io.github.terrorthomaz.ecology.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Reads the settings folder: {@code features.json} plus one file per species.
 *
 * <p>Missing files are created with everything switched on. A file that cannot be read is
 * never overwritten: its defaults are used and the problem is reported, so a typo cannot
 * stop the server or wipe someone's settings.
 */
public final class SettingsFiles {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String ENABLED = "enabled";

    private SettingsFiles() {
    }

    public static EcologySettings load(Path folder, Consumer<String> problems) {
        List<String> featureKeys = Stream.of(Feature.values()).map(Feature::key).toList();
        JsonObject featureFile = readOrCreate(folder.resolve("features.json"), featureKeys, problems);
        Set<Feature> features = EnumSet.noneOf(Feature.class);
        for (Feature feature : Feature.values()) {
            if (isOn(featureFile, feature.key(), "features.json", problems)) {
                features.add(feature);
            }
        }

        Set<Species> species = EnumSet.noneOf(Species.class);
        for (Species animal : Species.values()) {
            String name = "species/" + animal.key() + ".json";
            JsonObject file = readOrCreate(folder.resolve(name), List.of(ENABLED), problems);
            if (isOn(file, ENABLED, name, problems)) {
                species.add(animal);
            }
        }
        return new EcologySettings(features, species);
    }

    private static JsonObject readOrCreate(Path file, List<String> keys, Consumer<String> problems) {
        JsonObject defaults = new JsonObject();
        keys.forEach(key -> defaults.addProperty(key, true));
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, GSON.toJson(defaults) + "\n");
                return defaults;
            }
            JsonElement content = JsonParser.parseString(Files.readString(file));
            if (!content.isJsonObject()) {
                throw new JsonParseException("expected { ... }");
            }
            JsonObject settings = content.getAsJsonObject();
            for (String key : settings.keySet()) {
                if (!keys.contains(key)) {
                    problems.accept(file.getFileName() + ": unknown setting \"" + key + "\" is ignored");
                }
            }
            return settings;
        } catch (IOException | JsonParseException e) {
            problems.accept(file.getFileName() + " could not be used, so its defaults apply: " + e.getMessage());
            return defaults;
        }
    }

    private static boolean isOn(JsonObject settings, String key, String file, Consumer<String> problems) {
        JsonElement value = settings.get(key);
        if (value == null) {
            return true;
        }
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        problems.accept(file + ": \"" + key + "\" must be true or false, so true is used");
        return true;
    }
}
