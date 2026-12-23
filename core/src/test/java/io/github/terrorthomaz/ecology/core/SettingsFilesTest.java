package io.github.terrorthomaz.ecology.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsFilesTest {
    @TempDir
    Path folder;

    private final List<String> problems = new ArrayList<>();

    private EcologySettings load() {
        return SettingsFiles.load(folder, problems::add);
    }

    private void write(String file, String content) throws IOException {
        Path path = folder.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    @Test
    void firstStartCreatesOneFilePerSpeciesWithEverythingOn() {
        assertEquals(EcologySettings.defaults(), load());
        assertTrue(Files.exists(folder.resolve("features.json")));
        for (Species animal : Species.values()) {
            assertTrue(Files.exists(folder.resolve("species/" + animal.key() + ".json")));
        }
        assertEquals(EcologySettings.defaults(), load(), "the created files must read back the same");
        assertEquals(List.of(), problems);
    }

    @Test
    void oneFeatureCanBeSwitchedOff() throws IOException {
        write("features.json", "{\"herding\": false}");
        EcologySettings settings = load();
        assertFalse(settings.isEnabled(Feature.HERDING));
        assertFalse(settings.isEnabled(Feature.HERDING, Species.SHEEP));
        assertTrue(settings.isEnabled(Feature.NEEDS, Species.SHEEP));
        assertEquals(List.of(), problems);
    }

    @Test
    void oneSpeciesCanBeSwitchedOff() throws IOException {
        write("species/cow.json", "{\"enabled\": false}");
        EcologySettings settings = load();
        assertFalse(settings.isEnabled(Feature.HERDING, Species.COW));
        assertTrue(settings.isEnabled(Feature.HERDING, Species.SHEEP));
        assertTrue(settings.isEnabled(Feature.HERDING));
    }

    @Test
    void brokenFileIsReportedAndKept() throws IOException {
        write("features.json", "{\"herding\": fal");
        assertEquals(EcologySettings.defaults(), load());
        assertEquals("{\"herding\": fal", Files.readString(folder.resolve("features.json")));
        assertEquals(1, problems.size());
    }

    @Test
    void emptyFileIsReported() throws IOException {
        write("features.json", "");
        assertEquals(EcologySettings.defaults(), load());
        assertEquals(1, problems.size());
    }

    @Test
    void misspelledAndWrongValuesAreReported() throws IOException {
        write("features.json", "{\"hreding\": false, \"needs\": \"no\"}");
        assertEquals(EcologySettings.defaults(), load());
        assertEquals(2, problems.size());
    }
}
