package de.canesell;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.level.GameType;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Unit;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.world.phys.Vec3;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.enchantment.Enchantment;
import net.fabricmc.fabric.api.event.player.PlayerPickItemEvents;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import it.unimi.dsi.fastutil.ints.IntList;
import java.time.LocalDateTime;
import java.time.ZoneId;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.core.Holder;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.entity.ExperienceOrb;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

public class CaneSell implements ModInitializer {
    static class Konto {
        String name = "";
        double geld;
        boolean book;
        boolean bonus;
        boolean afkRank;
        String rank = "";
        boolean afk;
        boolean newYear2027;
        long coins;
        int seenUpdates;
        long daily;
        int streak;
        Map<String, Long> verkauft = new HashMap<>();
    }

    static class Daten {
        Map<String, Konto> spieler = new HashMap<>();
    }

    static class Preise {
        Map<String, Double> preise = new TreeMap<>();
    }

    private static final List<String> KATEGORIEN = List.of("pflanzen", "bloecke", "redstone", "erze",
            "mobdrops", "essen", "holz", "nether", "end", "sonstiges");

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path dir = FabricLoader.getInstance().getConfigDir().resolve("canesell");
    private final Set<Object> hud = Collections.newSetFromMap(new WeakHashMap<>());
    private Preise preise;
    private Preise shop;
    private Daten daten;
    private int ticks;

