package net.tfminecraft.companionpets.staff;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URLClassLoader;
import org.junit.jupiter.api.io.TempDir;
import javax.tools.ToolProvider;
import org.bukkit.command.PluginCommandUtils;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.*;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import net.tfminecraft.companionpets.body.Bodies;
import net.tfminecraft.companionpets.config.CompanionConfig;
import net.tfminecraft.companionpets.pet.*;
import net.tfminecraft.companionpets.runtime.*;
import net.tfminecraft.companionpets.session.*;
import net.tfminecraft.companionpets.store.PetStore;
import net.tfminecraft.companionpets.testutil.PlainChat;
import net.tfminecraft.companionpets.visual.IdleVisual;

class StaffCommandsTest {
    private ServerMock server;
    private JavaPlugin plugin;
    private PlayerMock staff;
    private PlayerMock owner;
    private PetRuntime runtime;
    private StaffCommands commands;
    private TestCommands tests;
    private Pet pet;
    private boolean forbidOfflineScan;
    @TempDir static Path providerClasses;
    private URLClassLoader providerLoader;

    @BeforeAll static void compileEggProvider() throws Exception {
        // Isolate the optional API in the provider's classloader, as it is on a real server.
        Path type = providerClasses.resolve("Type.java");
        Files.writeString(type, """
                package net.Indyuce.mmoitems.api;
                public record Type(String id) {
                    public static Type get(String id) { return new Type(id); }
                }
                """);
        Path provider = providerClasses.resolve("EggProvider.java");
        Files.writeString(provider, """
                package fixture;
                import java.io.File;
                import org.bukkit.Server;
                import org.bukkit.Material;
                import org.bukkit.NamespacedKey;
                import org.bukkit.inventory.ItemStack;
                import org.bukkit.persistence.PersistentDataType;
                import org.bukkit.plugin.PluginDescriptionFile;
                import org.bukkit.plugin.java.JavaPluginLoader;
                import org.mockbukkit.mockbukkit.plugin.PluginMock;
                import net.Indyuce.mmoitems.api.Type;
                public class EggProvider extends PluginMock {
                    public EggProvider(Server server, File folder) {
                        super(new JavaPluginLoader(server),
                            new PluginDescriptionFile("MMOItems", "1", "fixture.EggProvider"), folder, folder);
                    }
                    public void active() { setEnabled(true); }
                    public static String getTypeName(ItemStack item) {
                        return item.getItemMeta().getPersistentDataContainer().get(
                            new NamespacedKey("fixture", "type"), PersistentDataType.STRING);
                    }
                    public static String getID(ItemStack item) {
                        return item.getItemMeta().getPersistentDataContainer().get(
                            new NamespacedKey("fixture", "id"), PersistentDataType.STRING);
                    }
                    public ItemStack getItem(Type type, String id) {
                        var item = new ItemStack(Material.WOLF_SPAWN_EGG);
                        var meta = item.getItemMeta();
                        meta.getPersistentDataContainer().set(new NamespacedKey("fixture", "type"), PersistentDataType.STRING, type.id());
                        meta.getPersistentDataContainer().set(new NamespacedKey("fixture", "id"), PersistentDataType.STRING, id);
                        item.setItemMeta(meta);
                        return item;
                    }
                }
                """);
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler);
        assertEquals(0, compiler.run(null, null, null, "-proc:none", "-classpath",
                System.getProperty("java.class.path"), "-d", providerClasses.toString(), type.toString(), provider.toString()));
    }

    private JavaPlugin eggProvider() throws Exception {
        providerLoader = new URLClassLoader(new java.net.URL[]{providerClasses.toUri().toURL()}, getClass().getClassLoader());
        Class<?> type = providerLoader.loadClass("fixture.EggProvider");
        var provider = (JavaPlugin) type.getConstructor(org.bukkit.Server.class, java.io.File.class)
                .newInstance(server, providerClasses.toFile());
        server.getPluginManager().registerLoadedPlugin(provider);
        type.getMethod("active").invoke(provider);
        return provider;
    }

    private void configure(String content) throws Exception {
        var yaml = new YamlConfiguration(); yaml.loadFromString(content);
        runtime.config(CompanionConfig.load(plugin, yaml));
    }

    private String staffAudit() throws Exception {
        return Files.readString(plugin.getDataFolder().toPath().resolve("staff-audit.yml.log"));
    }

    @BeforeEach void setup() throws Exception {
        server = MockBukkit.mock(new ServerMock() {
            @Override public org.bukkit.OfflinePlayer[] getOfflinePlayers() {
                if (forbidOfflineScan) throw new AssertionError("Staff commands must not enumerate all offline players");
                return super.getOfflinePlayers();
            }
        }); server.addSimpleWorld("world");
        plugin = net.tfminecraft.companionpets.testutil.OwnershipFixture.plugin("CompanionPets");
        net.tfminecraft.companionpets.text.Texts.load(plugin);
        staff = server.addPlayer("Staff"); staff.setOp(true); staff.openInventory(server.createInventory(null, 9));
        owner = server.addPlayer("Owner");
        var yaml = new YamlConfiguration();
        yaml.loadFromString("""
                limits: {max-pets: 2, max-out: 2}
                items:
                  treats: [COD, SALMON]
                  foods: [{item: BEEF, hunger: 35}]
                  medicines: [MILK_BUCKET, HONEY_BOTTLE]
                  brushes: [FEATHER]
                  toys: [STICK]
                pets:
                  wolf: {entity: WOLF, egg: WOLF_SPAWN_EGG}
                  selective: {entity: CAT, egg: CAT_SPAWN_EGG, tricks: [come]}
                """);
        var visual = new IdleVisual(); var key = new NamespacedKey(plugin, "pet");
        var store = new PetStore(plugin); assertTrue(store.load());
        runtime = new PetRuntime(plugin, CompanionConfig.load(plugin, yaml), store, new Sessions(),
                new Bodies(plugin, key, visual), visual, key, new NamespacedKey(plugin, "toy"));
        var actions = new PetActions(runtime);
        commands = new StaffCommands(runtime, actions); tests = new TestCommands(runtime, actions, commands);
        server.getPluginManager().registerEvents(commands.menus(), plugin);
        pet = add(owner.getUniqueId(), "wolf", "Toby", true);
    }
    @AfterEach void teardown() throws Exception {
        try { MockBukkit.unmock(); }
        finally { if (providerLoader != null) providerLoader.close(); }
    }

    @Test void createAcceptsWhitespaceAroundCommaSeparatedTrickIds() {
        command("create", "Owner", "type=wolf", "name=Luna", "tricks=follow,", "sit,", "lay:duerme");
        var created = runtime.store().of(owner.getUniqueId()).stream().filter(p -> !p.id().equals(pet.id())).findFirst().orElseThrow();
        assertEquals(Trick.FOLLOW, created.trickFor("follow"));
        assertEquals(Trick.SIT, created.trickFor("sit"));
        assertEquals(Trick.LAY, created.trickFor("duerme"));
        assertEquals(100, created.progress(Trick.SIT));
        assertEquals(100, created.progress(Trick.LAY));
    }

    @Test void creationRejectsTheTotalIncludingOutsidePetsAndExcludesDeadPets() {
        Pet outside = add(owner.getUniqueId(), "wolf", "Outside", false);
        command("create", "Owner", "wolf", "New");
        assertTrue(PlainChat.next(staff).contains("maximum number of pets"));
        assertEquals(2, runtime.store().countPets(owner.getUniqueId()));
        assertEquals(2, runtime.store().all().size());
        outside.dead(true);
        command("create", "Owner", "wolf", "New");
        assertTrue(PlainChat.next(staff).contains("Created New"));
        assertEquals(2, runtime.store().countPets(owner.getUniqueId()));
        assertEquals(3, runtime.store().all().size());
    }

    @Test void creationKeepsDogCatAndBasicProfilesInTheirConfiguredPetTypes() throws Exception {
        configure("""
                limits: {max-pets: 4}
                pets:
                  wolf: {entity: WOLF, behavior: dog, egg: WOLF_SPAWN_EGG}
                  cat: {entity: CAT, behavior: cat, egg: CAT_SPAWN_EGG}
                  plain: {entity: WOLF, behavior: basic, egg: SHEEP_SPAWN_EGG}
                """);
        int bodies = owner.getWorld().getEntities().size();
        var profiles = new LinkedHashMap<String, net.tfminecraft.companionpets.config.BehaviorProfile>();
        profiles.put("wolf", net.tfminecraft.companionpets.config.BehaviorProfile.DOG);
        profiles.put("cat", net.tfminecraft.companionpets.config.BehaviorProfile.CAT);
        profiles.put("plain", net.tfminecraft.companionpets.config.BehaviorProfile.BASIC);
        for (var entry : profiles.entrySet()) {
            command("create", "Owner", entry.getKey(), entry.getValue().name(), "tricks=follow,sit");
            assertTrue(PlainChat.next(staff).contains("Created " + entry.getValue().name()));
            var created = commands.resolveNamedPet("Owner", entry.getValue().name());
            assertEquals(entry.getKey(), created.typeId());
            assertEquals(entry.getValue(), runtime.config().type(created.typeId()).behavior());
            assertTrue(created.stored()); assertNull(created.entityId());
            assertEquals(100, created.progress(Trick.SIT));
        }
        var reloaded = new PetStore(plugin); assertTrue(reloaded.load());
        assertEquals(4, reloaded.countPets(owner.getUniqueId()));
        for (var entry : profiles.entrySet()) {
            var restored = reloaded.of(owner.getUniqueId()).stream()
                    .filter(p -> p.name().equals(entry.getValue().name())).findFirst().orElseThrow();
            assertEquals(entry.getKey(), restored.typeId());
            assertEquals(Trick.SIT, restored.trickFor("sit"));
        }
        assertEquals(bodies, owner.getWorld().getEntities().size());
        assertTrue(reloaded.close());
    }

    @Test void invalidEggAmountsExplainTheRangeAndDeliverNothing() {
        for (String amount : List.of("abc", "0", "65", "999999999999999999999999")) {
            command("egg", "wolf", "Owner", amount);
            assertTrue(PlainChat.next(staff).contains("between 1 and 64"));
            assertTrue(owner.getInventory().isEmpty());
        }
    }

    @Test void createRebuildsAPlayersPetWithSpecifiedLearningWordsAndStatsInTheirPetHouse() throws Exception {
        command("create", "Owner", "wolf", "Toby", "de", "prueba", "tricks=sit:sientate,lay:duerme", "hunger=61", "mood=72", "energy=83", "cleanliness=94", "health=55", "bond=66", "sex=female", "personality=shy", "agehours=48");
        var created = runtime.store().all().stream().filter(p -> !p.id().equals(pet.id())).findFirst().orElseThrow();
        assertEquals(owner.getUniqueId(), created.ownerId()); assertEquals("Toby de prueba", created.name());
        assertTrue(created.stored()); assertNull(created.entityId());
        assertEquals(61, created.need(Need.HUNGER)); assertEquals(72, created.need(Need.MOOD)); assertEquals(83, created.need(Need.ENERGY));
        assertEquals(94, created.need(Need.CLEANLINESS)); assertEquals(55, created.need(Need.HEALTH)); assertEquals(66, created.bond());
        assertEquals(PetSex.FEMALE, created.sex()); assertEquals(PetPersonality.SHY, created.personality());
        assertEquals(Trick.FOLLOW, created.trickFor("follow")); assertEquals(Trick.SIT, created.trickFor("sientate")); assertEquals(Trick.LAY, created.trickFor("duerme"));
        assertEquals(100, created.progress(Trick.SIT)); assertEquals(100, created.progress(Trick.LAY));
        assertTrue(Math.abs(System.currentTimeMillis() - created.bornAt() - 48 * 3_600_000L) < 2000);
        var store = new PetStore(plugin); assertTrue(store.load()); assertEquals(Trick.LAY, store.get(created.id()).trickFor("duerme"));
        var audit = Files.readString(plugin.getDataFolder().toPath().resolve("staff-audit.yml.log"));
        assertTrue(audit.contains("create")); assertTrue(audit.contains(staff.getUniqueId().toString())); assertTrue(audit.contains("bond=66.0"));
        assertEquals(100, pet.need(Need.HUNGER), "The existing pet is preserved");
    }

    @Test void createValidatesAllOptionsBeforeWritingAnythingAndChecksQuotaPermissionAndAudit() throws Exception {
        for (String bad : List.of("hunger=NaN", "energy=Infinity", "health=101", "mood=-1", "sex=other", "personality=other", "tricks=spin", "tricks=unknown", "tricks=lay:follow", "unknown=1", "bond=no", "agehours=-1", "health=20", "tricks=sit,")) {
            String[] args = bad.equals("health=20") ? new String[]{"create", "Owner", "wolf", "New", bad, bad} : new String[]{"create", "Owner", "wolf", "New", bad};
            command(args); assertEquals(1, runtime.store().all().size(), bad);
        }
        command("create", "Owner", "missing", "New"); command("create", "UnknownPlayer", "wolf", "New");
        staff.setOp(false); command("create", "Owner", "wolf", "New"); assertEquals(1, runtime.store().all().size()); staff.setOp(true);
        add(owner.getUniqueId(), "wolf", "Second", true); command("create", "Owner", "wolf", "New"); assertEquals(2, runtime.store().all().size());
        var dest = UUID.randomUUID();
        Files.createDirectory(plugin.getDataFolder().toPath().resolve("staff-audit.yml.log"));
        command("create", dest.toString(), "wolf", "New"); assertTrue(runtime.store().of(dest).isEmpty());
    }

    @Test void createSupportsAnOfflineUuidWithoutSpawningABodyAndCompletionIncludesOptions() {
        var offline = UUID.randomUUID(); command("create", offline.toString(), "wolf", "Offline", "tricks=none");
        var created = runtime.store().of(offline).getFirst(); assertTrue(created.stored()); assertNull(created.entityId());
        assertEquals(Trick.FOLLOW, created.trickFor("follow"));
        assertTrue(commands.complete(staff, new String[]{"create", "Owner", ""}).contains("type=wolf"));
        assertEquals(List.of("hunger=0", "hunger=100", "hunger=25", "hunger=50", "hunger=75"), commands.complete(staff, new String[]{"create", "Owner", "wolf", "Toby", "hu"}));
    }

    @Test void namedCreationAcceptsAnyOrderAndMultipleWordNamesAndGuidesEachValue() {
        command("create", "Owner", "name=Luna", "de", "prueba", "energy=75", "type=wolf", "tricks=all", "", "sex=female");
        var created = runtime.store().of(owner.getUniqueId()).stream().filter(p -> !p.id().equals(pet.id())).findFirst().orElseThrow();
        assertEquals("Luna de prueba", created.name()); assertEquals(75, created.need(Need.ENERGY));
        assertEquals(PetSex.FEMALE, created.sex()); assertEquals(100, created.progress(Trick.LAY)); assertEquals(100, created.progress(Trick.FOLLOW));
        assertTrue(commands.complete(staff, new String[]{"create", "Owner", ""}).containsAll(List.of("name=", "name=Toby", "type=wolf")));
        assertEquals(List.of("type=wolf"), commands.complete(staff, new String[]{"create", "Owner", "type=w"}));
        assertEquals(List.of("name=", "name=Luna", "name=Toby"), commands.complete(staff, new String[]{"create", "Owner", "type=wolf", "name="}));
        var next = commands.complete(staff, new String[]{"create", "Owner", "type=wolf", "name=Luna", ""});
        assertFalse(next.stream().anyMatch(s -> s.startsWith("name=") || s.startsWith("type=")));
        assertTrue(next.containsAll(List.of("tricks=all", "tricks=lay", "sex=female", "health=100")));
        var tricks = commands.complete(staff, new String[]{"create", "Owner", "type=wolf", "tricks=follow,"});
        assertTrue(tricks.contains("tricks=follow,lay")); assertFalse(tricks.contains("tricks=follow,follow"));
        assertEquals(List.of("sex=female"), commands.complete(staff, new String[]{"create", "Owner", "type=wolf", "sex=f"}));
    }

    @Test void missingAndRepeatedNamedArgumentsNeverCreateAPet() {
        for (String[] args : List.of(
                new String[]{"create", "Owner", "type=wolf"},
                new String[]{"create", "Owner", "name=Luna"},
                new String[]{"create", "Owner", "type=wolf", "name="},
                new String[]{"create", "Owner", "type=wolf", "name=Luna", "type=selective"},
                new String[]{"create", "Owner", "type=wolf", "name=Luna", "health="})) {
            command(args); assertEquals(1, runtime.store().all().size());
        }
    }

    @Test void staffProfileSharesThePlayerLayoutAndTricksButContainsNoManagementActions() {
        var playerMenus = new net.tfminecraft.companionpets.gui.PetMenus(runtime);
        playerMenus.openCare(owner, pet, true);
        var normal = owner.getOpenInventory().getTopInventory();
        command("list", "Owner", "Toby"); var info = menu().getInventory();
        assertEquals(normal.getSize(), info.getSize()); assertEquals(45, info.getSize());
        for (int slot : new int[]{4, 11, 15, 20, 21, 22, 23, 24, 30, 31, 32, 40})
            assertEquals(normal.getItem(slot), info.getItem(slot), "Common profile slot " + slot);
        assertEquals(Material.WHITE_DYE, info.getItem(11).getType());
        for (int slot : new int[]{38, 42, 44}) assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, info.getItem(slot).getType());
        for (int slot : new int[]{13, 38, 42, 44}) menu().click(slot);
        assertEquals("Toby", pet.name()); assertTrue(pet.stored()); assertNull(runtime.sessions().rename(staff.getUniqueId()));
        menu().click(40); assertEquals(27, menu().getInventory().getSize());
        assertEquals(Material.ITEM_FRAME, menu().getInventory().getItem(18).getType());
        commands.menus().list(staff, owner.getUniqueId(), 0);
        assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, menu().getInventory().getItem(45).getType());
        assertEquals(Material.ARROW, menu().getInventory().getItem(53).getType());
    }

    @Test void eggCommandSupportsSelfEachConfiguredTypeAndAllAndRequiresPermission() {
        command("egg", "wolf"); assertEquals(Material.WOLF_SPAWN_EGG, staff.getInventory().getItem(0).getType());
        command("egg", "all", "Owner", "2");
        assertEquals(2, owner.getInventory().getItem(0).getAmount()); assertEquals(Material.WOLF_SPAWN_EGG, owner.getInventory().getItem(0).getType());
        assertEquals(2, owner.getInventory().getItem(1).getAmount()); assertEquals(Material.CAT_SPAWN_EGG, owner.getInventory().getItem(1).getType());
        staff.setOp(false); command("egg", "wolf", "Owner", "3"); assertEquals(2, owner.getInventory().getItem(0).getAmount());
        staff.setOp(true); assertTrue(commands.complete(staff, new String[]{"egg", ""}).containsAll(List.of("all", "wolf", "selective")));
    }

    @Test void everyStaffInventoryUsesOneBackgroundIncludingConfirmationAndDetails() {
        command("list", "Owner", "Toby"); assertBackground();
        menu().click(40); assertBackground();
        command("list", "Owner", "Toby"); menu().click(40); assertBackground();
        command("list", "Owner"); assertBackground();
    }

    private void assertBackground() {
        for (var item : menu().getInventory().getContents()) {
            assertNotNull(item);
            if (item.getType().name().endsWith("STAINED_GLASS_PANE")) assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, item.getType());
        }
    }

    @Test void findReportsSavedAndOrphanBodiesWithoutMutatingOrCreatingPets() {
        assertTrue(PetSearch.find(runtime, null, null, "").isEmpty(), "A healthy stored pet is not considered lost");
        var petHouse = PetSearch.find(runtime, owner.getUniqueId(), null, "Toby"); assertEquals(1, petHouse.size()); assertTrue(petHouse.getFirst().description().contains("Pet House"));
        pet.stored(false); pet.place("missing_world", 1, 2, 3, 0);
        var lost = PetSearch.find(runtime, null, null, ""); assertEquals(1, lost.size()); assertTrue(lost.getFirst().description().contains("world unavailable"));
        var body = owner.getWorld().spawn(owner.getLocation(), org.bukkit.entity.Wolf.class);
        body.getPersistentDataContainer().set(runtime.petKey(), org.bukkit.persistence.PersistentDataType.STRING, pet.id().toString());
        var duplicate = owner.getWorld().spawn(owner.getLocation(), org.bukkit.entity.Wolf.class);
        duplicate.getPersistentDataContainer().set(runtime.petKey(), org.bukkit.persistence.PersistentDataType.STRING, pet.id().toString());
        assertTrue(PetSearch.find(runtime, owner.getUniqueId(), null, "").getFirst().description().contains("duplicate bodies"));
        var orphan = UUID.randomUUID(); duplicate.getPersistentDataContainer().set(runtime.petKey(), org.bukkit.persistence.PersistentDataType.STRING, orphan.toString());
        assertTrue(PetSearch.find(runtime, null, null, "").stream().anyMatch(r -> r.pet() == null && r.description().contains("no saved record")));
        int entities = owner.getWorld().getEntities().size(); command("find", "Owner", "Toby"); command("find", "Owner");
        assertEquals(entities, owner.getWorld().getEntities().size()); assertEquals(1, runtime.store().all().size()); assertEquals("missing_world", pet.worldName());
    }
    private Pet add(UUID owner, String type, String name, boolean stored) {
        var pet = net.tfminecraft.companionpets.testutil.OwnershipFixture.pet(UUID.randomUUID(), owner, type, name, PetSex.MALE);
        pet.stored(stored); runtime.store().add(pet); return pet;
    }
    private void command(String... args) { assertTrue(commands.execute(staff, args)); }
    private String id() { return pet.id().toString(); }
    private StaffMenuHolder menu() { return (StaffMenuHolder) staff.getOpenInventory().getTopInventory().getHolder(); }

    @Test void removedCommandsNeitherMutatePetsNorAppearInCompletion() {
        pet.need(Need.HEALTH, 20);
        for (String removed : List.of("inspect", "profile", "animation", "freeze", "cleantestpets", "heal", "needs", "transfer", "teach", "validate", "store", "remove", "rename", "recover")) {
            command(removed, id(), "all", "100");
            assertTrue(commands.complete(staff, new String[]{removed}).isEmpty());
            assertTrue(commands.complete(staff, new String[]{removed, ""}).isEmpty());
        }
        assertEquals(20, pet.need(Need.HEALTH));
        assertEquals(owner.getUniqueId(), pet.ownerId()); assertNotNull(runtime.store().get(pet.id()));
    }

    @Test void completionsShowPlayersThenOnlyTheirPetNamesIncludingMultipleWords() {
        add(staff.getUniqueId(), "wolf", "Staff pet", true);
        add(owner.getUniqueId(), "wolf", "Toby Junior", true);
        for (String action : List.of("list", "find")) {
            assertEquals(action.equals("list") ? List.of("Owner", "Staff", "unassigned") : List.of("Owner", "Staff"), commands.complete(staff, new String[]{action, ""}));
            assertEquals(List.of("Toby", "Toby Junior"), commands.complete(staff, new String[]{action, "Owner", ""}));
            assertEquals(List.of("Junior"), commands.complete(staff, new String[]{action, "Owner", "Toby", "J"}));
            assertTrue(commands.complete(staff, new String[]{action, "Staff", "Toby"}).isEmpty());
        }
    }

    @Test void offlineOwnerResolutionAndCompletionUseKnownPlayersWithoutScanningHistory() {
        var unrelated = server.addPlayer("Historical"); unrelated.disconnect();
        owner.disconnect();
        forbidOfflineScan = true;
        try {
            assertEquals(owner.getUniqueId(), commands.resolveOwner("Owner"));
            assertEquals(unrelated.getUniqueId(), commands.resolveOwner("Historical"));
            UUID unknown = UUID.randomUUID();
            assertEquals(unknown, commands.resolveOwner(unknown.toString()));
            assertThrows(IllegalArgumentException.class, () -> commands.resolveOwner("NotCached"));
            assertEquals(List.of("Owner", "Staff"), commands.complete(staff, new String[]{"create", ""}));
            for (String action : List.of("list", "find")) {
                assertEquals(action.equals("list") ? List.of("Owner", "unassigned") : List.of("Owner"), commands.complete(staff, new String[]{action, ""}));
                assertEquals(List.of("Toby"), commands.complete(staff, new String[]{action, "Owner", ""}));
            }
            command("list", "Owner");
            assertEquals(owner.getUniqueId(), menu().subject());
        } finally {
            forbidOfflineScan = false;
        }
    }

    @Test void listStartsWithTheSelectedOwnersPetsAndHasNoParentBackButton() {
        var previous = staff.getOpenInventory().getTopInventory();
        command("list"); assertSame(previous, staff.getOpenInventory().getTopInventory());
        command("find"); assertSame(previous, staff.getOpenInventory().getTopInventory());
        command("list", "Owner"); assertEquals(StaffMenuHolder.Kind.LIST, menu().kind()); assertEquals(owner.getUniqueId(), menu().subject());
        menu().click(0); assertEquals(StaffMenuHolder.Kind.INSPECT, menu().kind()); assertEquals(pet.id(), menu().subject());
        for (var item : menu().getInventory().getContents()) assertFalse(item.toString().contains(id()));
        menu().click(36); assertEquals(StaffMenuHolder.Kind.LIST, menu().kind());
        var selectedList = menu(); menu().click(45); assertSame(selectedList, menu());
        assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, menu().getInventory().getItem(45).getType());
    }

    @Test void consoleListsNamesAndFindLocationsWithoutGuidsOrAuditDumps() {
        var console = server.getConsoleSender();
        commands.execute(console, "list", "Owner");
        assertTrue(PlainChat.next(console).contains("Owner")); assertTrue(PlainChat.next(console).contains("Toby"));
        commands.execute(console, "find", "Owner", "Toby");
        assertTrue(PlainChat.next(console).contains("Owner"));
        String location = PlainChat.next(console); assertTrue(location.contains("Toby")); assertTrue(location.contains("Pet House"));
        assertFalse(location.contains(id())); assertFalse(location.contains(owner.getUniqueId().toString()));
    }

    @Test void duplicateNamesCannotRecoverWrongPetButMenuSelectionKeepsIdentity() {
        var other = add(owner.getUniqueId(), "wolf", "Toby", true);
        assertThrows(IllegalArgumentException.class, () -> commands.resolveNamedPet("Owner", "Toby"));
        command("list", "Owner", "Toby"); assertTrue(pet.stored()); assertTrue(other.stored());
        command("list", "Owner"); menu().click(1); assertNotNull(menu().subject());
        assertTrue(Set.of(pet.id(), other.id()).contains(menu().subject()));
    }

    @Test void readOnlyPermissionCanBrowseButCannotRecoverOrUseInventoryMutations() {
        staff.setOp(false); staff.addAttachment(plugin, "companionpets.admin.list", true);
        assertEquals(List.of("list"), commands.complete(staff, new String[]{""}));
        command("list", "Owner", "Toby"); assertEquals(StaffMenuHolder.Kind.INSPECT, menu().kind());
        assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, menu().getInventory().getItem(38).getType());
        assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, menu().getInventory().getItem(44).getType());
    }

    @Test void listIncludesOfflineOwnersAndPaginatesEveryPet() {
        UUID offline = UUID.randomUUID();
        for (int index = 0; index < 90; index++) add(offline, "wolf", "Pet " + index, true);
        commands.menus().list(staff, offline, 0);
        assertEquals(StaffMenuHolder.Kind.LIST, menu().kind()); assertEquals(0, menu().page());
        menu().click(53); assertEquals(1, menu().page());
        assertEquals(Material.LIGHT_GRAY_STAINED_GLASS_PANE, menu().getInventory().getItem(45).getType());
        assertEquals(Material.ARROW, menu().getInventory().getItem(53).getType());
        var last = menu(); int heard = staff.getHeardSounds().size();
        menu().click(53); assertSame(last, menu()); assertEquals(heard + 1, staff.getHeardSounds().size());
        var click = new InventoryClickEvent(staff.getOpenInventory(), InventoryType.SlotType.CONTAINER, 53, ClickType.RIGHT, InventoryAction.PICKUP_HALF);
        commands.menus().onClick(click); assertTrue(click.isCancelled()); assertEquals(0, menu().page());
    }

    @Test void inventoryCancelsTransfersAndRechecksPermissions() {
        command("list", "Owner", "Toby");
        var click = new InventoryClickEvent(staff.getOpenInventory(), InventoryType.SlotType.CONTAINER, 32, ClickType.LEFT, InventoryAction.PICKUP_ALL);
        staff.setOp(false); commands.menus().onClick(click); assertTrue(click.isCancelled()); assertTrue(pet.stored());
        staff.setOp(true); command("list", "Owner", "Toby");
        var shift = new InventoryClickEvent(staff.getOpenInventory(), InventoryType.SlotType.CONTAINER, 54, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY);
        commands.menus().onClick(shift); assertTrue(shift.isCancelled());
        var drag = new InventoryDragEvent(staff.getOpenInventory(), new ItemStack(Material.STONE), new ItemStack(Material.STONE), false, Map.of(0, new ItemStack(Material.STONE)));
        commands.menus().onDrag(drag); assertTrue(drag.isCancelled());
    }

    @Test void detailsAndRefreshKeepSelectedPetIdentity() {
        command("list", "Owner", "Toby"); menu().click(40); assertEquals(StaffMenuHolder.Kind.TRICKS, menu().kind());
        menu().click(18); assertEquals(pet.id(), menu().subject());
    }

    @Test void staffCanListHeldRecordsWithoutAssigningThemToTheActiveCharacter() {
        pet.ownership(owner.getUniqueId(),null);runtime.store().kennel("missing,1,2,3",owner.getUniqueId());
        var console=server.getConsoleSender();commands.execute(console,"list","unassigned");assertTrue(PlainChat.next(console).contains("2"));
        assertTrue(PlainChat.next(console).contains(pet.id().toString()));assertTrue(PlainChat.next(console).contains("missing,1,2,3"));assertNull(pet.ownerCharacterId());
    }

    @Test void legacyTestFlagsRemainInertAndRawMetadataSurvives() throws Exception {
        assertTrue(runtime.store().save());
        var file = new java.io.File(plugin.getDataFolder(), "pets.yml");
        var yaml = YamlConfiguration.loadConfiguration(file);
        yaml.set("pets." + pet.id() + ".test-pet", true); yaml.set("pets." + pet.id() + ".test-frozen", true); yaml.save(file);
        var reloaded = new PetStore(plugin); assertTrue(reloaded.load());
        assertNotNull(reloaded.get(pet.id())); assertTrue(reloaded.save());
        String saved = Files.readString(file.toPath());
        assertTrue(saved.contains("test-pet")); assertTrue(saved.contains("test-frozen"));
    }

    @Test void consoleNamedProfileReportsSavedNeedsOrderIllnessAndLearnedWords() {
        pet.need(Need.HUNGER, 61.7); pet.need(Need.ENERGY, 42.1);
        pet.order(PetOrder.SIT); pet.illness(Illness.UNWELL); pet.bindWord("sientate", Trick.SIT);
        var console = server.getConsoleSender();
        assertTrue(commands.execute(console, "list", "Owner", "tObY"));
        assertEquals("Toby (wolf), owner: Owner", PlainChat.next(console));
        assertEquals("State: in Pet House; order: SIT; illness: UNWELL", PlainChat.next(console));
        String needs = PlainChat.next(console);
        assertTrue(needs.contains("hunger=62")); assertTrue(needs.contains("energy=42"));
        for (Need need : Need.values()) assertTrue(needs.contains(need.name().toLowerCase(Locale.ROOT) + "="));
        assertTrue(PlainChat.next(console).contains("sientate")); assertNull(PlainChat.next(console));
        pet.stored(false);
        assertTrue(commands.execute(console, "list", "Owner", "Toby"));
        PlainChat.next(console);
        assertEquals("State: outside; order: SIT; illness: UNWELL", PlainChat.next(console));
        assertEquals(61.7, pet.need(Need.HUNGER));
    }

    @Test void failedCreationSaveRollsBackNewPetAndKeepsCommittedPetsRecoverable() throws Exception {
        assertTrue(runtime.store().save());
        Path original = plugin.getDataFolder().toPath().resolve("pets.yml");
        String baseline = Files.readString(original);
        Path blocked = Files.createDirectory(plugin.getDataFolder().toPath().resolve("pets.yml.tmp"));
        Path obstacle = Files.writeString(blocked.resolve("occupied"), "Existing content must survive a failed save");
        int bodies = owner.getWorld().getEntities().size();
        command("create", "Owner", "wolf", "Luna");
        assertEquals("[CompanionPets] Creation could not be saved; no body was spawned. Check the server log.", PlainChat.next(staff));
        assertEquals(List.of(pet), runtime.store().of(owner.getUniqueId()));
        assertEquals(bodies, owner.getWorld().getEntities().size());
        assertEquals(baseline, Files.readString(original)); assertTrue(Files.exists(obstacle));
        assertTrue(staffAudit().contains("action: create-save-failed"));
        assertTrue(staffAudit().contains("rollback=true"));
        assertFalse(staffAudit().contains("action: create\n"));
        var restored = new PetStore(plugin); assertTrue(restored.load());
        assertEquals(List.of(pet.id()), restored.all().stream().map(Pet::id).toList());
        Files.delete(obstacle); Files.delete(blocked);
        command("create", "Owner", "wolf", "Retry");
        assertTrue(PlainChat.next(staff).contains("Created Retry"));
        var afterRetry = new PetStore(plugin); assertTrue(afterRetry.load());
        assertEquals(Set.of("Toby", "Retry"), new HashSet<>(afterRetry.of(owner.getUniqueId()).stream().map(Pet::name).toList()));
    }

    @Test void ownerCandidatesRoundTripThroughTheDirectoryForMultiwordDuplicateAndUnresolvedOwners() {
        var infos = new LinkedHashMap<UUID, net.tfminecraft.tlibs.character.CharacterInfo>();
        var duplicateAccount = server.addPlayer("Duplicate");
        for (String name : List.of("Old Owner", "Duplicate", "Duplicate", "Solo", "unassigned", "Dead Owner")) {
            UUID id = UUID.randomUUID();
            UUID account = name.equals("Duplicate") && infos.values().stream().noneMatch(info -> info.name().equals("Duplicate"))
                ? duplicateAccount.getUniqueId() : UUID.randomUUID();
            var ref = new net.tfminecraft.tlibs.character.CharacterRef(account, id);
            infos.put(id, new net.tfminecraft.tlibs.character.CharacterInfo(ref, name,
                name.equals("Dead Owner") ? net.tfminecraft.tlibs.character.CharacterStatus.DEAD
                    : net.tfminecraft.tlibs.character.CharacterStatus.ALIVE, null, Set.of(), 0, null));
            Pet saved = add(account, "wolf", "Pet " + name, true); saved.ownership(account, id);
        }
        UUID unresolved = UUID.randomUUID(); pet.ownership(owner.getUniqueId(), unresolved);
        var identity = new net.tfminecraft.tlibs.character.CharacterIdentity() {
            public Optional<net.tfminecraft.tlibs.character.CharacterSession> currentSession(org.bukkit.entity.Player player) {
                return player == null ? Optional.empty() : infos.values().stream()
                    .filter(info -> info.ref().ownerId().equals(player.getUniqueId()))
                    .map(info -> new net.tfminecraft.tlibs.character.CharacterSession(info.ref(), 1)).findFirst();
            }
            public boolean isCurrent(net.tfminecraft.tlibs.character.CharacterSession session) {
                return currentSession(server.getPlayer(session.ref().ownerId())).filter(session::equals).isPresent();
            }
            public Optional<net.tfminecraft.tlibs.character.CharacterInfo> info(UUID id) { return Optional.ofNullable(infos.get(id)); }
            public Optional<net.tfminecraft.tlibs.character.CharacterInfo> lastPlayed(UUID account) { return Optional.empty(); }
            public Optional<List<net.tfminecraft.tlibs.character.CharacterInfo>> characters(UUID account) { return Optional.of(infos.values().stream().filter(info -> info.ref().ownerId().equals(account)).toList()); }
            public List<net.tfminecraft.tlibs.character.CharacterInfo> findByName(String name) { return infos.values().stream().filter(info -> info.name().equalsIgnoreCase(name)).toList(); }
            public String displayName(org.bukkit.entity.Player player) { return player.getName(); }
        };
        server.getServicesManager().unregister(net.tfminecraft.tlibs.character.CharacterIdentity.class,
            server.getServicesManager().load(net.tfminecraft.tlibs.character.CharacterIdentity.class));
        server.getServicesManager().register(net.tfminecraft.tlibs.character.CharacterIdentity.class, identity,
            plugin, org.bukkit.plugin.ServicePriority.Highest);
        forbidOfflineScan = true;
        assertEquals("Unknown character", net.tfminecraft.companionpets.ownership.CharacterAccess.name(unresolved));
        assertEquals("Unassigned character", net.tfminecraft.companionpets.ownership.CharacterAccess.name(null));
        for (String action : List.of("list", "find", "create")) {
            var choices = commands.complete(staff, new String[]{action, ""});
            assertFalse(choices.contains("Old Owner")); assertFalse(choices.contains("Duplicate"));
            assertFalse(choices.contains("Unknown character")); assertFalse(choices.contains("Unassigned character"));
            assertFalse(choices.contains(unresolved.toString()));
            for (var entry : infos.entrySet()) {
                UUID id = entry.getKey(); var info = entry.getValue();
                String token = info.name().equals("Solo") ? "Solo" : id.toString();
                if (action.equals("create") && !info.alive()) { assertFalse(choices.contains(token)); continue; }
                assertTrue(choices.contains(token), action + " missing " + token + " from " + choices);
                assertEquals(id, commands.resolveOwner(token));
                assertEquals(List.of(token), commands.complete(staff, new String[]{action, token.substring(0, Math.min(8, token.length())).toUpperCase(Locale.ROOT)}));
            }
        }
        var first = infos.values().iterator().next();
        var console = server.getConsoleSender();
        commands.execute(console, "list", first.ref().characterId().toString());
        assertEquals("Pets belonging to Old Owner:", PlainChat.next(console));
        assertTrue(PlainChat.next(console).contains("Pet Old Owner"));
        // A missing provider must not turn the fallback label into an owner argument.
        server.getServicesManager().unregister(net.tfminecraft.tlibs.character.CharacterIdentity.class,
            server.getServicesManager().load(net.tfminecraft.tlibs.character.CharacterIdentity.class));
        assertEquals(List.of("unassigned"), commands.complete(staff, new String[]{"list", ""}));
    }

    @Test void listUnassignedCompletesWithPrefixesAndOnlyTheListPermission() {
        assertEquals(List.of("unassigned"), commands.complete(staff, new String[]{"list", "un"}));
        assertEquals(List.of("unassigned"), commands.complete(staff, new String[]{"LIST", "UnA"}));
        assertTrue(commands.complete(staff, new String[]{"list", ""}).contains("unassigned"));
        assertTrue(commands.complete(staff, new String[]{"find", "un"}).isEmpty());
        assertTrue(commands.complete(staff, new String[]{"create", "un"}).isEmpty());
        commands.execute(server.getConsoleSender(), "list", "unassigned");
        assertTrue(PlainChat.next(server.getConsoleSender()).contains("Unassigned or held pet records"));
        staff.setOp(false); staff.addAttachment(plugin, "companionpets.admin.list", false);
        assertTrue(commands.complete(staff, new String[]{"list", "un"}).isEmpty());
    }

    @Test void modelledEggDeliveryPreservesConfiguredIdentityAndCompletesOnlineTargetsAndAmounts() throws Exception {
        configure("""
                pets:
                  wolf: {entity: WOLF, egg: PAPER, egg-custom-model-data: 12002}
                """);
        var offline = server.addPlayer("OldOwner"); offline.disconnect();
        assertEquals(List.of("Owner", "Staff"), commands.complete(staff, new String[]{"egg", "wolf", ""}));
        assertEquals(List.of("Owner"), commands.complete(staff, new String[]{"egg", "wolf", "oW"}));
        assertEquals(List.of("1", "16", "64"), commands.complete(staff, new String[]{"egg", "wolf", "Owner", ""}));
        assertEquals(List.of("1", "16"), commands.complete(staff, new String[]{"egg", "wolf", "Owner", "1"}));
        command("egg", "wolf", "Owner", "16");
        var delivered = owner.getInventory().getItem(0);
        assertNotNull(delivered); assertEquals(16, delivered.getAmount());
        assertEquals(12002, delivered.getItemMeta().getCustomModelData());
        assertTrue(runtime.config().type("wolf").matchesEgg(delivered));
        assertTrue(staffAudit().contains("action: giveegg"));
        assertTrue(PlainChat.next(staff).contains("Gave 16 egg(s) for 1 configured type(s) to Owner."));
        staff.setOp(false);
        assertTrue(commands.complete(staff, new String[]{"egg", "wolf", ""}).isEmpty());
        assertTrue(commands.complete(staff, new String[]{"egg", "wolf", "Owner", ""}).isEmpty());
    }

    @Test void unavailableProviderCommandRefusesAllEggsBeforeAnyInventoryOrAuditChange() throws Exception {
        eggProvider();
        configure("""
                pets:
                  wolf: {entity: WOLF, egg: WOLF_SPAWN_EGG}
                  custom: {entity: CAT, egg: 'mmoitems:PETS:CAT_EGG'}
                """);
        command("egg", "all", "Owner");
        assertEquals("[CompanionPets] The MMOItems give command is unavailable.", PlainChat.next(staff));
        assertTrue(owner.getInventory().isEmpty());
        assertFalse(Files.exists(plugin.getDataFolder().toPath().resolve("staff-audit.yml.log")));
    }

    @Test void providerExceptionReportsPartialDeliveryAndAuditsExactlyWhichTypeFailed() throws Exception {
        var provider = eggProvider();
        configure("""
                pets:
                  wolf: {entity: WOLF, egg: WOLF_SPAWN_EGG}
                  custom: {entity: CAT, egg: 'mmoitems:PETS:CAT_EGG'}
                  last: {entity: WOLF, egg: PIG_SPAWN_EGG}
                """);
        assertEquals(List.of("wolf", "custom", "last"), List.copyOf(runtime.config().types().keySet()));
        var give = PluginCommandUtils.createPluginCommand("mi", provider);
        give.setExecutor((sender, command, label, args) -> {
            assertSame(server.getConsoleSender(), sender);
            assertArrayEquals(new String[]{"give", "PETS", "CAT_EGG", "Owner", "2"}, args);
            throw new IllegalStateException("Provider delivery unavailable");
        });
        server.getCommandMap().register("mmoitems", give);
        assertDoesNotThrow(() -> command("egg", "all", "Owner", "2"));
        assertEquals("[CompanionPets] Egg delivery failed for custom. Already delivered 1 types; check the server log.", PlainChat.next(staff));
        assertEquals(2, owner.getInventory().getItem(0).getAmount());
        assertEquals(Material.WOLF_SPAWN_EGG, owner.getInventory().getItem(0).getType());
        assertNull(owner.getInventory().getItem(1));
        assertTrue(staffAudit().contains("action: giveegg-failed"));
        assertTrue(staffAudit().contains("delivered=1;failed=custom"));
        assertFalse(staffAudit().contains("action: giveegg\n"));
    }

    @Test void providerGiveCommandDeliversCustomEggsExactlyOnce() throws Exception {
        var provider = eggProvider();
        configure("""
                pets:
                  custom: {entity: CAT, egg: 'mmoitems:PETS:CAT_EGG'}
                """);
        var give = PluginCommandUtils.createPluginCommand("mi", provider);
        var requests = new ArrayList<String>();
        give.setExecutor((sender, command, label, args) -> {
            assertSame(server.getConsoleSender(), sender);
            requests.add(String.join(" ", args));
            var egg = runtime.config().type("custom").egg().create();
            assertNotNull(egg); egg.setAmount(Integer.parseInt(args[4]));
            Objects.requireNonNull(server.getPlayerExact(args[3])).getInventory().addItem(egg);
            return true;
        });
        server.getCommandMap().register("mmoitems", give);
        command("egg", "custom", "Owner", "3");
        assertEquals(List.of("give PETS CAT_EGG Owner 3"), requests);
        var egg = owner.getInventory().getItem(0);
        assertNotNull(egg); assertEquals(3, egg.getAmount());
        assertTrue(runtime.config().type("custom").matchesEgg(egg));
        assertNull(owner.getInventory().getItem(1));
        assertTrue(PlainChat.next(staff).contains("Gave 3 egg(s) for 1 configured type(s) to Owner."));
        assertTrue(staffAudit().contains("action: giveegg\n"));
    }

}
