package net.tfminecraft.companionpets.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import net.kyori.adventure.text.Component;
import net.tfminecraft.companionpets.pet.Pet;
import net.tfminecraft.companionpets.pet.PetSex;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;

/**
 * The plugin's wording, from {@code messages.yml}. Until {@link #load} it is the copy in the jar.
 *
 * <p>Placeholders are passed as name and value in turn. A {@link Component} value keeps its colours, anything else,
 * such as a pet's name, is inserted as plain text.
 */
public final class Texts {
    private static volatile PluginMessages messages = PluginMessages.bundled(Texts.class);

    private Texts() {
    }

    public static void load(Plugin plugin) {
        messages = PluginMessages.load(plugin);
    }

    /** Reads the file again, keeping the old texts if it is broken. */
    public static void reload() {
        messages.reload();
    }

    /** Whether the server's file is broken or holds texts that cannot be used; the log lists them. */
    public static boolean hasProblems() {
        return !messages.problems().isEmpty();
    }

    public static Message get(String key, MessageType type, Object... values) {
        return messages.get(key, type, args(values));
    }

    public static void info(CommandSender to, String key, Object... values) {
        get(key, MessageType.INFO, values).send(to);
    }

    public static void success(CommandSender to, String key, Object... values) {
        get(key, MessageType.SUCCESS, values).send(to);
    }

    /** Refused or failed, with something to read: chat. */
    public static void error(CommandSender to, String key, Object... values) {
        get(key, MessageType.ERROR, values).send(to);
    }

    /** Asks for an answer in chat. */
    public static void prompt(CommandSender to, String key, Object... values) {
        get(key, MessageType.PROMPT, values).send(to);
    }

    public static void tip(CommandSender to, String key, Object... values) {
        get(key, MessageType.TIP, values).send(to);
    }

    /** A line of a longer answer to a command. */
    public static void list(CommandSender to, String key, Object... values) {
        get(key, MessageType.LIST, values).send(to);
    }

    /** Staff only; the message names the plugin. */
    public static void staff(CommandSender to, String key, Object... values) {
        get(key, MessageType.STAFF, values).send(to);
    }

    /** A part of another text, or floating text. */
    public static Component part(String key, Object... values) {
        return get(key, MessageType.INFO, values).component();
    }

    /** Only the characters, for a word that goes into another text. */
    public static String word(String key, Object... values) {
        return get(key, MessageType.INFO, values).plain();
    }

    /** A menu title, in the colours for a light background. */
    public static Component menuTitle(String key, Object... values) {
        return get(key, MessageType.INFO, values).onLightBackground().component();
    }

    /** Lines for an item in a menu; none when the text is blank. */
    public static List<Component> lines(String key, Object... values) {
        Message message = get(key, MessageType.INFO, values);
        return message.isEmpty() ? new ArrayList<>() : new ArrayList<>(message.itemLines());
    }

    /** A button word every plugin shares, such as back or next. */
    public static Component button(String id) {
        return messages.button(id).item();
    }

    /**
     * Names a menu icon.
     *
     * @param stack icon; changed and returned
     * @param lines its name, then its lore
     */
    public static ItemStack icon(ItemStack stack, List<Component> lines) {
        var meta = stack.getItemMeta();
        meta.displayName(lines.isEmpty() ? Component.empty() : lines.getFirst());
        meta.lore(lines.size() > 1 ? lines.subList(1, lines.size()) : null);
        stack.setItemMeta(meta);
        return stack;
    }

    /** The placeholders of a text about a pet: {pet} for its name, {he}, {He}, {him} and {his}, and then any others. */
    public static Object[] pet(Pet pet, Object... more) {
        return pet(pet.name(), pet.sex(), more);
    }

    public static Object[] pet(String name, PetSex sex, Object... more) {
        Object[] known = {"pet", name, "he", PetTexts.he(sex), "He", PetTexts.He(sex), "him", PetTexts.him(sex),
                "his", PetTexts.his(sex)};
        Object[] all = Arrays.copyOf(known, known.length + more.length);
        System.arraycopy(more, 0, all, known.length, more.length);
        return all;
    }

    private static Arg[] args(Object... values) {
        if (values.length % 2 != 0) {
            throw new IllegalArgumentException("A placeholder has no value: " + Arrays.toString(values));
        }
        Arg[] args = new Arg[values.length / 2];
        for (int i = 0; i < args.length; i++) {
            String name = (String) values[2 * i];
            Object value = values[2 * i + 1];
            args[i] = value instanceof Component part ? Arg.component(name, part) : Arg.text(name, value);
        }
        return args;
    }
}
