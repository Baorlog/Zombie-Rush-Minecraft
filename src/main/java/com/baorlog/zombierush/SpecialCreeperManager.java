package com.baorlog.zombierush;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.scheduler.BukkitTask;

public class SpecialCreeperManager implements Listener {
    public static final String TAG_ZR_CREEPER = "zr_special_creeper";

    private static final float EXPLOSION_RADIUS = 6.0f;
    private static final int LIGHTNING_STRIKE_COUNT = 8;
    private static final double LIGHTNING_RING_RADIUS = 2.8;
    private static final double SPAWN_SPREAD_FALLBACK = 2.0;

    private final ZombieRushPlugin plugin;
    private final Random random = new Random();
    private final Set<UUID> pendingLightning = new HashSet<>();
    private BukkitTask aiTask;

    public SpecialCreeperManager(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    public int spawnSpecialCreepers(String preferredWorldName, int count) {
        return spawnSpecialCreepers(preferredWorldName, count, null);
    }

    public int spawnSpecialCreepers(String preferredWorldName, int count, Location spawnAnchorOverride) {
        int toSpawn = Math.max(1, count);
        World world = resolveWorld(preferredWorldName);
        if (world == null) {
            return 0;
        }

        Location anchor = resolveSpawnAnchor(world, spawnAnchorOverride);
        double spreadRadius = Math.max(0.0, plugin.getConfig().getDouble("spawn-spread-radius", SPAWN_SPREAD_FALLBACK));

        int spawned = 0;
        int attempts = 0;
        int maxAttempts = Math.max(toSpawn * 8, toSpawn);
        while (spawned < toSpawn && attempts < maxAttempts) {
            attempts++;
            Location loc = findSpawnLocation(world, anchor, spreadRadius);
            if (loc == null) {
                continue;
            }

            Creeper creeper = world.spawn(loc, Creeper.class);
            configureCreeper(creeper);
            Player target = findNearestTarget(world, loc);
            if (target != null) {
                creeper.setTarget(target);
            }
            spawned++;
        }

        ensureAiTaskRunning();
        return spawned;
    }

    public void shutdown() {
        if (aiTask != null) {
            aiTask.cancel();
            aiTask = null;
        }
        pendingLightning.clear();
    }

    public int clearSpecialCreepers() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Creeper creeper : world.getEntitiesByClass(Creeper.class)) {
                if (!creeper.getScoreboardTags().contains(TAG_ZR_CREEPER)) {
                    continue;
                }
                creeper.remove();
                removed++;
            }
        }
        shutdown();
        return removed;
    }

    private World resolveWorld(String preferredWorldName) {
        World world = null;
        if (preferredWorldName != null && !preferredWorldName.isBlank()) {
            world = Bukkit.getWorld(preferredWorldName);
        }
        if (world == null) {
            String configWorld = plugin.getConfig().getString("spawn-world", "");
            if (configWorld != null && !configWorld.isBlank()) {
                world = Bukkit.getWorld(configWorld);
            }
        }
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        return world;
    }

    private Location getSpiderLikeSpawnAnchor(World world) {
        double x = plugin.getConfig().getDouble("spider-spawn-x", -182.0) + 0.5;
        double y = plugin.getConfig().getDouble("spider-spawn-y", 77.0);
        double z = plugin.getConfig().getDouble("spider-spawn-z", -44.0) + 0.5;
        return new Location(world, x, y, z);
    }

    private Location resolveSpawnAnchor(World world, Location overrideAnchor) {
        if (overrideAnchor == null) {
            return getSpiderLikeSpawnAnchor(world);
        }
        return new Location(world, overrideAnchor.getX(), overrideAnchor.getY(), overrideAnchor.getZ());
    }

    private Location findSpawnLocation(World world, Location anchor, double radius) {
        for (int i = 0; i < 24; i++) {
            double x = anchor.getX() + randomOffset(radius);
            double z = anchor.getZ() + randomOffset(radius);

            Location sameY = new Location(world, x, anchor.getY(), z);
            if (isValidSpawnSpot(sameY)) {
                return sameY;
            }

            int y = world.getHighestBlockYAt(sameY.getBlockX(), sameY.getBlockZ()) + 1;
            Location highest = new Location(world, x, y, z);
            if (isValidSpawnSpot(highest)) {
                return highest;
            }
        }
        return null;
    }

    private double randomOffset(double radius) {
        if (radius <= 0.0) {
            return 0.0;
        }
        return (random.nextDouble() * 2.0 - 1.0) * radius;
    }

    private boolean isValidSpawnSpot(Location location) {
        return location.getBlock().getType().isAir()
                && location.clone().add(0, 1, 0).getBlock().getType().isAir()
                && location.clone().add(0, -1, 0).getBlock().getType().isSolid();
    }

    private void configureCreeper(Creeper creeper) {
        creeper.addScoreboardTag(TAG_ZR_CREEPER);
        creeper.setCanPickupItems(false);
        creeper.setPersistent(true);
        creeper.setRemoveWhenFarAway(false);

        setAttribute(creeper, Attribute.MAX_HEALTH, 4.0);
        creeper.setHealth(4.0);
        setAttribute(creeper, Attribute.FOLLOW_RANGE, 96.0);
        setAttribute(creeper, Attribute.MOVEMENT_SPEED, 0.33);
    }

    private void setAttribute(Creeper creeper, Attribute attribute, double value) {
        AttributeInstance instance = creeper.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    private void ensureAiTaskRunning() {
        if (aiTask != null) {
            return;
        }
        aiTask = Bukkit.getScheduler().runTaskTimer(plugin, this::aiTick, 10L, 10L);
    }

    private void aiTick() {
        int alive = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Creeper creeper : world.getEntitiesByClass(Creeper.class)) {
                if (!creeper.getScoreboardTags().contains(TAG_ZR_CREEPER)) {
                    continue;
                }
                alive++;
                Player nearest = findNearestTarget(world, creeper.getLocation());
                if (nearest != null) {
                    creeper.setTarget(nearest);
                }
            }
        }

        if (alive <= 0 && aiTask != null) {
            aiTask.cancel();
            aiTask = null;
        }
    }

    private Player findNearestTarget(World world, Location origin) {
        return world.getPlayers().stream()
                .filter(this::isValidTarget)
                .min(Comparator.comparingDouble(player -> player.getLocation().distanceSquared(origin)))
                .orElse(null);
    }

    private boolean isValidTarget(Player player) {
        GameMode mode = player.getGameMode();
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isDead();
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpecialCreeperPrime(ExplosionPrimeEvent event) {
        if (!(event.getEntity() instanceof Creeper creeper)) {
            return;
        }
        if (!creeper.getScoreboardTags().contains(TAG_ZR_CREEPER)) {
            return;
        }
        event.setRadius(EXPLOSION_RADIUS);
        event.setFire(false);

        UUID creeperId = creeper.getUniqueId();
        pendingLightning.add(creeperId);
        Location lightningOrigin = creeper.getLocation().clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!pendingLightning.remove(creeperId)) {
                return;
            }
            World world = lightningOrigin.getWorld();
            if (world == null) {
                return;
            }
            summonLightningRing(world, lightningOrigin);
        }, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpecialCreeperExplode(EntityExplodeEvent event) {
        if (!(event.getEntity() instanceof Creeper creeper)) {
            return;
        }
        if (!creeper.getScoreboardTags().contains(TAG_ZR_CREEPER)) {
            return;
        }

        if (!pendingLightning.remove(creeper.getUniqueId())) {
            return;
        }
        Location origin = event.getLocation();
        World world = origin.getWorld();
        if (world != null) {
            summonLightningRing(world, origin);
        }
    }

    private void summonLightningRing(World world, Location origin) {
        for (int i = 0; i < LIGHTNING_STRIKE_COUNT; i++) {
            double angle = (Math.PI * 2.0 * i) / LIGHTNING_STRIKE_COUNT;
            double x = Math.cos(angle) * LIGHTNING_RING_RADIUS;
            double z = Math.sin(angle) * LIGHTNING_RING_RADIUS;
            strikeAround(world, origin, x, z);
        }
    }

    private void strikeAround(World world, Location origin, double x, double z) {
        Location strikeLoc = origin.clone().add(
                x + (random.nextDouble() - 0.5) * 0.7,
                0.0,
                z + (random.nextDouble() - 0.5) * 0.7
        );
        world.strikeLightning(strikeLoc);
    }
}
