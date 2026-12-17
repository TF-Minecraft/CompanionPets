package net.tfminecraft.companionpets.text;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import net.tfminecraft.companionpets.pet.Illness;
import net.tfminecraft.companionpets.pet.Need;
import net.tfminecraft.companionpets.pet.PetPersonality;
import net.tfminecraft.companionpets.pet.Trick;
import net.tfminecraft.tlibs.feedback.Channel;
import net.tfminecraft.tlibs.feedback.MessageType;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class TextsTest {
    /** Anything in the code that looks like a key of one of the file's sections. */
    private static final Pattern QUOTED = Pattern.compile("\"([a-z][a-z-]*(?:\\.[a-z][a-z-]*)+)(\\.?)\"");
    /** Keys the code completes with an id. Other tests check that each of them exists. */
    private static final List<String> BUILT = List.of("notice.low.", "notice.check.", "notice.performs.", "notice.cannot-train-",
            "training.end.", "word.female.", "word.male.", "age.", "need.", "bond.", "personality.", "trick.", "menu.bar.",
            "menu.state.", "menu.care.", "staff.help.");

    @Test
    void everyKeyInTheCodeIsInTheFileAndEveryTextIsUsed() throws IOException {
        Set<String> keys = keys();
        Set<String> sections = new TreeSet<>();
        keys.forEach(key -> sections.add(key.substring(0, key.indexOf('.') + 1)));
        Set<String> used = new TreeSet<>();
        Set<String> started = new TreeSet<>();
        try (var sources = Files.walk(Path.of("src/main/java"))) {
            for (Path source : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                String code = Files.readString(source);
                if (!code.contains("Texts") && !code.contains("notice.") && !code.contains("staff.")) continue;
                var quoted = QUOTED.matcher(code);
                while (quoted.find()) {
                    String key = quoted.group(1);
                    if (sections.stream().noneMatch(key::startsWith)) continue;
                    if (quoted.group(2).isEmpty() && !key.endsWith("-")) used.add(key); else started.add(key + quoted.group(2));
                }
            }
        }
        Set<String> missing = new TreeSet<>(used);
        missing.removeAll(keys);
        assertEquals(Set.of(), missing, "Not in messages.yml");
        started.removeAll(BUILT);
        assertEquals(Set.of(), started, "A new kind of built key needs its own check");
        Set<String> unused = new TreeSet<>(keys);
        unused.removeAll(used);
        unused.removeIf(key -> BUILT.stream().anyMatch(key::startsWith));
        assertEquals(Set.of(), unused, "Never shown");
    }

    @Test
    void everyIdHasItsTexts() {
        Set<String> expected = new TreeSet<>();
        for (Need need : Need.values()) {
            String id = PetTexts.id(need);
            expected.addAll(List.of("notice.low." + id, "notice.check." + id, "notice.check." + id + "-critical"));
            for (String word : List.of("name", "good", "low", "critical")) expected.add("need." + id + "." + word);
        }
        for (Illness illness : Illness.values()) {
            if (illness != Illness.NONE) expected.addAll(List.of("notice.check." + PetTexts.id(illness), "menu.care." + PetTexts.id(illness)));
        }
        for (Trick.Kind kind : Trick.Kind.values()) {
            expected.addAll(List.of("notice.performs." + PetTexts.id(kind), "trick." + PetTexts.id(kind) + ".does"));
            if (kind != Trick.Kind.CUSTOM) expected.add("trick." + PetTexts.id(kind) + ".name");
        }
        for (PetPersonality personality : PetPersonality.values()) expected.add("personality." + PetTexts.id(personality));
        for (String word : List.of("name", "kid", "he", "him", "his")) expected.addAll(List.of("word.female." + word, "word.male." + word));
        for (String reason : List.of("unwell", "tired", "hungry")) expected.addAll(List.of("training.end." + reason, "notice.cannot-train-" + reason));
        for (String unit : List.of("minute", "hour", "day")) expected.addAll(List.of("age." + unit, "age." + unit + "s"));
        for (String look : List.of("good", "low", "critical")) expected.addAll(List.of("menu.bar." + look, "menu.state." + look));
        expected.addAll(List.of("menu.bar.bond", "menu.bar.training"));
        for (String command : List.of("reload", "moment", "testpet", "list", "find", "create", "egg")) expected.add("staff.help." + command);
        expected.removeAll(keys());
        assertEquals(Set.of(), expected);
    }

    @Test
    void shortNoticesStayAboveTheHotbarAndTheRestInChat() {
        for (String key : keys()) {
            var channels = Texts.get(key, MessageType.INFO).channels();
            assertEquals(Set.of(key.startsWith("notice.") ? Channel.ACTION_BAR : Channel.CHAT), channels, key);
        }
    }

    @Test
    void playersNeverSeeThePluginsName() {
        for (String key : keys()) {
            if (!key.startsWith("staff.")) assertFalse(Texts.word(key).toLowerCase(Locale.ROOT).contains("companionpets"), key);
        }
        assertFalse(Texts.word("staff.no-permission").contains("CompanionPets"));
    }

    @Test
    void aPlaceholderWithoutAValueIsAMistakeInTheCode() {
        assertThrows(IllegalArgumentException.class, () -> Texts.word("notice.eats", "pet"));
    }

    @Test
    void aBlankTextLeavesAnIconWithoutNameOrLore() {
        MockBukkit.mock();
        try {
            var meta = Texts.icon(new ItemStack(Material.STONE), List.of()).getItemMeta();
            assertFalse(meta.hasLore());
        } finally { MockBukkit.unmock(); }
    }

    private static Set<String> keys() {
        var file = YamlConfiguration.loadConfiguration(new InputStreamReader(
                TextsTest.class.getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
        Set<String> keys = new TreeSet<>();
        for (String key : file.getKeys(true)) {
            var section = file.getConfigurationSection(key);
            if (section == null ? !key.matches(".*\\.(text|type|channel|sound)") : section.isSet("text")) keys.add(key);
        }
        return keys;
    }
}
