package de.canesell;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class CaneSell implements ModInitializer {
    static class Konto {
        String name = "";
        double geld;
        Map<String, Long> verkauft = new HashMap<>();
    }

    static class Config {
        double standardpreis = 0.1;
        Map<String, Double> preise = new LinkedHashMap<>();
        Map<String, List<String>> kategorien = new LinkedHashMap<>();
        TreeMap<String, Double> stufen = new TreeMap<>();
    }

    static class Daten {
        Map<String, Konto> spieler = new HashMap<>();
    }

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path dir = FabricLoader.getInstance().getConfigDir().resolve("canesell");
    private Config config;
    private Daten daten;

    @Override
    public void onInitialize() {
        try {
            Files.createDirectories(dir);
            config = load("config.json", Config.class, defaults());
            daten = load("data.json", Daten.class, new Daten());
        } catch (IOException e) {
            throw new IllegalStateException("CaneSell konnte nicht laden", e);
        }

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> {
            dispatcher.register(Commands.literal("sell")
                    .executes(this::menu)
                    .then(Commands.literal("hand").executes(this::hand))
                    .then(Commands.literal("all").executes(this::all)));
            dispatcher.register(Commands.literal("bal").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                msg(p, "Kontostand: " + money(konto(p).geld));
                return 1;
            }));
            dispatcher.register(Commands.literal("multi").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                for (String k : List.of("pflanzen", "bloecke", "erze", "mobdrops", "sonstiges")) {
                    long n = konto(p).verkauft.getOrDefault(k, 0L);
                    msg(p, k + ": x" + multi(n) + " (" + n + " verkauft)");
                }
                return 1;
            }));
            dispatcher.register(Commands.literal("worth").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                ItemStack s = p.getMainHandItem();
                if (s.isEmpty()) msg(p, "Du hältst nichts in der Hand.");
                else msg(p, id(s) + ": " + money(price(s)) + " (ohne Multi)");
                return 1;
            }));
            dispatcher.register(Commands.literal("baltop").executes(c -> {
                List<Konto> top = daten.spieler.values().stream()
                        .sorted(Comparator.comparingDouble((Konto k) -> k.geld).reversed())
                        .limit(10).toList();
                c.getSource().sendSystemMessage(Component.literal("--- Baltop ---"));
                for (int i = 0; i < top.size(); i++) {
                    String line = (i + 1) + ". " + top.get(i).name + ": " + money(top.get(i).geld);
                    c.getSource().sendSystemMessage(Component.literal(line));
                }
                return 1;
            }));
        });
    }

    private int menu(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SimpleContainer box = new SimpleContainer(54);
        p.openMenu(new SimpleMenuProvider((syncId, inv, player) -> new SellMenu(syncId, inv, box),
                Component.literal("Verkaufen")));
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
                && ItemStack.isSameItemSameComponents(s, new ItemStack(s.getItem()))
                && price(s) > 0;
    }

    private void sell(ServerPlayer p, List<ItemStack> items) {
        Konto k = konto(p);
        double total = 0;
        Map<String, Long> counts = new HashMap<>();
        for (ItemStack s : items) {
            if (s.isEmpty()) continue;
            if (!sellable(s)) {
              p.getInventory().add(s);
if (!s.isEmpty()) p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), s));
                continue;
            }
            String cat = category(s);
            total += price(s) * s.getCount() * multi(k.verkauft.getOrDefault(cat, 0L));
            counts.merge(cat, (long) s.getCount(), Long::sum);
        }
        if (counts.isEmpty()) {
            msg(p, "Nichts verkauft.");
            return;
        }
        counts.forEach((cat, n) -> k.verkauft.merge(cat, n, Long::sum));
        k.geld += total;
        try {
            Files.writeString(dir.resolve("data.json"), gson.toJson(daten));
        } catch (IOException e) {
            System.err.println("CaneSell: Speichern fehlgeschlagen: " + e.getMessage());
        }
        msg(p, "Verkauft für " + money(total));
    }

    private Konto konto(ServerPlayer p) {
        Konto k = daten.spieler.computeIfAbsent(p.getStringUUID(), x -> new Konto());
        k.name = p.getScoreboardName();
        return k;
    }

    private <T> T load(String file, Class<T> type, T fallback) throws IOException {
        Path path = dir.resolve(file);
        if (Files.exists(path)) return gson.fromJson(Files.readString(path), type);
        Files.writeString(path, gson.toJson(fallback));
        return fallback;
    }

    private static Config defaults() {
        Config c = new Config();
        String preise = "sugar_cane=8 sugar=1 paper=1 wheat=3 carrot=2 potato=2 beetroot=2 nether_wart=3 "
                + "melon_slice=1 melon=5 pumpkin=4 cactus=2 bamboo=0.5 cobblestone=0.5 stone=0.8 oak_log=2 "
                + "oak_planks=0.4 coal=4 coal_block=36 raw_iron=8 iron_ingot=10 iron_block=90 gold_ingot=12 "
                + "gold_block=108 emerald=30 emerald_block=270 diamond=80 diamond_block=720 rotten_flesh=1 "
                + "bone=3 string=3 gunpowder=5 ender_pearl=10";
        for (String e : preise.split(" ")) {
            String[] kv = e.split("=");
            c.preise.put(kv[0], Double.parseDouble(kv[1]));
        }
        c.kategorien.put("pflanzen", List.of("sugar_cane", "wheat", "carrot", "potato", "beetroot",
                "nether_wart", "melon_slice", "melon", "pumpkin", "cactus", "bamboo"));
        c.kategorien.put("erze", List.of("coal", "coal_block", "raw_iron", "iron_ingot", "iron_block",
                "gold_ingot", "gold_block", "emerald", "emerald_block", "diamond", "diamond_block"));
        c.kategorien.put("mobdrops", List.of("rotten_flesh", "bone", "string", "gunpowder", "ender_pearl"));
        c.stufen.put("0", 1.0);
        c.stufen.put("1000", 1.25);
        c.stufen.put("5000", 1.5);
        c.stufen.put("20000", 2.0);
        c.stufen.put("100000", 3.0);
        return c;
    }

    private static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
    }

    private double price(ItemStack s) {
        return config.preise.getOrDefault(id(s), config.standardpreis);
    }

    private String category(ItemStack s) {
        for (var e : config.kategorien.entrySet()) {
            if (e.getValue().contains(id(s))) return e.getKey();
        }
        return s.getItem() instanceof BlockItem ? "bloecke" : "sonstiges";
    }

    private double multi(long sold) {
        double result = 1;
        long best = -1;
        for (var e : config.stufen.entrySet()) {
            long t = Long.parseLong(e.getKey());
            if (sold >= t && t > best) {
                best = t;
                result = e.getValue();
            }
        }
        return result;
    }

    private static String money(double v) {
        return String.format(Locale.GERMANY, "%,.2f$", v);
    }

    private static void msg(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal(text));
    }
}
