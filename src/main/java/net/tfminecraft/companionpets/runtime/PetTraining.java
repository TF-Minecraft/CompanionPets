package net.tfminecraft.companionpets.runtime;

import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import net.tfminecraft.companionpets.item.ItemRef;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.inventory.ItemStack;

import net.kyori.adventure.text.Component;

import net.tfminecraft.companionpets.chat.SpokenOrder;
import net.tfminecraft.companionpets.config.PetTypeDef;
import net.tfminecraft.companionpets.fx.PetFx;
import net.tfminecraft.companionpets.fx.PetHolograms;
import net.tfminecraft.companionpets.gui.PetMenus;
import net.tfminecraft.companionpets.gui.StatLook;
import net.tfminecraft.companionpets.pet.Activity;
import net.tfminecraft.companionpets.pet.Illness;
import net.tfminecraft.companionpets.pet.Need;
import net.tfminecraft.companionpets.pet.Pet;
import net.tfminecraft.companionpets.pet.Trick;
import net.tfminecraft.companionpets.session.PlayerHints;
import net.tfminecraft.companionpets.session.TrainingSession;
import net.tfminecraft.companionpets.text.PetTexts;
import net.tfminecraft.companionpets.text.Texts;
import net.tfminecraft.companionpets.training.TrainingMath;
import net.tfminecraft.companionpets.training.TrainingSettings;
import net.tfminecraft.tlibs.feedback.MessageType;

final class PetTraining {
    private static boolean sick(Pet pet) { return pet.illness() == Illness.SICK || pet.illness() == Illness.WEAKENED; }
    private static final long ATTEMPT_HOLOGRAM_TICKS = 60L;
    private static final long REWARD_HOLOGRAM_TICKS = 60L;
    private static final long LEARNED_HOLOGRAM_TICKS = 100L;
    interface TrickExecutor { void perform(Player player, Pet pet, Entity entity, Trick trick, boolean partial); }
    private final PetRuntime runtime;
    private final PetMenus menus;
    private final PetHolograms holograms;
    private final PlayerHints hints;
    private final TrickExecutor executor;
    private final java.util.Map<UUID, Long> headTiltUntil = new java.util.HashMap<>();
    PetTraining(PetRuntime runtime, PetMenus menus, PetHolograms holograms, PlayerHints hints, TrickExecutor executor) {
        this.runtime = runtime; this.menus = menus; this.holograms = holograms; this.hints = hints; this.executor = executor;
    }
    private void comfort(Pet pet, long now) { pet.nextCryAtMillis(now + Math.round(runtime.config().cryIntervalSeconds() * 1000)); }
    public void bindTrick(Player player, Pet pet, String word, Trick trick) {
        if (!runtime.owns(pet, player)) return;
        if (!allowsTrick(pet, trick)) {
            // Chat, because the trick menu is still open and covers the action bar.
            PetFx.notice(player, MessageType.ERROR, "training.trick-unavailable", Texts.pet(pet));
            return;
        }
        pet.bindWord(word, trick);
        TrainingSession session = runtime.sessions().training(player.getUniqueId());
        if (session != null) {
            session.pendingWord(null);
        }
        player.closeInventory();
        String name = net.tfminecraft.companionpets.training.TrickAvailability.name(runtime, trick);
        hologram(pet, Texts.part("label.linked", "word", word, "trick", name), ATTEMPT_HOLOGRAM_TICKS);
        PetFx.notice(player, "notice.practice", "word", word, "trick", name);
        PetFx.cue(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f);
        if (pet.progress(trick) >= runtime.config().training().learnedAt()) {
            Texts.info(player, "training.linked-known", Texts.pet(pet, "word", word, "trick", name.toLowerCase(Locale.ROOT)));
            return;
        }
        Texts.info(player, "training.linked", Texts.pet(pet, "word", word, "trick", name));
        if (hints.firstTime(player, "practice")) {
            Texts.tip(player, "training.tip.practice", Texts.pet(pet, "word", word, "treat", treatName(pet)));
        }
    }

