package net.tfminecraft.companionpets.staff;

import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.tfminecraft.companionpets.text.Texts;
import net.tfminecraft.companionpets.pet.*;
import net.tfminecraft.companionpets.runtime.PetActions;
import net.tfminecraft.companionpets.runtime.PetRuntime;

/** Staff commands select owners and pets by name; inventories retain identity internally. */
public final class StaffCommands {
    public static final List<String> ACTIONS = List.of("reload", "list", "find", "create", "egg");
    private final PetRuntime runtime;
    private final StaffAudit audit;
    private final PetDiagnostics diagnostics;
    private final StaffMenus menus;

    public StaffCommands(PetRuntime runtime, PetActions actions) {
        this.runtime = runtime;
        audit = new StaffAudit(runtime); diagnostics = new PetDiagnostics(runtime);
        menus = new StaffMenus(runtime, this);
    }
    public StaffMenus menus() { return menus; }
    public PetDiagnostics diagnostics() { return diagnostics; }

    public static String permission(String action) {
        return switch (action) {
            case "reload" -> "companionpets.reload";
            case "find" -> "companionpets.admin.locate";
            case "egg" -> "companionpets.admin.giveegg";
            default -> "companionpets.admin." + action;
        };
    }

    public boolean execute(CommandSender sender, String... args) {
        try {
            require(args.length > 0 && ACTIONS.contains(args[0].toLowerCase(Locale.ROOT)),
                    "staff.usage.any");
            String action = args[0].toLowerCase(Locale.ROOT);
            require(sender.hasPermission(permission(action)), "staff.no-permission-action", "action", action);
            switch (action) {
                case "list" -> list(sender, args);
                case "find" -> find(sender, args);
                case "create" -> create(sender, args);
                case "egg" -> giveEgg(sender, args);
            }
        } catch (IllegalArgumentException ex) {
            StaffRefusal.tell(sender, ex);
        }
        return true;
    }

    public UUID resolveOwner(String token) {
        UUID character = net.tfminecraft.companionpets.ownership.CharacterAccess.resolve(token);
        require(character != null, "staff.list.owner-unknown", "name", token);
        return character;
    }

    public String ownerName(UUID owner) {
        return net.tfminecraft.companionpets.ownership.CharacterAccess.name(owner);
    }

