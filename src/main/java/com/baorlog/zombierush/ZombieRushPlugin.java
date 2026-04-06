package com.baorlog.zombierush;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import org.bukkit.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BellRingEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;

public class ZombieRushPlugin extends JavaPlugin implements Listener {
    private ZombieRushManager rushManager;
    private SpiderHordeManager spiderHordeManager;
    private SpecialCreeperManager specialCreeperManager;
    private SpecialSkeletonManager specialSkeletonManager;
    private GrenadeListener grenadeListener;
    private BukkitTask pendingBellSpawnTask;
    private BukkitTask timeLockTask;
    private TimeLockMode timeLockMode = TimeLockMode.OFF;
    private NamespacedKey specialBowKey;
    private NamespacedKey autoBowKey;
    private NamespacedKey pierceBowKey;
    private NamespacedKey specialSwordKey;
    private NamespacedKey bloodSwordKey;
    private NamespacedKey blastMaceKey;
    private NamespacedKey spearKey;
    private NamespacedKey healingPotionKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.rushManager = new ZombieRushManager(this);
        this.spiderHordeManager = new SpiderHordeManager(this);
        this.specialCreeperManager = new SpecialCreeperManager(this);
        this.specialSkeletonManager = new SpecialSkeletonManager(this);
        this.grenadeListener = new GrenadeListener(this);
        this.specialBowKey = new NamespacedKey(this, "zr_special_bow");
        this.autoBowKey = new NamespacedKey(this, "zr_auto_bow");
        this.pierceBowKey = new NamespacedKey(this, "zr_pierce_bow");
        this.specialSwordKey = new NamespacedKey(this, "zr_special_sword");
        this.bloodSwordKey = new NamespacedKey(this, "zr_blood_sword");
        this.blastMaceKey = new NamespacedKey(this, "zr_blast_mace");
        this.spearKey = new NamespacedKey(this, "zr_spear");
        this.healingPotionKey = new NamespacedKey(this, "zr_healing_potion");

        getServer().getPluginManager().registerEvents(new CombatListener(), this);
        getServer().getPluginManager().registerEvents(new SpecialBowListener(this), this);
        getServer().getPluginManager().registerEvents(new AutoBowListener(this), this);
        getServer().getPluginManager().registerEvents(new PierceBowListener(this), this);
        getServer().getPluginManager().registerEvents(new SpecialSwordListener(this), this);
        getServer().getPluginManager().registerEvents(new BloodSwordListener(this), this);
        getServer().getPluginManager().registerEvents(new BlastMaceListener(this), this);
        getServer().getPluginManager().registerEvents(new SpearListener(this), this);
        getServer().getPluginManager().registerEvents(new HealingPotionListener(this), this);
        getServer().getPluginManager().registerEvents(grenadeListener, this);
        getServer().getPluginManager().registerEvents(specialCreeperManager, this);
        getServer().getPluginManager().registerEvents(specialSkeletonManager, this);
        getServer().getPluginManager().registerEvents(this, this);
        registerCommands();