    void handleTrainingChat(Player player, String text, long now, Pet pet, Entity looked) {
        if (pet == null || !runtime.owns(pet, player) || pet.stored()) {
            return;
        }
        String line = SpokenOrder.key(text);
        if (line.isEmpty()) {
            return;
        }
        Trick requested = pet.trickFor(line);
        if (requested != null && !checkTrick(player, pet, requested)) return;
        TrainingSession session = runtime.sessions().training(player.getUniqueId());
        TrainingSettings training = runtime.config().training();
        if (session != null && session.petId().equals(pet.id())) {
            if (session.pendingWord() != null) {
                return;
            }
            if (session.bored()) {
                PetFx.notice(player, "notice.bored", Texts.pet(pet));
                return;
            }
            Trick known = pet.trickFor(line);
            if (known == null) {
                session.pendingWord(line);
                menus.openTricks(player, pet, line);
                if (looked != null) {
                    trainingHeadTilt(player, pet, looked, now);
                    PetFx.particle(looked, Particle.END_ROD, 4);
                }
                // Chat, because the menu that just opened covers the action bar.
                PetFx.notice(player, "training.new-word", Texts.pet(pet, "word", line));
                return;
            }
            if (pet.progress(known) >= training.learnedAt()) {
                executor.perform(player, pet, looked, known, false);
                PetFx.notice(player, "notice.already-knows", Texts.pet(pet, "trick", PetTexts.trickName(known)));
                return;
            }
            if (pet.activity() == Activity.SLEEPING && known != Trick.LAY && known != Trick.FOLLOW && known != Trick.COME) {
                executor.perform(player, pet, looked, known, false);
                return;
            }
            if (!spendTrainingEffort(player, pet)) {
                return;
            }
            int attempts = session.addAttempt();
            session.lastWord(line);
            TrainingMath.Attempt result = TrainingMath.attempt(pet.progress(known), runtime.random(), training);
            executor.perform(player, pet, looked, known, result != TrainingMath.Attempt.SUCCESS);
            session.reward(
                    now + Math.round(training.rewardWindowSeconds() * 1000.0),
                    result == TrainingMath.Attempt.SUCCESS,
                    known);
            boolean last = attempts >= training.attemptsBeforeBored();
            if (last) {
                session.bored(true);
                runtime.sessions().rest(pet.id(), now + Math.round(training.restSeconds() * 1000.0));
            }
            String encourage = last ? "notice.encourage-last" : "notice.encourage";
            switch (result) {
                case SUCCESS -> {
                    if (known.kind() != Trick.Kind.CUSTOM) hologram(pet, Texts.part("label.success"), ATTEMPT_HOLOGRAM_TICKS);
                    PetFx.notice(player, last ? "notice.reward-now-last" : "notice.reward-now",
                            Texts.pet(pet, "treat", treatName(pet)));
                    PetFx.cue(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.4f);
                }
                case PARTIAL -> {
                    if (known.kind() != Trick.Kind.CUSTOM) hologram(pet, Texts.part("label.almost"), ATTEMPT_HOLOGRAM_TICKS);
                    PetFx.notice(player, encourage, Texts.pet(pet, "word", line));
                }
                case FAIL -> {
                    trainingHeadTilt(player, pet, looked, now);
                    if (known.kind() != Trick.Kind.CUSTOM) hologram(pet, Texts.part("label.not-yet"), ATTEMPT_HOLOGRAM_TICKS);
                    PetFx.notice(player, encourage, Texts.pet(pet, "word", line));
                }
            }
            return;
        }
        Trick known = pet.trickFor(line);
        if (known == null) {
            return;
        }
        if (pet.progress(known) >= training.learnedAt()) {
            executor.perform(player, pet, looked, known, false);
            return;
        }
        if (runtime.sessions().resting(pet.id(), now)) {
            PetFx.notice(player, restNotice(pet, now), Texts.pet(pet));
            return;
        }
        PetFx.notice(player, "notice.not-training", Texts.pet(pet, "treat", treatName(pet)));
    }

    public void endTraining(Player player, Pet pet, String reason) {
        runtime.sessions().clearTraining(player.getUniqueId());
        if (pet != null) runtime.visual().trainingAttention(runtime.entity(pet), runtime.config().type(pet.typeId()), false);
        if (!player.isOnline()) {
            return;
        }
        String name = pet == null ? Texts.word("training.your-pet") : pet.name();
        Texts.info(player, "training.over", "pet", name, "reason", reason);
        PetFx.cue(player, Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f);
    }

    public void missedReward(Player player, Pet pet, TrainingSession session) {
        boolean success = Boolean.TRUE.equals(session.rewardSuccess());
        session.clearReward();
        if (success && pet != null && player.isOnline()) {
            PetFx.notice(player, "notice.missed-reward", Texts.pet(pet, "word", session.lastWord()));
        }
    }

