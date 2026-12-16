package net.tfminecraft.companionpets.staff;

import org.bukkit.command.CommandSender;

import net.tfminecraft.companionpets.text.Texts;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;

/** A staff command that cannot go on, with the message that says why. */
final class StaffRefusal extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;
    private final transient Message message;

    StaffRefusal(String key, Object... values) {
        this(Texts.get(key, MessageType.STAFF, values));
    }

    private StaffRefusal(Message message) {
        super(message.plain());
        this.message = message;
    }

    /** Tells the sender why a command stopped, also when an argument was refused further down. */
    static void tell(CommandSender to, IllegalArgumentException reason) {
        if (reason instanceof StaffRefusal refusal) refusal.message.send(to);
        else if (reason.getMessage() == null) Texts.staff(to, "staff.invalid-arguments");
        else Texts.staff(to, "staff.invalid", "reason", reason.getMessage());
    }
}
