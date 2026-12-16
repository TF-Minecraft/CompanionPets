package net.tfminecraft.companionpets.gui;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import net.tfminecraft.companionpets.item.ItemRef;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;

import net.tfminecraft.companionpets.config.PetTypeDef;
import net.tfminecraft.companionpets.pet.Illness;
import net.tfminecraft.companionpets.pet.Need;
import net.tfminecraft.companionpets.pet.NeedBand;
import net.tfminecraft.companionpets.pet.Pet;
import net.tfminecraft.companionpets.pet.Trick;
import net.tfminecraft.companionpets.runtime.PetRuntime;
import net.tfminecraft.companionpets.text.PetTexts;
import net.tfminecraft.companionpets.text.Texts;
import net.tfminecraft.companionpets.training.TrainingMath;
import net.tfminecraft.companionpets.training.TrainingSettings;

public final class PetMenus {
    public static final int TRICKS_PER_PAGE = 18;
    public static final int TRICKS_NEXT_SLOT = 26;
    public static final int NAME_SLOT = 13;
    public static final int BACK_SLOT = 36;
    public static final int TRICKS_BACK_SLOT = 18;
    public static final int BRING_OUT_SLOT = 38;
    public static final int STORE_SLOT = 42;
    public static final int TRICKS_SLOT = 40;
    public static final int RELEASE_SLOT = 44;

    public static int careSlot(int slot, boolean petHouseBack) {
        return petHouseBack || slot == BACK_SLOT ? slot : slot - 1;
    }

    public static int careSlot(int slot, boolean petHouseBack, boolean stored) {
        // Without Bring out, the three direct-profile actions occupy columns 3, 5 and 7.
        return !petHouseBack && !stored && slot != BACK_SLOT ? slot - 2 : careSlot(slot, petHouseBack);
    }
    private final PetRuntime runtime;

    public PetMenus(PetRuntime runtime) {
        this.runtime = runtime;
    }

    public void openCare(org.bukkit.entity.Player player, Pet pet) {
        openCare(player, pet, false);
    }

    public void openCare(org.bukkit.entity.Player player, Pet pet, boolean petHouseBack) {
        openCare(player, pet, petHouseBack, 0);
    }

    public void openCare(org.bukkit.entity.Player player, Pet pet, boolean petHouseBack, int petHousePage) {
        openCare(player, pet, petHouseBack, petHousePage, null);
    }
    public void openCare(org.bukkit.entity.Player player, Pet pet, boolean petHouseBack, int petHousePage, org.bukkit.Location house) {
        MenuHolder holder = new MenuHolder(MenuHolder.Kind.CARE, pet.id(), null);
        holder.capture(player);
        holder.house(house);
        holder.petHouseBack(petHouseBack);
        holder.petHousePage(petHousePage);
        Inventory inventory = Bukkit.createInventory(holder, 45, Texts.menuTitle("menu.care.title", "pet", pet.name()));
        holder.inventory(inventory);
        fillCare(player, inventory, pet);
        player.openInventory(inventory);
    }

    public void refreshCare(org.bukkit.entity.Player player, Pet pet) {
        if (!(player.getOpenInventory().getTopInventory().getHolder(false) instanceof MenuHolder holder)
                || holder.kind() != MenuHolder.Kind.CARE
                || !pet.id().equals(holder.petId())) {
            return;
        }
        fillCare(player, holder.getInventory(), pet);
    }

    private void fillCare(org.bukkit.entity.Player player, Inventory inventory, Pet pet) {
        fillProfile(inventory, pet, runtime.owns(pet, player),
                inventory.getHolder(false) instanceof MenuHolder holder && holder.petHouseBack());
    }

    public void fillInformation(Inventory inventory, Pet pet) {
        fillProfile(inventory, pet, false, true);
    }

