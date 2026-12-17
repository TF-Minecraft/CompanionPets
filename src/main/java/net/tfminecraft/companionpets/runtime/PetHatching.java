package net.tfminecraft.companionpets.runtime;

import java.util.UUID;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;


import net.tfminecraft.companionpets.config.PetTypeDef;
import net.tfminecraft.companionpets.fx.PetFx;
import net.tfminecraft.companionpets.management.Quota;
import net.tfminecraft.companionpets.pet.Pet;
import net.tfminecraft.companionpets.pet.PetSex;
import net.tfminecraft.companionpets.pet.SexMode;
import net.tfminecraft.companionpets.play.FavoriteToy;
import net.tfminecraft.companionpets.session.HatchPrompt;
import net.tfminecraft.companionpets.text.Names;
import net.tfminecraft.companionpets.text.PetTexts;
import net.tfminecraft.companionpets.text.Texts;
import net.tfminecraft.tlibs.feedback.MessageType;

final class PetHatching {
    private static final long PROMPT_MILLIS = 60_000L;
    private final PetRuntime runtime;
    PetHatching(PetRuntime runtime) { this.runtime = runtime; }
    void begin(Player player, PetTypeDef type) {
        if (runtime.characterId(player) == null) { PetFx.notice(player, "notice.no-character-hatch"); return; }
        if (!type.canHatch(player)) {
            PetFx.notice(player, MessageType.ERROR, "hatch.not-allowed");
            return;
        }
        if (!Quota.canAdopt(runtime.store().countPets(player.getUniqueId()), runtime.config().limits().maxPets())) {
            PetFx.notice(player, "notice.too-many-pets");
            return;
        }
        if (!Quota.canBringOut(runtime.store().countOut(player.getUniqueId()), runtime.config().limits().maxOut())) {
            PetFx.notice(player, "notice.too-many-out");
            return;
        }
        HatchPrompt prompt = new HatchPrompt(type.id(), System.currentTimeMillis() + PROMPT_MILLIS);
        runtime.sessions().hatch(player.getUniqueId(), prompt);
        String species = type.speciesName();
        if (type.sexMode() == SexMode.CHOOSE) {
            Texts.prompt(player, "hatch.choose-sex", "species", species);
            return;
        }
        prompt.sex(runtime.random().nextBoolean() ? PetSex.MALE : PetSex.FEMALE);
        Texts.prompt(player, "hatch.name", "species", species, "kid", PetTexts.kid(prompt.sex()), "him", PetTexts.him(prompt.sex()));
    }

    boolean chat(Player player, String text, long now) {
        HatchPrompt prompt = runtime.sessions().hatch(player.getUniqueId());
        if (prompt == null) {
            return false;
        }
        if (now > prompt.expiresAt()) {
            runtime.sessions().clearHatch(player.getUniqueId());
            Texts.info(player, "hatch.expired");
            return true;
        }
        if (Names.cancels(text)) {
            runtime.sessions().clearHatch(player.getUniqueId());
            Texts.info(player, "hatch.cancelled");
            return true;
        }
        PetTypeDef type = runtime.config().type(prompt.typeId());
        if (type == null) {
            runtime.sessions().clearHatch(player.getUniqueId());
            return true;
        }
        if (prompt.sex() == null) {
            PetSex sex = Names.sex(text);
            if (sex == null) {
                Texts.prompt(player, "hatch.sex-again");
                return true;
            }
            prompt.sex(sex);
            Texts.prompt(player, "hatch.name-chosen-sex", "kid", PetTexts.kid(sex), "him", PetTexts.him(sex));
            return true;
        }
        if (prompt.name() == null) {
            String name = Names.sanitize(text);
            if (name.isBlank()) {
                Texts.prompt(player, "rename.empty");
                return true;
            }
            prompt.name(name);
            prompt.confirming(true);
            Texts.prompt(player, "hatch.confirm", Texts.pet(name, prompt.sex()));
            return true;
        }
        if (prompt.confirming()) {
            if (!Names.confirms(text)) {
                Texts.prompt(player, "rename.confirm-again");
                return true;
            }
            finishHatch(player, type, prompt.name(), prompt.sex());
        }
        return true;
    }

    private void finishHatch(Player player, PetTypeDef type, String name, PetSex sex) {
        runtime.sessions().clearHatch(player.getUniqueId());
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!type.matchesEgg(hand)) {
            Texts.error(player, "hatch.egg-gone");
            return;
        }
        // Permissions can be revoked or the config reloaded while the player answers in chat.
        if (!type.canHatch(player)) {
            Texts.error(player, "hatch.not-allowed-any-more");
            return;
        }
        if (!Quota.canAdopt(runtime.store().countPets(player.getUniqueId()), runtime.config().limits().maxPets())) {
            Texts.error(player, "hatch.too-many-pets");
            return;
        }
        if (!Quota.canBringOut(runtime.store().countOut(player.getUniqueId()), runtime.config().limits().maxOut())) {
            Texts.error(player, "hatch.too-many-out");
            return;
        }
        Pet pet = new Pet(UUID.randomUUID(), player.getUniqueId(), type.id(), name, sex);
        pet.ownership(player.getUniqueId(), runtime.characterId(player));
        net.tfminecraft.companionpets.training.DefaultTricks.apply(runtime.config(), pet);
        pet.bornAt(System.currentTimeMillis());
        FavoriteToy.Result favorite = FavoriteToy.reconcile(null, PetActions.toyNames(type), runtime.random());
        pet.favoriteToy(favorite.toy());
        // Use the egg before placing the pet: teleport listeners run during the spawn and may move the held stack.
        if (!net.tfminecraft.companionpets.item.HandItems.consume(player, hand)) return;
        Entity entity = runtime.bodies().spawn(pet, type, PetRuntime.beside(player), player);
        runtime.store().add(pet);
        Texts.success(player, "hatch.done", Texts.pet(pet));
        if (!type.defaultTricks().isEmpty()) Texts.info(player, "hatch.knows", "tricks", type.defaultTricks().stream().map(t -> net.tfminecraft.companionpets.training.TrickAvailability.name(runtime, t)).collect(java.util.stream.Collectors.joining(Texts.word("word.comma"))));
        if (entity == null) {
            pet.stored(true);
            Texts.info(player, "hatch.no-room", Texts.pet(pet));
        } else {
            pet.stored(false);
            runtime.remember(pet, entity);
        }
        runtime.store().requestSave();
    }

}
