package com.baorlog.zombierush;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.bukkit.block.data.type.Door;

public class ZombieRushManager {
    public static final String TAG_ZR_ZOMBIE = "zr_zombie";
    public static final String TAG_NORMAL = "zr_normal";
    public static final String TAG_ARMORED = "zr_armored";
    public static final String TAG_BRUTE = "zr_brute";

    private final ZombieRushPlugin plugin;
    private final Random random = new Random();
    private final Map<UUID, UnstuckState> unstuckStates = new HashMap<>();
    private BukkitTask spawnTask;
    private BukkitTask aiTask;
    private boolean configBoostEnabled;
    private boolean configAirSteeringEnabled;
    private boolean boostEnabled;
    private boolean airSteeringEnabled;
    private boolean maintainTargetMode;
    private int finiteSpawnRemaining;
    private Location finiteSpawnAnchorOverride;

    private int configTargetTotalZombies;
    private int targetTotalZombies;
    private int checkIntervalTicks;
    private int spawnBatchPerTick;
    private String spawnWorldName;
    private String activeWorldName;
    private double spawnX;
    private double spawnY;
    private double spawnZ;
    private double spawnSpreadRadius;
    private double chainBoostGroundRadius;
    private double chainBoostAirRadius;
    private int chainBoostTriggerNeighborsGround;
    private int chainBoostTriggerNeighborsAir;
    private int chainBoostCooldownTicks;
    private int chainBoostCooldownGroundTicks;
    private int chainBoostCooldownAirTicks;
    private int chainBoostGroundStuckTicksRequired;
    private double chainBoostGroundStuckDistanceSquared;
    private double chainBoostHorizontalGround;
    private double chainBoostVerticalGroundMin;
    private double chainBoostVerticalGround;
    private int chainBoostGroundPowerMaxNeighbors;
    private double chainBoostHorizontalAir;
    private double chainBoostVerticalAir;
    private double chainBoostMaxYVelocity;
    private double chainBoostMaxWorldY;
    private int chainBoostExtraCooldownPer10Y;
    private double chainBoostNearTargetYThreshold;
    private int chainBoostNearTargetExtraCooldown;
    private double chainBoostAirSteerStrength;
    private double chainBoostAirMaxHorizontalSpeed;
    private double chainBoostRequireTargetAboveY;
    private double chainBoostAirStopWhenAboveY;
    private double chainBoostAirSameLevelYTolerance;
    private double chainBoostAirBelowRangeY;
    private int chainBoostAirMinBelowNeighbors;
    private boolean forceWoodDoorBreak;
    private double forceWoodDoorBreakRange;
    private boolean aggressiveLedgeChase;
    private int aggressiveLedgeChaseStuckTicks;
    private double aggressiveLedgeChasePush;
    private double pipeBombAttractRadius;
    private double pipeBombSteerMinStrength;
    private double pipeBombSteerMaxStrength;
    private double pipeBombHorizontalCapMin;
    private double pipeBombHorizontalCapMax;

    public ZombieRushManager(ZombieRushPlugin plugin) {
        this.plugin = plugin;
        reloadConfig();
    }