    private void fillProfile(Inventory inventory, Pet pet, boolean management, boolean back) {
        if (inventory.getSize() < 45) {
            return;
        }
        frame(inventory);
        PetTypeDef type = runtime.config().type(pet.typeId());
        ItemStack egg = type == null ? new ItemStack(Material.BONE) : type.eggIcon();
        ItemStack food = type == null || type.foodIcon() == null ? new ItemStack(Material.COOKED_BEEF) : type.foodIcon().icon(Material.COOKED_BEEF);
        boolean sick = pet.illness() != Illness.NONE;

        Object[] about = Texts.pet(pet);

        inventory.setItem(4, icon(egg, Texts.lines("menu.care.species", "species", PetTypeDef.speciesName(type, pet.typeId()))));
        inventory.setItem(11, icon(Material.WHITE_DYE, Texts.lines("menu.care.sex", "sex", PetTexts.sexName(pet.sex()))));
        inventory.setItem(13, icon(Material.NAME_TAG, Texts.lines("menu.care.name", "pet", pet.name(), "condition", condition(pet)),
                management ? Texts.lines("menu.care.rename", about) : List.of()));
        inventory.setItem(15, icon(Material.CLOCK, Texts.lines("menu.care.age", "age", PetTexts.age(pet.bornAt(), System.currentTimeMillis()))));

        // Lore lines stay short; Minecraft widens the whole tooltip to its longest line.
        inventory.setItem(20, needIcon(food, pet, Need.HUNGER, Texts.lines("menu.care.feed",
                Texts.pet(pet, "foods", itemList(type == null ? List.of() : List.copyOf(type.foods().keySet()), "word.food")))));
        inventory.setItem(21, needIcon(new ItemStack(Material.SUNFLOWER), pet, Need.MOOD, Texts.lines("menu.care.cheer",
                Texts.pet(pet, "treats", itemList(type == null ? List.of() : type.treats(), "word.treats")))));
        inventory.setItem(22, needIcon(new ItemStack(Material.BLAZE_POWDER), pet, Need.ENERGY, Texts.lines("menu.care.rest", about)));
        List<ItemRef> brushes = type == null ? List.of() : type.brushes();
        ItemRef brush = brushes.isEmpty() ? null : brushes.getFirst();
        inventory.setItem(23, needIcon(brush == null ? new ItemStack(Material.BRUSH) : brush.icon(Material.BRUSH), pet, Need.CLEANLINESS,
                Texts.lines("menu.care.brush", Texts.pet(pet, "brushes", itemList(brushes, "word.brushes")))));
        List<ItemRef> medicines = type == null ? List.of() : type.medicines();
        ItemRef medicine = medicines.isEmpty() ? ItemRef.vanilla(Material.HONEY_BOTTLE) : medicines.getFirst();
        inventory.setItem(24, needIcon(sick ? medicine.icon(Material.HONEY_BOTTLE) : new ItemStack(Material.GOLDEN_APPLE), pet, Need.HEALTH,
                Texts.lines("menu.care.recovers"),
                sick ? Texts.lines("menu.care.illness", "illness", illness(pet)) : List.of(),
                sick ? Texts.lines("menu.care.medicine", "medicines", itemList(medicines, "word.medicine")) : Texts.lines("menu.care.restore")));

        if (back) MenuNavigation.back(inventory, Texts.lines(management ? "menu.back-to-house" : "staff.menu.back"));
        inventory.setItem(management ? careSlot(TRICKS_SLOT, back, pet.stored()) : TRICKS_SLOT, action(Material.BOOK, "menu.care.tricks", about));
        if (management) {
            boolean stored = pet.stored();
            if (stored) inventory.setItem(careSlot(BRING_OUT_SLOT, back, stored), action(Material.LEAD, "menu.care.bring-out", about));
            if (!stored) inventory.setItem(careSlot(STORE_SLOT, back, stored), action(Material.BARREL, "menu.care.store", about));
            else inventory.setItem(careSlot(STORE_SLOT, back, stored), icon(Material.GRAY_DYE, Texts.lines("menu.care.stored", about)));
            inventory.setItem(careSlot(RELEASE_SLOT, back, stored), action(Material.BARRIER, "menu.care.release", about));
        }
        inventory.setItem(30, icon(Material.LEAD, Texts.lines("menu.care.bond", "bar", StatLook.bar(pet.bond(), "bond"),
                "state", StatLook.bondState(pet.bond()))));
        inventory.setItem(31, icon(Material.AMETHYST_SHARD, Texts.lines("menu.care.personality"),
                Texts.lines("personality." + PetTexts.id(pet.personality()))));
        inventory.setItem(32, toyIcon(pet));
    }

