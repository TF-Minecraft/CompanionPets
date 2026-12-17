package net.tfminecraft.companionpets.text;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.tfminecraft.companionpets.body.Bodies;
import net.tfminecraft.companionpets.config.CompanionConfig;
import net.tfminecraft.companionpets.pet.*;
import net.tfminecraft.companionpets.runtime.PetActions;
import net.tfminecraft.companionpets.runtime.PetRuntime;
import net.tfminecraft.companionpets.session.Sessions;
import net.tfminecraft.companionpets.store.PetStore;
import net.tfminecraft.companionpets.testutil.PlainChat;
import net.tfminecraft.companionpets.visual.IdleVisual;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.mockbukkit.mockbukkit.MockBukkit;

class PetTextsTest {
    @Test
    void ageUsesTheTimeSinceBirth() {
        long born = 1_000_000L;
        assertEquals("Unknown", PetTexts.age(0L, born));
        assertEquals("Newborn", PetTexts.age(born, born + 30_000L));
        assertEquals("1 minute", PetTexts.age(born, born + 60_000L));
        assertEquals("12 minutes", PetTexts.age(born, born + 12 * 60_000L));
        assertEquals("1 hour", PetTexts.age(born, born + 60 * 60_000L));
        assertEquals("2 hours and 5 minutes", PetTexts.age(born, born + (2 * 60 + 5) * 60_000L));
        assertEquals("1 day", PetTexts.age(born, born + 24 * 60 * 60_000L));
        assertEquals("3 days and 4 hours", PetTexts.age(born, born + (3 * 24 + 4) * 60 * 60_000L));
    }

    @Test
    void speciesAndItemNamesReadNaturally() {
        assertEquals("Wolf", PetTexts.speciesName("wolf"));
        assertEquals("Snow Fox", PetTexts.speciesName("snow_fox"));
        assertEquals("Pet", PetTexts.speciesName(""));
        assertEquals("glow berries", PetTexts.itemName("GLOW_BERRIES"));
    }

    @Test
    void everyTfmcPetTypeHasAReadableSpeciesNameAndConfigNamesWin() {
        var expected = new java.util.LinkedHashMap<String, String>();
        expected.put("wolf", "Wolf"); expected.put("cat", "Cat"); expected.put("beagle", "Beagle");
        expected.put("chihuahua", "Chihuahua"); expected.put("corgi", "Corgi"); expected.put("golden", "Golden Retriever");
        expected.put("husky", "Husky"); expected.put("catblack", "Black Cat"); expected.put("catfunny", "Funny Cat");
        expected.put("catorange", "Orange Cat"); expected.put("mainecoon", "Maine Coon"); expected.put("fox", "Fox");
        expected.put("frog", "Frog"); expected.put("bernesse", "Bernese Mountain Dog"); expected.put("bordercollie", "Border Collie");
        expected.put("catgray", "Gray Cat"); expected.put("cattabby", "Tabby Cat"); expected.put("lagottoromagnolo", "Lagotto Romagnolo");
        expected.put("yorkshire", "Yorkshire Terrier"); expected.put("bordercolliegray", "Gray Border Collie");
        expected.put("cavalier_king_charles_spaniel", "Cavalier King Charles Spaniel"); expected.put("sphynx", "Sphynx Cat");
        expected.forEach((id, name) -> assertEquals(name, PetTexts.speciesName(id), id));
        assertEquals("Maine Coon", PetTexts.speciesName(" MaineCoon "));
        assertEquals("Ginger Tom", PetTexts.speciesName(" Ginger Tom ", "catorange"));
        assertEquals("Orange Cat", PetTexts.speciesName("  ", "catorange"));
        assertEquals("Orange Cat", PetTexts.speciesName(null, "catorange"));
        assertEquals("Black Cat", net.tfminecraft.companionpets.config.PetTypeDef.speciesName(null, "catblack"));
    }