    public void reloadConfig() {
        FileConfiguration cfg = plugin.getConfig();
        this.configTargetTotalZombies = Math.max(1, cfg.getInt("target-total-zombies", 200));
        if (this.spawnTask == null) {
            this.targetTotalZombies = this.configTargetTotalZombies;
        }
        this.checkIntervalTicks = Math.max(10, cfg.getInt("check-interval-ticks", 10));
        this.spawnBatchPerTick = Math.max(1, cfg.getInt("spawn-batch-per-tick", 50));
        this.spawnWorldName = cfg.getString("spawn-world", "");
        this.spawnX = cfg.getDouble("spawn-x", -264.0);
        this.spawnY = cfg.getDouble("spawn-y", 64.0);
        this.spawnZ = cfg.getDouble("spawn-z", -34.0);
        this.spawnSpreadRadius = Math.max(0.0, cfg.getDouble("spawn-spread-radius", 2.0));
        this.configBoostEnabled = cfg.getBoolean("chain-boost.enabled", true);
        this.configAirSteeringEnabled = cfg.getBoolean("chain-boost.air-steering-enabled", true);
        double fallbackBoostRadius = Math.max(0.2, cfg.getDouble("chain-boost.radius", 1.2));
        this.chainBoostGroundRadius = Math.max(
                0.2,
                cfg.getDouble("chain-boost.ground-radius", fallbackBoostRadius)
        );
        this.chainBoostAirRadius = Math.max(
                0.2,
                cfg.getDouble("chain-boost.air-radius", fallbackBoostRadius)
        );
        this.chainBoostTriggerNeighborsGround = Math.max(
                1,
                cfg.getInt("chain-boost.trigger-neighbors-ground", 3)
        );
        this.chainBoostTriggerNeighborsAir = Math.max(
                1,
                cfg.getInt("chain-boost.trigger-neighbors-air", 1)
        );
        this.chainBoostCooldownTicks = Math.max(1, cfg.getInt("chain-boost.cooldown-ticks", 2));
        this.chainBoostCooldownGroundTicks = Math.max(1, cfg.getInt("chain-boost.cooldown-ground-ticks", 2));
        this.chainBoostCooldownAirTicks = Math.max(1, cfg.getInt("chain-boost.cooldown-air-ticks", 2));
        this.chainBoostGroundStuckTicksRequired = Math.max(
                1,
                cfg.getInt("chain-boost.ground-stuck-ticks-required", 1)
        );
        this.chainBoostGroundStuckDistanceSquared = Math.max(
                1.0e-4,
                cfg.getDouble("chain-boost.ground-stuck-distance-squared", 0.01)
        );
        this.chainBoostGroundPowerMaxNeighbors = Math.max(
                1,
                cfg.getInt("chain-boost.ground-power-max-neighbors", 10)
        );
        this.chainBoostHorizontalGround = cfg.getDouble("chain-boost.horizontal-ground", 0.08);
        this.chainBoostVerticalGround = cfg.getDouble("chain-boost.vertical-ground", 1.05);
        this.chainBoostVerticalGroundMin = cfg.getDouble("chain-boost.vertical-ground-min", 0.58);
        if (this.chainBoostVerticalGroundMin > this.chainBoostVerticalGround) {
            double temp = this.chainBoostVerticalGroundMin;
            this.chainBoostVerticalGroundMin = this.chainBoostVerticalGround;
            this.chainBoostVerticalGround = temp;
        }
        this.chainBoostHorizontalAir = cfg.getDouble("chain-boost.horizontal-air", 0.015);
        this.chainBoostVerticalAir = cfg.getDouble("chain-boost.vertical-air", 0.58);
        this.chainBoostMaxYVelocity = Math.max(0.4, cfg.getDouble("chain-boost.max-y-velocity", 3.80));
        this.chainBoostMaxWorldY = cfg.getDouble("chain-boost.max-world-y", 150.0);
        this.chainBoostExtraCooldownPer10Y = Math.max(0, cfg.getInt("chain-boost.extra-cooldown-per-10y", 1));
        this.chainBoostNearTargetYThreshold = cfg.getDouble("chain-boost.near-target-y-threshold", 3.0);
        this.chainBoostNearTargetExtraCooldown = Math.max(0, cfg.getInt("chain-boost.near-target-extra-cooldown", 0));
        this.chainBoostAirSteerStrength = Math.max(0.0, cfg.getDouble("chain-boost.air-steer-strength", 0.012));
        this.chainBoostAirMaxHorizontalSpeed = Math.max(0.05, cfg.getDouble("chain-boost.air-max-horizontal-speed", 0.34));
        this.chainBoostRequireTargetAboveY = cfg.getDouble("chain-boost.require-target-above-y", 0.5);
        this.chainBoostAirStopWhenAboveY = cfg.getDouble("chain-boost.air-stop-when-above-y", 3.0);
        this.chainBoostAirSameLevelYTolerance = Math.max(
                0.05,
                cfg.getDouble("chain-boost.air-same-level-y-tolerance", 0.45)
        );
        this.chainBoostAirBelowRangeY = Math.max(0.2, cfg.getDouble("chain-boost.air-below-range-y", 1.0));
        this.chainBoostAirMinBelowNeighbors = Math.max(1, cfg.getInt("chain-boost.air-min-below-neighbors", 2));
        this.forceWoodDoorBreak = cfg.getBoolean("force-wood-door-break", true);
        this.forceWoodDoorBreakRange = Math.max(0.7, cfg.getDouble("force-wood-door-break-range", 1.8));
        this.aggressiveLedgeChase = cfg.getBoolean("aggressive-ledge-chase", true);
        this.aggressiveLedgeChaseStuckTicks = Math.max(1, cfg.getInt("aggressive-ledge-chase-stuck-ticks", 20));
        this.aggressiveLedgeChasePush = cfg.getDouble("aggressive-ledge-chase-push", 0.22);
        this.pipeBombAttractRadius = Math.max(2.0, cfg.getDouble("grenades.pipe.aggro-radius", 28.0));
        this.pipeBombSteerMinStrength = Math.max(0.005, cfg.getDouble("grenades.pipe.zombie-steer-min-strength", 0.025));
        this.pipeBombSteerMaxStrength = Math.max(0.01, cfg.getDouble("grenades.pipe.zombie-steer-strength", 0.11));
        if (pipeBombSteerMaxStrength < pipeBombSteerMinStrength) {
            double tmp = pipeBombSteerMaxStrength;
            pipeBombSteerMaxStrength = pipeBombSteerMinStrength;
            pipeBombSteerMinStrength = tmp;
        }
        this.pipeBombHorizontalCapMin = Math.max(0.12, cfg.getDouble("grenades.pipe.zombie-min-horizontal-speed", 0.24));
        this.pipeBombHorizontalCapMax = Math.max(0.15, cfg.getDouble("grenades.pipe.zombie-max-horizontal-speed", 0.42));
        if (pipeBombHorizontalCapMax < pipeBombHorizontalCapMin) {
            double tmp = pipeBombHorizontalCapMax;
            pipeBombHorizontalCapMax = pipeBombHorizontalCapMin;
            pipeBombHorizontalCapMin = tmp;
        }
    }

