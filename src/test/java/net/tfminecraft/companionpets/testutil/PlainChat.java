package net.tfminecraft.companionpets.testutil;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.mockbukkit.mockbukkit.command.MessageTarget;

/** The next chat message as the words someone reads, or null when there is none. */
public final class PlainChat {
    private PlainChat() { }

    public static String next(CommandSender target) {
        var message = ((MessageTarget) target).nextComponentMessage();
        return message == null ? null : PlainTextComponentSerializer.plainText().serialize(message);
    }
}