    @Test
    void hatchPromptAndPetHouseUseTheReadableSpeciesName() throws Exception {
        var server = MockBukkit.mock();
        PetStore store = null;
        PetActions actions = null;
        try {
            server.addSimpleWorld("world");
            var plugin = net.tfminecraft.companionpets.testutil.OwnershipFixture.plugin();
            var owner = server.addPlayer();
            var yaml = new YamlConfiguration();
            yaml.loadFromString("pets: {mainecoon: {species: cat, egg: CAT_SPAWN_EGG, sex: choose}, wolf: {species: dog, egg: WOLF_SPAWN_EGG, display-name: Grey Wolf}}");
            var config = CompanionConfig.load(plugin, yaml);
            store = new PetStore(plugin);
            assertTrue(store.load());
            var visual = new IdleVisual();
            var key = new NamespacedKey(plugin, "pet");
            var runtime = new PetRuntime(plugin, config, store, new Sessions(), new Bodies(plugin, key, visual),
                    visual, key, new NamespacedKey(plugin, "toy"));
            actions = new PetActions(runtime);
            var egg = new ItemStack(Material.CAT_SPAWN_EGG);
            owner.getInventory().setItemInMainHand(egg);
            actions.useWorld(owner, egg, null, null, false, true);
            assertTrue(PlainChat.next(owner).contains("Will your new Maine Coon be a boy or a girl?"));
            actions.onChat(owner, "cancel");
            var wolfEgg = new ItemStack(Material.WOLF_SPAWN_EGG);
            owner.getInventory().setItemInMainHand(wolfEgg);
            PlainChat.next(owner);
            actions.useWorld(owner, wolfEgg, null, null, false, true);
            String told = PlainChat.next(owner);
            assertTrue(told.contains("Your new Grey Wolf is a "), told);
            actions.onChat(owner, "cancel");
            var pet = net.tfminecraft.companionpets.testutil.OwnershipFixture.pet(UUID.randomUUID(), owner.getUniqueId(), "mainecoon", "Luna", PetSex.FEMALE);
            pet.stored(true);
            store.add(pet);
            actions.menus().openCare(owner, pet);
            var species = owner.getOpenInventory().getTopInventory().getItem(4).getItemMeta().displayName();
            assertEquals("Maine Coon", PlainTextComponentSerializer.plainText().serialize(species));
            actions.menus().openKennel(owner);
            var lore = owner.getOpenInventory().getTopInventory().getItem(0).getItemMeta().lore();
            assertEquals("Female Maine Coon", PlainTextComponentSerializer.plainText().serialize(lore.get(0)));
        } finally {
            if (actions != null) actions.holograms().clear();
            if (store != null) assertTrue(store.close());
            MockBukkit.unmock();
        }
    }

    @Test
    void aConfiguredTypeMadeOnlyOfSeparatorsCanHatchAndOpenItsPetProfile() throws Exception {
        var server = MockBukkit.mock();
        PetStore store = null;
        PetActions actions = null;
        try {
            server.addSimpleWorld("world");
            var plugin = net.tfminecraft.companionpets.testutil.OwnershipFixture.plugin();
            var owner = server.addPlayer();
            var yaml = new YamlConfiguration();
            yaml.loadFromString("pets: {'_-_': {entity: WOLF, egg: WOLF_SPAWN_EGG, sex: choose}}");
            var config = CompanionConfig.load(plugin, yaml);
            assertNotNull(config.type("_-_"), "The real config loader accepts this type ID");
            store = new PetStore(plugin);
            assertTrue(store.load());
            var visual = new IdleVisual();
            var key = new NamespacedKey(plugin, "pet");
            var runtime = new PetRuntime(plugin, config, store, new Sessions(), new Bodies(plugin, key, visual),
                    visual, key, new NamespacedKey(plugin, "toy"));
            actions = new PetActions(runtime);
            var egg = new ItemStack(Material.WOLF_SPAWN_EGG);
            owner.getInventory().setItemInMainHand(egg);
            actions.useWorld(owner, egg, null, null, false, true);
            assertTrue(PlainChat.next(owner).contains("Will your new Pet be a boy or a girl?"));
            assertEquals("_-_", runtime.sessions().hatch(owner.getUniqueId()).typeId());
            actions.onChat(owner, "cancel");
            assertNull(runtime.sessions().hatch(owner.getUniqueId()));
            assertEquals(Material.WOLF_SPAWN_EGG, owner.getInventory().getItemInMainHand().getType());
            assertEquals(1, owner.getInventory().getItemInMainHand().getAmount());
            assertTrue(PlainChat.next(owner).contains("Hatching cancelled. Your egg is safe."));
            var pet = net.tfminecraft.companionpets.testutil.OwnershipFixture.pet(UUID.randomUUID(), owner.getUniqueId(), "_-_", "Luna", PetSex.FEMALE);
            pet.stored(true);
            store.add(pet);
            actions.menus().openCare(owner, pet);
            var species = owner.getOpenInventory().getTopInventory().getItem(4).getItemMeta().displayName();
            assertEquals("Pet", PlainTextComponentSerializer.plainText().serialize(species));
            assertTrue(pet.stored());
            assertNull(pet.entityId());
        } finally {
            if (actions != null) actions.holograms().clear();
            if (store != null) assertTrue(store.close());
            MockBukkit.unmock();
        }
    }

