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