    public List<UUID> owners() {
        return runtime.store().all().stream().map(Pet::ownerCharacterId).filter(java.util.Objects::nonNull).distinct()
                .sorted(Comparator.comparing(this::ownerName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private String ownerToken(UUID id, boolean creating) {
        var access = net.tfminecraft.companionpets.ownership.CharacterAccess.resolve(id.toString());
        if (!id.equals(access) || (creating && !net.tfminecraft.companionpets.ownership.CharacterAccess.alive(id))) return null;
        String name = ownerName(id);
        // Owner arguments consume one token. Confirm names select exactly this directory identity.
        if (name != null && !name.isBlank() && name.chars().noneMatch(Character::isWhitespace)
                && !name.equalsIgnoreCase("unassigned")
                && id.equals(net.tfminecraft.companionpets.ownership.CharacterAccess.resolve(name))
                && net.tfminecraft.tlibs.character.Characters.findByName(name).size() == 1) return name;
        return id.toString();
    }

    public List<Pet> owned(UUID owner) {
        return runtime.store().ofCharacter(owner).stream().sorted(Comparator.comparing((Pet p) -> p.name(), String.CASE_INSENSITIVE_ORDER).thenComparing(Pet::id)).toList();
    }

    public Pet resolveNamedPet(String player, String name) {
        var matches = owned(resolveOwner(player)).stream().filter(p -> p.name().equalsIgnoreCase(name)).toList();
        require(!matches.isEmpty(), "staff.list.no-pet", "name", name, "owner", player);
        require(matches.size() == 1, "staff.list.several", "owner", player);
        return matches.getFirst();
    }

    private void list(CommandSender sender, String[] args) {
        if (args.length == 1) {
            Texts.staff(sender, "staff.usage.list");
            return;
        }
        if (args[1].equalsIgnoreCase("unassigned")) {
            var held = runtime.store().unassigned();
            Texts.list(sender, "staff.list.unassigned", "count", held.size());
            held.forEach(record -> Texts.list(sender, "staff.list.record", "record", record));
            return;
        }
        UUID owner = resolveOwner(args[1]);
        if (args.length > 2) {
            Pet pet = resolveNamedPet(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            if (sender instanceof Player player) menus.inspect(player, pet);
            else info(sender, pet);
        } else if (sender instanceof Player player) menus.list(player, owner, 0);
        else {
            Texts.list(sender, "staff.list.header", "owner", ownerName(owner));
            owned(owner).forEach(p -> Texts.list(sender, "staff.list.pet", "pet", p.name(), "type", p.typeId(), "place", place(p)));
        }
    }

    private void find(CommandSender sender, String[] args) {
        if (args.length == 1) {
            Texts.staff(sender, "staff.usage.find");
            return;
        }
        UUID owner = resolveOwner(args[1]);
        String name = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
        var results = PetSearch.find(runtime, owner, null, name);
        Texts.list(sender, "staff.list.header", "owner", ownerName(owner));
        if (results.isEmpty()) Texts.list(sender, "staff.find.none", "owner", ownerName(owner));
        for (var result : results) {
            Component text = Component.text(result.description());
            if (result.pet() != null)
                text = text.clickEvent(ClickEvent.suggestCommand("/companionpets list " + ownerName(owner) + " " + result.pet().name()));
            Texts.list(sender, "staff.find.result", "result", text);
        }
    }

    public void info(CommandSender sender, Pet pet) {
        Texts.list(sender, "staff.info.pet", "pet", pet.name(), "type", pet.typeId(), "owner", ownerName(pet.ownerCharacterId()));
        Texts.list(sender, "staff.info.state", "place", place(pet), "order", pet.order(), "illness", pet.illness());
        Texts.list(sender, "staff.info.needs", "needs", Arrays.stream(Need.values()).map(n -> n.name().toLowerCase(Locale.ROOT) + "=" + Math.round(pet.need(n))).toList());
        Texts.list(sender, "staff.info.tricks", "words", pet.words().keySet());
    }

    private static String place(Pet pet) { return Texts.word(pet.stored() ? "staff.list.in-house" : "staff.list.outside"); }

    private void create(CommandSender sender, String[] args) {
        require(args.length >= 3, "staff.usage.create");
        require(runtime.store().canRestoreBodies(), "staff.create.unavailable");
        UUID owner = resolveOwner(args[1]);
        require(net.tfminecraft.companionpets.ownership.CharacterAccess.alive(owner), "staff.create.dead");
        UUID account = net.tfminecraft.companionpets.ownership.CharacterAccess.account(owner);
        require(account != null, "staff.create.no-account");
        Pet pet = PetCreation.parse(runtime, account, args);
        pet.ownership(account, owner);
        require(runtime.store().countPets(account) < runtime.config().limits().maxPets(), "staff.create.too-many");
        if (!audit.append(sender, "create-requested", pet, "none", StaffAudit.snapshot(pet))) return;
        runtime.store().add(pet);
        if (!runtime.store().save()) {
            boolean removed = runtime.store().remove(pet.id());
            if (removed) runtime.store().save();
            audit.append(sender, "create-save-failed", pet, "none", "rollback=" + removed);
            Texts.staff(sender, "staff.create.not-saved");
            return;
        }
        audit.append(sender, "create", pet, "none", StaffAudit.snapshot(pet));
        Texts.staff(sender, "staff.create.done", "pet", pet.name(), "type", pet.typeId(), "owner", ownerName(owner));
    }

    private void giveEgg(CommandSender sender, String[] args) {
        require(args.length >= 2 && args.length <= 4, "staff.usage.egg");
        Player target = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : sender instanceof Player player ? player : null;
        require(target != null, "staff.egg.no-player");
        int amount;
        try {
            amount = args.length == 4 ? Integer.parseInt(args[3]) : 1;
        } catch (NumberFormatException ex) {
            throw new StaffRefusal("staff.egg.amount");
        }
        require(amount >= 1 && amount <= 64, "staff.egg.amount");
        var selected = args[1].equalsIgnoreCase("all") ? new ArrayList<>(runtime.config().types().values())
                : runtime.config().type(args[1]) == null ? List.<net.tfminecraft.companionpets.config.PetTypeDef>of() : List.of(runtime.config().type(args[1]));
        require(!selected.isEmpty(), "staff.egg.unknown-type", "type", args[1]);
        var prepared = new LinkedHashMap<net.tfminecraft.companionpets.config.PetTypeDef, org.bukkit.inventory.ItemStack>();
        for (var type : selected) {
            var item = type.egg().create();
            require(item != null, "staff.egg.unavailable", "type", type.id());
            if (type.egg().kind() == net.tfminecraft.companionpets.item.ItemRef.Kind.MMOITEMS)
                require(Bukkit.getPluginCommand("mmoitems:mi") != null, "staff.egg.no-mmoitems");
            if (type.eggCustomModelData() != null) {
                var meta = item.getItemMeta(); meta.setCustomModelData(type.eggCustomModelData()); item.setItemMeta(meta);
            }
            prepared.put(type, item);
        }
        if (!audit.append(sender, "giveegg-requested", null, "none", target.getUniqueId() + ":" + args[1] + ":" + amount)) return;
        int delivered = 0;
        for (var entry : prepared.entrySet()) {
            boolean success;
            try {
                success = EggDelivery.deliver(entry.getKey().egg(), entry.getValue(), target, amount);
            } catch (org.bukkit.command.CommandException ex) {
                runtime.plugin().getLogger().log(java.util.logging.Level.SEVERE,
                        "Could not deliver eggs for " + entry.getKey().id(), ex);
                success = false;
            }
            if (!success) {
                audit.append(sender, "giveegg-failed", null, "requested", "delivered=" + delivered + ";failed=" + entry.getKey().id());
                Texts.staff(sender, "staff.egg.failed", "type", entry.getKey().id(), "count", delivered);
                return;
            }
            delivered++;
        }
        audit.append(sender, "giveegg", null, "requested", target.getUniqueId() + ":types=" + delivered + ":each=" + amount);
        Texts.staff(sender, "staff.egg.done", "amount", amount, "count", delivered, "player", target.getName());
    }

    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) return filter(ACTIONS.stream().filter(a -> sender.hasPermission(permission(a))).toList(), args[0]);
        if (args.length < 2 || !sender.hasPermission(permission(args[0].toLowerCase(Locale.ROOT)))) return List.of();
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("create") && args.length >= 3) return PetCreation.complete(runtime, args);
        List<String> choices = new ArrayList<>();
        if (args.length == 2) {
            if (action.equals("egg")) { choices.add("all"); choices.addAll(runtime.config().types().keySet()); }
            else if (List.of("list", "find", "create").contains(action)) {
                boolean creating = action.equals("create");
                owners().stream().map(id -> ownerToken(id, creating)).filter(Objects::nonNull).forEach(choices::add);
                if (action.equals("list")) choices.add("unassigned");
                if (creating) {
                    for (Player player : Bukkit.getOnlinePlayers()) {
                        var session = net.tfminecraft.companionpets.ownership.CharacterAccess.capture(player);
                        if (session == null) continue;
                        String token = ownerToken(session.character(), true);
                        if (token != null) choices.add(token);
                        if (session.character().equals(
                                net.tfminecraft.companionpets.ownership.CharacterAccess.resolve(player.getName()))
                                && net.tfminecraft.tlibs.character.Characters.findByName(player.getName()).size() < 2)
                            choices.add(player.getName());
                    }
                }
            }
        } else if (action.equals("egg")) {
            if (args.length == 3) Bukkit.getOnlinePlayers().forEach(p -> choices.add(p.getName()));
            if (args.length == 4) choices.addAll(List.of("1", "16", "64"));
        } else if (List.of("list", "find").contains(action)) {
            try {
                String before = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length - 1)) + " " : "";
                for (Pet pet : owned(resolveOwner(args[1]))) {
                    if (pet.name().regionMatches(true, 0, before, 0, before.length()))
                        choices.add(pet.name().substring(before.length()));
                }
            } catch (IllegalArgumentException ignored) { }
        }
        return filter(choices, args[args.length - 1]);
    }

    public static List<String> filter(Collection<String> values, String prefix) {
        return values.stream().filter(v -> v.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }
    /** Stops the command with a message unless the condition holds. */
    static void require(boolean condition, String key, Object... values) { if (!condition) throw new StaffRefusal(key, values); }
}
