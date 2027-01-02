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