    private static Component condition(Pet pet) {
        if (pet.illness() != Illness.NONE) {
            return Texts.part("menu.care.ill", "illness", illness(pet));
        }
        Need worst = null;
        for (Need need : Need.values()) {
            if (worst == null || pet.need(need) < pet.need(worst)) {
                worst = need;
            }
        }
        double value = pet.need(worst);
        if (NeedBand.of(value) == NeedBand.STABLE) {
            return StatLook.coloured(value, Texts.word("menu.care.healthy"));
        }
        return StatLook.coloured(value, Texts.word("menu.care.needs-care", "state", StatLook.state(worst, value).toLowerCase(java.util.Locale.ROOT)));
    }

    private static String illness(Pet pet) {
        return Texts.word("menu.care." + PetTexts.id(pet.illness()), "pet", pet.name());
    }

    /** An item's name without its own main colour, so it takes the colour of the line it is in. */
    private static Component item(ItemRef ref) {
        return ref.displayName().color(null).decoration(TextDecoration.ITALIC, false);
    }

    private static Component itemList(List<ItemRef> items, String fallback) {
        if (items.isEmpty()) return Texts.part(fallback);
        Component joined = Component.empty();
        int index = 0;
        for (ItemRef food : items) {
            if (index > 0) {
                joined = joined.append(Component.text(Texts.word(index == items.size() - 1 ? "word.or" : "word.comma")));
            }
            joined = joined.append(item(food));
            index++;
        }
        return joined;
    }

    private static ItemStack toyIcon(Pet pet) {
        ItemRef toy = null;
        try { if (pet.favoriteToy() != null) toy = ItemRef.parse(pet.favoriteToy()); }
        catch (IllegalArgumentException ignored) { /* Old/removed favourites are reconciled on the next tick. */ }
        if (toy == null) {
            return icon(Material.BARRIER, Texts.lines("menu.care.no-toy"));
        }
        return icon(toy.icon(Material.BONE), Texts.lines("menu.care.toy", "toy", item(toy)));
    }

    public void openKennel(org.bukkit.entity.Player player) {
        openKennel(player, 0);
    }

    public void openKennel(org.bukkit.entity.Player player, int requestedPage) {
        openKennel(player, requestedPage, null);
    }
    public void openKennel(org.bukkit.entity.Player player, int requestedPage, org.bukkit.Location house) {
        MenuHolder holder = new MenuHolder(MenuHolder.Kind.KENNEL, null, null);
        holder.capture(player);
        holder.house(house);
        Inventory inventory = Bukkit.createInventory(holder, 54, Texts.menuTitle("menu.house.title"));
        holder.inventory(inventory);
        frame(inventory);
        int slot = 0;
        List<Pet> pets = runtime.owned(player).stream()
                .sorted(java.util.Comparator.comparing((Pet p) -> p.name(), String.CASE_INSENSITIVE_ORDER).thenComparing(Pet::id)).toList();
        int page = Math.max(0, Math.min(requestedPage, Math.max(0, (pets.size() - 1) / 45)));
        holder.page(page);
        holder.pages(MenuNavigation.pages(inventory, page, pets.size(), null));
        for (Pet pet : pets.subList(page * 45, Math.min(pets.size(), (page + 1) * 45))) {
            PetTypeDef type = runtime.config().type(pet.typeId());
            ItemStack icon = type == null ? new ItemStack(Material.BONE) : type.eggIcon();
            boolean stored = pet.stored();
            ItemStack item = icon(icon, Texts.lines("menu.house.pet", "pet", pet.name(), "sex", PetTexts.sexName(pet.sex()),
                            "species", PetTypeDef.speciesName(type, pet.typeId())),
                    Texts.lines(stored ? "menu.house.resting" : "menu.house.outside"),
                    Texts.lines("menu.house.open", "bar", StatLook.bar(pet.need(Need.ENERGY))));
            ItemMeta meta = item.getItemMeta();
            meta.getPersistentDataContainer().set(runtime.petKey(), PersistentDataType.STRING, pet.id().toString());
            item.setItemMeta(meta);
            inventory.setItem(slot++, item);
        }
        player.openInventory(inventory);
    }