    private String restNotice(Pet pet, long now) {
        double total = runtime.config().training().restSeconds() * 1000.0;
        double left = runtime.sessions().restUntil(pet.id()) - now;
        if (total <= 0.0 || left <= total * 0.15) {
            return "notice.rest-soon";
        }
        if (left <= total * 0.5) {
            return "notice.rest-half";
        }
        return "notice.rest-long";
    }

    public String treatName(Pet pet) {
        PetTypeDef type = runtime.config().type(pet.typeId());
        return type == null || type.treats().isEmpty() ? Texts.word("word.a-treat") : String.join(Texts.word("word.or"), type.treats().stream().map(ItemRef::name).toList());
    }

    void beginTraining(Player player, Pet pet, Entity entity) {
        if (!runtime.owns(pet, player) || pet.stored()) return;
        PetTypeDef trainingType = runtime.config().type(pet.typeId());
        if (trainingType == null || trainingType.tricks().stream().noneMatch(t -> allowsTrick(pet, t))) {
            PetFx.notice(player, "notice.no-tricks", Texts.pet(pet));
            return;
        }
        TrainingSession existing = runtime.sessions().training(player.getUniqueId());
        if (existing != null && existing.petId().equals(pet.id())) {
            if (entity instanceof Mob mob) TrainingNavigationGoal.begin(runtime, pet, mob, player);
            runtime.visual().trainingAttention(entity, trainingType, entity instanceof Mob mob && runtime.trainingFocused(pet, mob));
            PetFx.notice(player, "notice.training", Texts.pet(pet));
            return;
        }
        long now = System.currentTimeMillis();
        if (runtime.sessions().resting(pet.id(), now)) {
            hologram(pet, Texts.part("label.resting"), ATTEMPT_HOLOGRAM_TICKS);
            PetFx.notice(player, restNotice(pet, now), Texts.pet(pet));
            return;
        }
        if (existing != null) {
            endTraining(player, runtime.store().get(existing.petId()), Texts.word("training.end.other-pet"));
        }
        runtime.visual().cancelAction(entity);
        runtime.sessions().training(player.getUniqueId(), new TrainingSession(pet.id()));
        PetFx.look(entity, player);
        if (entity instanceof Mob mob) {
            TrainingNavigationGoal.begin(runtime, pet, mob, player);
        }
        runtime.visual().trainingAttention(entity, trainingType, entity instanceof Mob mob && runtime.trainingFocused(pet, mob));
        PetFx.notice(player, "notice.training", Texts.pet(pet));
        Texts.info(player, "training.started", Texts.pet(pet, "practicing", practiceList(pet)));
        PetFx.cue(player, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.2f);
        if (hints.firstTime(player, "training")) {
            Texts.tip(player, "training.tip.start", Texts.pet(pet, "treat", treatName(pet)));
        }
    }