    @Test
    void pronounsAndSexLabelsMatchBothSupportedSexes() {
        assertEquals(List.of("she", "She", "her", "her", "Female"), List.of(PetTexts.he(PetSex.FEMALE),
                PetTexts.He(PetSex.FEMALE), PetTexts.him(PetSex.FEMALE), PetTexts.his(PetSex.FEMALE), PetTexts.sexName(PetSex.FEMALE)));
        assertEquals(List.of("he", "He", "him", "his", "Male"), List.of(PetTexts.he(PetSex.MALE),
                PetTexts.He(PetSex.MALE), PetTexts.him(PetSex.MALE), PetTexts.his(PetSex.MALE), PetTexts.sexName(PetSex.MALE)));
    }

    @Test
    void absentNamesUseReadableFallbacksAndMaterialFormattingIgnoresServerLocale() {
        assertEquals("Pet", PetTexts.speciesName(null));
        assertEquals("Pet", PetTexts.speciesName("   "));
        assertEquals("Pet", PetTexts.speciesName("-_-"));
        assertEquals("Pet", PetTexts.speciesName("_"));
        assertEquals("nothing", PetTexts.itemName(null));
        assertEquals("nothing", PetTexts.itemName(""));
        assertEquals("nothing", PetTexts.itemName("   "));
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("Arctic Fox", PetTexts.speciesName("-ARCTIC_FOX-"));
            assertEquals("iron ingot", PetTexts.itemName("IRON_INGOT"));
            assertEquals("high five", PetTexts.trickName(Trick.valueOf("HIGH_FIVE")));
        } finally { Locale.setDefault(previous); }
    }

    @Test
    void needNoticesNameTheActualNeedAndExplainCareInNaturalLanguage() {
        record Notice(Need need, String label, String text) { }
        var notices = List.of(
                new Notice(Need.HUNGER, "Hunger", "Luna's stomach is rumbling"),
                new Notice(Need.MOOD, "Mood", "Luna is craving some attention"),
                new Notice(Need.ENERGY, "Energy", "Luna is worn out. Let her sit or lie down to rest"),
                new Notice(Need.CLEANLINESS, "Cleanliness", "Luna could really use a good brushing"),
                new Notice(Need.HEALTH, "Health", "Luna isn't looking well"));
        for (var notice : notices) {
            assertEquals(notice.label(), PetTexts.needName(notice.need()));
            assertEquals(notice.text(), about("notice.low." + PetTexts.id(notice.need()), PetSex.FEMALE));
        }
        assertEquals("Toby is worn out. Let him sit or lie down to rest", about("notice.low.energy", PetSex.MALE));
    }

    @Test
    void checkingNeedsDistinguishesLowAndCriticalCareWithoutSuggestingMedicineForHealthyPets() {
        record Check(Need need, String low, String critical) { }
        var checks = List.of(
                new Check(Need.HUNGER, "Luna sniffs your empty hand, hoping for food", "Luna's stomach growls loudly. She is starving"),
                new Check(Need.MOOD, "Luna barely reacts. She is bored and wants to play", "Luna looks miserable. She needs some fun and attention"),
                new Check(Need.ENERGY, "Luna yawns and can barely keep her eyes open", "Luna is exhausted and can barely stand"),
                new Check(Need.CLEANLINESS, "Luna's coat is getting matted. A brush would help", "Luna is filthy and itchy. She badly needs a brush"),
                new Check(Need.HEALTH, "Luna doesn't look well", "Luna doesn't look well"));
        for (var check : checks) {
            assertEquals(check.low(), about("notice.check." + PetTexts.id(check.need()), PetSex.FEMALE));
            assertEquals(check.critical(), about("notice.check." + PetTexts.id(check.need()) + "-critical", PetSex.FEMALE));
        }
        assertEquals("Toby yawns and can barely keep his eyes open", about("notice.check.energy", PetSex.MALE));
    }

    @Test
    void illnessStagesGiveSpecificMedicineAndCareGuidance() {
        record Check(Illness illness, String noticeKey, String notice, String check) { }
        for (var check : List.of(
                new Check(Illness.UNWELL, "notice.unwell", "Luna seems a little under the weather", "Luna feels warm and sluggish. Look after her needs and she'll perk up"),
                new Check(Illness.SICK, "pet.sick", "Luna is sick and needs medicine", "Luna whimpers weakly. She is sick and needs Honey tonic"),
                new Check(Illness.WEAKENED, "pet.weakened", "Luna is too weak to stand", "Luna is too weak to stand. She needs Honey tonic and care right away"))) {
            assertEquals(check.notice(), about(check.noticeKey(), PetSex.FEMALE));
            assertEquals(check.notice(), about("menu.care." + PetTexts.id(check.illness()), PetSex.FEMALE));
            assertEquals(check.check() + ". A little attention still cheers her up", about("notice.check." + PetTexts.id(check.illness()), PetSex.FEMALE));
        }
        assertEquals("Toby feels warm and sluggish. Look after his needs and he'll perk up. A little attention still cheers him up",
                about("notice.check.unwell", PetSex.MALE));
    }

    @Test
    void pettingReactionsReflectSpeciesSexAndBondAndHaveACustomTypeFallback() {
        record Reaction(String type, String normal, String devoted) { }
        for (var reaction : List.of(
                new Reaction("WOLF", "You pet Luna. She wags her tail happily", "You pet Luna. She rolls over for belly rubs, tail wagging wildly"),
                new Reaction("CAT", "You pet Luna. She purrs and rubs against your hand", "You pet Luna. She purrs loudly and headbutts your hand"),
                new Reaction("FOX", "You pet Luna. She nuzzles your hand with a happy chirp", "You pet Luna. She yips with joy and nuzzles into your hand"))) {
            assertEquals(reaction.normal(), about(PetTexts.petted(reaction.type(), false), PetSex.FEMALE));
            assertEquals(reaction.devoted(), about(PetTexts.petted(reaction.type(), true), PetSex.FEMALE));
        }
        assertEquals("You pet Toby. He wags his tail happily", about(PetTexts.petted("wolf", false), PetSex.MALE));
        assertEquals("You pet Toby. He leans happily into your hand", about(PetTexts.petted("custom_model", false), PetSex.MALE));
        assertEquals("You pet Toby. He leans happily into your hand", about(PetTexts.petted(null, true), PetSex.MALE));
    }

    @Test
    void trainingAndCareMessagesKeepThePetNameAndCorrectPronouns() {
        Object[] luna = Texts.pet("Lúna {he} <red>", PetSex.FEMALE);
        assertEquals("Look at Lúna {he} <red> and say a command", Texts.word("notice.training", luna));
        assertEquals("Lúna {he} <red> whines and looks around for her owner", Texts.word("notice.misses-owner", luna));
        assertEquals("Lúna {he} <red> leans into your hand, worn out from training. Let her rest a while", Texts.word("notice.worn-out", luna));
        assertEquals("Lúna {he} <red> ate too much. She feels awful", Texts.word("notice.overfed", luna));
        assertEquals("Lúna {he} <red> yelps and flinches", Texts.word("notice.struck", luna));
        assertEquals("Lúna {he} <red> heard its name. You can say \"Lúna {he} <red> <command>\"", Texts.word("notice.heard-name", luna));
        assertEquals("Toby whines and looks around for his owner", about("notice.misses-owner", PetSex.MALE));
        assertEquals("Toby leans into your hand, worn out from training. Let him rest a while", about("notice.worn-out", PetSex.MALE));
    }

    @Test
    void trickNamesDescriptionsAndReactionsCoverBuiltinsLegacySpinAndCustomGestures() {
        record Display(Trick trick, String name, String description, String reaction) { }
        for (var display : List.of(
                new Display(Trick.SIT, "Sit", "Sits down and rests", "Luna sits down and looks up at you"),
                new Display(Trick.FOLLOW, "Follow", "Wakes up and follows you again", "Luna gets up and follows you"),
                new Display(Trick.COME, "Come", "Comes to you, then resumes its pose", "Luna comes to you, then resumes her previous posture"),
                new Display(Trick.STAY, "Stay", "Stands still until you say follow", "Luna stands still, watching you"),
                new Display(Trick.SPEAK, "Speak", "Barks, meows or yips on cue", "Luna speaks up proudly"),
                new Display(Trick.JUMP, "Jump", "Leaps up into the air", "Luna leaps into the air"),
                new Display(Trick.SPIN, "Spin", "Twirls around in a circle", "Luna chases her own tail in a circle"),
                new Display(Trick.LAY, "Lay", "Lies down awake and rests", "Luna lies down"),
                new Display(Trick.PAW, "Shake Paw", "Gives you a paw", "Luna lifts a paw and gives it to you"),
                new Display(Trick.valueOf("high_five"), "high five", "Performs a learned gesture", "Luna performs high five"))) {
            assertEquals(display.name(), PetTexts.trickName(display.trick()));
            assertEquals(display.description(), PetTexts.trickDescription(display.trick()));
            assertEquals(display.reaction(), Texts.word("notice.performs." + PetTexts.id(display.trick().kind()),
                    Texts.pet("Luna", PetSex.FEMALE, "trick", display.name())));
        }
        assertEquals("Toby comes to you, then resumes his previous posture", about("notice.performs.come", PetSex.MALE));
        assertEquals("Toby chases his own tail in a circle", about("notice.performs.spin", PetSex.MALE));
        assertEquals("Lay", PetTexts.trickName(Trick.valueOf("sleep")));
    }

    @Test
    void aSavedToyIsNamedLikeItsItemAndARemovedOneByItsId() {
        MockBukkit.mock();
        try {
            assertEquals("bone", PetTexts.toyName("BONE"));
            assertEquals("old toy", PetTexts.toyName("OLD_TOY"));
        } finally { MockBukkit.unmock(); }
    }

    private static String about(String key, PetSex sex) {
        return Texts.word(key, Texts.pet(sex == PetSex.FEMALE ? "Luna" : "Toby", sex, "medicine", "Honey tonic"));
    }

    @Test
    void ageBoundariesUseCompleteUnitsAndHandleMissingOrFutureBirthTimes() {
        long born = 1_000_000;
        assertEquals("Unknown", PetTexts.age(-1, born));
        assertEquals("Unknown", PetTexts.age(born, born - 1));
        assertEquals("Newborn", PetTexts.age(born, born));
        assertEquals("Newborn", PetTexts.age(born, born + 59_999));
        assertEquals("59 minutes", PetTexts.age(born, born + 3_599_999));
        assertEquals("1 hour and 1 minute", PetTexts.age(born, born + 3_660_000));
        assertEquals("23 hours and 59 minutes", PetTexts.age(born, born + 86_399_999));
        assertEquals("1 day", PetTexts.age(born, born + 86_400_000));
        assertEquals("1 day and 1 hour", PetTexts.age(born, born + 90_000_000));
        assertEquals("2 days", PetTexts.age(born, born + 172_800_000));
    }
}