    public void openLearned(org.bukkit.entity.Player player, Pet pet) {
        openLearned(player, pet, 0);
    }

    public void openLearned(org.bukkit.entity.Player player, Pet pet, int page) {
        MenuHolder holder = new MenuHolder(MenuHolder.Kind.LEARNED, pet.id(), null);
        holder.capture(player);
        inheritPetHouseNavigation(player, holder);
        Inventory inventory = Bukkit.createInventory(holder, 27, Texts.menuTitle("menu.tricks.title", "pet", pet.name()));
        holder.inventory(inventory);
        frame(inventory);
        TrainingSettings training = runtime.config().training();
        Trick[] tricks = pageTricks(holder, pet, page);
        for (int index = 0; index < tricks.length; index++) {
            if (allowsTrick(pet, tricks[index]))
                inventory.setItem(index, learnedIcon(pet, tricks[index], training));
        }
        player.openInventory(inventory);
    }

    public int fillLearnedInformation(Inventory inventory, Pet pet, int requestedPage) {
        MenuHolder display = new MenuHolder(MenuHolder.Kind.LEARNED, pet.id(), null);
        display.inventory(inventory);
        frame(inventory);
        Trick[] tricks = pageTricks(display, pet, requestedPage);
        for (int index = 0; index < tricks.length; index++)
            inventory.setItem(index, learnedIcon(pet, tricks[index], runtime.config().training()));
        return display.page();
    }
    private ItemStack learnedIcon(Pet pet, Trick trick, TrainingSettings training) {
        boolean learned = pet.progress(trick) >= training.learnedAt();
        String words = words(pet, trick);
        ItemStack item = icon(trickMaterial(trick), trickLines(trick, learned),
                words.isEmpty() ? Texts.lines("menu.tricks.not-taught") : Texts.lines("menu.tricks.say", "words", words),
                learned ? Texts.lines("menu.tricks.learned")
                        : List.of(StatLook.bar(TrainingMath.percentLearned(pet.progress(trick), training), "training")));
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(learned);
        meta.addItemFlags(ItemFlag.HIDE_DYE);
        item.setItemMeta(meta);
        return item;
    }

    public void openTricks(org.bukkit.entity.Player player, Pet pet, String word) {
        openTricks(player, pet, word, 0);
    }

    public void openTricks(org.bukkit.entity.Player player, Pet pet, String word, int page) {
        MenuHolder holder = new MenuHolder(MenuHolder.Kind.TRICK, pet.id(), word);
        holder.capture(player);
        inheritPetHouseNavigation(player, holder);
        Inventory inventory = Bukkit.createInventory(holder, 27, Texts.menuTitle("menu.tricks.choose"));
        holder.inventory(inventory);
        frame(inventory);
        TrainingSettings training = runtime.config().training();
        Trick[] tricks = pageTricks(holder, pet, page);
        for (int index = 0; index < tricks.length; index++) {
            if (allowsTrick(pet, tricks[index]))
                inventory.setItem(index, trickIcon(pet, tricks[index], word, training));
        }
        player.openInventory(inventory);
    }

    private void inheritPetHouseNavigation(org.bukkit.entity.Player player, MenuHolder holder) {
        Inventory previousInventory = player.getOpenInventory().getTopInventory();
        if (previousInventory != null && previousInventory.getHolder(false) instanceof MenuHolder previous
                && holder.petId().equals(previous.petId())) {
            holder.petHouseBack(previous.petHouseBack());
            holder.petHousePage(previous.petHousePage());
            holder.house(previous.house());
        }
    }

    private boolean allowsTrick(Pet pet, Trick trick) {
        return net.tfminecraft.companionpets.training.TrickAvailability.allows(runtime, pet, trick);
    }