    @Override
    public void onInitialize() {
        try {
            Files.createDirectories(dir);
            design = Files.exists(dir.resolve("design.on"));
            Path data = dir.resolve("data.json");
            daten = Files.exists(data) ? gson.fromJson(Files.readString(data), Daten.class) : new Daten();
        } catch (IOException e) {
            throw new IllegalStateException("SchmokeySMP konnte nicht laden", e);
        }

        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        initLabels();
        initKeepsake();
        initMarket();
        initAfk();
        initSpawners();
        initTools();

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> {
            dispatcher.register(Commands.literal("sell")
                    .executes(this::sellMenu)
                    .then(Commands.literal("hand").executes(this::hand))
                    .then(Commands.literal("all").executes(this::all)));
            for (String name : List.of("money", "bal")) {
                dispatcher.register(Commands.literal(name).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    msg(p, "Balance: " + money(konto(p).geld));
                    return 1;
                }));
            }
            dispatcher.register(Commands.literal("sellprices").executes(c -> {
                openPrices(c.getSource().getPlayerOrException(), 0);
                return 1;
            }));
            for (String name : List.of("multi", "sellmulti")) {
                dispatcher.register(Commands.literal(name).executes(c -> {
                    openMulti(c.getSource().getPlayerOrException());
                    return 1;
                }));
            }
            dispatcher.register(Commands.literal("worth").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                ItemStack s = p.getMainHandItem();
                if (price(s.getItem()) <= 0) msg(p, "Not sellable.");
                else msg(p, "Each: " + money(price(s.getItem()))
                        + " | Stack: " + money(price(s.getItem()) * s.getCount()));
                return 1;
            }));
            dispatcher.register(Commands.literal("baltop").executes(c -> {
                if (c.getSource().getEntity() instanceof ServerPlayer p) openBaltop(p);
                else for (var e : top()) reply(c, e.getValue().name + ": " + money(e.getValue().geld));
                return 1;
            }));
            dispatcher.register(Commands.literal("pay")
                    .then(Commands.argument("player", StringArgumentType.word())
                            .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                    c.getSource().getOnlinePlayerNames(), builder))
                            .then(Commands.argument("amount", StringArgumentType.word())
                                    .executes(this::pay))));
            dispatcher.register(Commands.literal("afk").executes(c -> {
                toggleAfk(c.getSource().getPlayerOrException());
                return 1;
            }));
            for (String name : List.of("crates", "crate")) {
                dispatcher.register(Commands.literal(name).executes(c -> {
                    openCrates(c.getSource().getPlayerOrException());
                    return 1;
                }));
            }
            dispatcher.register(Commands.literal("ec").executes(this::enderChest));
            dispatcher.register(Commands.literal("guide").executes(c -> {
                give(c.getSource().getPlayerOrException(), guide());
                return 1;
            }));
            dispatcher.register(Commands.literal("daily").executes(c -> {
                openDaily(c.getSource().getPlayerOrException(), -1);
                return 1;
            }));
            for (String name : List.of("updates", "update")) {
                dispatcher.register(Commands.literal(name).executes(c -> {
                    openUpdates(c.getSource().getPlayerOrException());
                    return 1;
                }));
            }
            dispatcher.register(Commands.literal("shop").executes(c -> {
                openShop(c.getSource().getPlayerOrException(), "start");
                return 1;
            }));
            // /schmokeyadmin preis <item> <betrag>, Betrag 0 = nicht verkaufbar
            for (String adminName : List.of("schmokeyadmin", "smokeyadmin", "admin")) {
            dispatcher.register(Commands.literal(adminName)
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .executes(c -> reply(c, "/schmokeyadmin price <item> <amount> (0 removes) | shop <item> <amount> | money add/remove/set <player> <amount> | design | reload | reset"))
                    .then(Commands.literal("price")
                            .then(Commands.argument("item", StringArgumentType.word())
                                    .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0, 1e9))
                                            .executes(this::setPrice))))
                    .then(Commands.literal("shop")
                            .then(Commands.argument("item", StringArgumentType.word())
                                    .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0, 1e12))
                                            .executes(this::setShopPrice))))
                    .then(Commands.literal("design").executes(c -> {
                        design = !design;
                        try {
                            if (design) Files.writeString(dir.resolve("design.on"), "on");
                            else Files.deleteIfExists(dir.resolve("design.on"));
                        } catch (IOException e) {
                            return reply(c, "Could not save: " + e.getMessage());
                        }
                        for (ServerPlayer p : c.getSource().getServer().getPlayerList().getPlayers()) sendPack(p);
                        return reply(c, "Custom menu design " + (design ? "on" : "off"));
                    }))
                    .then(Commands.literal("money")
                            .then(Commands.literal("add")
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                                    c.getSource().getOnlinePlayerNames(), builder))
                                            .then(Commands.argument("amount", StringArgumentType.word())
                                                    .executes(c -> adminMoney(c, "add")))))
                            .then(Commands.literal("remove")
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                                    c.getSource().getOnlinePlayerNames(), builder))
                                            .then(Commands.argument("amount", StringArgumentType.word())
                                                    .executes(c -> adminMoney(c, "remove")))))
                            .then(Commands.literal("set")
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                                    c.getSource().getOnlinePlayerNames(), builder))
                                            .then(Commands.argument("amount", StringArgumentType.word())
                                                    .executes(c -> adminMoney(c, "set"))))))
                    .then(Commands.literal("fireworks").executes(c -> {
                        celebrate(c.getSource().getPlayerOrException());
                        return 1;
                    }))
                    .then(Commands.literal("rocket")
                            .executes(c -> giveRocket(c, c.getSource().getPlayerOrException()))
                            .then(Commands.argument("player", StringArgumentType.word())
                                    .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                            c.getSource().getOnlinePlayerNames(), builder))
                                    .executes(c -> giveRocket(c, c.getSource().getServer().getPlayerList()
                                            .getPlayers().stream()
                                            .filter(p -> p.getScoreboardName()
                                                    .equalsIgnoreCase(StringArgumentType.getString(c, "player")))
                                            .findFirst().orElse(null)))))
                    .then(Commands.literal("invsee")
                            .then(Commands.argument("player", StringArgumentType.word())
                                    .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                            c.getSource().getOnlinePlayerNames(), builder))
                                    .executes(c -> look(c, false))))
                    .then(Commands.literal("ec")
                            .then(Commands.argument("player", StringArgumentType.word())
                                    .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                            c.getSource().getOnlinePlayerNames(), builder))
                                    .executes(c -> look(c, true))))
                    .then(Commands.literal("rank")
                            .then(Commands.literal("give")
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                                    c.getSource().getOnlinePlayerNames(), builder))
                                            .then(Commands.argument("rank", StringArgumentType.word())
                                                    .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                                            RAENGE.keySet(), builder))
                                                    .executes(c -> adminRank(c, true)))))
                            .then(Commands.literal("remove")
                                    .then(Commands.argument("player", StringArgumentType.word())
                                            .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                                    c.getSource().getOnlinePlayerNames(), builder))
                                            .executes(c -> adminRank(c, false)))))
                    .then(Commands.literal("reload").executes(c -> {
                        preise = null;
                        shop = null;
                        return reply(c, "Prices reloaded.");
                    }))
                    .then(Commands.literal("reset").executes(c -> {
                        preise = defaults();
                        save("preise4.json", preise);
                        shop = shopDefaults();
                        save("shop4.json", shop);
                        return reply(c, "Default prices restored.");
                    })));
            }
        });
    }

    private int reply(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSystemMessage(Component.literal(text));
        return 1;
    }

    // Geld aus dem Nichts hinzufügen, entfernen oder setzen, auch für Offline-Spieler
    private int adminMoney(CommandContext<CommandSourceStack> c, String mode) {
        String name = StringArgumentType.getString(c, "player");
        String text = StringArgumentType.getString(c, "amount");
        double amount = text.equals("0") ? 0 : parseAmount(text);
        if (amount < 0) return reply(c, "Invalid amount: " + text);
        ServerPlayer online = c.getSource().getServer().getPlayerList().getPlayers().stream()
                .filter(p -> p.getScoreboardName().equalsIgnoreCase(name)).findFirst().orElse(null);
        Konto k = online != null ? konto(online) : daten.spieler.values().stream()
                .filter(x -> x.name.equalsIgnoreCase(name)).findFirst().orElse(null);
        if (k == null) return reply(c, "Unknown player: " + name);
        double result = switch (mode) {
            case "add" -> k.geld + amount;
            case "remove" -> Math.max(0, k.geld - amount);
            default -> amount;
        };
        k.geld = Math.round(result * 100) / 100.0;
        save("data.json", daten);
        return reply(c, k.name + " now has " + money(k.geld));
    }

    // Inventar oder Enderchest ansehen (Kopie, nichts kann verändert werden)
    private int look(CommandContext<CommandSourceStack> c, boolean ender) throws CommandSyntaxException {
        ServerPlayer admin = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "player");
        ServerPlayer target = c.getSource().getServer().getPlayerList().getPlayers().stream()
                .filter(p -> p.getScoreboardName().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (target == null) return reply(c, "Player not online: " + name);
        int rows = ender ? 3 : 6;
        SimpleContainer box = new SimpleContainer(rows * 9);
        if (ender) {
            for (int i = 0; i < 27; i++) box.setItem(i, target.getEnderChestInventory().getItem(i).copy());
        } else {
            Inventory inv = target.getInventory();
            // oben das Inventar, darunter die Hotbar, ganz unten Rüstung und Zweithand
            for (int i = 9; i < 36; i++) box.setItem(i - 9, inv.getItem(i).copy());
            for (int i = 0; i < 9; i++) box.setItem(27 + i, inv.getItem(i).copy());
            EquipmentSlot[] worn = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                    EquipmentSlot.FEET, EquipmentSlot.OFFHAND};
            for (int i = 0; i < worn.length; i++) box.setItem(45 + i, target.getItemBySlot(worn[i]).copy());
        }
        String heading = target.getScoreboardName() + (ender ? " - Ender Chest" : " - Inventory");
        admin.openMenu(new SimpleMenuProvider((syncId, inv, player) ->
                new InfoMenu(syncId, inv, box, rows, Map.of()), title(heading, rows)));
        return 1;
    }

    private int setPrice(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "item");
        boolean exists = BuiltInRegistries.ITEM.stream().anyMatch(i -> id(i).equals(name));
        if (!exists) return reply(c, "Unknown item: " + name);
        double value = DoubleArgumentType.getDouble(c, "amount");
        preise().preise.put(name, value);
        save("preise4.json", preise);
        return reply(c, name + " now sells for " + money(value));
    }

    // ---------- Preise und Kategorien ----------

    private Preise preise() {
        if (preise != null) return preise;
        Path path = dir.resolve("preise4.json");
        try {
            if (Files.exists(path)) {
                preise = gson.fromJson(Files.readString(path), Preise.class);
                return preise;
            }
        } catch (IOException e) {
            throw new IllegalStateException("preise.json nicht lesbar", e);
        }
        preise = defaults();
        save("preise4.json", preise);
        return preise;
    }

    private static Preise defaults() {
        Preise result = new Preise();
        for (Item item : BuiltInRegistries.ITEM) {
            String n = id(item);
            boolean gesperrt = item == Items.AIR || n.endsWith("spawn_egg") || n.contains("command_block")
                    || n.contains("spawner") || n.startsWith("structure_") || n.startsWith("test_")
                    || List.of("bedrock", "barrier", "light", "jigsaw", "debug_stick", "knowledge_book",
                    "end_portal_frame", "reinforced_deepslate").contains(n);
            // Grundpreis je nach Item verschieden (0,1 bis 0,5 vor dem Mal-10)
            double basis = (1 + Math.floorMod(n.hashCode(), 5)) / 10.0;
            // Stufen, Knöpfe und Stöcke niedrig, damit Craften kein Gewinn-Trick wird
            if (n.endsWith("_slab") || n.endsWith("_button") || n.equals("stick")) basis = 0.1;
            if (!gesperrt) result.preise.put(n, basis);
        }
        String liste = "sugar_cane=8 sugar=1 paper=1 wheat=3 carrot=2 potato=2 beetroot=2 nether_wart=3 "
                + "melon_slice=1 melon=5 pumpkin=4 cactus=2 bamboo=0.5 cobblestone=0.5 stone=0.8 oak_log=2 "
                + "spruce_log=2 birch_log=2 jungle_log=2 acacia_log=2 dark_oak_log=2 cherry_log=2 "
                + "mangrove_log=2 coal=4 coal_block=36 raw_iron=8 iron_ingot=10 iron_block=90 raw_gold=10 "
                + "gold_ingot=12 gold_block=108 emerald=30 emerald_block=270 diamond=80 diamond_block=720 "
                + "netherite_scrap=300 netherite_ingot=1300 rotten_flesh=1 bone=3 string=3 gunpowder=5 "
                + "spider_eye=2 blaze_rod=8 leather=3 beef=2 arrow=0.5 ender_pearl=10 nether_star=5000 "
                + "elytra=3000 totem_of_undying=200 shulker_shell=100 chorus_fruit=1 quartz=3 glowstone_dust=1";
        for (String e : liste.split(" ")) {
            String[] kv = e.split("=");
            if (result.preise.containsKey(kv[0])) result.preise.put(kv[0], Double.parseDouble(kv[1]));
        }
        String selten = "heavy_core=5000 mace=5100 ancient_debris=400 netherite_scrap=450 netherite_ingot=2000 "
                + "netherite_block=18000 netherite_upgrade_smithing_template=500 enchanted_golden_apple=3000 "
                + "golden_apple=100 dragon_egg=20000 dragon_head=1000 wither_skeleton_skull=500 beacon=5100 "
                + "trident=800 heart_of_the_sea=600 echo_shard=150 trial_key=50 ominous_trial_key=150 "
                + "breeze_rod=20 ghast_tear=30 phantom_membrane=10 slime_ball=4 saddle=100 name_tag=100 "
                + "sponge=100 obsidian=5 crying_obsidian=8 amethyst_shard=4 redstone=1 redstone_block=9 "
                + "lapis_lazuli=3 lapis_block=27 copper_ingot=3 copper_block=27 iron_nugget=1 gold_nugget=1.2 "
                + "diamond_ore=90 deepslate_diamond_ore=95 emerald_ore=35 deepslate_emerald_ore=40";
        for (String e : selten.split(" ")) {
            String[] kv = e.split("=");
            if (result.preise.containsKey(kv[0])) result.preise.put(kv[0], Double.parseDouble(kv[1]));
        }
        // Rüstung und Werkzeug: Materialwert mal Anzahl im Rezept
        String[] teile = {"helmet", "chestplate", "leggings", "boots", "sword", "pickaxe", "axe", "shovel",
                "hoe", "spear"};
        int[] anzahl = {5, 8, 7, 4, 2, 3, 3, 1, 2, 1};
        Map<String, Integer> material = Map.of("leather", 3, "copper", 3, "iron", 10, "golden", 12,
                "chainmail", 12, "diamond", 80);
        for (int i = 0; i < teile.length; i++) {
            for (var m : material.entrySet()) {
                String key = m.getKey() + "_" + teile[i];
                if (result.preise.containsKey(key)) result.preise.put(key, (double) m.getValue() * anzahl[i]);
            }
            // Netherite = Diamant-Teil + Barren + Vorlage
            String key = "netherite_" + teile[i];
            if (result.preise.containsKey(key)) result.preise.put(key, 80.0 * anzahl[i] + 2500);
        }
        // Alle Verkaufspreise mal 10
        result.preise.replaceAll((name, value) -> value * 10);
        result.preise.put("name_tag", 50.0);
        return result;
    }

    private double price(Item item) {
        return preise().preise.getOrDefault(id(item), 0.0);
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }

    private static boolean has(String n, String... parts) {
        for (String part : parts) if (n.contains(part)) return true;
        return false;
    }

    private static String category(ItemStack s) {
        String n = id(s.getItem());
        if (has(n, "end_stone", "chorus", "purpur", "shulker", "elytra", "dragon")) return "end";
        if (has(n, "nether_brick", "netherrack", "quartz", "glowstone", "soul_", "blackstone", "basalt",
                "crimson", "warped")) return "nether";
        if (has(n, "redstone", "piston", "repeater", "comparator", "hopper", "observer", "dispenser",
                "dropper", "lever")) return "redstone";
        if (has(n, "diamond", "emerald", "iron_ingot", "iron_block", "iron_nugget", "raw_", "gold_",
                "coal", "lapis", "copper_ingot", "amethyst", "netherite", "_ore")) return "erze";
        if (List.of("bone", "string", "gunpowder", "rotten_flesh", "spider_eye", "blaze_rod", "ender_pearl",
                "slime_ball", "leather", "feather", "ghast_tear", "phantom_membrane").contains(n)) return "mobdrops";
        if (has(n, "sugar_cane", "wheat", "cactus", "bamboo", "sapling", "seeds", "flower", "tulip",
                "dandelion", "poppy", "orchid", "pumpkin", "nether_wart", "vine", "kelp")
                || n.equals("melon")) return "pflanzen";
        if (s.has(DataComponents.FOOD)) return "essen";
        if (has(n, "_log", "_wood", "planks")) return "holz";
        return s.getItem() instanceof BlockItem ? "bloecke" : "sonstiges";
    }

    // Start x1,0, je 10.000 verkaufte Items +0,1, höchstens x3,0
    private static double multi(long sold) {
        return 1.0 + Math.min(20, sold / 10_000) / 10.0;
    }

    // ---------- Verkaufen ----------

    private int sellMenu(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SimpleContainer box = new SimpleContainer(54);
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) -> new SellMenu(syncId, inv, box),
                title("Sell", 6)));
        return 1;
    }

    private class SellMenu extends ChestMenu {
        private final SimpleContainer box;

        SellMenu(int syncId, Inventory inv, SimpleContainer box) {
            super(MenuType.GENERIC_9x6, syncId, inv, box, 6);
            this.box = box;
        }

        @Override
        public void removed(Player player) {
            super.removed(player);
            if (!(player instanceof ServerPlayer p)) return;
            List<ItemStack> items = new ArrayList<>();
            for (int i = 0; i < box.getContainerSize(); i++) items.add(box.getItem(i).copy());
            box.clearContent();
            sell(p, items);
        }
    }

    private int hand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ItemStack s = p.getMainHandItem();
        List<ItemStack> items = new ArrayList<>();
        if (sellable(s)) {
            items.add(s.copy());
            s.setCount(0);
        }
        sell(p, items);
        return 1;
    }

    private int all(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack s : p.getInventory().getNonEquipmentItems()) {
            if (sellable(s)) {
                items.add(s.copy());
                s.setCount(0);
            }
        }
        sell(p, items);
        return 1;
    }

    // Verzauberte, umbenannte oder gefüllte Items werden nicht verkauft.
    private boolean sellable(ItemStack s) {
        return !s.isEmpty()
                && ItemStack.isSameItemSameComponents(clean(s), new ItemStack(s.getItem()))
                && price(s.getItem()) > 0;
    }

    private void sell(ServerPlayer p, List<ItemStack> items) {
        Konto k = konto(p);
        double total = 0;
        long amount = 0;
        Set<String> names = new HashSet<>();
        Map<String, Long> counts = new HashMap<>();
        for (ItemStack s : items) {
            if (s.isEmpty()) continue;
            if (!sellable(s)) {
                p.getInventory().add(s);
                if (!s.isEmpty()) p.level().addFreshEntity(
                        new ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), s));
                continue;
            }
            String cat = category(s);
            total += price(s.getItem()) * s.getCount() * multi(k.verkauft.getOrDefault(cat, 0L));
            amount += s.getCount();
            names.add(new ItemStack(s.getItem()).getHoverName().getString());
            counts.merge(cat, (long) s.getCount(), Long::sum);
        }
        if (amount == 0) {
            p.sendSystemMessage(Component.literal("Nothing sold.").withStyle(ChatFormatting.RED));
            return;
        }
        counts.forEach((cat, n) -> {
            long before = k.verkauft.getOrDefault(cat, 0L);
            if (multi(before + n) > multi(before)) {
                levelUps.put(p.getUUID(), new LevelUp(String.format(Locale.US, "%s is now x%.1f",
                        NAMEN[KATEGORIEN.indexOf(cat)], multi(before + n))));
                sound(p, "minecraft:ui.toast.challenge_complete");
            }
            k.verkauft.merge(cat, n, Long::sum);
        });
        total = Math.round(total * 100) / 100.0;
        k.geld = Math.round((k.geld + total) * 100) / 100.0;
        save("data.json", daten);
        String what = names.size() == 1 ? names.iterator().next() : "Items";
        p.sendSystemMessage(Component.literal("✓ Sale successful! You sold " + amount + "x " + what
                + " for " + money(total) + ".").withStyle(ChatFormatting.GREEN));
        MinecraftServer server = p.level().getServer();
        String n = p.getScoreboardName();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "execute at " + n + " run playsound minecraft:block.note_block.bell player " + n);
    }

    // ---------- Preisliste ----------

    private void openPrices(ServerPlayer p, int page) {
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(i -> price(i) > 0)
                .sorted(Comparator.comparingDouble((Item i) -> price(i)).reversed()).toList();
        int pages = Math.max(1, (items.size() + 44) / 45);
        int current = Math.max(0, Math.min(page, pages - 1));
        SimpleContainer box = new SimpleContainer(54);
        for (int i = 0; i < 45 && current * 45 + i < items.size(); i++) {
            Item item = items.get(current * 45 + i);
            ItemStack s = new ItemStack(item);
            s.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Sells for: " + money(price(item))))));
            box.setItem(i, s);
        }
        box.setItem(45, button("Back"));
        box.setItem(53, button("Next"));
        frame(box);
        if (p.containerMenu instanceof PriceMenu open) {
            refill(open.getContainer(), box);
            open.page = current;
            return;
        }
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) -> new PriceMenu(syncId, inv, box, current),
                title("Sell Prices", 6)));
    }

    private static ItemStack button(String name) {
        ItemStack s = new ItemStack(Items.ARROW);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return s;
    }

    private class PriceMenu extends ChestMenu {
        private int page;

        PriceMenu(int syncId, Inventory inv, SimpleContainer box, int page) {
            super(MenuType.GENERIC_9x6, syncId, inv, box, 6);
            this.page = page;
        }

        // Nur ansehen: nichts kann herausgenommen werden
        @Override
        public void clicked(int slot, int button, ContainerInput input, Player player) {
            sendAllDataToRemote();
            if (player instanceof ServerPlayer p && (slot == 45 || slot == 53)) {
                int next = slot == 45 ? page - 1 : page + 1;
                later.add(() -> openPrices(p, next));
            }
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }

    // ---------- Shop ----------

    private Preise shop() {
        if (shop != null) return shop;
        Path path = dir.resolve("shop4.json");
        try {
            if (Files.exists(path)) {
                shop = gson.fromJson(Files.readString(path), Preise.class);
                return shop;
            }
        } catch (IOException e) {
            throw new IllegalStateException("shop.json nicht lesbar", e);
        }
        shop = shopDefaults();
        save("shop4.json", shop);
        return shop;
    }

    private static Preise shopDefaults() {
        Preise result = new Preise();
        String liste = "bread=10 cooked_beef=20 baked_potato=10 golden_carrot=50 golden_apple=500 "
                + "cooked_chicken=15 cooked_porkchop=20 redstone=5 redstone_torch=10 repeater=25 "
                + "comparator=50 piston=40 sticky_piston=60 hopper=150 observer=50 dispenser=50 "
                + "dropper=30 lever=5 redstone_lamp=40 villager_spawn_egg=2000000 "
                + "rail=20 powered_rail=80 detector_rail=50 activator_rail=50 minecart=60 chest_minecart=80 "
                + "hopper_minecart=220 furnace_minecart=80 tnt_minecart=150 tnt=80 slime_ball=30 "
                + "slime_block=270 honey_block=100 target=40 daylight_detector=60 tripwire_hook=25 "
                + "note_block=30 stone_button=20 stone_pressure_plate=20 iron_door=80 iron_trapdoor=60 "
                + "crafter=200 trapped_chest=50";
        for (String e : liste.split(" ")) {
            String[] kv = e.split("=");
            result.preise.put(kv[0], Double.parseDouble(kv[1]));
        }
        // Shop mal 10, das Villager-Ei bleibt bei 2 Millionen
        result.preise.replaceAll((name, value) -> name.equals("villager_spawn_egg") ? value : value * 10);
        return result;
    }

    private int setShopPrice(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "item");
        boolean spawner = name.startsWith("spawner_") && TYPEN.containsKey(name.substring(8));
        boolean tool = name.startsWith("tool_") && TOOLS.containsKey(name.substring(5));
        if (!spawner && !tool && BuiltInRegistries.ITEM.stream().noneMatch(i -> id(i).equals(name)))
            return reply(c, "Unknown item: " + name);
        double value = DoubleArgumentType.getDouble(c, "amount");
        if (value > 0) shop().preise.put(name, value);
        else shop().preise.remove(name);
        save("shop4.json", shop);
        return reply(c, value > 0 ? name + " costs in the shop: " + money(value) : name + " removed from the shop.");
    }

    private static final Set<String> BLAU = blueBlocks();

    private static Set<String> blueBlocks() {
        Set<String> names = new HashSet<>(List.of("ice", "packed_ice", "blue_ice", "prismarine",
                "prismarine_bricks", "dark_prismarine", "sea_lantern", "warped_planks", "warped_stem",
                "warped_stairs", "warped_slab", "soul_lantern", "blue_candle", "blue_bed"));
        for (String color : List.of("blue", "light_blue", "cyan")) {
            for (String type : List.of("concrete", "concrete_powder", "wool", "terracotta", "glazed_terracotta",
                    "stained_glass", "stained_glass_pane", "carpet")) {
                names.add(color + "_" + type);
            }
        }
        return names;
    }

    private Double buyPrice(Item item) {
        Double value = shop().preise.get(id(item));
        if (value == null && BLAU.contains(id(item))) value = 200.0;
        if (value == null && id(item).equals("redstone_block")) value = 450.0;
        return value == null ? null : Math.max(value, price(item) * 4);
    }

    private static String shopCategory(Item item) {
        if (BLAU.contains(id(item))) return "totch";
        if (id(item).endsWith("spawn_egg")) return "eier";
        return new ItemStack(item).has(DataComponents.FOOD) ? "essen" : "redstone";
    }

    private static ItemStack icon(Item item, String name, String... lines) {
        ItemStack s = new ItemStack(item);
        if (name != null) s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(ChatFormatting.GREEN));
        List<Component> lore = new ArrayList<>();
        for (String line : lines) lore.add(Component.literal(line));
        s.set(DataComponents.LORE, new ItemLore(lore));
        return s;
    }

    // Alle Shop-Seiten nutzen dasselbe 54er-Fenster, so bleibt der Cursor stehen
    private void openShop(ServerPlayer p, String page) {
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        if (page.equals("start")) {
            String[][] links = {{"essen", "Food"}, {"redstone", "Redstone"}, {"eier", "Spawn Eggs"},
                    {"spawner", "Spawners"}, {"tools", "Star Tools"}, {"totch", "TOTCH66"}};
            Item[] icons = {Items.BREAD, Items.REDSTONE, Items.VILLAGER_SPAWN_EGG, Items.SPAWNER,
                    Items.NETHER_STAR, byId("blue_concrete")};
            int[] slots = {20, 22, 24, 30, 32, 40};
            for (int i = 0; i < links.length; i++) {
                String target = links[i][0];
                box.setItem(slots[i], icon(icons[i], links[i][1]));
                clicks.put(slots[i], () -> openShop(p, target));
            }
        } else {
            if (page.equals("tools")) {
                int slot = 11;
                for (var e : TOOLS.entrySet()) {
                    Tool t = e.getValue();
                    String type = e.getKey();
                    double value = toolPrice(type);
                    box.setItem(slot, icon(t.item(), t.name(), t.info(), "Price: " + money(value),
                            "Lasts 48 hours"));
                    clicks.put(slot++, () -> choose(p, t.item(), t.name(), value, page, 0, 64, amount -> {
                        if (affordable(p, value * amount)) for (int i = 0; i < amount; i++) buyTool(p, type);
                    }));
                }
            } else if (page.equals("spawner")) {
                int slot = 10;
                for (var e : TYPEN.entrySet()) {
                    Typ t = e.getValue();
                    String type = e.getKey();
                    double value = spawnerPrice(type);
                    String name = t.name() + "-Spawner";
                    box.setItem(slot, icon(t.icon(), name, "Price: " + money(value)));
                    clicks.put(slot++, () -> choose(p, t.icon(), name, value, page, 0, 64, amount -> {
                        if (affordable(p, value * amount)) for (int i = 0; i < amount; i++) buySpawner(p, type);
                    }));
                }
            } else {
                int slot = 0;
                for (Item item : BuiltInRegistries.ITEM) {
                    Double value = buyPrice(item);
                    if (value == null || !shopCategory(item).equals(page) || slot >= 45) continue;
                    String name = new ItemStack(item).getHoverName().getString();
                    box.setItem(slot, icon(item, null, "Price: " + money(value)));
                    clicks.put(slot++, () -> choose(p, item, name, value, page, 0, 2304,
                            amount -> buy(p, item, amount)));
                }
            }
            box.setItem(49, icon(Items.ARROW, "Back"));
            clicks.put(49, () -> openShop(p, "start"));
        }
        openInfo(p, box, "Shop", clicks);
    }

    private boolean affordable(ServerPlayer p, double total) {
        if (konto(p).geld >= total) return true;
        p.sendSystemMessage(Component.literal("Not enough money: " + money(total) + " needed.")
                .withStyle(ChatFormatting.RED));
        return false;
    }

    // Menge wählen: +1, +10, +64, dann bestätigen oder abbrechen
    private void choose(ServerPlayer p, Item item, String name, double value, String page, int amount,
                        int max, IntConsumer purchase) {
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        box.setItem(13, icon(item, name, "Amount: " + amount, "Total: " + money(value * amount)));
        int[] steps = {1, 10, 64};
        for (int i = 0; i < steps.length; i++) {
            int step = steps[i];
            int slot = 29 + i * 2;
            box.setItem(slot, icon(Items.PAPER, "+" + step));
            clicks.put(slot, () -> choose(p, item, name, value, page, Math.min(max, amount + step),
                    max, purchase));
        }
        box.setItem(40, icon(Items.BARRIER, "Reset amount"));
        clicks.put(40, () -> choose(p, item, name, value, page, 0, max, purchase));
        box.setItem(48, icon(Items.EMERALD_BLOCK, "Confirm", amount + "x for " + money(value * amount)));
        clicks.put(48, () -> {
            if (amount == 0) return;
            purchase.accept(amount);
            choose(p, item, name, value, page, amount, max, purchase);
        });
        box.setItem(50, icon(Items.REDSTONE_BLOCK, "Back"));
        clicks.put(50, () -> openShop(p, page));
        openInfo(p, box, "Shop", clicks);
    }

    private void buy(ServerPlayer p, Item item, int amount) {
        Double value = buyPrice(item);
        if (value == null) return;
        double total = Math.round(value * amount * 100) / 100.0;
        Konto k = konto(p);
        if (k.geld < total) {
            p.sendSystemMessage(Component.literal("Not enough money: " + money(total) + " needed.")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        k.geld = Math.round((k.geld - total) * 100) / 100.0;
        save("data.json", daten);
        for (int i = 0; i < amount; i++) {
            give(p, new ItemStack(item));
        }
        p.sendSystemMessage(Component.literal("✓ Bought: " + amount + "x "
                + new ItemStack(item).getHoverName().getString() + " for " + money(total))
                .withStyle(ChatFormatting.GREEN));
    }

    // ---------- Spawner ----------

    record Typ(String name, Item icon, List<Item> drops) {}

    static class Spawner {
        String typ;
        String owner;
        String welt;
        long pos;
        long zeit;
        int xp;
        int xpRest;
        int stack = 1;
        Map<String, Integer> lager = new TreeMap<>();
    }

    static class SpawnerDaten {
        Map<String, Spawner> liste = new HashMap<>();
    }

    private static final int INTERVALL = 600; // 30 Sekunden
    private static final int MAX_LAGER = 10_000;
    private static final Map<String, Typ> TYPEN = new LinkedHashMap<>();
    static {
        TYPEN.put("skeleton", new Typ("Skeleton", Items.BONE, List.of(Items.BONE, Items.ARROW)));
        TYPEN.put("cow", new Typ("Cow", Items.LEATHER, List.of(Items.LEATHER, Items.BEEF)));
        TYPEN.put("spider", new Typ("Spider", Items.STRING, List.of(Items.STRING, Items.SPIDER_EYE)));
        TYPEN.put("creeper", new Typ("Creeper", Items.GUNPOWDER, List.of(Items.GUNPOWDER)));
        TYPEN.put("blaze", new Typ("Blaze", Items.BLAZE_ROD, List.of(Items.BLAZE_ROD)));
        TYPEN.put("iron_golem", new Typ("Iron Golem", Items.IRON_INGOT, List.of(Items.IRON_INGOT, Items.POPPY)));
        TYPEN.put("zombified_piglin", new Typ("Gold", Items.GOLD_INGOT,
                List.of(Items.GOLD_INGOT, Items.ROTTEN_FLESH)));
    }

    private SpawnerDaten spawner;
    private final Random random = new Random();

    private void initSpawners() {
        try {
            Path path = dir.resolve("spawner.json");
            spawner = Files.exists(path) ? gson.fromJson(Files.readString(path), SpawnerDaten.class)
                    : new SpawnerDaten();
        } catch (IOException e) {
            throw new IllegalStateException("spawner.json nicht lesbar", e);
        }

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!(player instanceof ServerPlayer p) || p.isSpectator()) return InteractionResult.PASS;
            Spawner clicked = spawner.liste.get(key(p, hit.getBlockPos()));
            if (clicked != null) {
                ItemStack inHand = p.getItemInHand(hand);
                CustomData data = inHand.get(DataComponents.CUSTOM_DATA);
                boolean same = data != null
                        && data.copyTag().getStringOr("canesell_spawner", "").equals(clicked.typ);
                if (!clicked.owner.equals(p.getStringUUID())) {
                    msg(p, "This is not your spawner.");
                } else if (p.isShiftKeyDown() && same) {
                    produce(p, clicked); // bisherige Zeit mit alter Anzahl abrechnen
                    clicked.stack++;
                    inHand.shrink(1);
                    save("spawner.json", spawner);
                    msg(p, TYPEN.get(clicked.typ).name() + "-Spawner stacked: x" + clicked.stack);
                } else {
                    openSpawner(p, clicked);
                }
                return InteractionResult.SUCCESS;
            }
            ItemStack held = p.getItemInHand(hand);
            CustomData custom = held.get(DataComponents.CUSTOM_DATA);
            if (custom == null) return InteractionResult.PASS;
            String typ = custom.copyTag().getStringOr("canesell_spawner", "");
            if (!TYPEN.containsKey(typ)) return InteractionResult.PASS;
            BlockPos pos = hit.getBlockPos().relative(hit.getDirection());
            if (!p.mayUseItemAt(pos, hit.getDirection(), held) || !p.level().getBlockState(pos).canBeReplaced()
                    || pos.equals(p.blockPosition()) || pos.equals(p.blockPosition().above())) {
                return InteractionResult.FAIL;
            }
            p.level().setBlockAndUpdate(pos, Blocks.SPAWNER.defaultBlockState());
            Spawner s = new Spawner();
            s.typ = typ;
            s.owner = p.getStringUUID();
            s.welt = p.level().dimension().toString();
            s.pos = pos.asLong();
            s.zeit = now(p);
            spawner.liste.put(key(p, pos), s);
            held.shrink(1);
            save("spawner.json", spawner);
            return InteractionResult.SUCCESS;
        });

        // Abbauen: nur der Besitzer, er bekommt Spawner, Drops und XP zurück
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
            if (!(player instanceof ServerPlayer p)) return true;
            String key = key(p, pos);
            Spawner s = spawner.liste.get(key);
            if (s == null) return true;
            if (!s.owner.equals(p.getStringUUID())) {
                msg(p, "This is not your spawner.");
                return false;
            }
            produce(p, s);
            if (s.lager.values().stream().mapToLong(Integer::longValue).sum() > 2304 || s.xp > 1000) {
                msg(p, "Collect the items and XP first.");
                return false;
            }
            spawner.liste.remove(key);
            p.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            for (int left = s.stack; left > 0; left -= 64) {
                ItemStack back = spawnerItem(s.typ);
                back.setCount(Math.min(64, left));
                give(p, back);
            }
            for (var e : s.lager.entrySet()) {
                Item item = dropItem(s, e.getKey());
                for (int left = e.getValue(); item != null && left > 0; left -= 64) {
                    give(p, new ItemStack(item, Math.min(64, left)));
                }
            }
            giveXp(p, s.xp);
            save("spawner.json", spawner);
            return false;
        });
    }

    private static String key(ServerPlayer p, BlockPos pos) {
        return p.level().dimension().toString() + "|" + pos.asLong();
    }

    private static long now(ServerPlayer p) {
        return p.level().getServer().overworld().getGameTime();
    }

    private static Item dropItem(Spawner s, String name) {
        for (Item item : TYPEN.get(s.typ).drops()) {
            if (id(item).equals(name)) return item;
        }
        return null;
    }

    // Rechnet nach, was seit dem letzten Mal entstanden ist (1 Drop = 1 Level)
    private void produce(ServerPlayer p, Spawner s) {
        long due = (now(p) - s.zeit) / INTERVALL;
        if (due <= 0) return;
        s.zeit += due * INTERVALL;
        int stored = s.lager.values().stream().mapToInt(Integer::intValue).sum();
        List<Item> drops = TYPEN.get(s.typ).drops();
        int cap = (int) Math.min((long) MAX_LAGER * s.stack, 100_000_000L);
        for (long i = 0; i < due && stored < cap; i++) {
            int n = Math.min((1 + random.nextInt(3)) * s.stack, cap - stored);
            s.lager.merge(id(drops.get(random.nextInt(drops.size()))), n, Integer::sum);
            stored += n;
            // alle 6 Drops (3 Minuten) ein Level
            if (++s.xpRest >= 6) {
                s.xpRest = 0;
                s.xp += s.stack;
            }
        }
        save("spawner.json", spawner);
    }

    // XP als Orbs, damit Mending (Reparatur) greift
    private static void giveXp(ServerPlayer p, int levels) {
        int points = 0;
        for (int l = p.experienceLevel; l < p.experienceLevel + levels; l++) {
            points += l >= 30 ? 9 * l - 158 : l >= 15 ? 5 * l - 38 : 2 * l + 7;
        }
        if (points > 0) ExperienceOrb.award(p.level(), p.position(), points);
    }

    private static ItemStack spawnerItem(String typ) {
        ItemStack s = new ItemStack(Items.SPAWNER);
        CompoundTag tag = new CompoundTag();
        tag.putString("canesell_spawner", typ);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.CUSTOM_NAME, Component.literal(TYPEN.get(typ).name() + "-Spawner"));
        return s;
    }

    private void give(ServerPlayer p, ItemStack s) {
        if (sellable(s)) s.set(DataComponents.LORE, priceLore(s));
        p.getInventory().add(s);
        if (!s.isEmpty()) p.level().addFreshEntity(
                new ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), s));
    }

    private double spawnerPrice(String typ) {
        return shop().preise.getOrDefault("spawner_" + typ, 1_000_000.0);
    }

    private void buySpawner(ServerPlayer p, String typ) {
        double value = spawnerPrice(typ);
        Konto k = konto(p);
        if (k.geld < value) {
            p.sendSystemMessage(Component.literal("Not enough money: " + money(value) + " needed.")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        k.geld = Math.round((k.geld - value) * 100) / 100.0;
        save("data.json", daten);
        give(p, spawnerItem(typ));
        p.sendSystemMessage(Component.literal("✓ Bought: " + TYPEN.get(typ).name() + "-Spawner for "
                + money(value)).withStyle(ChatFormatting.GREEN));
    }

    private static final int[] XP_MENGEN = {1, 10, 30, 100};

    private void openSpawner(ServerPlayer p, Spawner s) {
        produce(p, s);
        SimpleContainer box = new SimpleContainer(27);
        int slot = 0;
        for (Item item : TYPEN.get(s.typ).drops()) {
            int n = s.lager.getOrDefault(id(item), 0);
            if (n > 0) box.setItem(slot++, icon(item, null, "Stored: " + n));
        }
        box.setItem(21, icon(Items.CHEST, "Collect items"));
        box.setItem(22, icon(Items.EXPERIENCE_BOTTLE, "Collect all XP", s.xp + " levels", "Max. 1000 per click"));
        for (int i = 0; i < XP_MENGEN.length; i++) {
            box.setItem(23 + i, icon(Items.EXPERIENCE_BOTTLE, "Collect " + XP_MENGEN[i] + " levels",
                    "Stored: " + s.xp));
        }
        frame(box);
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) -> new SpawnerMenu(syncId, inv, box, s),
                title(TYPEN.get(s.typ).name() + "-Spawner x" + s.stack, 3)));
    }

    private class SpawnerMenu extends ChestMenu {
        private final Spawner s;

        SpawnerMenu(int syncId, Inventory inv, SimpleContainer box, Spawner s) {
            super(MenuType.GENERIC_9x3, syncId, inv, box, 3);
            this.s = s;
        }

        @Override
        public void clicked(int slot, int button, ContainerInput input, Player player) {
            sendAllDataToRemote();
            if (!(player instanceof ServerPlayer p) || (slot < 21 || slot > 26)) return;
            if (input != ContainerInput.PICKUP && input != ContainerInput.QUICK_MOVE) return;
            // Spawner könnte inzwischen abgebaut sein
            if (spawner.liste.get(s.welt + "|" + s.pos) != s) return;
            if (slot >= 22) {
                int take = Math.min(s.xp, slot == 22 ? 1000 : XP_MENGEN[slot - 23]);
                giveXp(p, take);
                s.xp -= take;
            } else {
                for (Item item : TYPEN.get(s.typ).drops()) {
                    int left = s.lager.getOrDefault(id(item), 0);
                    while (left > 0) {
                        int n = Math.min(64, left);
                        ItemStack stack = new ItemStack(item, n);
                        p.getInventory().add(stack);
                        left -= n - stack.getCount();
                        if (!stack.isEmpty()) break; // Inventar voll, Rest bleibt
                    }
                    if (left > 0) s.lager.put(id(item), left);
                    else s.lager.remove(id(item));
                }
            }
            save("spawner.json", spawner);
            later.add(() -> openSpawner(p, s));
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }

    // ---------- Star-Tools ----------

    record Tool(String name, Item item, String info) {}

    private static final long LAUFZEIT = 48L * 60 * 60 * 1000;
    private static final Map<String, Tool> TOOLS = new LinkedHashMap<>();
    static {
        TOOLS.put("pickaxe", new Tool("Star-Pickaxe", Items.NETHERITE_PICKAXE, "3x3 | Sneak + right click: Silk Touch"));
        TOOLS.put("shovel", new Tool("Star-Shovel", Items.NETHERITE_SHOVEL, "Digs 3x3"));
        TOOLS.put("axe", new Tool("Star-Axe", Items.NETHERITE_AXE, "Fells trees | Sneak + right click: Silk Touch"));
        TOOLS.put("bucket", new Tool("Star-Bucket", Items.BUCKET, "Removes water and lava (3x3x3)"));
        TOOLS.put("sellaxe", new Tool("Star-Sell-Axe", Items.GOLDEN_AXE, "Break a chest to sell its contents"));
    }

    private boolean busy;

    private static String tool(ItemStack s) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().getStringOr("canesell_tool", "");
    }

    private static long expiry(ItemStack s) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getLongOr("canesell_ende", 0L);
    }

    private static boolean active(ItemStack s, String type) {
        return tool(s).equals(type) && expiry(s) > System.currentTimeMillis();
    }

    private double toolPrice(String type) {
        return shop().preise.getOrDefault("tool_" + type, 2_000_000.0);
    }

    private static void describe(ItemStack s) {
        long minutes = Math.max(0, (expiry(s) - System.currentTimeMillis()) / 60_000);
        ItemLore lore = new ItemLore(List.of(Component.literal(TOOLS.get(tool(s)).info()),
                Component.literal("Time left: " + minutes / 60 + "h " + minutes % 60 + "min")));
        // Nur ändern, wenn nötig, sonst zuckt das Item in der Hand
        if (!lore.equals(s.get(DataComponents.LORE))) s.set(DataComponents.LORE, lore);
    }

    private void buyTool(ServerPlayer p, String type) {
        double value = toolPrice(type);
        Konto k = konto(p);
        if (k.geld < value) {
            p.sendSystemMessage(Component.literal("Not enough money: " + money(value) + " needed.")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        k.geld = Math.round((k.geld - value) * 100) / 100.0;
        save("data.json", daten);
        Tool t = TOOLS.get(type);
        ItemStack s = toolItem(type);
        give(p, s);
        p.sendSystemMessage(Component.literal("✓ Bought: " + t.name() + " for " + money(value))
                .withStyle(ChatFormatting.GREEN));
    }

    private static ItemStack toolItem(String type) {
        Tool t = TOOLS.get(type);
        ItemStack s = new ItemStack(t.item());
        CompoundTag tag = new CompoundTag();
        tag.putString("canesell_tool", type);
        tag.putLong("canesell_ende", System.currentTimeMillis() + LAUFZEIT);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.CUSTOM_NAME, Component.literal(t.name()).withStyle(ChatFormatting.GOLD));
        if (!type.equals("bucket")) s.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
        s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        describe(s);
        return s;
    }

    private void updateTools(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (tool(s).isEmpty()) continue;
            if (expiry(s) <= System.currentTimeMillis()) {
                msg(p, "Your " + TOOLS.get(tool(s)).name() + " has expired.");
                inv.setItem(i, ItemStack.EMPTY);
            } else {
                CompoundTag tag = s.get(DataComponents.CUSTOM_DATA).copyTag();
                if (tag.getStringOr("canesell_ench", "").isEmpty()) {
                    enchantFully(p, s);
                    tag.putString("canesell_ench", "1");
                    s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
                }
                describe(s);
            }
        }
    }

    private void initTools() {
        UseItemCallback.EVENT.register((player, world, hand) -> player instanceof ServerPlayer p
                ? useTool(p, hand) : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> player instanceof ServerPlayer p
                ? useTool(p, hand) : InteractionResult.PASS);
        // Kühe melken würde den Star-Bucket verbrauchen
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                tool(player.getItemInHand(hand)).equals("bucket") ? InteractionResult.FAIL : InteractionResult.PASS);

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
            if (!(player instanceof ServerPlayer p) || !active(p.getMainHandItem(), "sellaxe")) return true;
            if (!(entity instanceof ChestBlockEntity) && !(entity instanceof BarrelBlockEntity)) return true;
            Container chest = (Container) entity;
            List<ItemStack> sold = new ArrayList<>();
            boolean rest = false;
            for (int i = 0; i < chest.getContainerSize(); i++) {
                ItemStack s = chest.getItem(i);
                if (sellable(s)) {
                    sold.add(s.copy());
                    chest.setItem(i, ItemStack.EMPTY);
                } else if (!s.isEmpty()) {
                    rest = true;
                }
            }
            chest.setChanged();
            if (!sold.isEmpty()) sell(p, sold);
            return !rest; // Kiste bleibt stehen, solange Unverkäufliches drin ist
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
            if (busy || !(player instanceof ServerPlayer p)) return;
            ItemStack held = p.getMainHandItem();
            busy = true;
            try {
                if (active(held, "pickaxe") && state.is(BlockTags.MINEABLE_WITH_PICKAXE)) area(p, pos, "pickaxe");
                if (active(held, "shovel") && state.is(BlockTags.MINEABLE_WITH_SHOVEL)) area(p, pos, "shovel");
                if (active(held, "axe") && state.is(BlockTags.LOGS)) fell(p, pos);
            } finally {
                busy = false;
            }
        });
    }

    private InteractionResult useTool(ServerPlayer p, InteractionHand hand) {
        ItemStack s = p.getItemInHand(hand);
        String type = tool(s);
        if (p.isSpectator() || type.isEmpty() || !active(s, type)) return InteractionResult.PASS;
        if (type.equals("bucket")) {
            scoop(p, s);
            return InteractionResult.SUCCESS;
        }
        if (!p.isShiftKeyDown() || !(type.equals("pickaxe") || type.equals("axe"))) return InteractionResult.PASS;
        var registry = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Holder<Enchantment> silk = registry.getOrThrow(Enchantments.SILK_TOUCH);
        Holder<Enchantment> fortune = registry.getOrThrow(Enchantments.FORTUNE);
        boolean on = !s.getEnchantments().keySet().contains(silk);
        EnchantmentHelper.updateEnchantments(s, list -> {
            list.removeIf(h -> h.is(Enchantments.SILK_TOUCH) || h.is(Enchantments.FORTUNE));
            list.set(on ? silk : fortune, on ? 1 : 3);
        });
        msg(p, on ? "Silk Touch on" : "Silk Touch off (Fortune III)");
        return InteractionResult.SUCCESS;
    }

    private void scoop(ServerPlayer p, ItemStack bucket) {
        if (!(p.pick(5.0, 0f, true) instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) return;
        for (BlockPos pos : BlockPos.betweenClosed(hit.getBlockPos().offset(-1, -1, -1),
                hit.getBlockPos().offset(1, 1, 1))) {
            var state = p.level().getBlockState(pos);
            if ((state.is(Blocks.WATER) || state.is(Blocks.LAVA))
                    && p.mayUseItemAt(pos, Direction.UP, bucket)) {
                p.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
        }
    }

    // 3x3 in der Ebene, auf die der Spieler schaut
    private void area(ServerPlayer p, BlockPos center, String type) {
        var tag = type.equals("pickaxe") ? BlockTags.MINEABLE_WITH_PICKAXE : BlockTags.MINEABLE_WITH_SHOVEL;
        boolean flat = Math.abs(p.getXRot()) > 45;
        Direction side = p.getDirection().getClockWise();
        Direction up = flat ? p.getDirection() : Direction.UP;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos pos = center.relative(side, a).relative(up, b);
                var state = p.level().getBlockState(pos);
                if (!pos.equals(center) && state.is(tag) && !state.hasBlockEntity()
                        && state.getDestroySpeed(p.level(), pos) >= 0) {
                    p.gameMode.destroyBlock(pos);
                }
            }
        }
    }

    // Stämme und natürliche Blätter. Ohne natürliche Blätter passiert nichts (schützt Häuser).
    private void fell(ServerPlayer p, BlockPos start) {
        Map<BlockPos, Integer> found = new LinkedHashMap<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        found.put(start, 0);
        queue.add(start);
        boolean leaves = false;
        while (!queue.isEmpty() && found.size() < 500) {
            BlockPos from = queue.poll();
            int depth = found.get(from);
            for (BlockPos near : BlockPos.betweenClosed(from.offset(-1, -1, -1), from.offset(1, 1, 1))) {
                BlockPos pos = near.immutable();
                if (found.containsKey(pos)) continue;
                var state = p.level().getBlockState(pos);
                boolean leaf = state.is(BlockTags.LEAVES) && state.hasProperty(LeavesBlock.PERSISTENT)
                        && !state.getValue(LeavesBlock.PERSISTENT);
                // Stämme nur von Stämmen aus, sonst springt es zum Nachbarbaum
                boolean log = depth == 0 && state.is(BlockTags.LOGS);
                if (log || (leaf && depth < 4)) {
                    found.put(pos, log ? 0 : depth + 1);
                    queue.add(pos);
                    leaves |= leaf;
                }
            }
        }
        if (!leaves) return;
        found.remove(start);
        found.keySet().forEach(p.gameMode::destroyBlock);
    }

    // ---------- Menüs: Sellmulti und Baltop ----------

    private static final String[] NAMEN = {"Plants", "Blocks", "Redstone", "Ores & Minerals",
            "Mob Drops", "Food", "Wood", "Nether", "End", "Other"};
    private static final Item[] SYMBOLE = {Items.SUGAR_CANE, Items.STONE, Items.REDSTONE, Items.DIAMOND,
            Items.BONE, Items.BREAD, Items.OAK_LOG, Items.NETHERRACK, Items.END_STONE, Items.CHEST};

    // Zwei mittige Reihen mit je fünf Kategorien
    private void openMulti(ServerPlayer p) {
        SimpleContainer box = new SimpleContainer(27);
        Map<Integer, Runnable> clicks = new HashMap<>();
        for (int i = 0; i < KATEGORIEN.size(); i++) {
            int slot = (i < 5 ? 2 : 11) + i % 5;
            int index = i;
            box.setItem(slot, icon(SYMBOLE[i], NAMEN[i], "Click for details"));
            clicks.put(slot, () -> openDetail(p, index));
        }
        openInfo(p, box, "Your Sell Multipliers", clicks);
    }

    private void openDetail(ServerPlayer p, int i) {
        long n = konto(p).verkauft.getOrDefault(KATEGORIEN.get(i), 0L);
        String next = n >= 200_000 ? "Maximum reached"
                : String.format(Locale.US, "%,d more for x%.1f", 10_000 - n % 10_000, multi(n) + 0.1);
        SimpleContainer box = new SimpleContainer(27);
        box.setItem(11, icon(Items.EMERALD, String.format(Locale.US, "Multi: x%.1f", multi(n))));
        box.setItem(13, icon(SYMBOLE[i], String.format(Locale.US, "Sold: %,d", n)));
        box.setItem(15, icon(Items.EXPERIENCE_BOTTLE, next));
        box.setItem(22, icon(Items.ARROW, "Back"));
        openInfo(p, box, NAMEN[i], Map.of(22, () -> openMulti(p)));
    }

    private List<Map.Entry<String, Konto>> top() {
        return daten.spieler.entrySet().stream()
                .sorted(Comparator.comparingDouble((Map.Entry<String, Konto> e) -> e.getValue().geld).reversed())
                .limit(10).toList();
    }

    private void openBaltop(ServerPlayer p) {
        openBaltop(p, 0);
    }

    // Eine Spalte in der Mitte, Platz 1 oben, fünf Plätze pro Seite
    private void openBaltop(ServerPlayer p, int page) {
        SimpleContainer box = new SimpleContainer(54);
        List<Map.Entry<String, Konto>> list = top();
        for (int row = 0; row < 5 && page * 5 + row < list.size(); row++) {
            var e = list.get(page * 5 + row);
            ItemStack head = icon(Items.PLAYER_HEAD, "#" + (page * 5 + row + 1) + " " + e.getValue().name,
                    money(e.getValue().geld));
            head.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(UUID.fromString(e.getKey())));
            box.setItem(row * 9 + 4, head);
        }
        box.setItem(49, icon(Items.ARROW, page == 0 ? "Ranks 6-10" : "Ranks 1-5"));
        openInfo(p, box, "Baltop", Map.of(49, () -> openBaltop(p, 1 - page)));
    }

    private void openInfo(ServerPlayer p, SimpleContainer box, String title, Map<Integer, Runnable> clicks) {
        int rows = box.getContainerSize() / 9;
        frame(box);
        if (p.containerMenu instanceof InfoMenu open && open.getContainer().getContainerSize() == box.getContainerSize()) {
            refill(open.getContainer(), box);
            open.clicks = clicks;
            return;
        }
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) -> new InfoMenu(syncId, inv, box, rows, clicks),
                title(title, rows)));
    }

    // Nichts kann herausgenommen werden, nur Knöpfe reagieren
    private class InfoMenu extends ChestMenu {
        private Map<Integer, Runnable> clicks;
        private boolean used;

        InfoMenu(int syncId, Inventory inv, SimpleContainer box, int rows, Map<Integer, Runnable> clicks) {
            super(rows == 6 ? MenuType.GENERIC_9x6 : MenuType.GENERIC_9x3, syncId, inv, box, rows);
            this.clicks = clicks;
        }

        @Override
        public void clicked(int slot, int button, ContainerInput input, Player player) {
            sendAllDataToRemote();
            if (used || !(player instanceof ServerPlayer p) || !clicks.containsKey(slot)) return;
            if (input != ContainerInput.PICKUP && input != ContainerInput.QUICK_MOVE) return;
            used = true; // jeder Knopf zählt nur einmal, keine Doppelkäufe
            Runnable action = clicks.get(slot);
            later.add(() -> {
                action.run();
                used = false;
            });
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }

    // ---------- Pay und Daily Reward ----------

    private int pay(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer from = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "player");
        ServerPlayer to = c.getSource().getServer().getPlayerList().getPlayers().stream()
                .filter(p -> p.getScoreboardName().equalsIgnoreCase(name)).findFirst().orElse(null);
        double amount = parseAmount(StringArgumentType.getString(c, "amount"));
        if (amount < 1) {
            msg(from, "Invalid amount. Examples: 500, 10k, 2.5m");
            return 0;
        }
        if (to == null || to == from) {
            msg(from, to == null ? "Player not online: " + name : "You cannot pay yourself.");
            return 0;
        }
        Konto sender = konto(from);
        if (sender.geld < amount) {
            from.sendSystemMessage(Component.literal("Not enough money.").withStyle(ChatFormatting.RED));
            return 0;
        }
        Konto receiver = konto(to);
        sender.geld = Math.round((sender.geld - amount) * 100) / 100.0;
        receiver.geld = Math.round((receiver.geld + amount) * 100) / 100.0;
        save("data.json", daten);
        from.sendSystemMessage(Component.literal("✓ You paid " + to.getScoreboardName() + " " + money(amount))
                .withStyle(ChatFormatting.GREEN));
        to.sendSystemMessage(Component.literal("✓ " + from.getScoreboardName() + " paid you " + money(amount))
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }

    // Alle 24 Stunden eine Belohnung. Der Fortschritt zählt Abholungen und verfällt nicht.
    private void claim(ServerPlayer p) {
        Konto k = konto(p);
        long day = 24L * 60 * 60 * 1000;
        long since = System.currentTimeMillis() - k.daily;
        if (since < day) {
            long minutes = (day - since) / 60_000;
            msg(p, "Next daily reward in " + minutes / 60 + "h " + minutes % 60 + "min");
            return;
        }
        k.streak++;
        k.daily = System.currentTimeMillis();
        int d = (k.streak - 1) % 365 + 1; // nach 365 Tagen beginnt der Plan neu
        String reward = reward(p, k, d);
        save("data.json", daten);
        int next = Math.min(365, (d / 30 + 1) * 30);
        p.sendSystemMessage(Component.literal("✓ Day " + d + ": " + reward).withStyle(ChatFormatting.GREEN));
        if (next > d) msg(p, "Next big reward on day " + next);
    }

    private String reward(ServerPlayer p, Konto k, int d) {
        if (d == 365) {
            k.geld += 5_000_000;
            return "YEAR REWARD! " + money(5_000_000) + ", " + items(p, Items.NETHERITE_BLOCK, 4)
                    + " and " + items(p, Items.BEACON, 1);
        }
        if (d % 30 == 0) {
            // abwechselnd Spawner (Tag 30, 90, ...) und Star-Tool (Tag 60, 120, ...)
            int month = d / 30;
            if (month % 2 == 1) {
                String type = List.copyOf(TYPEN.keySet()).get(month / 2 % TYPEN.size());
                give(p, spawnerItem(type));
                return TYPEN.get(type).name() + "-Spawner";
            }
            String type = List.copyOf(TOOLS.keySet()).get((month / 2 - 1) % TOOLS.size());
            give(p, toolItem(type));
            return TOOLS.get(type).name() + " (48 hours)";
        }
        if (d % 100 == 0) return items(p, Items.NETHERITE_INGOT, 8);
        if (d % 7 == 0) {
            // Wochenbelohnung per Zufall: 2M, ein Spawner oder ein Star-Tool
            int pick = random.nextInt(3);
            if (pick == 0) {
                k.geld += 2_000_000;
                return "WEEKLY JACKPOT! " + money(2_000_000);
            }
            if (pick == 1) {
                String type = List.copyOf(TYPEN.keySet()).get(random.nextInt(TYPEN.size()));
                give(p, spawnerItem(type));
                return "WEEKLY JACKPOT! " + TYPEN.get(type).name() + "-Spawner";
            }
            String type = List.copyOf(TOOLS.keySet()).get(random.nextInt(TOOLS.size()));
            give(p, toolItem(type));
            return "WEEKLY JACKPOT! " + TOOLS.get(type).name() + " (48 hours)";
        }
        return switch (d % 6) {
            case 1 -> items(p, Items.IRON_INGOT, 64);
            case 3 -> items(p, Items.EMERALD, 32);
            case 4 -> items(p, Items.DIAMOND, 12);
            case 5 -> items(p, Items.NETHERITE_INGOT, 1);
            default -> {
                // Geld wächst jeden Monat um 2K
                double amount = 25_000 + 10_000 * (d / 30);
                k.geld += amount;
                yield money(amount);
            }
        };
    }

    private String items(ServerPlayer p, Item item, int amount) {
        for (int left = amount; left > 0; left -= 64) give(p, new ItemStack(item, Math.min(64, left)));
        return amount + "x " + new ItemStack(item).getHoverName().getString();
    }

    // ---------- Crates ----------

    record Gewinn(String name, Item icon, int chance, Consumer<ServerPlayer> give) {}

    record Crate(String name, Item icon, int cost, List<Gewinn> wins) {}

    private Gewinn moneyWin(int chance, double amount) {
        return new Gewinn(money(amount), Items.EMERALD, chance, p -> {
            konto(p).geld += amount;
            save("data.json", daten);
        });
    }

    private Gewinn itemWin(int chance, Item item, int amount) {
        return new Gewinn(amount + "x " + new ItemStack(item).getHoverName().getString(), item, chance,
                p -> items(p, item, amount));
    }

    private Gewinn spawnerWin(int chance, int amount) {
        return new Gewinn(amount + "x random Spawner", Items.SPAWNER, chance, p -> {
            List<String> types = List.copyOf(TYPEN.keySet());
            for (int i = 0; i < amount; i++) give(p, spawnerItem(types.get(random.nextInt(types.size()))));
        });
    }

    private Gewinn rankWin(int chance) {
        return new Gewinn("AFK Rank", Items.NAME_TAG, chance, p -> {
            Konto k = konto(p);
            if (k.afkRank) {
                k.coins += 500;
                msg(p, "You already have the AFK rank: 500 coins instead.");
            } else {
                k.afkRank = true;
                applyRank(p.level().getServer(), k);
                msg(p, "You got the AFK rank! Use /ec to open your ender chest.");
            }
            save("data.json", daten);
        });
    }

    record Rang(String team, String prefix, ChatFormatting color) {}

    // Teamnamen sortieren zugleich die Tab-Liste: Owner ganz oben
    private static final Map<String, Rang> RAENGE = new LinkedHashMap<>();
    static {
        RAENGE.put("owner", new Rang("rank_a_owner", "[Owner] ", ChatFormatting.RED));
        RAENGE.put("admin", new Rang("rank_b_admin", "[Admin] ", ChatFormatting.GOLD));
        RAENGE.put("mod", new Rang("rank_c_mod", "[Mod] ", ChatFormatting.GREEN));
        RAENGE.put("vip", new Rang("rank_d_vip", "[VIP] ", ChatFormatting.LIGHT_PURPLE));
        RAENGE.put("afk", new Rang("rank_e_afk", "[AFK] ", ChatFormatting.AQUA));
    }

    private static boolean hasRank(Konto k) {
        return k.afkRank || (k.rank != null && !k.rank.isEmpty());
    }

    // Vanilla-Team: der Prefix erscheint in Chat, Tab-Liste und über dem Kopf
    private void applyRank(MinecraftServer server, Konto k) {
        var board = server.getScoreboard();
        String key = k.rank != null && RAENGE.containsKey(k.rank) ? k.rank : k.afkRank ? "afk" : "";
        Rang r = RAENGE.get(key);
        if (r == null) {
            PlayerTeam old = board.getPlayersTeam(k.name);
            if (old != null && old.getName().startsWith("rank_")) board.removePlayerFromTeam(k.name, old);
            return;
        }
        PlayerTeam team = board.getPlayerTeam(r.team());
        if (team == null) {
            team = board.addPlayerTeam(r.team());
            team.setSeeFriendlyInvisibles(false);
        }
        team.setPlayerPrefix(Component.literal(r.prefix()).withStyle(r.color(), ChatFormatting.BOLD));
        board.addPlayerToTeam(k.name, team);
    }

    // /admin rank give <player> <rank> und /admin rank remove <player>
    private int adminRank(CommandContext<CommandSourceStack> c, boolean give) {
        String name = StringArgumentType.getString(c, "player");
        String rank = give ? StringArgumentType.getString(c, "rank").toLowerCase(Locale.ROOT) : "";
        if (give && !RAENGE.containsKey(rank)) return reply(c, "Ranks: " + String.join(", ", RAENGE.keySet()));
        ServerPlayer online = c.getSource().getServer().getPlayerList().getPlayers().stream()
                .filter(p -> p.getScoreboardName().equalsIgnoreCase(name)).findFirst().orElse(null);
        Konto k = online != null ? konto(online) : daten.spieler.values().stream()
                .filter(x -> x.name.equalsIgnoreCase(name)).findFirst().orElse(null);
        if (k == null) return reply(c, "Unknown player: " + name);
        if (!give) {
            k.rank = "";
            k.afkRank = false;
        } else if (rank.equals("afk")) {
            k.afkRank = true;
        } else {
            k.rank = rank;
        }
        applyRank(c.getSource().getServer(), k);
        save("data.json", daten);
        return reply(c, k.name + (give ? " got the rank " + rank + "." : " has no rank now."));
    }

    // Team-Spectator erscheint für andere in der Tab-Liste wie ein normaler Spieler
    private void hideSpectators(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isSpectator()) continue;
            String rank = konto(p).rank;
            if (!"owner".equals(rank) && !"admin".equals(rank) && !"mod".equals(rank)) continue;
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
            buf.writeEnumSet(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE),
                    ClientboundPlayerInfoUpdatePacket.Action.class);
            buf.writeVarInt(1);
            buf.writeUUID(p.getUUID());
            buf.writeVarInt(GameType.SURVIVAL.getId());
            var packet = ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buf);
            buf.release();
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                if (other != p) other.connection.send(packet);
            }
        }
    }

    private int enderChest(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!hasRank(konto(p))) {
            msg(p, "You need the AFK rank for /ec. Win it in /crates.");
            return 0;
        }
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) ->
                ChestMenu.threeRows(syncId, inv, p.getEnderChestInventory()), Component.literal("Ender Chest")));
        return 1;
    }

    private Gewinn toolWin(int chance) {
        return new Gewinn("Random Star Tool", Items.NETHERITE_PICKAXE, chance, p -> {
            List<String> types = List.copyOf(TOOLS.keySet());
            give(p, toolItem(types.get(random.nextInt(types.size()))));
        });
    }

    record Zauber(ResourceKey<Enchantment> key, int level) {}

    private ItemStack gear(ServerPlayer p, Item item, String name, Zauber... list) {
        ItemStack s = new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(ChatFormatting.GOLD));
        var registry = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (Zauber z : list) s.enchant(registry.getOrThrow(z.key()), z.level());
        enchantFully(p, s);
        return s;
    }

    // Alles, was auf das Item passt, auf höchster Stufe (keine Flüche)
    private void enchantFully(ServerPlayer p, ItemStack s) {
        var registry = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        List<Holder<Enchantment>> all = new ArrayList<>();
        // Bei Verzauberungen, die sich ausschließen, gewinnen diese
        for (var key : List.of(Enchantments.PROTECTION, Enchantments.SHARPNESS, Enchantments.FORTUNE,
                Enchantments.LOOTING, Enchantments.DENSITY, Enchantments.DEPTH_STRIDER)) {
            all.add(registry.getOrThrow(key));
        }
        registry.listElements().forEach(all::add);
        for (Holder<Enchantment> h : all) {
            if (h.is(EnchantmentTags.CURSE) || !h.value().canEnchant(s)) continue;
            var present = s.getEnchantments().keySet();
            if (present.contains(h) || !EnchantmentHelper.isEnchantmentCompatible(present, h)) continue;
            s.enchant(h, h.value().getMaxLevel());
        }
    }

    private Gewinn gearWin(int chance, Item item, String name, Zauber... list) {
        return new Gewinn(name, item, chance, p -> give(p, gear(p, item, name, list)));
    }

    private Gewinn armorWin(int chance, String name, List<Item> set, Zauber... list) {
        return new Gewinn(name, set.get(1), chance, p -> {
            for (Item part : set) give(p, gear(p, part, name, list));
        });
    }

    // Die Chancen jeder Crate ergeben zusammen 100
    private List<Crate> crates() {
        Zauber unbreaking = new Zauber(Enchantments.UNBREAKING, 3);
        Zauber mending = new Zauber(Enchantments.MENDING, 1);
        Zauber efficiency = new Zauber(Enchantments.EFFICIENCY, 5);
        Zauber protection = new Zauber(Enchantments.PROTECTION, 4);
        Zauber fortune = new Zauber(Enchantments.FORTUNE, 3);
        Zauber sharpness = new Zauber(Enchantments.SHARPNESS, 5);
        Zauber looting = new Zauber(Enchantments.LOOTING, 3);
        List<Item> diamond = List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE,
                Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS);
        List<Item> netherite = List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE,
                Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);
        return List.of(
                new Crate("Common Crate", byId("white_shulker_box"), 60, List.of(
                        moneyWin(29, 10_000), rankWin(1), moneyWin(10, 50_000),
                        gearWin(20, Items.DIAMOND_HOE, "Farmer's Hoe", efficiency, unbreaking),
                        gearWin(18, Items.IRON_PICKAXE, "Lucky Pickaxe", efficiency, fortune),
                        gearWin(10, Items.IRON_CHESTPLATE, "Guard Plate", protection, unbreaking),
                        itemWin(10, Items.GOLDEN_APPLE, 8), toolWin(2))),
                new Crate("Rare Crate", byId("blue_shulker_box"), 180, List.of(
                        moneyWin(29, 100_000), rankWin(1), moneyWin(12, 500_000),
                        armorWin(18, "Knight Armor", diamond, protection, unbreaking),
                        gearWin(18, Items.DIAMOND_AXE, "Lumber King", efficiency, sharpness, unbreaking),
                        gearWin(14, Items.DIAMOND_SWORD, "Hunter Blade", sharpness, looting),
                        spawnerWin(5, 1), toolWin(3))),
                new Crate("Epic Crate", byId("purple_shulker_box"), 420, List.of(
                        moneyWin(29, 500_000), rankWin(1), moneyWin(5, 2_000_000),
                        gearWin(15, Items.NETHERITE_SWORD, "Reaper", sharpness, looting, unbreaking, mending),
                        gearWin(10, Items.NETHERITE_PICKAXE, "Deep Digger", efficiency, fortune, unbreaking, mending),
                        itemWin(10, Items.ENCHANTED_GOLDEN_APPLE, 3),
                        spawnerWin(15, 1), toolWin(15))),
                new Crate("Legendary Crate", byId("yellow_shulker_box"), 900, List.of(
                        moneyWin(29, 2_000_000), rankWin(1), moneyWin(8, 10_000_000),
                        armorWin(17, "Emperor Armor", netherite, protection, unbreaking, mending),
                        gearWin(10, Items.ELYTRA, "Phoenix Wings", unbreaking, mending),
                        gearWin(5, Items.MACE, "Thunder Mace", unbreaking, mending),
                        spawnerWin(15, 2), toolWin(15))));
    }

    private void openCrates(ServerPlayer p) {
        SimpleContainer box = new SimpleContainer(27);
        Map<Integer, Runnable> clicks = new HashMap<>();
        List<Crate> list = crates();
        for (int i = 0; i < list.size(); i++) {
            Crate c = list.get(i);
            int slot = 10 + i * 2;
            box.setItem(slot, icon(c.icon(), c.name(), "Cost: " + c.cost() + " coins", "Click to see prizes"));
            clicks.put(slot, () -> openCrate(p, c));
        }
        box.setItem(22, icon(Items.GOLD_NUGGET, "Your coins: " + konto(p).coins));
        openInfo(p, box, "Crates", clicks);
    }

    private void openCrate(ServerPlayer p, Crate c) {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < c.wins().size(); i++) {
            Gewinn g = c.wins().get(i);
            box.setItem(10 + i, icon(g.icon(), g.name(), "Chance: " + g.chance() + "%"));
        }
        box.setItem(18, icon(Items.ARROW, "Back"));
        box.setItem(22, icon(Items.EMERALD_BLOCK, "Open " + c.name(), "Cost: " + c.cost() + " coins",
                "You have: " + konto(p).coins));
        openInfo(p, box, c.name(), Map.of(18, () -> openCrates(p), 22, () -> spin(p, c)));
    }

    private Gewinn roll(Crate c) {
        int r = random.nextInt(100);
        for (Gewinn g : c.wins()) {
            r -= g.chance();
            if (r < 0) return g;
        }
        return c.wins().get(0);
    }

    private void spin(ServerPlayer p, Crate c) {
        Konto k = konto(p);
        if (k.coins < c.cost()) {
            p.sendSystemMessage(Component.literal("Not enough coins.").withStyle(ChatFormatting.RED));
            return;
        }
        k.coins -= c.cost();
        save("data.json", daten);
        SimpleContainer box = new SimpleContainer(27);
        box.setItem(4, icon(Items.HOPPER, "Your prize"));
        frame(box);
        List<Gewinn> strip = new ArrayList<>();
        for (int i = 0; i < SCHRITTE + 9; i++) strip.add(roll(c));
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) -> new SpinMenu(syncId, inv, box, strip),
                title(c.name(), 3)));
    }

    private static final int SCHRITTE = 35;

    private void sound(ServerPlayer p, String sound) {
        MinecraftServer server = p.level().getServer();
        String n = p.getScoreboardName();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "execute at " + n + " run playsound " + sound + " player " + n);
    }

    // Die mittlere Reihe läuft durch und wird langsamer. Der Gewinn steht am Ende in der Mitte.
    private class SpinMenu extends ChestMenu {
        private final SimpleContainer box;
        private final List<Gewinn> strip;
        private int step;
        private int wait;
        private boolean paid;

        SpinMenu(int syncId, Inventory inv, SimpleContainer box, List<Gewinn> strip) {
            super(MenuType.GENERIC_9x3, syncId, inv, box, 3);
            this.box = box;
            this.strip = strip;
            draw();
        }

        private void draw() {
            for (int i = 0; i < 9; i++) {
                Gewinn g = strip.get(step + i);
                box.setItem(9 + i, icon(g.icon(), g.name()));
            }
        }

        void tick(ServerPlayer p) {
            if (paid || --wait > 0) return;
            if (step < SCHRITTE) {
                step++;
                wait = step < 20 ? 2 : step < 30 ? 4 : 8;
                draw();
                sound(p, "minecraft:block.note_block.hat");
            } else {
                pay(p);
                sound(p, "minecraft:entity.player.levelup");
            }
        }

        // Gewinn genau einmal auszahlen
        private void pay(ServerPlayer p) {
            if (paid) return;
            paid = true;
            Gewinn win = strip.get(SCHRITTE + 4);
            win.give().accept(p);
            p.sendSystemMessage(Component.literal("✓ You won: " + win.name()).withStyle(ChatFormatting.GREEN));
        }

        // Wer früher schließt oder rausgeht, bekommt den Gewinn sofort
        @Override
        public void removed(Player player) {
            super.removed(player);
            if (player instanceof ServerPlayer p) pay(p);
        }

        @Override
        public void clicked(int slot, int button, ContainerInput input, Player player) {
            sendAllDataToRemote();
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }

    // ---------- AFK und Coins ----------

    static class Afk {
        ServerPlayer player;
        Vec3 start;
        int ticks;
    }

    private final Map<UUID, Afk> afk = new HashMap<>();
    private final Map<UUID, Long> lastHurt = new HashMap<>();

    private void toggleAfk(ServerPlayer p) {
        if (afk.containsKey(p.getUUID())) {
            endAfk(p);
            return;
        }
        // nicht als Fluchtweg aus einem Kampf nutzbar
        if (System.currentTimeMillis() - lastHurt.getOrDefault(p.getUUID(), 0L) < 10_000) {
            msg(p, "You took damage recently. Wait 10 seconds.");
            return;
        }
        if (!p.onGround()) {
            msg(p, "Stand on the ground first.");
            return;
        }
        Afk a = new Afk();
        a.player = p;
        a.start = p.position();
        afk.put(p.getUUID(), a);
        konto(p).afk = true;
        save("data.json", daten);
        p.sendSystemMessage(Component.literal("You are now AFK: protected, 1 coin per minute. Use /afk again to stop.")
                .withStyle(ChatFormatting.GREEN));
    }

    private void endAfk(Player player) {
        if (afk.remove(player.getUUID()) != null && player instanceof ServerPlayer p) {
            konto(p).afk = false;
            save("data.json", daten);
            msg(p, "You are no longer AFK.");
        }
    }

    private void tickAfk(MinecraftServer server) {
        for (Afk a : new ArrayList<>(afk.values())) {
            ServerPlayer p = a.player;
            if (!server.getPlayerList().getPlayers().contains(p)) {
                afk.values().remove(a);
                Konto k = daten.spieler.get(p.getStringUUID());
                if (k != null) k.afk = false;
                save("data.json", daten);
            } else {
                if (p.position().distanceToSqr(a.start) > 0.01) p.teleportTo(a.start.x, a.start.y, a.start.z);
                a.ticks++;
                if (a.ticks % 1200 == 0) {
                    konto(p).coins++;
                    save("data.json", daten);
                }
                if (a.ticks % 20 == 0) {
                    int left = 60 - (a.ticks % 1200) / 20;
                    String text = a.ticks >= 1200 && a.ticks % 1200 < 60 ? "+1 Coin! You have " + konto(p).coins
                            : String.format(Locale.US, "AFK | Next coin in %d:%02d", left / 60, left % 60);
                    p.connection.send(new ClientboundSetActionBarTextPacket(
                            Component.literal(text).withStyle(ChatFormatting.GREEN)));
                }
            }
        }
    }

    // Solange AFK, sind Angreifen und Benutzen blockiert
    private InteractionResult stopAction(Player player) {
        if (!afk.containsKey(player.getUUID())) return InteractionResult.PASS;
        return InteractionResult.FAIL;
    }

    private void initAfk() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (afk.containsKey(entity.getUUID())) return false;
            if (entity instanceof ServerPlayer) lastHurt.put(entity.getUUID(), System.currentTimeMillis());
            return true;
        });
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> stopAction(player));
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> stopAction(player));
        UseItemCallback.EVENT.register((player, world, hand) -> stopAction(player));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> stopAction(player));
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> stopAction(player));
    }

    // ---------- Daily-Menü ----------

    record Vorschau(Item icon, String text) {}

    // Muss zur Reihenfolge in reward() passen
    private static Vorschau preview(int d) {
        if (d == 365) return new Vorschau(Items.BEACON, "5M $, 4x Netherite Block, Beacon");
        if (d % 30 == 0) {
            int month = d / 30;
            if (month % 2 == 1) {
                Typ t = TYPEN.get(List.copyOf(TYPEN.keySet()).get(month / 2 % TYPEN.size()));
                return new Vorschau(Items.SPAWNER, t.name() + "-Spawner");
            }
            Tool t = TOOLS.get(List.copyOf(TOOLS.keySet()).get((month / 2 - 1) % TOOLS.size()));
            return new Vorschau(t.item(), t.name() + " (48 hours)");
        }
        if (d % 100 == 0) return new Vorschau(Items.NETHERITE_INGOT, "8x Netherite Ingot");
        if (d % 7 == 0) return new Vorschau(Items.NETHER_STAR, "Jackpot: 2M $, Spawner or Star Tool");
        return switch (d % 6) {
            case 1 -> new Vorschau(Items.IRON_INGOT, "64x Iron Ingot");
            case 3 -> new Vorschau(Items.EMERALD, "32x Emerald");
            case 4 -> new Vorschau(Items.DIAMOND, "12x Diamond");
            case 5 -> new Vorschau(Items.NETHERITE_INGOT, "1x Netherite Ingot");
            default -> new Vorschau(Items.EMERALD, money(25_000 + 10_000 * (d / 30)));
        };
    }

    // Eine Woche pro Seite, page -1 = Woche mit dem nächsten Tag
    private void openDaily(ServerPlayer p, int page) {
        Konto k = konto(p);
        int done = k.streak % 365;
        boolean ready = System.currentTimeMillis() - k.daily >= 24L * 60 * 60 * 1000;
        int week = page < 0 ? done / 7 : page;
        SimpleContainer box = new SimpleContainer(27);
        Map<Integer, Runnable> clicks = new HashMap<>();
        for (int i = 0; i < 7 && week * 7 + i < 365; i++) {
            int d = week * 7 + i + 1;
            Vorschau v = preview(d);
            boolean today = d == done + 1;
            String status = d <= done ? "Claimed" : today ? (ready ? "Click to claim!" : "Next reward, come back later")
                    : "Locked";
            ItemStack s = icon(v.icon(), "Day " + d, v.text(), status);
            if (today && ready) {
                s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                clicks.put(10 + i, () -> {
                    claim(p);
                    openDaily(p, week);
                });
            }
            box.setItem(10 + i, s);
        }
        box.setItem(4, icon(Items.CHEST, "Week " + (week + 1) + " of 53"));
        if (week > 0) {
            box.setItem(18, icon(Items.ARROW, "Back"));
            clicks.put(18, () -> openDaily(p, week - 1));
        }
        if (week < 52) {
            box.setItem(26, icon(Items.ARROW, "Next"));
            clicks.put(26, () -> openDaily(p, week + 1));
        }
        openInfo(p, box, "Daily Rewards", clicks);
    }

    // ---------- Updates ----------

    record Update(String name, Item icon, List<String> changes) {}

    private static final List<Update> UPDATES = List.of(
            new Update("Season 1", Items.NETHER_STAR, List.of("The server is open!", "Read your guide book",
                    "Try /shop, /ah and /daily")));

    private void openUpdates(ServerPlayer p) {
        openUpdates(p, 0);
    }

    // Drei pro Seite, das neueste zuerst
    private void openUpdates(ServerPlayer p, int page) {
        int pages = (UPDATES.size() + 2) / 3;
        SimpleContainer box = new SimpleContainer(27);
        Map<Integer, Runnable> clicks = new HashMap<>();
        for (int i = 0; i < 3; i++) {
            int index = UPDATES.size() - 1 - page * 3 - i;
            if (index < 0) break;
            Update u = UPDATES.get(index);
            int slot = 11 + i * 2;
            box.setItem(slot, icon(u.icon(), "Update " + (index + 1) + ": " + u.name(), "Click for details"));
            clicks.put(slot, () -> openUpdate(p, u, page));
        }
        box.setItem(4, icon(Items.BOOK, "Page " + (page + 1) + " of " + pages));
        if (page > 0) {
            box.setItem(18, icon(Items.ARROW, "Newer"));
            clicks.put(18, () -> openUpdates(p, page - 1));
        }
        if (page < pages - 1) {
            box.setItem(26, icon(Items.ARROW, "Older"));
            clicks.put(26, () -> openUpdates(p, page + 1));
        }
        openInfo(p, box, "Updates", clicks);
    }

    private void openUpdate(ServerPlayer p, Update u, int page) {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < u.changes().size(); i++) box.setItem(11 + i, icon(Items.PAPER, u.changes().get(i)));
        box.setItem(22, icon(Items.ARROW, "Back"));
        openInfo(p, box, u.name(), Map.of(22, () -> openUpdates(p, page)));
    }

    // ---------- Sellmulti-Aufstieg ----------

    static class LevelUp {
        final String text;
        int ticks;

        LevelUp(String text) {
            this.text = text;
        }
    }

    private final Map<UUID, LevelUp> levelUps = new HashMap<>();

    // 3 Sekunden: Sterne wachsen, Farben wechseln
    private void tickLevelUps(MinecraftServer server) {
        for (UUID uuid : new ArrayList<>(levelUps.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            LevelUp up = levelUps.get(uuid);
            if (p == null || up.ticks >= 60) {
                if (p != null) p.connection.send(new ClientboundClearTitlesPacket(true));
                levelUps.remove(uuid);
                continue;
            }
            if (up.ticks % 4 == 0) {
                ChatFormatting[] colors = {ChatFormatting.GREEN, ChatFormatting.YELLOW, ChatFormatting.GOLD,
                        ChatFormatting.AQUA};
                String stars = "★".repeat(Math.min(3, 1 + up.ticks / 8));
                p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 20, 5));
                p.connection.send(new ClientboundSetSubtitleTextPacket(
                        Component.literal(up.text).withStyle(ChatFormatting.WHITE)));
                p.connection.send(new ClientboundSetTitleTextPacket(
                        Component.literal(stars + " SELL MULTI UP " + stars)
                                .withStyle(colors[up.ticks / 4 % colors.length], ChatFormatting.BOLD)));
            }
            up.ticks++;
        }
    }

    // ---------- Silvester 2027 ----------

    private final Map<UUID, Integer> fireworks = new HashMap<>();

    private void celebrate(ServerPlayer p) {
        fireworks.put(p.getUUID(), 160); // 8 Sekunden Feuerwerk
        p.connection.send(new ClientboundSetTitleTextPacket(
                Component.literal("Happy New Year 2027!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
    }

    private static Fireworks effect(int color, FireworkExplosion.Shape shape) {
        return new Fireworks(1, List.of(new FireworkExplosion(shape, IntList.of(color), IntList.of(0xFFFFFF),
                true, true)));
    }

    private void tickFireworks(MinecraftServer server) {
        for (UUID uuid : new ArrayList<>(fireworks.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            int left = fireworks.get(uuid) - 1;
            if (p == null || left <= 0) {
                fireworks.remove(uuid);
                continue;
            }
            fireworks.put(uuid, left);
            if (left % 8 != 0) continue;
            int[] colors = {0xFF3030, 0x30FF60, 0x3090FF, 0xFFD700, 0xD040FF};
            FireworkExplosion.Shape[] shapes = {FireworkExplosion.Shape.LARGE_BALL,
                    FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST};
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            rocket.set(DataComponents.FIREWORKS, effect(colors[random.nextInt(colors.length)],
                    shapes[random.nextInt(shapes.length)]));
            // weit genug oben, damit niemand Schaden nimmt
            FireworkRocketEntity entity = new FireworkRocketEntity(p.level(), p.getX() + random.nextInt(9) - 4,
                    p.getY() + 8, p.getZ() + random.nextInt(9) - 4, rocket);
            harmless.add(entity);
            p.level().addFreshEntity(entity);
        }
    }

    private static ItemStack keepsake() {
        ItemStack s = new ItemStack(Items.FIREWORK_ROCKET);
        s.set(DataComponents.CUSTOM_NAME, Component.literal("New Year's Rocket 2027")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        s.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("A souvenir from the first night of 2027"),
                Component.literal("You were there. SchmokeySMP"))));
        s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        CompoundTag tag = new CompoundTag();
        tag.putString("canesell_keepsake", "2027");
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return s;
    }

    private static boolean isKeepsake(ItemStack s) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        return data != null && !data.copyTag().getStringOr("canesell_keepsake", "").isEmpty();
    }

    private final Set<Object> harmless = Collections.newSetFromMap(new WeakHashMap<>());

    // Rechtsklick: Feuerwerk. Die Rakete bleibt erhalten und taugt nicht als Elytra-Antrieb.
    private InteractionResult useKeepsake(Player player, InteractionHand hand) {
        if (!isKeepsake(player.getItemInHand(hand))) return InteractionResult.PASS;
        // läuft schon eins, passiert nichts (Schutz vor Spam)
        if (player instanceof ServerPlayer p) fireworks.putIfAbsent(p.getUUID(), 40);
        return InteractionResult.FAIL;
    }

    private void initKeepsake() {
        UseItemCallback.EVENT.register((player, world, hand) -> useKeepsake(player, hand));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> useKeepsake(player, hand));
        // Unser Feuerwerk macht keinen Schaden
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                source.getDirectEntity() == null || !harmless.contains(source.getDirectEntity()));
    }

    private int giveRocket(CommandContext<CommandSourceStack> c, ServerPlayer target) {
        if (target == null) return reply(c, "Player not online.");
        give(target, keepsake());
        return reply(c, "Gave a New Year rocket to " + target.getScoreboardName());
    }

    // ---------- Willkommensbuch ----------

    private static boolean isGuide(ItemStack s) {
        CustomData data = s.get(DataComponents.CUSTOM_DATA);
        return data != null && !data.copyTag().getStringOr("canesell_book", "").isEmpty();
    }

    private void welcome(ServerPlayer p) {
        Konto k = konto(p);
        if (hasRank(k) && p.tickCount < 20) applyRank(p.level().getServer(), k);
        // Nach einem Neustart wieder AFK setzen
        if (k.afk && !afk.containsKey(p.getUUID()) && p.tickCount > 5) {
            Afk a = new Afk();
            a.player = p;
            a.start = p.position();
            afk.put(p.getUUID(), a);
            msg(p, "You are still AFK. Use /afk to stop.");
        }
        // Silvestergeschenk: ab 0 Uhr (deutsche Zeit) bis 7. Januar, einmal pro Spieler
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Europe/Berlin"));
        if (!k.newYear2027 && p.tickCount > 60 && !now.isBefore(LocalDateTime.of(2027, 1, 1, 0, 0))
                && now.isBefore(LocalDateTime.of(2027, 1, 8, 0, 0))) {
            k.newYear2027 = true;
            k.geld += 500_000;
            save("data.json", daten);
            give(p, keepsake());
            celebrate(p);
            p.sendSystemMessage(Component.literal("✓ Happy New Year! You received " + money(500_000)
                    + " and a souvenir rocket.").withStyle(ChatFormatting.GOLD));
        }
        // Neues Update: Fenster kurz nach dem Join einmal öffnen
        if (k.seenUpdates < UPDATES.size() && p.tickCount > 60 && p.containerMenu == p.inventoryMenu) {
            k.seenUpdates = UPDATES.size();
            save("data.json", daten);
            openUpdates(p);
        }
        if (!k.book) {
            k.book = true;
            give(p, guide());
            save("data.json", daten);
        }
        if (!k.bonus && (isGuide(p.getMainHandItem()) || isGuide(p.getOffhandItem()))) {
            k.bonus = true;
            k.geld += 10_000;
            save("data.json", daten);
            p.sendSystemMessage(Component.literal("✓ Welcome bonus: you received " + money(10_000) + "!")
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    private ItemStack guide() {
        String[] pages = {
                "Welcome to\nSchmokeySMP!\n\nHold this book to get your first 10K $.\n\nRead on for tips!",
                "QUICK START\n\n1. Hold this book\n2. /daily\n3. Farm Sugar Cane\n4. /sell all\n5. Buy spawners",
                "CURRENT META\n\nSugar Cane\n" + money(price(Items.SUGAR_CANE))
                        + " each\n\nBuild a big farm!",
                "SELLING\n\n/sell - menu\n/sell hand\n/sell all\n/worth\n/sellprices",
                "SELL MULTI\n\n/sellmulti\n\n+0.1 per 10,000 sold in a category. Max x3.0.",
                "MONEY\n\n/money\n/baltop\n/pay name 10k\n\nk = 1,000\nm = 1,000,000",
                "SHOP\n\n/shop\nFood, redstone, blocks, eggs, spawners, Star Tools.",
                "SPAWNERS\n\nRight click: get items and XP.\nSneak + right click with same spawner: stack.",
                "STAR TOOLS\n\nLast 48 hours.\n3x3, tree felling, selling chests.\nSneak + right click: Silk Touch.",
                "AUCTION HOUSE\n\n/ah - browse\n/ah name - search\n/ah sell 10k\n\n25 listings, 48h",
                "ORDERS\n\n/order - deliver and earn\n/order create\n item amount price\n\nCollect in\nYour orders.",
                "DAILY\n\n/daily\n\n365 rewards. A jackpot every 7th day!",
                "AFK & CRATES\n\n/afk - 1 coin per minute, safe\n/crates - spend coins",
                "AFK RANK\n\n1% in every crate.\nUse /ec to open your ender chest.",
                "MORE\n\n/updates - news\n/guide - new book\n\nNo cheating.\nHave fun!"
        };
        List<Filterable<Component>> content = new ArrayList<>();
        for (String page : pages) content.add(Filterable.passThrough(Component.literal(page)));
        ItemStack s = new ItemStack(Items.WRITTEN_BOOK);
        s.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("SchmokeySMP Guide"), "SchmokeySMP", 0, content, true));
        CompoundTag tag = new CompoundTag();
        tag.putString("canesell_book", "guide");
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return s;
    }

    // ---------- Preis unter dem Item-Namen ----------

    private static boolean labeled(ItemStack s) {
        ItemLore lore = s.get(DataComponents.LORE);
        if (lore == null || lore.lines().size() != 1) return false;
        String line = lore.lines().get(0).getString();
        return line.startsWith("Wert: ") || line.matches("[0-9.,]+[KMB]? \\$");
    }

    // Kopie ohne die eigene Preiszeile
    private static ItemStack clean(ItemStack s) {
        if (!labeled(s)) return s;
        ItemStack copy = s.copy();
        copy.set(DataComponents.LORE, ItemLore.EMPTY);
        return copy;
    }

    private ItemLore priceLore(ItemStack s) {
        return new ItemLore(List.of(Component.literal(money(price(s.getItem()))).withStyle(ChatFormatting.GREEN)));
    }

    // Kisten usw. beschriften, bevor etwas herausgenommen wird (eigene Menüs ausgenommen)
    private void labelMenu(ServerPlayer p) {
        var menu = p.containerMenu;
        if (menu instanceof InfoMenu || menu instanceof PriceMenu
                || menu instanceof SpinMenu || menu instanceof SpawnerMenu) return;
        for (var slot : menu.slots) {
            ItemStack s = slot.getItem();
            // Ergebnisfelder (Werkbank usw.) bleiben unverändert
            if (slot.container == p.getInventory() || !sellable(s) || !slot.mayPlace(s)) continue;
            ItemLore lore = priceLore(s);
            if (lore.equals(s.get(DataComponents.LORE))) continue;
            s.set(DataComponents.LORE, lore);
            slot.setChanged();
        }
    }

    private void initLabels() {
        PlayerPickItemEvents.BLOCK.register((player, pos, state, includeData) -> {
            ItemStack wanted = state.getCloneItemStack(player.level(), pos, includeData);
            Inventory inv = player.getInventory();
            for (int i = 0; i < 36; i++) {
                ItemStack s = inv.getItem(i);
                if (labeled(s) && ItemStack.isSameItemSameComponents(clean(s), wanted)) return s.copy();
            }
            return null; // normales Verhalten
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof ItemEntity drop && sellable(drop.getItem())) {
                ItemStack s = drop.getItem().copy();
                s.set(DataComponents.LORE, priceLore(s));
                drop.setItem(s);
            }
        });
    }

    private void labelItems(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            if (!sellable(s)) {
                if (labeled(s) && price(s.getItem()) <= 0) s.set(DataComponents.LORE, ItemLore.EMPTY);
                continue;
            }
            // Nur der Stückpreis, damit gleiche Items stapelbar bleiben
            ItemLore lore = new ItemLore(List.of(Component.literal(money(price(s.getItem())))
                    .withStyle(ChatFormatting.GREEN)));
            if (lore.equals(s.get(DataComponents.LORE))) continue;
            s.set(DataComponents.LORE, lore);
            // Was in der Hand liegt (z. B. ein geleerter Eimer), bleibt wie in Vanilla einzeln
            if (i == inv.getSelectedSlot()) continue;
            // Frisch aufgesammelte Items auf vorhandene Stapel legen
            for (int j = 0; j < 36 && !s.isEmpty(); j++) {
                ItemStack other = inv.getItem(j);
                if (j == i || !ItemStack.isSameItemSameComponents(s, other)) continue;
                int move = Math.min(s.getCount(), other.getMaxStackSize() - other.getCount());
                if (move > 0) {
                    other.grow(move);
                    s.shrink(move);
                }
            }
        }
    }

    // ---------- Auktionshaus und Orders ----------

    static class Listing {
        long id;
        String seller;
        String name;
        JsonElement item;
        double price;
        long expires;
    }

    static class Order {
        long id;
        String owner;
        String name;
        String item;
        int wanted;
        int delivered;
        int collected;
        double each;
        long expires;
        boolean closed;
    }

    static class Market {
        long nextId = 1;
        List<Listing> listings = new ArrayList<>();
        List<Order> orders = new ArrayList<>();
    }

    record View(String search, int sort, int filter, int page) {}

    private static final String[] AH_SORT = {"Newest", "Lowest price", "Highest price", "Ending soon"};
    private static final String[] ORDER_SORT = {"Most money per item", "Newest", "Most delivered", "Most paid"};
    private static final String[] FILTERS = {"All", "Blocks", "Tools & armor", "Food", "Other"};
    private static final long HOUR = 60L * 60 * 1000;
    private Market market;

    private void initMarket() {
        try {
            Path path = dir.resolve("market.json");
            market = Files.exists(path) ? gson.fromJson(Files.readString(path), Market.class) : new Market();
        } catch (IOException e) {
            throw new IllegalStateException("market.json nicht lesbar", e);
        }
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> {
            for (String name : List.of("ah", "auction")) {
                dispatcher.register(Commands.literal(name)
                        .executes(c -> showAh(c, ""))
                        .then(Commands.literal("sell")
                                .then(Commands.argument("price", StringArgumentType.word()).executes(this::ahSell)))
                        .then(Commands.argument("search", StringArgumentType.greedyString())
                                .executes(c -> showAh(c, StringArgumentType.getString(c, "search")))));
            }
            for (String name : List.of("order", "orders")) {
                dispatcher.register(Commands.literal(name)
                        .executes(c -> showOrders(c, ""))
                        .then(Commands.literal("create")
                                .then(Commands.argument("item", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                BuiltInRegistries.ITEM.stream().map(CaneSell::id), b))
                                        .then(Commands.argument("amount", StringArgumentType.word())
                                                .then(Commands.argument("price", StringArgumentType.word())
                                                        .executes(this::createOrder)))))
                        .then(Commands.argument("search", StringArgumentType.greedyString())
                                .executes(c -> showOrders(c, StringArgumentType.getString(c, "search")))));
            }
        });
    }

    // 500, 10k, 2.5m, 1b
    private static double parseAmount(String text) {
        String t = text.trim().toLowerCase(Locale.ROOT).replace(',', '.');
        double factor = 1;
        if (t.endsWith("k")) factor = 1e3;
        else if (t.endsWith("m")) factor = 1e6;
        else if (t.endsWith("b")) factor = 1e9;
        if (factor > 1) t = t.substring(0, t.length() - 1);
        try {
            double value = Math.round(Double.parseDouble(t) * factor * 100) / 100.0;
            return value > 0 && value <= 1e12 ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static JsonElement pack(ServerPlayer p, ItemStack s) {
        return ItemStack.CODEC.encodeStart(p.level().registryAccess().createSerializationContext(JsonOps.INSTANCE), s)
                .getOrThrow();
    }

    private static ItemStack unpack(ServerPlayer p, JsonElement json) {
        return ItemStack.CODEC.parse(p.level().registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
                .result().orElse(ItemStack.EMPTY);
    }

    // Anzeige-Kopie mit zusätzlichen Zeilen
    private static ItemStack withLines(ItemStack item, String... lines) {
        ItemStack s = item.copy();
        ItemLore old = s.get(DataComponents.LORE);
        List<Component> lore = new ArrayList<>();
        if (old != null) lore.addAll(old.lines());
        for (String line : lines) lore.add(Component.literal(line));
        s.set(DataComponents.LORE, new ItemLore(lore));
        return s;
    }

    private static boolean matches(ItemStack s, String seller, View v) {
        String q = v.search().toLowerCase(Locale.ROOT);
        boolean found = q.isEmpty() || id(s.getItem()).contains(q.replace(' ', '_'))
                || s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)
                || seller.toLowerCase(Locale.ROOT).contains(q);
        int type = s.isDamageableItem() ? 2 : s.has(DataComponents.FOOD) ? 3
                : s.getItem() instanceof BlockItem ? 1 : 4;
        return found && (v.filter() == 0 || v.filter() == type);
    }

    private static String left(long expires) {
        return playtime(Math.max(0, (expires - System.currentTimeMillis()) / 60_000));
    }

    private void saveMarket() {
        save("market.json", market);
        save("data.json", daten);
    }

    private void red(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.RED));
    }

    private void green(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.GREEN));
    }

    // Untere Leiste: Seiten, Sortierung, Filter, eigene Einträge
    private void bar(SimpleContainer box, Map<Integer, Runnable> clicks, View v, int pages, String[] sorts,
                     java.util.function.Consumer<View> open, Runnable mine, String mineName) {
        box.setItem(46, icon(Items.HOPPER, "Sort: " + sorts[v.sort()], "Click to change"));
        clicks.put(46, () -> open.accept(new View(v.search(), (v.sort() + 1) % sorts.length, v.filter(), 0)));
        box.setItem(47, icon(Items.PAPER, "Filter: " + FILTERS[v.filter()], "Click to change"));
        clicks.put(47, () -> open.accept(new View(v.search(), v.sort(), (v.filter() + 1) % FILTERS.length, 0)));
        box.setItem(49, icon(Items.CHEST, mineName));
        clicks.put(49, mine);
        box.setItem(51, icon(Items.BOOK, "Refresh", "Page " + (v.page() + 1) + " of " + pages));
        clicks.put(51, () -> open.accept(v));
        if (v.page() > 0) {
            box.setItem(45, icon(Items.ARROW, "Back"));
            clicks.put(45, () -> open.accept(new View(v.search(), v.sort(), v.filter(), v.page() - 1)));
        }
        if (v.page() < pages - 1) {
            box.setItem(53, icon(Items.ARROW, "Next"));
            clicks.put(53, () -> open.accept(new View(v.search(), v.sort(), v.filter(), v.page() + 1)));
        }
    }

    // ----- Auktionshaus -----

    private int showAh(CommandContext<CommandSourceStack> c, String search) throws CommandSyntaxException {
        openAh(c.getSource().getPlayerOrException(), new View(search, 0, 0, 0));
        return 1;
    }

    private int ahSell(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        double price = parseAmount(StringArgumentType.getString(c, "price"));
        ItemStack held = p.getMainHandItem();
        if (price < 1) red(p, "Invalid price. Examples: 500, 10k, 2.5m");
        else if (held.isEmpty()) red(p, "Hold the item you want to sell.");
        else if (market.listings.stream().filter(l -> l.seller.equals(p.getStringUUID())).count() >= 25) {
            red(p, "You already have 25 listings.");
        } else {
            konto(p);
            Listing l = new Listing();
            l.id = market.nextId++;
            l.seller = p.getStringUUID();
            l.name = p.getScoreboardName();
            l.item = pack(p, clean(held));
            l.price = price;
            l.expires = System.currentTimeMillis() + 48 * HOUR;
            market.listings.add(l);
            held.setCount(0);
            saveMarket();
            green(p, "✓ Listed for " + money(price) + " (48 hours).");
        }
        return 1;
    }

    private void openAh(ServerPlayer p, View v) {
        long now = System.currentTimeMillis();
        Comparator<Listing> order = switch (v.sort()) {
            case 1 -> Comparator.comparingDouble(l -> l.price);
            case 2 -> Comparator.<Listing>comparingDouble(l -> l.price).reversed();
            case 3 -> Comparator.comparingLong(l -> l.expires);
            default -> Comparator.<Listing>comparingLong(l -> l.id).reversed();
        };
        List<Listing> list = market.listings.stream()
                .filter(l -> l.expires > now && matches(unpack(p, l.item), l.name, v)).sorted(order).toList();
        int pages = Math.max(1, (list.size() + 44) / 45);
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        for (int i = 0; i < 45 && v.page() * 45 + i < list.size(); i++) {
            Listing l = list.get(v.page() * 45 + i);
            box.setItem(i, withLines(unpack(p, l.item), "Price: " + money(l.price), "Seller: " + l.name,
                    "Time left: " + left(l.expires)));
            clicks.put(i, () -> confirmBuy(p, l, v));
        }
        bar(box, clicks, v, pages, AH_SORT, next -> openAh(p, next), () -> openMyListings(p, v), "Your listings");
        openInfo(p, box, "Auction House", clicks);
    }

    private void confirmBuy(ServerPlayer p, Listing l, View v) {
        if (l.seller.equals(p.getStringUUID())) {
            openMyListings(p, v);
            return;
        }
        SimpleContainer box = new SimpleContainer(54);
        box.setItem(13, withLines(unpack(p, l.item), "Price: " + money(l.price), "Seller: " + l.name));
        box.setItem(48, icon(Items.EMERALD_BLOCK, "Confirm", "Buy for " + money(l.price)));
        box.setItem(50, icon(Items.REDSTONE_BLOCK, "Cancel"));
        openInfo(p, box, "Auction House", Map.of(48, () -> {
            buyListing(p, l);
            openAh(p, v);
        }, 50, () -> openAh(p, v)));
    }

    private void buyListing(ServerPlayer p, Listing l) {
        Konto buyer = konto(p);
        ItemStack item = unpack(p, l.item);
        if (!market.listings.contains(l) || l.expires <= System.currentTimeMillis() || item.isEmpty()) {
            red(p, "This item is no longer available.");
        } else if (buyer.geld < l.price) {
            red(p, "Not enough money.");
        } else {
            market.listings.remove(l);
            buyer.geld = Math.round((buyer.geld - l.price) * 100) / 100.0;
            Konto seller = daten.spieler.get(l.seller);
            if (seller != null) seller.geld = Math.round((seller.geld + l.price) * 100) / 100.0;
            String name = item.getCount() + "x " + item.getHoverName().getString();
            give(p, item);
            saveMarket();
            green(p, "✓ Bought " + name + " for " + money(l.price));
            ServerPlayer online = p.level().getServer().getPlayerList().getPlayer(UUID.fromString(l.seller));
            if (online != null) green(online, p.getScoreboardName() + " bought your " + name + " for "
                    + money(l.price));
        }
    }

    // Aktive und abgelaufene Angebote: Klick holt das Item zurück
    private void openMyListings(ServerPlayer p, View v) {
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        int slot = 0;
        for (Listing l : market.listings) {
            if (!l.seller.equals(p.getStringUUID()) || slot >= 45) continue;
            String state = l.expires > System.currentTimeMillis() ? "Time left: " + left(l.expires) : "EXPIRED";
            box.setItem(slot, withLines(unpack(p, l.item), "Price: " + money(l.price), state,
                    "Click to take it back"));
            clicks.put(slot++, () -> {
                ItemStack item = unpack(p, l.item);
                if (!item.isEmpty() && market.listings.remove(l)) {
                    give(p, item);
                    saveMarket();
                }
                openMyListings(p, v);
            });
        }
        box.setItem(49, icon(Items.ARROW, "Back to auction house"));
        clicks.put(49, () -> openAh(p, v));
        openInfo(p, box, "Auction House", clicks);
    }

    // ----- Orders -----

    private int showOrders(CommandContext<CommandSourceStack> c, String search) throws CommandSyntaxException {
        openOrders(c.getSource().getPlayerOrException(), new View(search, 0, 0, 0));
        return 1;
    }

    private int createOrder(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "item");
        double amount = parseAmount(StringArgumentType.getString(c, "amount"));
        double each = parseAmount(StringArgumentType.getString(c, "price"));
        Item item = BuiltInRegistries.ITEM.stream().filter(i -> id(i).equals(name)).findFirst().orElse(Items.AIR);
        Konto k = konto(p);
        if (item == Items.AIR) red(p, "Unknown item: " + name);
        else if (amount < 1 || amount > 1_000_000 || amount != Math.floor(amount) || each < 0.01) {
            red(p, "Usage: /order create <item> <amount> <price per item>, e.g. iron_ingot 1k 150");
        } else if (market.orders.stream().filter(o -> o.owner.equals(p.getStringUUID()) && !o.closed).count() >= 10) {
            red(p, "You already have 10 open orders.");
        } else if (k.geld < amount * each) {
            red(p, "Not enough money: " + money(amount * each) + " needed.");
        } else {
            // Geld wird sofort hinterlegt
            k.geld = Math.round((k.geld - amount * each) * 100) / 100.0;
            Order o = new Order();
            o.id = market.nextId++;
            o.owner = p.getStringUUID();
            o.name = p.getScoreboardName();
            o.item = name;
            o.wanted = (int) amount;
            o.each = each;
            o.expires = System.currentTimeMillis() + 7 * 24 * HOUR;
            market.orders.add(o);
            saveMarket();
            green(p, "✓ Order created: " + o.wanted + "x " + name + " for " + money(each) + " each.");
        }
        return 1;
    }

    private static Item itemByName(String name) {
        return BuiltInRegistries.ITEM.stream().filter(i -> id(i).equals(name)).findFirst().orElse(Items.AIR);
    }

    private static ItemStack orderIcon(Order o, String extra) {
        return withLines(new ItemStack(itemByName(o.item)), "Pays " + money(o.each) + " each",
                "Delivered: " + o.delivered + " / " + o.wanted, "Paid: " + money(o.delivered * o.each),
                "Buyer: " + o.name, o.closed ? "CLOSED" : "Time left: " + left(o.expires), extra);
    }

    private void openOrders(ServerPlayer p, View v) {
        Comparator<Order> sort = switch (v.sort()) {
            case 1 -> Comparator.<Order>comparingLong(o -> o.id).reversed();
            case 2 -> Comparator.<Order>comparingInt(o -> o.delivered).reversed();
            case 3 -> Comparator.<Order>comparingDouble(o -> o.delivered * o.each).reversed();
            default -> Comparator.<Order>comparingDouble(o -> o.each).reversed();
        };
        List<Order> list = market.orders.stream()
                .filter(o -> !o.closed && o.delivered < o.wanted
                        && matches(new ItemStack(itemByName(o.item)), o.name, v))
                .sorted(sort).toList();
        int pages = Math.max(1, (list.size() + 44) / 45);
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        for (int i = 0; i < 45 && v.page() * 45 + i < list.size(); i++) {
            Order o = list.get(v.page() * 45 + i);
            box.setItem(i, orderIcon(o, "Click to deliver"));
            clicks.put(i, () -> openDeliver(p, o, v));
        }
        bar(box, clicks, v, pages, ORDER_SORT, next -> openOrders(p, next), () -> openMyOrders(p, v),
                "Your orders");
        openInfo(p, box, "Orders", clicks);
    }

    private boolean fits(ItemStack s, Item item) {
        return !s.isEmpty() && ItemStack.isSameItemSameComponents(clean(s), new ItemStack(item));
    }

    private void openDeliver(ServerPlayer p, Order o, View v) {
        if (o.owner.equals(p.getStringUUID())) {
            openMyOrders(p, v);
            return;
        }
        Item item = itemByName(o.item);
        int have = 0;
        for (ItemStack s : p.getInventory().getNonEquipmentItems()) if (fits(s, item)) have += s.getCount();
        int can = Math.min(have, o.wanted - o.delivered);
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        box.setItem(13, orderIcon(o, "You have: " + have));
        int small = Math.min(64, can);
        box.setItem(30, icon(Items.PAPER, "Deliver " + small, "You get " + money(small * o.each)));
        clicks.put(30, () -> deliver(p, o, small, v));
        box.setItem(32, icon(Items.EMERALD_BLOCK, "Deliver all (" + can + ")", "You get " + money(can * o.each)));
        clicks.put(32, () -> deliver(p, o, can, v));
        box.setItem(49, icon(Items.ARROW, "Back"));
        clicks.put(49, () -> openOrders(p, v));
        openInfo(p, box, "Orders", clicks);
    }

    private void deliver(ServerPlayer p, Order o, int amount, View v) {
        Item item = itemByName(o.item);
        int rest = market.orders.contains(o) && !o.closed ? Math.min(amount, o.wanted - o.delivered) : 0;
        int moved = 0;
        for (ItemStack s : p.getInventory().getNonEquipmentItems()) {
            if (rest <= 0 || !fits(s, item)) continue;
            int n = Math.min(rest, s.getCount());
            s.shrink(n);
            rest -= n;
            moved += n;
        }
        if (moved > 0) {
            o.delivered += moved;
            Konto k = konto(p);
            k.geld = Math.round((k.geld + moved * o.each) * 100) / 100.0;
            saveMarket();
            green(p, "✓ Delivered " + moved + "x for " + money(moved * o.each));
            ServerPlayer owner = p.level().getServer().getPlayerList().getPlayer(UUID.fromString(o.owner));
            if (owner != null) green(owner, p.getScoreboardName() + " delivered " + moved + "x " + o.item
                    + " to your order.");
        }
        openOrders(p, v);
    }

    private void openMyOrders(ServerPlayer p, View v) {
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        int slot = 0;
        for (Order o : market.orders) {
            if (!o.owner.equals(p.getStringUUID()) || slot >= 45) continue;
            box.setItem(slot, orderIcon(o, "To collect: " + (o.delivered - o.collected)));
            clicks.put(slot++, () -> openMyOrder(p, o, v));
        }
        box.setItem(48, icon(Items.WRITABLE_BOOK, "New order", "/order create <item> <amount> <price>"));
        box.setItem(49, icon(Items.ARROW, "Back to orders"));
        clicks.put(49, () -> openOrders(p, v));
        openInfo(p, box, "Orders", clicks);
    }

    private void openMyOrder(ServerPlayer p, Order o, View v) {
        SimpleContainer box = new SimpleContainer(54);
        Map<Integer, Runnable> clicks = new HashMap<>();
        box.setItem(13, orderIcon(o, "To collect: " + (o.delivered - o.collected)));
        box.setItem(30, icon(Items.CHEST, "Collect items"));
        clicks.put(30, () -> {
            collect(p, o);
            if (market.orders.contains(o)) openMyOrder(p, o, v);
            else openMyOrders(p, v);
        });
        if (!o.closed && o.delivered < o.wanted) {
            box.setItem(32, icon(Items.REDSTONE_BLOCK, "Cancel order",
                    "Refund: " + money((o.wanted - o.delivered) * o.each)));
            clicks.put(32, () -> {
                close(o);
                saveMarket();
                openMyOrders(p, v);
            });
        }
        box.setItem(49, icon(Items.ARROW, "Back"));
        clicks.put(49, () -> openMyOrders(p, v));
        openInfo(p, box, "Orders", clicks);
    }

    // Nimmt so viel, wie ins Inventar passt
    private void collect(ServerPlayer p, Order o) {
        if (!market.orders.contains(o)) return;
        Item item = itemByName(o.item);
        while (o.collected < o.delivered) {
            ItemStack s = new ItemStack(item);
            int n = Math.min(s.getMaxStackSize(), o.delivered - o.collected);
            s.setCount(n);
            if (sellable(s)) s.set(DataComponents.LORE, priceLore(s));
            p.getInventory().add(s);
            o.collected += n - s.getCount();
            if (!s.isEmpty()) break;
        }
        if ((o.closed || o.delivered >= o.wanted) && o.collected >= o.delivered) market.orders.remove(o);
        saveMarket();
    }

    // Offenen Rest genau einmal erstatten
    private void close(Order o) {
        if (o.closed) return;
        o.closed = true;
        Konto k = daten.spieler.get(o.owner);
        if (k != null) k.geld = Math.round((k.geld + (o.wanted - o.delivered) * o.each) * 100) / 100.0;
        if (o.collected >= o.delivered) market.orders.remove(o);
    }

    private void expireOrders() {
        long now = System.currentTimeMillis();
        List<Order> old = market.orders.stream()
                .filter(o -> !o.closed && o.delivered < o.wanted && o.expires <= now).toList();
        if (old.isEmpty()) return;
        old.forEach(this::close);
        saveMarket();
    }

    // ---------- Grünes Design ----------

    private static void refill(Container target, SimpleContainer source) {
        for (int i = 0; i < source.getContainerSize(); i++) target.setItem(i, source.getItem(i));
    }

    private static final String PACK_URL = "https://github.com/fabiandopf/CaneSell/raw/main/CaneSell-Pack.zip";
    private static final String PACK_SHA1 = "dd1b4b7e5deda262c4ad0947d3913bc34e9a8f33";
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes(PACK_URL.getBytes());

    private void sendPack(ServerPlayer p) {
        if (design) {
            p.connection.send(new ClientboundResourcePackPushPacket(PACK_ID, PACK_URL, PACK_SHA1, true,
                    Optional.of(Component.literal("SchmokeySMP menu design"))));
        } else {
            p.connection.send(new ClientboundResourcePackPopPacket(Optional.of(PACK_ID)));
        }
    }

    private static boolean design; // an, sobald das Resource Pack eingerichtet ist

    // Mit Design wird der Hintergrund als Schriftzeichen aus dem Pack hinter den Titel gezeichnet
    private static Component title(String text, int rows) {
        if (!design) return Component.literal(text).withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.BOLD);
        String glyph = "\uF801" + (rows == 6 ? "\uE002" : "\uE001") + "\uF802";
        return Component.empty()
                .append(Component.literal(glyph).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(text).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
    }

    private static Item byId(String name) {
        return BuiltInRegistries.ITEM.stream().filter(i -> id(i).equals(name)).findFirst().orElse(Items.CHEST);
    }

    private static void frame(SimpleContainer box) {
        if (design) return; // der Hintergrund ersetzt die Glasscheiben
        Item pane = BuiltInRegistries.ITEM.stream()
                .filter(i -> id(i).equals("green_stained_glass_pane")).findFirst().orElse(Items.AIR);
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (!box.getItem(i).isEmpty()) continue;
            ItemStack s = new ItemStack(pane);
            s.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
            box.setItem(i, s);
        }
    }

    // ---------- Geld-Anzeige rechts ----------

    // 45m, 3h 5m, ab 24 Stunden 1d 29m (leere Teile werden weggelassen)
    private static String playtime(long minutes) {
        long days = minutes / 1440;
        long hours = minutes / 60 % 24;
        String text = "";
        if (days > 0) return days + "d" + (hours > 0 ? " " + hours + "h" : "");
        if (hours > 0) text += hours + "h ";
        return text + minutes % 60 + "m";
    }

    private static Component sideTitle() {
        Component name = Component.literal("SchmokeySMP").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD);
        if (!design) return name;
        return Component.empty()
                .append(Component.literal("\uF803\uE003\uF804\uF805").withStyle(ChatFormatting.WHITE))
                .append(name)
                .append(Component.literal("\uF806").withStyle(ChatFormatting.WHITE));
    }

    private final List<Runnable> later = new ArrayList<>();

    private void tick(MinecraftServer server) {
        List<Runnable> due = new ArrayList<>(later);
        later.clear();
        due.forEach(Runnable::run);
        tickLevelUps(server);
        tickAfk(server);
        tickFireworks(server);
        hideSpectators(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.containerMenu instanceof SpinMenu spin) spin.tick(p);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            labelMenu(p);
            labelItems(p);
        }
        if (++ticks % 5 == 0) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                welcome(p);
            }
        }
        if (ticks % 20 != 0) return;
        expireOrders();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            updateTools(p);
        }
        for (var level : server.getAllLevels()) {
            for (Spawner s : spawner.liste.values()) {
                BlockPos pos = BlockPos.of(s.pos);
                if (s.welt.equals(level.dimension().toString()) && level.isLoaded(pos)
                        && !level.getBlockState(pos).is(Blocks.SPAWNER)) {
                    level.setBlockAndUpdate(pos, Blocks.SPAWNER.defaultBlockState());
                }
            }
        }
        Objective o = new Objective(new Scoreboard(), "canesell", ObjectiveCriteria.DUMMY,
                sideTitle(),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (hud.add(p.connection)) {
                if (design) sendPack(p);
                p.connection.send(new ClientboundSetObjectivePacket(o, 0));
                p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, o));
            }
            p.connection.send(new ClientboundSetObjectivePacket(o, 2)); // Titel aktuell halten
            p.connection.send(new ClientboundSetScorePacket("coins", "canesell", 1,
                    Optional.of(Component.literal("  " + "Coins: " + konto(p).coins)),
                    Optional.of(BlankFormat.INSTANCE)));
            long minutes = p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 1200;
            p.connection.send(new ClientboundSetScorePacket("abstand", "canesell", 3,
                    Optional.of(Component.literal(" ")), Optional.of(BlankFormat.INSTANCE)));
            p.connection.send(new ClientboundSetScorePacket("abstand2", "canesell", -1,
                    Optional.of(Component.literal(" ")), Optional.of(BlankFormat.INSTANCE)));
            p.connection.send(new ClientboundSetScorePacket("ziel1", "canesell", -2,
                    Optional.of(Component.literal("  Avg. 10 players =").withStyle(ChatFormatting.YELLOW)), Optional.of(BlankFormat.INSTANCE)));
            p.connection.send(new ClientboundSetScorePacket("ziel2", "canesell", -3,
                    Optional.of(Component.literal("  server upgrade!").withStyle(ChatFormatting.YELLOW)), Optional.of(BlankFormat.INSTANCE)));
            p.connection.send(new ClientboundSetScorePacket("zeit", "canesell", 0,
                    Optional.of(Component.literal("  Playtime: " + playtime(minutes))),
                    Optional.of(BlankFormat.INSTANCE)));
            p.connection.send(new ClientboundSetScorePacket("geld", "canesell", 2,
                    Optional.of(Component.literal("  " + "Money: " + money(konto(p).geld))),
                    Optional.of(BlankFormat.INSTANCE)));
        }
    }

    // ---------- Speichern ----------

    private Konto konto(ServerPlayer p) {
        Konto k = daten.spieler.computeIfAbsent(p.getStringUUID(), x -> new Konto());
        k.name = p.getScoreboardName();
        return k;
    }

    private void save(String file, Object value) {
        try {
            Path tmp = dir.resolve(file + ".tmp");
            Files.writeString(tmp, gson.toJson(value));
            Files.move(tmp, dir.resolve(file), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("SchmokeySMP: saving failed: " + e.getMessage());
        }
    }

    // 950 $, 12,5K $, 2M $ (abgerundet, damit nie zu viel angezeigt wird)
    private static String money(double v) {
        String unit = "";
        if (v >= 1_000_000_000) { v /= 1_000_000_000; unit = "B"; }
        else if (v >= 1_000_000) { v /= 1_000_000; unit = "M"; }
        else if (v >= 1_000) { v /= 1_000; unit = "K"; }
        DecimalFormat format = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.US));
        format.setRoundingMode(RoundingMode.DOWN);
        return format.format(BigDecimal.valueOf(v)) + unit + " $";
    }

    private static void msg(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal(text));
    }
}