    public boolean isRunning() {
        return spawnTask != null;
    }

    public boolean isMaintainTargetMode() {
        return spawnTask != null && maintainTargetMode;
    }

    public boolean start(String preferredWorldName) {
        return start(preferredWorldName, null);
    }

    public boolean start(String preferredWorldName, Integer overrideTargetTotal) {
        if (spawnTask != null) {
            return false;
        }
        this.targetTotalZombies = overrideTargetTotal == null
                ? this.configTargetTotalZombies
                : Math.max(1, overrideTargetTotal);
        this.maintainTargetMode = true;
        this.finiteSpawnRemaining = 0;
        this.finiteSpawnAnchorOverride = null;
        this.boostEnabled = this.configBoostEnabled;
        this.airSteeringEnabled = this.configAirSteeringEnabled;
        this.activeWorldName = preferredWorldName == null || preferredWorldName.isBlank()
                ? this.spawnWorldName
                : preferredWorldName;
        spawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::spawnTick, 20L, checkIntervalTicks);
        ensureAiTaskRunning();
        return true;
    }

    public boolean start() {
        return start(null);
    }

    public boolean stop() {
        boolean stoppedAny = false;
        if (spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
            stoppedAny = true;
        }
        if (aiTask != null) {
            aiTask.cancel();
            aiTask = null;
            stoppedAny = true;
        }
        this.maintainTargetMode = false;
        this.finiteSpawnRemaining = 0;
        this.finiteSpawnAnchorOverride = null;
        unstuckStates.clear();
        return stoppedAny;
    }

    public int clearManagedZombies() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Zombie zombie : world.getEntitiesByClass(Zombie.class)) {
                if (!zombie.getScoreboardTags().contains(TAG_ZR_ZOMBIE)) {
                    continue;
                }
                zombie.remove();
                removed++;
            }
        }
        unstuckStates.clear();
        return removed;
    }

    public int getTargetTotalZombies() {
        return targetTotalZombies;
    }

    public int spawnBurst(String preferredWorldName, int totalToSpawn) {
        int requested = Math.max(1, totalToSpawn);
        String previousActiveWorld = this.activeWorldName;
        this.boostEnabled = this.configBoostEnabled;
        this.airSteeringEnabled = this.configAirSteeringEnabled;
        if (preferredWorldName != null && !preferredWorldName.isBlank()) {
            this.activeWorldName = preferredWorldName;
        }

        World world = resolveSpawnWorld();
        if (world == null) {
            this.activeWorldName = previousActiveWorld;
            return 0;
        }

        int spawned = 0;
        int attempts = 0;
        int maxAttempts = Math.max(requested * 6, requested);
        while (spawned < requested && attempts < maxAttempts) {
            if (spawnOne(world)) {
                spawned++;
            }
            attempts++;
        }

        retargetManagedZombies(world);
        ensureAiTaskRunning();
        this.activeWorldName = previousActiveWorld;
        return spawned;
    }

    public int enqueueWave(String preferredWorldName, int additionalToSpawn) {
        return enqueueFiniteWave(preferredWorldName, additionalToSpawn);
    }

    public int enqueueFiniteWave(String preferredWorldName, int additionalToSpawn) {
        return enqueueFiniteWave(preferredWorldName, additionalToSpawn, null);
    }

    public int enqueueFiniteWave(String preferredWorldName, int additionalToSpawn, Location spawnAnchorOverride) {
        int requested = Math.max(1, additionalToSpawn);
        if (spawnAnchorOverride != null && spawnAnchorOverride.getWorld() != null) {
            this.activeWorldName = spawnAnchorOverride.getWorld().getName();
        } else if (preferredWorldName != null && !preferredWorldName.isBlank()) {
            this.activeWorldName = preferredWorldName;
        }
        this.boostEnabled = this.configBoostEnabled;
        this.airSteeringEnabled = this.configAirSteeringEnabled;

        World world = resolveSpawnWorld();
        if (world == null) {
            return 0;
        }

        if (spawnTask != null && maintainTargetMode) {
            return -1;
        }

        this.maintainTargetMode = false;
        if (spawnAnchorOverride != null) {
            this.finiteSpawnAnchorOverride = toWorldLocation(world, spawnAnchorOverride);
        } else if (this.finiteSpawnRemaining <= 0) {
            this.finiteSpawnAnchorOverride = null;
        }
        this.finiteSpawnRemaining += requested;
        this.targetTotalZombies = countManagedZombiesInWorld(world) + finiteSpawnRemaining;

        if (spawnTask == null) {
            spawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::spawnTick, 20L, checkIntervalTicks);
        }
        ensureAiTaskRunning();
        return finiteSpawnRemaining;
    }

    public boolean isBoostEnabled() {
        return boostEnabled;
    }

    public boolean isAirSteeringEnabled() {
        return airSteeringEnabled;
    }

    private void spawnTick() {
        World world = resolveSpawnWorld();
        if (world == null) {
            return;
        }

        if (maintainTargetMode) {
            int alive = countManagedZombiesInWorld(world);
            int missing = targetTotalZombies - alive;
            int toSpawn = Math.min(spawnBatchPerTick, missing);
            for (int i = 0; i < toSpawn; i++) {
                spawnOne(world);
            }
            return;
        }

        int toSpawn = Math.min(spawnBatchPerTick, finiteSpawnRemaining);
        int spawnedNow = 0;
        int attempts = 0;
        int maxAttempts = Math.max(4, toSpawn * 4);
        while (spawnedNow < toSpawn && attempts < maxAttempts) {
            if (spawnOne(world, finiteSpawnAnchorOverride)) {
                spawnedNow++;
            }
            attempts++;
        }

        finiteSpawnRemaining = Math.max(0, finiteSpawnRemaining - spawnedNow);
        targetTotalZombies = countManagedZombiesInWorld(world) + finiteSpawnRemaining;
        if (finiteSpawnRemaining <= 0 && spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
            finiteSpawnAnchorOverride = null;
        }
    }

    private void aiTick() {
        retargetManagedZombiesAllWorlds();
    }

    private void ensureAiTaskRunning() {
        if (aiTask != null) {
            return;
        }
        aiTask = Bukkit.getScheduler().runTaskTimer(plugin, this::aiTick, 20L, 1L);
    }

    private World resolveSpawnWorld() {
        World world = null;
        if (activeWorldName != null && !activeWorldName.isBlank()) {
            world = Bukkit.getWorld(activeWorldName);
        }
        if (world == null && spawnWorldName != null && !spawnWorldName.isBlank()) {
            world = Bukkit.getWorld(spawnWorldName);
        }
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        if (world != null) {
            activeWorldName = world.getName();
        }
        return world;
    }

    private boolean spawnOne(World world) {
        return spawnOne(world, null);
    }

    private boolean spawnOne(World world, Location spawnAnchorOverride) {
        Location spawnLoc = findSpawnLocation(world, spawnAnchorOverride);
        if (spawnLoc == null) {
            return false;
        }

        ZombieArchetype archetype = rollArchetype();
        Zombie zombie = world.spawn(spawnLoc, Zombie.class);
        Player target = findNearestTarget(world, spawnLoc);
        configureZombie(zombie, archetype, target);
        return true;
    }

    private Location findSpawnLocation(World world, Location spawnAnchorOverride) {
        Location anchor = spawnAnchorOverride == null ? getDefaultSpawnAnchor(world) : toWorldLocation(world, spawnAnchorOverride);
        double anchorY = anchor.getY();
        for (int tries = 0; tries < 32; tries++) {
            double x = anchor.getX() + randomOffsetInRange(spawnSpreadRadius);
            double z = anchor.getZ() + randomOffsetInRange(spawnSpreadRadius);

            Location sameY = new Location(world, x, anchorY, z);
            if (isValidSpawnSpot(sameY)) {
                return sameY;
            }

            int y = world.getHighestBlockYAt(sameY.getBlockX(), sameY.getBlockZ()) + 1;
            Location highestGround = new Location(world, x, y, z);
            if (isValidSpawnSpot(highestGround)) {
                return highestGround;
            }
        }

        return null;
    }

    private Location getDefaultSpawnAnchor(World world) {
        return new Location(world, spawnX + 0.5, spawnY, spawnZ + 0.5);
    }

    private Location toWorldLocation(World world, Location location) {
        return new Location(world, location.getX(), location.getY(), location.getZ());
    }

    private double randomOffsetInRange(double radius) {
        if (radius <= 0.0) {
            return 0.0;
        }
        return (random.nextDouble() * 2.0 - 1.0) * radius;
    }

    private boolean isValidSpawnSpot(Location location) {
        Material feet = location.getBlock().getType();
        Material head = location.clone().add(0, 1, 0).getBlock().getType();
        Material below = location.clone().add(0, -1, 0).getBlock().getType();

        return feet.isAir() && head.isAir() && below.isSolid();
    }

    private void configureZombie(Zombie zombie, ZombieArchetype archetype, Player target) {
        zombie.setCanPickupItems(false);
        zombie.setBaby(false);
        zombie.setCollidable(true);
        zombie.setCanBreakDoors(true);
        zombie.setPersistent(true);
        zombie.setRemoveWhenFarAway(false);
        setAttribute(zombie, Attribute.FOLLOW_RANGE, 96.0);
        zombie.addScoreboardTag(TAG_ZR_ZOMBIE);

        switch (archetype) {
            case NORMAL -> configureNormal(zombie);
            case ARMORED -> configureArmored(zombie);
            case BRUTE -> configureBrute(zombie);
        }

        if (target != null && target.isOnline() && !target.isDead()) {
            zombie.setTarget(target);
        }
    }

    private void configureNormal(Zombie zombie) {
        zombie.addScoreboardTag(TAG_NORMAL);
        setAttribute(zombie, Attribute.MAX_HEALTH, 8.0);
        zombie.setHealth(8.0);
        setAttribute(zombie, Attribute.MOVEMENT_SPEED, 0.33);
        setAttribute(zombie, Attribute.ATTACK_DAMAGE, 3.0);
    }

    private void configureArmored(Zombie zombie) {
        zombie.addScoreboardTag(TAG_ARMORED);
        setAttribute(zombie, Attribute.MAX_HEALTH, 24.0);
        zombie.setHealth(24.0);
        setAttribute(zombie, Attribute.MOVEMENT_SPEED, 0.32);
        setAttribute(zombie, Attribute.ATTACK_DAMAGE, 3.5);

        EntityEquipment eq = zombie.getEquipment();
        if (eq == null) {
            return;
        }

        eq.setHelmet(new ItemStack(random.nextBoolean() ? Material.CHAINMAIL_HELMET : Material.IRON_HELMET));
        eq.setItemInMainHand(new ItemStack(random.nextBoolean() ? Material.STONE_SWORD : Material.IRON_SWORD));

        eq.setHelmetDropChance(0.0f);
        eq.setItemInMainHandDropChance(0.0f);
    }

    private void configureBrute(Zombie zombie) {
        zombie.addScoreboardTag(TAG_BRUTE);
        setAttribute(zombie, Attribute.MAX_HEALTH, 80.0);
        zombie.setHealth(80.0);
        setAttribute(zombie, Attribute.MOVEMENT_SPEED, 0.39);
        setAttribute(zombie, Attribute.ATTACK_DAMAGE, 5.5);
    }

    private void setAttribute(Zombie zombie, Attribute attribute, double value) {
        AttributeInstance attributeInstance = zombie.getAttribute(attribute);
        if (attributeInstance != null) {
            attributeInstance.setBaseValue(value);
        }
    }

    private ZombieArchetype rollArchetype() {
        double roll = random.nextDouble();
        if (roll < 0.95) {
            return ZombieArchetype.NORMAL;
        }
        if (roll < 0.99) {
            return ZombieArchetype.ARMORED;
        }
        return ZombieArchetype.BRUTE;
    }

    private boolean isValidTargetPlayer(Player player) {
        GameMode mode = player.getGameMode();
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isDead();
    }

    private Player findNearestTarget(World world, Location origin) {
        return world.getPlayers().stream()
                .filter(this::isValidTargetPlayer)
                .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(origin)))
                .orElse(null);
    }

    private int countManagedZombiesInWorld(World world) {
        int count = 0;
        for (Zombie zombie : world.getEntitiesByClass(Zombie.class)) {
            if (zombie.getScoreboardTags().contains(TAG_ZR_ZOMBIE)) {
                count++;
            }
        }
        return count;
    }

    private void retargetManagedZombies(World world) {
        Set<UUID> seen = new HashSet<>();
        retargetManagedZombiesInWorld(world, seen);
        unstuckStates.keySet().retainAll(seen);
    }

    private void retargetManagedZombiesAllWorlds() {
        Set<UUID> seen = new HashSet<>();
        for (World world : Bukkit.getWorlds()) {
            retargetManagedZombiesInWorld(world, seen);
        }
        unstuckStates.keySet().retainAll(seen);

        if (spawnTask == null && seen.isEmpty() && aiTask != null) {
            aiTask.cancel();
            aiTask = null;
        }
    }

    private void retargetManagedZombiesInWorld(World world, Set<UUID> seen) {
        for (Zombie zombie : world.getEntitiesByClass(Zombie.class)) {
            if (!zombie.getScoreboardTags().contains(TAG_ZR_ZOMBIE)) {
                continue;
            }
            seen.add(zombie.getUniqueId());

            Location pipeBomb = null;
            GrenadeListener grenades = plugin.getGrenadeListener();
            if (grenades != null) {
                pipeBomb = grenades.findNearestPipeBomb(zombie.getLocation(), pipeBombAttractRadius);
            }
            if (pipeBomb != null) {
                zombie.setTarget(null);
                steerTowardPipeBomb(zombie, pipeBomb);
                resetUnstuckState(zombie);
                continue;
            }

            Player nearest = findNearestTarget(world, zombie.getLocation());
            if (nearest != null) {
                zombie.setTarget(nearest);
            }
            updateUnstuckState(zombie, nearest);
            tryForceWoodDoorBreak(zombie, nearest);
        }
    }

    private void steerTowardPipeBomb(Zombie zombie, Location pipeBomb) {
        Vector toward = pipeBomb.toVector().subtract(zombie.getLocation().toVector());
        toward.setY(0.0);
        double horizontalDistance = toward.length();
        if (horizontalDistance <= 1.0e-6) {
            return;
        }
        double normalized = Math.max(0.0, Math.min(1.0, 1.0 - (horizontalDistance / pipeBombAttractRadius)));
        double steerStrength = pipeBombSteerMinStrength
                + (pipeBombSteerMaxStrength - pipeBombSteerMinStrength) * normalized;
        double horizontalCap = pipeBombHorizontalCapMin
                + (pipeBombHorizontalCapMax - pipeBombHorizontalCapMin) * normalized;

        toward.normalize().multiply(steerStrength);
        Vector next = zombie.getVelocity().add(toward);
        if (zombie.isOnGround()) {
            next.setY(Math.max(next.getY(), 0.07));
        }
        zombie.setVelocity(limitHorizontalSpeed(next, horizontalCap));
    }

    private void resetUnstuckState(Zombie zombie) {
        UnstuckState state = unstuckStates.get(zombie.getUniqueId());
        if (state == null) {
            return;
        }
        state.groundCrowdStuckTicks = 0;
        state.ledgeChaseStuckTicks = 0;
    }

    private void updateUnstuckState(Zombie zombie, Player target) {
        Location current = zombie.getLocation();
        UnstuckState state = unstuckStates.computeIfAbsent(
                zombie.getUniqueId(),
                ignored -> new UnstuckState(current.clone())
        );

        double movementDistanceSquared = horizontalDistanceSquared(current, state.lastLocation);
        state.lastLocation = current.clone();

        if (state.chainBoostCooldownLeft > 0) {
            state.chainBoostCooldownLeft--;
        }

        if (target == null) {
            state.groundCrowdStuckTicks = 0;
            state.ledgeChaseStuckTicks = 0;
            return;
        }
        if (aggressiveLedgeChase) {
            applyAggressiveLedgeChase(zombie, target, state, movementDistanceSquared);
        } else {
            state.ledgeChaseStuckTicks = 0;
        }
        if (!boostEnabled) {
            state.groundCrowdStuckTicks = 0;
            return;
        }

        Vector towardTarget = target.getLocation().toVector().subtract(current.toVector());
        towardTarget.setY(0.0);
        if (towardTarget.lengthSquared() <= 1.0e-6) {
            return;
        }
        towardTarget.normalize();
        boolean inAir = !zombie.isOnGround();
        double targetYGap = target.getLocation().getY() - current.getY();

        if (!inAir && targetYGap < chainBoostRequireTargetAboveY) {
            state.groundCrowdStuckTicks = 0;
            return;
        }
        if (chainBoostAirStopWhenAboveY > 0.0 && inAir && targetYGap < -chainBoostAirStopWhenAboveY) {
            return;
        }
        if (inAir && airSteeringEnabled) {
            // Keep gentle horizontal intent while airborne; vertical logic still follows boost/fall rules.
            applyAirSteering(zombie, towardTarget);
        }

        int nearbyHorde = 0;
        if (inAir) {
            AirNeighborStats airStats = countAirNeighborStats(zombie, chainBoostAirRadius);
            if (airStats.sameLevelOrLowerCount < chainBoostTriggerNeighborsAir
                    || airStats.belowCount < chainBoostAirMinBelowNeighbors) {
                return;
            }
            nearbyHorde = airStats.sameLevelOrLowerCount + airStats.belowCount;
        } else {
            nearbyHorde = countNearbyManagedZombies(zombie, chainBoostGroundRadius);
            if (nearbyHorde < chainBoostTriggerNeighborsGround) {
                state.groundCrowdStuckTicks = 0;
                return;
            }
        }

        if (!inAir) {
            double horizontalSpeedSq = horizontalSpeedSquared(zombie.getVelocity());
            boolean nearlyStill = horizontalSpeedSq <= 0.0016
                    || movementDistanceSquared <= chainBoostGroundStuckDistanceSquared;
            if (!nearlyStill) {
                state.groundCrowdStuckTicks = 0;
                return;
            }
            state.groundCrowdStuckTicks = chainBoostGroundStuckTicksRequired;
        } else {
            state.groundCrowdStuckTicks = 0;
        }

        if (state.chainBoostCooldownLeft > 0) {
            return;
        }

        double horizontalBoost = inAir ? chainBoostHorizontalAir : chainBoostHorizontalGround;
        if (inAir && !airSteeringEnabled) {
            horizontalBoost = 0.0;
        }
        double verticalBoost = inAir ? chainBoostVerticalAir : computeGroundVerticalBoost(nearbyHorde);
        if (!inAir) {
            double scale = computeGroundBoostScale(nearbyHorde);
            horizontalBoost *= (0.55 + 0.45 * scale);
        }

        Vector boost = towardTarget.multiply(horizontalBoost);
        if (!inAir && nearbyHorde >= 4) {
            Vector side = new Vector(-boost.getZ(), 0.0, boost.getX());
            if (side.lengthSquared() > 1.0e-6) {
                side.normalize().multiply((random.nextDouble() - 0.5) * 0.015);
                boost.add(side);
            }
        }

        Vector next = zombie.getVelocity().add(boost);
        if (chainBoostMaxWorldY > 0.0 && current.getY() >= chainBoostMaxWorldY) {
            next.setY(Math.min(next.getY(), -0.18));
        } else {
            next.setY(Math.min(chainBoostMaxYVelocity, Math.max(next.getY(), verticalBoost)));
        }
        double horizontalCap = inAir ? chainBoostAirMaxHorizontalSpeed : 0.95;
        zombie.setVelocity(limitHorizontalSpeed(next, horizontalCap));

        state.chainBoostCooldownLeft = computeDynamicCooldown(inAir, current.getY(), target.getLocation().getY());
    }

    private void applyAirSteering(Zombie zombie, Vector towardTarget) {
        if (zombie.isOnGround() || towardTarget.lengthSquared() <= 1.0e-6) {
            return;
        }
        Vector steer = towardTarget.clone().multiply(chainBoostAirSteerStrength);
        Vector velocity = zombie.getVelocity().add(steer);
        zombie.setVelocity(limitHorizontalSpeed(velocity, chainBoostAirMaxHorizontalSpeed));
    }

    private Vector limitHorizontalSpeed(Vector velocity, double maxHorizontalSpeed) {
        double horizontalSq = velocity.getX() * velocity.getX() + velocity.getZ() * velocity.getZ();
        double maxSq = maxHorizontalSpeed * maxHorizontalSpeed;
        if (horizontalSq <= maxSq) {
            return velocity;
        }
        double scale = maxHorizontalSpeed / Math.sqrt(horizontalSq);
        velocity.setX(velocity.getX() * scale);
        velocity.setZ(velocity.getZ() * scale);
        return velocity;
    }

    private int computeDynamicCooldown(boolean inAir, double zombieY, double targetY) {
        int cooldown = inAir ? chainBoostCooldownAirTicks : chainBoostCooldownGroundTicks;

        double altitudeGain = Math.max(0.0, zombieY - spawnY);
        int altitudeSteps = (int) Math.floor(altitudeGain / 10.0);
        cooldown += altitudeSteps * chainBoostExtraCooldownPer10Y;

        if (chainBoostNearTargetYThreshold > 0.0
                && (zombieY - targetY) >= chainBoostNearTargetYThreshold) {
            cooldown += chainBoostNearTargetExtraCooldown;
        }
        if (chainBoostMaxWorldY > 0.0 && zombieY >= chainBoostMaxWorldY) {
            cooldown += chainBoostNearTargetExtraCooldown;
        }

        return Math.max(1, cooldown);
    }

    private double horizontalDistanceSquared(Location a, Location b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    private double computeGroundBoostScale(int nearbyHorde) {
        if (chainBoostGroundPowerMaxNeighbors <= 1) {
            return 1.0;
        }
        int clamped = Math.max(1, Math.min(chainBoostGroundPowerMaxNeighbors, nearbyHorde));
        return (clamped - 1.0) / (chainBoostGroundPowerMaxNeighbors - 1.0);
    }

    private double computeGroundVerticalBoost(int nearbyHorde) {
        double scale = computeGroundBoostScale(nearbyHorde);
        return chainBoostVerticalGroundMin
                + (chainBoostVerticalGround - chainBoostVerticalGroundMin) * scale;
    }

    private double horizontalSpeedSquared(Vector velocity) {
        return velocity.getX() * velocity.getX() + velocity.getZ() * velocity.getZ();
    }

    private int countNearbyManagedZombies(Zombie zombie, double radius) {
        int count = 0;
        for (Entity entity : zombie.getNearbyEntities(radius, radius, radius)) {
            if (entity instanceof Zombie other && other.getScoreboardTags().contains(TAG_ZR_ZOMBIE)) {
                count++;
            }
        }
        return count;
    }

    private AirNeighborStats countAirNeighborStats(Zombie zombie, double radius) {
        AirNeighborStats stats = new AirNeighborStats();
        double baseY = zombie.getLocation().getY();
        for (Entity entity : zombie.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof Zombie other) || !other.getScoreboardTags().contains(TAG_ZR_ZOMBIE)) {
                continue;
            }

            double dy = other.getLocation().getY() - baseY;
            if (dy > 0.0) {
                continue;
            }
            if (Math.abs(dy) <= chainBoostAirSameLevelYTolerance) {
                stats.sameLevelOrLowerCount++;
            }
            if (dy < -chainBoostAirSameLevelYTolerance && dy >= -chainBoostAirBelowRangeY) {
                stats.belowCount++;
            }
        }
        return stats;
    }

    private void applyAggressiveLedgeChase(
            Zombie zombie,
            Player target,
            UnstuckState state,
            double movementDistanceSquared
    ) {
        if (!zombie.isOnGround()) {
            state.ledgeChaseStuckTicks = 0;
            return;
        }

        Location zLoc = zombie.getLocation();
        Location tLoc = target.getLocation();
        double yGap = tLoc.getY() - zLoc.getY();
        if (yGap > -1.3 || horizontalDistanceSquared(zLoc, tLoc) > 36.0) {
            state.ledgeChaseStuckTicks = 0;
            return;
        }

        if (movementDistanceSquared <= 0.01) {
            state.ledgeChaseStuckTicks++;
        } else {
            state.ledgeChaseStuckTicks = 0;
        }

        if (state.ledgeChaseStuckTicks < aggressiveLedgeChaseStuckTicks) {
            return;
        }

        Vector toward = tLoc.toVector().subtract(zLoc.toVector());
        toward.setY(0.0);
        if (toward.lengthSquared() <= 1.0e-6) {
            state.ledgeChaseStuckTicks = 0;
            return;
        }

        toward.normalize().multiply(aggressiveLedgeChasePush);
        Vector next = zombie.getVelocity().add(toward);
        next.setY(Math.min(next.getY(), -0.08));
        zombie.setVelocity(limitHorizontalSpeed(next, 0.9));
        state.ledgeChaseStuckTicks = 0;
    }

    private void tryForceWoodDoorBreak(Zombie zombie, Player target) {
        if (!forceWoodDoorBreak || target == null) {
            return;
        }

        Location zLoc = zombie.getLocation();
        Vector toward = target.getLocation().toVector().subtract(zLoc.toVector());
        toward.setY(0.0);
        if (toward.lengthSquared() <= 1.0e-6) {
            return;
        }
        toward.normalize();

        Block lowerFront = zLoc.clone().add(toward.clone().multiply(0.9)).add(0.0, 0.6, 0.0).getBlock();
        Block upperFront = lowerFront.getRelative(0, 1, 0);

        if (tryBreakWoodDoorBlock(zombie, lowerFront)) {
            return;
        }
        tryBreakWoodDoorBlock(zombie, upperFront);
    }

    private boolean tryBreakWoodDoorBlock(Zombie zombie, Block block) {
        if (block == null || !Tag.WOODEN_DOORS.isTagged(block.getType())) {
            return false;
        }
        if (zombie.getLocation().distanceSquared(block.getLocation().add(0.5, 0.5, 0.5))
                > (forceWoodDoorBreakRange * forceWoodDoorBreakRange)) {
            return false;
        }

        if (block.getBlockData() instanceof Door door && door.isOpen()) {
            return false;
        }

        block.setType(Material.AIR, false);
        return true;
    }

    private static final class UnstuckState {
        private Location lastLocation;
        private int chainBoostCooldownLeft;
        private int groundCrowdStuckTicks;
        private int ledgeChaseStuckTicks;

        private UnstuckState(Location lastLocation) {
            this.lastLocation = lastLocation;
            this.chainBoostCooldownLeft = 0;
            this.groundCrowdStuckTicks = 0;
            this.ledgeChaseStuckTicks = 0;
        }
    }

    private static final class AirNeighborStats {
        private int sameLevelOrLowerCount;
        private int belowCount;
    }
}