    private Trick[] pageTricks(MenuHolder holder, Pet pet, int requested) {
        List<Trick> available = net.tfminecraft.companionpets.training.TrickAvailability.ordered(runtime, pet,
                runtime.config().tricks().stream().filter(t -> allowsTrick(pet, t)).toList());
        int pages = Math.max(1, (available.size() + TRICKS_PER_PAGE - 1) / TRICKS_PER_PAGE);
        int page = Math.max(0, Math.min(requested, pages - 1));
        holder.page(page);
        holder.pages(MenuNavigation.pages(holder.getInventory(), page, available.size(),
                Texts.lines("menu.back-to-pet", "pet", pet.name())));
        List<Trick> subset = available.subList(page * TRICKS_PER_PAGE, Math.min(available.size(), (page + 1) * TRICKS_PER_PAGE));
        for (int i = 0; i < subset.size(); i++) holder.trick(i, subset.get(i));
        if (subset.isEmpty()) holder.getInventory().setItem(0, icon(Material.PAPER, Texts.lines("menu.tricks.none")));
        return subset.toArray(Trick[]::new);
    }

    private ItemStack trickIcon(Pet pet, Trick trick, String word, TrainingSettings training) {
        boolean learned = pet.progress(trick) >= training.learnedAt();
        ItemStack item = icon(trickMaterial(trick), trickLines(trick, learned), knownAs(pet, trick, training),
                Texts.lines("menu.tricks.link", "word", word));
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(learned);
        meta.addItemFlags(ItemFlag.HIDE_DYE);
        item.setItemMeta(meta);
        return item;
    }

    private static Material trickMaterial(Trick trick) {
        return switch (trick.kind()) {
            default -> Material.NETHER_STAR;
            case SIT -> Material.OAK_STAIRS;
            case FOLLOW -> Material.COMPASS;
            case COME -> Material.LEAD;
            case STAY -> Material.ARMOR_STAND;
            case SPEAK -> Material.OAK_SIGN;
            case JUMP -> Material.LEATHER_BOOTS;
            case LAY -> Material.RED_BED;
            case PAW -> Material.RABBIT_FOOT;
        };
    }

    private List<Component> trickLines(Trick trick, boolean learned) {
        return Texts.lines(learned ? "menu.tricks.name-learned" : "menu.tricks.name",
                "trick", net.tfminecraft.companionpets.training.TrickAvailability.name(runtime, trick), "does", PetTexts.trickDescription(trick));
    }

    /** The words a pet knows for a trick, or nothing. */
    private static String words(Pet pet, Trick trick) {
        List<String> words = new ArrayList<>();
        for (java.util.Map.Entry<String, Trick> entry : pet.words().entrySet()) {
            if (entry.getValue().equals(trick)) {
                words.add(PetTexts.quoted(entry.getKey()));
            }
        }
        return String.join(Texts.word("word.comma"), words);
    }

    private static List<Component> knownAs(Pet pet, Trick trick, TrainingSettings training) {
        String words = words(pet, trick);
        if (words.isEmpty()) {
            return Texts.lines("menu.tricks.not-taught");
        }
        double progress = pet.progress(trick);
        if (progress >= training.learnedAt()) {
            return Texts.lines("menu.tricks.taught-learned", "words", words);
        }
        return Texts.lines("menu.tricks.taught", "words", words,
                "progress", StatLook.bar(TrainingMath.percentLearned(progress, training), "training"));
    }

    private static void frame(Inventory inventory) { MenuBackground.fill(inventory); }

    @SafeVarargs
    private static ItemStack needIcon(ItemStack material, Pet pet, Need need, List<Component>... more) {
        double value = pet.need(need);
        List<Component> lines = Texts.lines("menu.care.need", "need", PetTexts.needName(need), "bar", StatLook.bar(value),
                "state", StatLook.coloured(value, StatLook.state(need, value)));
        for (List<Component> part : more) lines.addAll(part);
        return icon(material, lines);
    }

    private static ItemStack action(Material material, String key, Object... values) {
        ItemStack item = icon(material, Texts.lines(key, values));
        ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    @SafeVarargs
    private static ItemStack icon(Material material, List<Component>... parts) {
        return icon(new ItemStack(material), parts);
    }

    /** @param parts the item's name, then its lore */
    @SafeVarargs
    private static ItemStack icon(ItemStack original, List<Component>... parts) {
        List<Component> lines = new ArrayList<>();
        for (List<Component> part : parts) lines.addAll(part);
        ItemStack item = Texts.icon(original.clone(), lines);
        ItemMeta meta = item.getItemMeta();
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        item.setItemMeta(meta);
        return item;
    }
}
