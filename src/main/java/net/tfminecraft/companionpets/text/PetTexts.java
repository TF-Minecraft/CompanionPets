package net.tfminecraft.companionpets.text;

import java.util.Locale;
import java.util.Map;

import net.tfminecraft.companionpets.item.ItemRef;
import net.tfminecraft.companionpets.pet.Need;
import net.tfminecraft.companionpets.pet.PetSex;
import net.tfminecraft.companionpets.pet.Trick;

/** Words and message keys that depend on the pet. */
public final class PetTexts {
    private PetTexts() {
    }

    /** How message keys spell a need, illness, trick or personality. */
    public static String id(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static String sexWord(PetSex sex, String word) {
        return Texts.word((sex == PetSex.FEMALE ? "word.female." : "word.male.") + word);
    }

    public static String he(PetSex sex) {
        return sexWord(sex, "he");
    }

    public static String He(PetSex sex) {
        String he = he(sex);
        return he.isEmpty() ? he : he.substring(0, 1).toUpperCase(Locale.ROOT) + he.substring(1);
    }

    public static String him(PetSex sex) {
        return sexWord(sex, "him");
    }

    public static String his(PetSex sex) {
        return sexWord(sex, "his");
    }

    public static String kid(PetSex sex) {
        return sexWord(sex, "kid");
    }

    public static String sexName(PetSex sex) {
        return sexWord(sex, "name");
    }

    public static String quoted(String word) {
        return Texts.word("word.quoted", "word", word);
    }

    /** Readable names for TFMC pet type IDs whose IDs run words together; configs may override them with display-name. */
    private static final Map<String, String> BUILT_IN_NAMES = Map.ofEntries(
            Map.entry("golden", "Golden Retriever"),
            Map.entry("catblack", "Black Cat"),
            Map.entry("catfunny", "Funny Cat"),
            Map.entry("catorange", "Orange Cat"),
            Map.entry("catgray", "Gray Cat"),
            Map.entry("cattabby", "Tabby Cat"),
            Map.entry("mainecoon", "Maine Coon"),
            Map.entry("bernesse", "Bernese Mountain Dog"),
            Map.entry("bordercollie", "Border Collie"),
            Map.entry("bordercolliegray", "Gray Border Collie"),
            Map.entry("lagottoromagnolo", "Lagotto Romagnolo"),
            Map.entry("yorkshire", "Yorkshire Terrier"),
            Map.entry("sphynx", "Sphynx Cat"));

    /** Player-facing species name: the configured display name, else a built-in or Title Case name from the type ID. */
    public static String speciesName(String displayName, String typeId) {
        return displayName == null || displayName.isBlank() ? speciesName(typeId) : displayName.trim();
    }

    public static String speciesName(String typeId) {
        if (typeId == null || typeId.isBlank()) {
            return "Pet";
        }
        String builtIn = BUILT_IN_NAMES.get(typeId.trim().toLowerCase(Locale.ROOT));
        if (builtIn != null) return builtIn;
        StringBuilder name = new StringBuilder();
        for (String word : typeId.replace('_', ' ').replace('-', ' ').trim().split(" +")) {
            if (word.isEmpty()) continue;
            if (!name.isEmpty()) name.append(' ');
            name.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return name.isEmpty() ? "Pet" : name.toString();
    }

    public static String itemName(String material) {
        if (material == null || material.isBlank()) {
            return "nothing";
        }
        return material.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** The name of a saved toy, which is stored as its item ID. */
    public static String toyName(String toy) {
        try {
            return ItemRef.parse(toy).name();
        } catch (IllegalArgumentException removed) {
            return itemName(toy);
        }
    }

    public static String needName(Need need) {
        return Texts.word("need." + id(need) + ".name");
    }

    /** The message for petting a happy pet. Only wolves, cats and foxes react in their own way. */
    public static String petted(String typeId, boolean devoted) {
        return switch (typeId == null ? "" : typeId.toLowerCase(Locale.ROOT)) {
            case "wolf" -> devoted ? "notice.petted.wolf-devoted" : "notice.petted.wolf";
            case "cat" -> devoted ? "notice.petted.cat-devoted" : "notice.petted.cat";
            case "fox" -> devoted ? "notice.petted.fox-devoted" : "notice.petted.fox";
            default -> "notice.petted.other";
        };
    }

    public static String age(long bornAtMillis, long now) {
        if (bornAtMillis <= 0L || now < bornAtMillis) {
            return Texts.word("age.unknown");
        }
        long minutes = (now - bornAtMillis) / 60_000L;
        if (minutes < 1L) {
            return Texts.word("age.newborn");
        }
        if (minutes < 60L) {
            return count(minutes, "minute");
        }
        long hours = minutes / 60L;
        if (hours < 24L) {
            long rest = minutes % 60L;
            return rest == 0L ? count(hours, "hour") : both(count(hours, "hour"), count(rest, "minute"));
        }
        long days = hours / 24L;
        long restHours = hours % 24L;
        return restHours == 0L ? count(days, "day") : both(count(days, "day"), count(restHours, "hour"));
    }

    private static String count(long amount, String unit) {
        return Texts.word("age." + unit + (amount == 1L ? "" : "s"), "count", amount);
    }

    private static String both(String longer, String shorter) {
        return Texts.word("age.and", "long", longer, "short", shorter);
    }

    public static String trickName(Trick trick) {
        return trick.kind() == Trick.Kind.CUSTOM ? trick.name().toLowerCase(Locale.ROOT).replace('_', ' ')
                : Texts.word("trick." + id(trick.kind()) + ".name");
    }

    public static String trickDescription(Trick trick) {
        return Texts.word("trick." + id(trick.kind()) + ".does");
    }
}