    private Component practiceList(Pet pet) {
        TrainingSettings training = runtime.config().training();
        java.util.List<String> words = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Trick> entry : pet.words().entrySet()) {
            if (!allowsTrick(pet, entry.getValue())) continue;
            double progress = pet.progress(entry.getValue());
            if (progress < training.learnedAt()) {
                words.add(PetTexts.quoted(entry.getKey()));
            }
        }
        return words.isEmpty() ? Component.empty()
                : Texts.part("training.practicing", "words", String.join(Texts.word("word.comma"), words));
    }

    private boolean spendTrainingEffort(Player player, Pet pet) {
        if (TrainingMath.attentionBlocked(pet.need(Need.HUNGER), pet.need(Need.ENERGY), sick(pet))) {
            hologram(pet, Texts.part(pet.need(Need.ENERGY) < 25.0 ? "label.too-tired" : "label.distracted", Texts.pet(pet)),
                    ATTEMPT_HOLOGRAM_TICKS);
            endTraining(player, pet, Texts.word("training.end." + focusReason(pet), Texts.pet(pet)));
            return false;
        }
        TrainingSettings training = runtime.config().training();
        pet.need(Need.ENERGY, pet.need(Need.ENERGY) - training.attemptEnergyCost());
        pet.need(Need.HUNGER, pet.need(Need.HUNGER) - training.attemptHungerCost());
        pet.need(Need.MOOD, pet.need(Need.MOOD) - training.attemptMoodCost());
        return true;
    }

    void reward(Player player, Pet pet, TrainingSession session, ItemStack hand) {
        if (!runtime.owns(pet, player) || !session.petId().equals(pet.id())) return;
        Trick trick = session.rewardTrick();
        if (!checkTrick(player, pet, trick)) {
            session.clearReward();
            return;
        }
        if (trick == null || !net.tfminecraft.companionpets.item.HandItems.consume(player, hand)) {
            return;
        }
        boolean success = Boolean.TRUE.equals(session.rewardSuccess());
        TrainingSettings training = runtime.config().training();
        double before = pet.progress(trick);
        double after = TrainingMath.afterReward(before, success, pet.need(Need.MOOD), pet.bond(), training);
        pet.progress(trick, after);
        pet.need(Need.HUNGER, pet.need(Need.HUNGER) + runtime.config().training().treatHungerGain());
        session.clearReward();
        Entity entity = runtime.entity(pet);
        if (entity != null) {
            runtime.voice().eat(entity);
            runtime.visual().play(entity, runtime.config().type(pet.typeId()), "EAT");
            if (success) {
                PetFx.hearts(entity, 3);
            }
        }
        comfort(pet, System.currentTimeMillis());
        showProgress(player, pet, trick, session.lastWord(), before, after, success, training);
        if (session.bored()) {
            endForRest(player, pet);
        }
    }

    public void endForRest(Player player, Pet pet) {
        endTraining(player, pet, Texts.word("training.end.break", Texts.pet(pet)));
        if (player.isOnline() && hints.firstTime(player, "rest")) {
            Texts.tip(player, "training.tip.break");
        }
    }

    private void showProgress(Player player, Pet pet, Trick trick, String word, double before, double after, boolean success,
            TrainingSettings training) {
        String name = net.tfminecraft.companionpets.training.TrickAvailability.name(runtime, trick);
        String say = word == null ? name.toLowerCase(Locale.ROOT) : word;
        if (before < training.learnedAt() && after >= training.learnedAt()) {
            hologram(pet, Texts.part("label.learned", "trick", name), LEARNED_HOLOGRAM_TICKS);
            Entity entity = runtime.entity(pet);
            if (entity != null) {
                PetFx.particle(entity, Particle.TOTEM_OF_UNDYING, 20);
            }
            Texts.success(player, "training.learned", Texts.pet(pet, "trick", name, "word", say));
            PetFx.cue(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
            return;
        }
        Component progress = StatLook.bar(TrainingMath.percentLearned(after, training), "training");
        if (before < training.sometimesAt() && after >= training.sometimesAt()) {
            hologram(pet, Texts.part("label.catching-on", "trick", name, "progress", progress), REWARD_HOLOGRAM_TICKS);
            Texts.success(player, "training.catching-on", Texts.pet(pet, "trick", name));
            PetFx.cue(player, Sound.ENTITY_PLAYER_LEVELUP, 1.4f);
            return;
        }
        hologram(pet, Texts.part(success ? "label.good-job" : "label.closer", "trick", name, "progress", progress),
                REWARD_HOLOGRAM_TICKS);
        PetFx.notice(player, "notice.trained", "trick", name, "progress", progress, "word", say);
    }

    /** Why a pet cannot focus, as the last part of a message key. */
    String focusReason(Pet pet) {
        return sick(pet) ? "unwell" : pet.need(Need.ENERGY) < 25.0 ? "tired" : "hungry";
    }

    void hologram(Pet pet, Component text, long ticks) {
        holograms.show(runtime.entity(pet), text, ticks);
    }

    private void trainingHeadTilt(Player player, Pet pet, Entity entity, long now) {
        if (entity == null || pet.activity() == Activity.SLEEPING) return;
        headTiltUntil.entrySet().removeIf(entry -> entry.getValue() <= now);
        UUID id = entity.getUniqueId();
        if (headTiltUntil.containsKey(id)) return;
        headTiltUntil.put(id, now + 3_000L);
        PetFx.look(entity, player);
        runtime.visual().play(entity, runtime.config().type(pet.typeId()), "HEAD_TILT");
        if (entity instanceof Wolf wolf) {
            wolf.setInterested(true);
            Bukkit.getScheduler().runTaskLater(runtime.plugin(), () -> {
                if (wolf.isValid()) wolf.setInterested(false);
            }, 24L);
        }
    }

    boolean allowsTrick(Pet pet, Trick trick) {
        return net.tfminecraft.companionpets.training.TrickAvailability.allows(runtime, pet, trick);
    }

    boolean checkTrick(Player player, Pet pet, Trick trick) {
        if (allowsTrick(pet, trick)) return true;
        PetFx.notice(player, "notice.trick-unavailable", Texts.pet(pet));
        return false;
    }


}
