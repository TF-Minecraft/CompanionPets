package net.tfminecraft.companionpets.runtime;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import net.tfminecraft.companionpets.body.Bodies;
import net.tfminecraft.companionpets.config.CompanionConfig;
import net.tfminecraft.companionpets.pet.Pet;
import net.tfminecraft.companionpets.pet.PetSex;
import net.tfminecraft.companionpets.session.Sessions;
import net.tfminecraft.companionpets.session.TrainingSession;
import net.tfminecraft.companionpets.store.PetStore;
import net.tfminecraft.companionpets.testutil.PlainChat;
import net.tfminecraft.companionpets.visual.IdleVisual;

class TrainingLifecycleTest {
    @AfterEach void cleanup() { MockBukkit.unmock(); }

    @Test void offHandTreatIsReportedAsPutAwayRatherThanExhausted() throws Exception {
        var server = MockBukkit.mock();
        var plugin = net.tfminecraft.companionpets.testutil.OwnershipFixture.plugin();
        var player = server.addPlayer();
        var config = new YamlConfiguration();
        config.loadFromString("items: {treats: [COD, SALMON]}\npets: {wolf: {entity: WOLF, egg: WOLF_SPAWN_EGG}}");
        var visual = new IdleVisual();
        var key = new NamespacedKey(plugin, "pet");
        var store = new PetStore(plugin);
        assertTrue(store.load());
        var runtime = new PetRuntime(plugin, CompanionConfig.load(plugin, config),
                store, new Sessions(), new Bodies(plugin, key, visual), visual, key, new NamespacedKey(plugin, "toy"));
        var pet = net.tfminecraft.companionpets.testutil.OwnershipFixture.pet(UUID.randomUUID(), player.getUniqueId(), "wolf", "Toby", PetSex.MALE);
        pet.stored(false);
        store.add(pet);
        var ticker = new PetTicker(runtime, new PetActions(runtime));
        var watch = PetTicker.class.getDeclaredMethod("watchTraining", long.class);
        watch.setAccessible(true);
        player.getInventory().setItemInOffHand(new org.bukkit.inventory.ItemStack(org.bukkit.Material.SALMON));
        runtime.sessions().training(player.getUniqueId(), new TrainingSession(pet.id()));
        assertDoesNotThrow(() -> watch.invoke(ticker, System.currentTimeMillis()));
        assertNull(runtime.sessions().training(player.getUniqueId()));
        assertTrue(PlainChat.next(player).contains("you put the"));
        player.getInventory().setItemInOffHand(null);
        runtime.sessions().training(player.getUniqueId(), new TrainingSession(pet.id()));
        assertDoesNotThrow(() -> watch.invoke(ticker, System.currentTimeMillis()));
        assertNull(runtime.sessions().training(player.getUniqueId()));
        assertTrue(PlainChat.next(player).contains("you ran out of"));
    }

    @Test void missingPetTypeEndsTrainingWithoutThrowing() throws Exception {
        var server = MockBukkit.mock();
        var plugin = net.tfminecraft.companionpets.testutil.OwnershipFixture.plugin();
        var player = server.addPlayer();
        var visual = new IdleVisual();
        var key = new NamespacedKey(plugin, "pet");
        var store = new PetStore(plugin);
        assertTrue(store.load());
        var runtime = new PetRuntime(plugin, CompanionConfig.load(plugin, new YamlConfiguration()),
                store, new Sessions(), new Bodies(plugin, key, visual), visual, key, new NamespacedKey(plugin, "toy"));
        var pet = net.tfminecraft.companionpets.testutil.OwnershipFixture.pet(UUID.randomUUID(), player.getUniqueId(), "removed_type", "Toby", PetSex.MALE);
        pet.stored(false);
        store.add(pet);
        runtime.sessions().training(player.getUniqueId(), new TrainingSession(pet.id()));
        var ticker = new PetTicker(runtime, new PetActions(runtime));
        var watch = PetTicker.class.getDeclaredMethod("watchTraining", long.class);
        watch.setAccessible(true);
        assertDoesNotThrow(() -> watch.invoke(ticker, System.currentTimeMillis()));
        assertNull(runtime.sessions().training(player.getUniqueId()));
        assertTrue(PlainChat.next(player).contains("no longer configured"));
    }
}