        if (!getConfig().contains("time-lock-mode")) {
            if (getConfig().contains("always-night")) {
                boolean alwaysNight = getConfig().getBoolean("always-night", true);
                getConfig().set("time-lock-mode", alwaysNight ? "night" : "off");
            } else {
                getConfig().set("time-lock-mode", "night");
            }
            saveConfig();
        }
        setTimeLockMode(resolveTimeLockModeFromConfig(), false);
        getLogger().info("ZombieRush enabled.");
    }

    @Override
    public void onDisable() {
        if (pendingBellSpawnTask != null) {
            pendingBellSpawnTask.cancel();
            pendingBellSpawnTask = null;
        }
        if (timeLockTask != null) {
            timeLockTask.cancel();
            timeLockTask = null;
        }
        if (rushManager != null) {
            rushManager.stop();
            rushManager.clearManagedZombies();
        }
        if (spiderHordeManager != null) {
            spiderHordeManager.shutdown();
        }
        if (specialCreeperManager != null) {
            specialCreeperManager.shutdown();
        }
        if (specialSkeletonManager != null) {
            specialSkeletonManager.shutdown();
        }
        if (grenadeListener != null) {
            grenadeListener.shutdown();
        }
    }

    private void registerCommands() {
        registerCommand("zombie-start", (sender, command, label, args) -> {
            if (args.length > 1) {
                sender.sendMessage(ChatColor.RED + "Usage: /zombie-start [maxZombies]");
                return true;
            }

            Integer overrideTarget = null;

            if (args.length >= 1) {
                try {
                    int parsed = Integer.parseInt(args[0]);
                    if (parsed < 1) {
                        sender.sendMessage(ChatColor.RED + "maxZombies must be >= 1.");
                        return true;
                    }
                    overrideTarget = parsed;
                } catch (NumberFormatException ex) {
                    sender.sendMessage(ChatColor.RED + "maxZombies must be a number.");
                    return true;
                }
            }

            String preferredWorld = sender instanceof Player player ? player.getWorld().getName() : null;
            boolean started = rushManager.start(preferredWorld, overrideTarget);
            if (started) {
                sender.sendMessage(ChatColor.GREEN + "Zombie Rush started. Max zombies: "
                        + rushManager.getTargetTotalZombies());
                broadcastAttackWarning();
            } else {
                sender.sendMessage(ChatColor.YELLOW + "Zombie Rush is already running.");
            }
            return true;
        });

        registerCommand("zombie-stop", (sender, command, label, args) -> {
            if (pendingBellSpawnTask != null) {
                pendingBellSpawnTask.cancel();
                pendingBellSpawnTask = null;
            }
            boolean stopped = rushManager.stop();
            int removedZombies = rushManager.clearManagedZombies();
            int removedSpiders = spiderHordeManager != null ? spiderHordeManager.clearSpecialSpiders() : 0;
            int removedCreepers = specialCreeperManager != null ? specialCreeperManager.clearSpecialCreepers() : 0;
            int removedSkeletons = specialSkeletonManager != null ? specialSkeletonManager.clearSpecialSkeletons() : 0;
            int removedTotal = removedZombies + removedSpiders + removedCreepers + removedSkeletons;
            if (stopped || removedTotal > 0) {
                sender.sendMessage(ChatColor.RED + "Zombie Rush stopped. Removed "
                        + removedTotal + " mobs ("
                        + removedZombies + " zombies, "
                        + removedSpiders + " spiders, "
                        + removedCreepers + " creepers, "
                        + removedSkeletons + " skeletons).");
                return true;
            }
            sender.sendMessage(ChatColor.YELLOW + "Zombie Rush is not running and no managed mobs were found.");
            return true;
        });

        registerCommand("zrreload", (sender, command, label, args) -> {
            reloadConfig();
            rushManager.reloadConfig();
            setTimeLockMode(resolveTimeLockModeFromConfig(), false);
            sender.sendMessage(ChatColor.AQUA + "ZombieRush config reloaded.");
            return true;
        });

        registerCommand("always-night", (sender, command, label, args) -> {
            if (args.length != 0) {
                sender.sendMessage(ChatColor.RED + "Usage: /always-night");
                return true;
            }
            setTimeLockMode(TimeLockMode.NIGHT, true);
            sender.sendMessage(ChatColor.DARK_BLUE + "Time lock set to NIGHT.");
            return true;
        });

        registerCommand("always-day", (sender, command, label, args) -> {
            if (args.length != 0) {
                sender.sendMessage(ChatColor.RED + "Usage: /always-day");
                return true;
            }
            setTimeLockMode(TimeLockMode.DAY, true);
            sender.sendMessage(ChatColor.GOLD + "Time lock set to DAY.");
            return true;
        });

        registerCommand("always-time-off", (sender, command, label, args) -> {
            if (args.length != 0) {
                sender.sendMessage(ChatColor.RED + "Usage: /always-time-off");
                return true;
            }
            setTimeLockMode(TimeLockMode.OFF, true);
            sender.sendMessage(ChatColor.GRAY + "Time lock disabled. World time is now vanilla/normal.");
            return true;
        });

        registerCommand("give-zbow", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zbow <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zbow [player]");
                return true;
            }

            target.getInventory().addItem(createSpecialBow());
            sender.sendMessage(ChatColor.LIGHT_PURPLE + "Given special bow to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.LIGHT_PURPLE + "You received a special bow from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zautobow", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zautobow <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zautobow [player]");
                return true;
            }

            target.getInventory().addItem(createAutoBow());
            sender.sendMessage(ChatColor.YELLOW + "Given auto bow to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.YELLOW + "You received an auto bow from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zpiercebow", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zpiercebow <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zpiercebow [player]");
                return true;
            }

            target.getInventory().addItem(createPierceBow());
            sender.sendMessage(ChatColor.RED + "Given pierce bow to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.RED + "You received a pierce bow from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zsword", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zsword <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zsword [player]");
                return true;
            }

            target.getInventory().addItem(createSpecialSword());
            sender.sendMessage(ChatColor.AQUA + "Given special sword to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.AQUA + "You received a special sword from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zbloodsword", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zbloodsword <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zbloodsword [player]");
                return true;
            }

            target.getInventory().addItem(createBloodSword());
            sender.sendMessage(ChatColor.DARK_RED + "Given blood sword to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.DARK_RED + "You received a blood sword from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zblastmace", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zblastmace <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zblastmace [player]");
                return true;
            }

            target.getInventory().addItem(createBlastMace());
            sender.sendMessage(ChatColor.GOLD + "Given blast mace to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.GOLD + "You received a blast mace from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zspear", (sender, command, label, args) -> {
            Player target;
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zspear <player>");
                    return true;
                }
                target = player;
            } else if (args.length == 1) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zspear [player]");
                return true;
            }

            target.getInventory().addItem(createSpear());
            sender.sendMessage(ChatColor.GREEN + "Given spear to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.GREEN + "You received a spear from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-zhp", (sender, command, label, args) -> {
            Player target;
            int amount = 1;

            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-zhp <player> [amount]");
                    return true;
                }
                target = player;
            } else if (args.length <= 2) {
                target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[0]);
                    return true;
                }
                if (args.length == 2) {
                    try {
                        amount = Integer.parseInt(args[1]);
                        if (amount < 1) {
                            sender.sendMessage(ChatColor.RED + "amount must be >= 1");
                            return true;
                        }
                    } catch (NumberFormatException ex) {
                        sender.sendMessage(ChatColor.RED + "amount must be a number");
                        return true;
                    }
                }
            } else {
                sender.sendMessage(ChatColor.RED + "Usage: /give-zhp <player> [amount]");
                return true;
            }

            ItemStack potion = createHealingPotion();
            potion.setAmount(Math.min(amount, potion.getMaxStackSize()));
            int remaining = amount;
            while (remaining > 0) {
                ItemStack stack = potion.clone();
                int giveNow = Math.min(remaining, stack.getMaxStackSize());
                stack.setAmount(giveNow);
                target.getInventory().addItem(stack);
                remaining -= giveNow;
            }

            sender.sendMessage(ChatColor.RED + "Given " + amount + " healing potions to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.RED + "You received " + amount + " healing potions from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("give-znade", (sender, command, label, args) -> {
            if (grenadeListener == null) {
                sender.sendMessage(ChatColor.RED + "Grenade system is not ready.");
                return true;
            }
            if (args.length < 1 || args.length > 3) {
                sender.sendMessage(ChatColor.RED + "Usage: /give-znade <frag|molotov|pipe> [player|amount] [amount]");
                return true;
            }

            GrenadeListener.GrenadeType type = grenadeListener.parseGrenadeType(args[0]);
            if (type == null) {
                sender.sendMessage(ChatColor.RED + "Unknown grenade type. Use: frag, molotov, pipe");
                return true;
            }

            Player target = null;
            int amount = 1;

            if (args.length == 1) {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Usage: /give-znade <frag|molotov|pipe> <player> [amount]");
                    return true;
                }
                target = player;
            } else if (args.length == 2) {
                Player found = Bukkit.getPlayerExact(args[1]);
                if (found != null) {
                    target = found;
                } else {
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage(ChatColor.RED + "Usage: /give-znade <frag|molotov|pipe> <player> [amount]");
                        return true;
                    }
                    target = player;
                    try {
                        amount = Integer.parseInt(args[1]);
                        if (amount < 1) {
                            sender.sendMessage(ChatColor.RED + "amount must be >= 1");
                            return true;
                        }
                    } catch (NumberFormatException ex) {
                        sender.sendMessage(ChatColor.RED + "Player not found: " + args[1]);
                        return true;
                    }
                }
            } else {
                Player found = Bukkit.getPlayerExact(args[1]);
                if (found == null) {
                    sender.sendMessage(ChatColor.RED + "Player not found: " + args[1]);
                    return true;
                }
                target = found;
                try {
                    amount = Integer.parseInt(args[2]);
                    if (amount < 1) {
                        sender.sendMessage(ChatColor.RED + "amount must be >= 1");
                        return true;
                    }
                } catch (NumberFormatException ex) {
                    sender.sendMessage(ChatColor.RED + "amount must be a number");
                    return true;
                }
            }

            ItemStack base = grenadeListener.createGrenadeItem(type);
            int remaining = amount;
            while (remaining > 0) {
                ItemStack stack = base.clone();
                int giveNow = Math.min(remaining, stack.getMaxStackSize());
                stack.setAmount(giveNow);
                target.getInventory().addItem(stack);
                remaining -= giveNow;
            }

            sender.sendMessage(ChatColor.GOLD + "Given " + amount + " " + type.name().toLowerCase() + " grenade(s) to " + target.getName() + ".");
            if (sender != target) {
                target.sendMessage(ChatColor.GOLD + "You received " + amount + " " + type.name().toLowerCase() + " grenade(s) from " + sender.getName() + ".");
            }
            return true;
        });

        registerCommand("spawn-zombie", (sender, command, label, args) -> {
            ParsedSpawnArgs parsed = parseSpawnCommandArgs(
                    sender,
                    args,
                    Math.max(1, getConfig().getInt("bell-spawn-count", 200)),
                    "/spawn-zombie [amount] [x y z]"
            );
            if (parsed == null) {
                return true;
            }

            String preferredWorld = parsed.anchor != null && parsed.anchor.getWorld() != null
                    ? parsed.anchor.getWorld().getName()
                    : sender instanceof Player player ? player.getWorld().getName() : null;
            int queued = rushManager.enqueueFiniteWave(preferredWorld, parsed.amount, parsed.anchor);
            if (queued == -1) {
                sender.sendMessage(ChatColor.YELLOW + "Zombie Rush command mode is running. Stop it before spawning finite waves.");
                return true;
            }
            if (queued <= 0) {
                sender.sendMessage(ChatColor.YELLOW + "No valid world was found to queue zombies.");
                return true;
            }

            sender.sendMessage(ChatColor.GOLD + "Queued " + parsed.amount + " zombies. Pending finite wave: " + queued + ".");
            broadcastAttackWarning();
            return true;
        });

        registerCommand("spawn-spider", (sender, command, label, args) -> {
            ParsedSpawnArgs parsed = parseSpawnCommandArgs(sender, args, 3, "/spawn-spider [count] [x y z]");
            if (parsed == null) {
                return true;
            }

            String preferredWorld = parsed.anchor != null && parsed.anchor.getWorld() != null
                    ? parsed.anchor.getWorld().getName()
                    : sender instanceof Player player ? player.getWorld().getName() : null;

            int spawned = spiderHordeManager.spawnSpecialSpiders(preferredWorld, parsed.amount, parsed.anchor);
            if (spawned <= 0) {
                sender.sendMessage(ChatColor.RED + "No valid location/world found to spawn spiders.");
                return true;
            }

            sender.sendMessage(ChatColor.DARK_GREEN + "Spawned " + spawned + " hunter spiders.");
            return true;
        });

        registerCommand("spawn-creeper", (sender, command, label, args) -> {
            ParsedSpawnArgs parsed = parseSpawnCommandArgs(sender, args, 3, "/spawn-creeper [count] [x y z]");
            if (parsed == null) {
                return true;
            }

            String preferredWorld = parsed.anchor != null && parsed.anchor.getWorld() != null
                    ? parsed.anchor.getWorld().getName()
                    : sender instanceof Player player ? player.getWorld().getName() : null;

            int spawned = specialCreeperManager.spawnSpecialCreepers(preferredWorld, parsed.amount, parsed.anchor);
            if (spawned <= 0) {
                sender.sendMessage(ChatColor.RED + "No valid location/world found to spawn creepers.");
                return true;
            }

            sender.sendMessage(ChatColor.DARK_GREEN + "Spawned " + spawned + " special creepers.");
            return true;
        });

        registerCommand("spawn-skeleton", (sender, command, label, args) -> {
            ParsedSpawnArgs parsed = parseSpawnCommandArgs(sender, args, 3, "/spawn-skeleton [count] [x y z]");
            if (parsed == null) {
                return true;
            }

            String preferredWorld = parsed.anchor != null && parsed.anchor.getWorld() != null
                    ? parsed.anchor.getWorld().getName()
                    : sender instanceof Player player ? player.getWorld().getName() : null;

            int spawned = specialSkeletonManager.spawnSpecialSkeletons(preferredWorld, parsed.amount, parsed.anchor);
            if (spawned <= 0) {
                sender.sendMessage(ChatColor.RED + "No valid location/world found to spawn skeletons.");
                return true;
            }

            sender.sendMessage(ChatColor.DARK_GREEN + "Spawned " + spawned + " special skeletons.");
            return true;
        });
    }

    private ParsedSpawnArgs parseSpawnCommandArgs(
            CommandSender sender,
            String[] args,
            int defaultAmount,
            String usage
    ) {
        if (!(args.length == 0 || args.length == 1 || args.length == 3 || args.length == 4)) {
            sender.sendMessage(ChatColor.RED + "Usage: " + usage);
            return null;
        }

        int amount = defaultAmount;
        int coordStartIndex = 0;
        if (args.length == 1 || args.length == 4) {
            try {
                amount = Integer.parseInt(args[0]);
                if (amount < 1) {
                    sender.sendMessage(ChatColor.RED + "amount/count must be >= 1");
                    return null;
                }
                coordStartIndex = 1;
            } catch (NumberFormatException ex) {
                sender.sendMessage(ChatColor.RED + "amount/count must be a number");
                return null;
            }
        }

        Location anchor = null;
        if (args.length == 3 || args.length == 4) {
            double x;
            double y;
            double z;
            try {
                x = Double.parseDouble(args[coordStartIndex]);
                y = Double.parseDouble(args[coordStartIndex + 1]);
                z = Double.parseDouble(args[coordStartIndex + 2]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(ChatColor.RED + "x y z must be numbers");
                return null;
            }

            World world = sender instanceof Player player
                    ? player.getWorld()
                    : (Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0));
            if (world == null) {
                sender.sendMessage(ChatColor.RED + "No world available for spawn coordinates.");
                return null;
            }

            anchor = new Location(world, x, y, z);
        }

        return new ParsedSpawnArgs(amount, anchor);
    }

    private void registerCommand(String commandName, CommandExecutor executor) {
        PluginCommand command = getCommand(commandName);
        if (command == null) {
            getLogger().severe("Missing command in plugin.yml: " + commandName);
            return;
        }
        command.setExecutor(executor);
    }

    private void broadcastAttackWarning() {
        Bukkit.broadcastMessage(
                ChatColor.DARK_RED + "" + ChatColor.BOLD + "CANH BAO: "
                        + ChatColor.RED + "A ZOMBIE HORDE IS APPROACHING!"
        );

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendTitle(
                    ChatColor.DARK_RED + "" + ChatColor.BOLD + "ZOMBIE ATTACK!",
                    ChatColor.RED + "A zombie horde is approaching...",
                    10, 70, 20
            );
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.85f);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.25f);
        }
    }

    public ZombieRushManager getRushManager() {
        return rushManager;
    }

    public GrenadeListener getGrenadeListener() {
        return grenadeListener;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBellRing(BellRingEvent event) {
        Entity source = event.getEntity();
        if (!(source instanceof Player player)) {
            return;
        }
        if (pendingBellSpawnTask != null) {
            player.sendMessage(ChatColor.YELLOW + "A zombie horde is already incoming...");
            return;
        }

        int burstCount = Math.max(1, getConfig().getInt("bell-spawn-count", 200));
        long delayTicks = Math.max(0L, getConfig().getLong("bell-spawn-delay-ticks", 40L));
        String worldName = player.getWorld().getName();

        playBellImpact(player);

        pendingBellSpawnTask = Bukkit.getScheduler().runTaskLater(this, () -> {
            pendingBellSpawnTask = null;
            int queued = rushManager.enqueueFiniteWave(worldName, burstCount);
            if (queued == -1) {
                player.sendMessage(ChatColor.YELLOW + "Zombie Rush command mode is running. Stop it before ringing bell.");
                return;
            }
            if (queued <= 0) {
                player.sendMessage(ChatColor.YELLOW + "Bell rang, but no valid world was found.");
                return;
            }

            player.sendMessage(ChatColor.GOLD + "You rang the warning bell. Wave queued: " + queued + " zombies.");
            broadcastAttackWarning();
        }, delayTicks);
    }

    public boolean isSpecialBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(specialBowKey, PersistentDataType.BYTE);
    }

    public boolean isSpecialSword(ItemStack item) {
        if (item == null || item.getType() != Material.NETHERITE_SWORD) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(specialSwordKey, PersistentDataType.BYTE);
    }

    public boolean isAutoBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(autoBowKey, PersistentDataType.BYTE);
    }

    public boolean isPierceBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(pierceBowKey, PersistentDataType.BYTE);
    }

    public boolean isBloodSword(ItemStack item) {
        if (item == null || item.getType() != Material.NETHERITE_SWORD) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(bloodSwordKey, PersistentDataType.BYTE);
    }

    public boolean isBlastMace(ItemStack item) {
        if (item == null || item.getType() != Material.MACE) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(blastMaceKey, PersistentDataType.BYTE);
    }

    public boolean isSpear(ItemStack item) {
        if (item == null || !item.getType().name().endsWith("_SPEAR")) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(spearKey, PersistentDataType.BYTE);
    }

    public boolean isHealingPotion(ItemStack item) {
        if (item == null || item.getType() != Material.POTION) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(healingPotionKey, PersistentDataType.BYTE);
    }

    private ItemStack createSpecialBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta == null) {
            return bow;
        }

        meta.setDisplayName(ChatColor.GOLD + "Baorlog Storm Bow");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.POWER, 3, true);
        meta.getPersistentDataContainer().set(specialBowKey, PersistentDataType.BYTE, (byte) 1);
        bow.setItemMeta(meta);
        return bow;
    }

    private ItemStack createSpecialSword() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta == null) {
            return sword;
        }

        meta.setDisplayName(ChatColor.AQUA + "Baorlog Reaver");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.SHARPNESS, 5, true);
        meta.addEnchant(Enchantment.KNOCKBACK, 2, true);
        meta.addEnchant(Enchantment.SWEEPING_EDGE, 3, true);
        meta.getPersistentDataContainer().set(specialSwordKey, PersistentDataType.BYTE, (byte) 1);
        sword.setItemMeta(meta);
        return sword;
    }

    private ItemStack createAutoBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta == null) {
            return bow;
        }

        meta.setDisplayName(ChatColor.YELLOW + "Baorlog Auto Bow");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.POWER, 4, true);
        meta.addEnchant(Enchantment.INFINITY, 1, true);
        meta.getPersistentDataContainer().set(autoBowKey, PersistentDataType.BYTE, (byte) 1);
        bow.setItemMeta(meta);
        return bow;
    }

    private ItemStack createPierceBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta == null) {
            return bow;
        }

        meta.setDisplayName(ChatColor.DARK_RED + "Baorlog Piercer Bow");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.POWER, 5, true);
        meta.addEnchant(Enchantment.PUNCH, 1, true);
        meta.addEnchant(Enchantment.INFINITY, 1, true);
        meta.getPersistentDataContainer().set(pierceBowKey, PersistentDataType.BYTE, (byte) 1);
        bow.setItemMeta(meta);
        return bow;
    }

    private ItemStack createBloodSword() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta == null) {
            return sword;
        }

        meta.setDisplayName(ChatColor.DARK_RED + "Baorlog Bloodrend");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.SHARPNESS, 5, true);
        meta.addEnchant(Enchantment.FIRE_ASPECT, 2, true);
        meta.addEnchant(Enchantment.KNOCKBACK, 2, true);
        meta.addEnchant(Enchantment.SWEEPING_EDGE, 3, true);
        meta.getPersistentDataContainer().set(bloodSwordKey, PersistentDataType.BYTE, (byte) 1);
        sword.setItemMeta(meta);
        return sword;
    }

    private ItemStack createBlastMace() {
        ItemStack mace = new ItemStack(Material.MACE);
        ItemMeta meta = mace.getItemMeta();
        if (meta == null) {
            return mace;
        }

        meta.setDisplayName(ChatColor.GOLD + "Baorlog Siege Mace");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.DENSITY, 5, true);
        meta.addEnchant(Enchantment.BREACH, 4, true);
        meta.getPersistentDataContainer().set(blastMaceKey, PersistentDataType.BYTE, (byte) 1);
        mace.setItemMeta(meta);
        return mace;
    }

    private ItemStack createSpear() {
        ItemStack spear = new ItemStack(Material.NETHERITE_SPEAR);
        ItemMeta meta = spear.getItemMeta();
        if (meta == null) {
            return spear;
        }

        meta.setDisplayName(ChatColor.GREEN + "Baorlog War Spear");
        meta.setUnbreakable(true);
        meta.addEnchant(Enchantment.IMPALING, 5, true);
        meta.addEnchant(Enchantment.LOYALTY, 3, true);
        meta.getPersistentDataContainer().set(spearKey, PersistentDataType.BYTE, (byte) 1);
        spear.setItemMeta(meta);
        return spear;
    }

    private ItemStack createHealingPotion() {
        ItemStack potion = new ItemStack(Material.POTION);
        ItemMeta rawMeta = potion.getItemMeta();
        if (!(rawMeta instanceof PotionMeta meta)) {
            return potion;
        }

        meta.setDisplayName(ChatColor.RED + "Baorlog Healing Flask");
        meta.setBasePotionType(PotionType.WATER);
        meta.setColor(Color.fromRGB(208, 42, 42));
        meta.setMaxStackSize(16);
        meta.getPersistentDataContainer().set(healingPotionKey, PersistentDataType.BYTE, (byte) 1);
        potion.setItemMeta(meta);

        // Keep vanilla drink animation, but shorten consume time to 1 second.
        potion.setData(
                DataComponentTypes.CONSUMABLE,
                Consumable.consumable()
                        .consumeSeconds(1.0f)
                        .animation(ItemUseAnimation.DRINK)
        );
        // Prevent empty bottle remainder for this custom flask.
        potion.unsetData(DataComponentTypes.USE_REMAINDER);
        return potion;
    }

    private void playBellImpact(Player source) {
        Location sourceLoc = source.getLocation();
        World sourceWorld = source.getWorld();
        playBellLayer(sourceWorld, sourceLoc, 3.2f, 0.64f);
        playBellLayer(sourceWorld, sourceLoc, 2.8f, 0.56f);
        Bukkit.getScheduler().runTaskLater(this, () -> playBellLayer(sourceWorld, sourceLoc, 2.2f, 0.52f), 6L);
        Bukkit.getScheduler().runTaskLater(this, () -> playBellLayer(sourceWorld, sourceLoc, 1.8f, 0.48f), 12L);
    }

    private void playBellLayer(World sourceWorld, Location sourceLoc, float volume, float pitch) {
        for (Player online : sourceWorld.getPlayers()) {
            if (online.getLocation().distanceSquared(sourceLoc) > 40.0 * 40.0) {
                continue;
            }
            online.playSound(sourceLoc, Sound.BLOCK_BELL_USE, SoundCategory.MASTER, volume, pitch);
            online.playSound(sourceLoc, Sound.BLOCK_BELL_RESONATE, SoundCategory.MASTER, volume, pitch);
        }
    }

    private TimeLockMode resolveTimeLockModeFromConfig() {
        String raw = getConfig().getString("time-lock-mode", "night");
        if (raw == null) {
            return TimeLockMode.NIGHT;
        }
        return switch (raw.trim().toLowerCase()) {
            case "day" -> TimeLockMode.DAY;
            case "off" -> TimeLockMode.OFF;
            default -> TimeLockMode.NIGHT;
        };
    }

    private void setTimeLockMode(TimeLockMode mode, boolean persist) {
        this.timeLockMode = mode == null ? TimeLockMode.OFF : mode;

        if (persist) {
            getConfig().set("time-lock-mode", this.timeLockMode.configValue);
            // Keep legacy key for backward compatibility with older config readers.
            getConfig().set("always-night", this.timeLockMode == TimeLockMode.NIGHT);
            saveConfig();
        }

        if (this.timeLockMode == TimeLockMode.OFF) {
            if (timeLockTask != null) {
                timeLockTask.cancel();
                timeLockTask = null;
            }
            return;
        }

        applyTimeLockToAllWorlds();
        if (timeLockTask == null) {
            timeLockTask = Bukkit.getScheduler().runTaskTimer(this, this::applyTimeLockToAllWorlds, 40L, 40L);
        }
    }

    private void applyTimeLockToAllWorlds() {
        long targetTime = timeLockMode == TimeLockMode.DAY ? 1000L : 18000L;
        for (World world : Bukkit.getWorlds()) {
            world.setTime(targetTime);
        }
    }

    private static final class ParsedSpawnArgs {
        private final int amount;
        private final Location anchor;

        private ParsedSpawnArgs(int amount, Location anchor) {
            this.amount = amount;
            this.anchor = anchor;
        }
    }

    private enum TimeLockMode {
        NIGHT("night"),
        DAY("day"),
        OFF("off");

        private final String configValue;

        TimeLockMode(String configValue) {
            this.configValue = configValue;
        }
    }
}
