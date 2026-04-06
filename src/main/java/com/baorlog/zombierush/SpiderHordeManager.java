package com.baorlog.zombierush;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Spider;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public class SpiderHordeManager {
    public static final String TAG_ZR_SPIDER = "zr_special_spider";

    private static final int LEAP_COOLDOWN_TICKS = 14;
    private static final double LEAP_MIN_DISTANCE = 2.2;
    private static final double LEAP_MAX_DISTANCE = 10.0;
    private static final double LEAP_HORIZONTAL = 0.82;
    private static final double LEAP_VERTICAL = 0.52;
    private static final double CLIMB_VERTICAL_BOOST = 0.58;
    private static final double CLIMB_MAX_VERTICAL = 0.86;
    private static final double CLIMB_FORWARD_PULL = 0.16;
    private static final double SPIDER_SCALE = 0.70; // ~1-block width hitbox from default spider size

    private final ZombieRushPlugin plugin;
    private final Random random = new Random();
    private final Map<UUID, Integer> leapCooldownTicks = new HashMap<>();

    private BukkitTask aiTask;

    public SpiderHordeManager(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    public int spawnSpecialSpiders(String preferredWorldName, int count) {
        return spawnSpecialSpiders(preferredWorldName, count, null);
    }

    public int spawnSpecialSpiders(String preferredWorldName, int count, Location spawnAnchorOverride) {
        int toSpawn = Math.max(1, count);
        World world = resolveWorld(preferredWorldName);
        if (world == null) {
            return 0;
        }

        Location anchor = resolveSpawnAnchor(world, spawnAnchorOverride);
        double spawnRadius = Math.max(0.0, plugin.getConfig().getDouble("spawn-spread-radius", 2.0));

        int spawned = 0;
        int attempts = 0;
        int maxAttempts = Math.max(toSpawn * 8, toSpawn);
        while (spawned < toSpawn && attempts < maxAttempts) {
            Location loc = findSpawnLocation(world, anchor, spawnRadius);
            attempts++;
            if (loc == null) {
                continue;
            }

            Spider spider = world.spawn(loc, Spider.class);
            configureSpider(spider);
            Player nearest = findNearestTarget(world, loc);
            if (nearest != null) {
                spider.setTarget(nearest);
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
        leapCooldownTicks.clear();
    }

    public int clearSpecialSpiders() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Spider spider : world.getEntitiesByClass(Spider.class)) {
                if (!spider.getScoreboardTags().contains(TAG_ZR_SPIDER)) {
                    continue;
                }
                spider.remove();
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

    private Location getSpiderSpawnAnchor(World world) {
        double x = plugin.getConfig().getDouble("spider-spawn-x", -182.0) + 0.5;
        double y = plugin.getConfig().getDouble("spider-spawn-y", 77.0);
        double z = plugin.getConfig().getDouble("spider-spawn-z", -44.0) + 0.5;
        return new Location(world, x, y, z);
    }

    private Location resolveSpawnAnchor(World world, Location overrideAnchor) {
        if (overrideAnchor == null) {
            return getSpiderSpawnAnchor(world);
        }
        return new Location(world, overrideAnchor.getX(), overrideAnchor.getY(), overrideAnchor.getZ());
    }

    private boolean isValidSpawnSpot(Location location) {
        return location.getBlock().getType().isAir()
                && location.clone().add(0, 1, 0).getBlock().getType().isAir()
                && location.clone().add(0, -1, 0).getBlock().getType().isSolid();
    }

    private void configureSpider(Spider spider) {
        spider.addScoreboardTag(TAG_ZR_SPIDER);
        spider.setCanPickupItems(false);
        spider.setPersistent(true);
        spider.setRemoveWhenFarAway(false);

        setAttribute(spider, Attribute.MAX_HEALTH, 24.0);
        spider.setHealth(24.0);
        setAttribute(spider, Attribute.SCALE, SPIDER_SCALE);
        setAttribute(spider, Attribute.FOLLOW_RANGE, 96.0);
        setAttribute(spider, Attribute.MOVEMENT_SPEED, 0.38);
        setAttribute(spider, Attribute.ATTACK_DAMAGE, 1.0);
    }

    private void setAttribute(Spider spider, Attribute attribute, double value) {
        AttributeInstance instance = spider.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    private void ensureAiTaskRunning() {
        if (aiTask != null) {
            return;
        }
        aiTask = Bukkit.getScheduler().runTaskTimer(plugin, this::aiTick, 1L, 1L);
    }

    private void aiTick() {
        int alive = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Spider spider : world.getEntitiesByClass(Spider.class)) {
                if (!spider.getScoreboardTags().contains(TAG_ZR_SPIDER)) {
                    continue;
                }
                alive++;
                updateSpider(spider);
            }
        }

        if (alive <= 0 && aiTask != null) {
            aiTask.cancel();
            aiTask = null;
            leapCooldownTicks.clear();
        }
    }

    private void updateSpider(Spider spider) {
        UUID spiderId = spider.getUniqueId();
        int cooldown = leapCooldownTicks.getOrDefault(spiderId, 0);
        if (cooldown > 0) {
            leapCooldownTicks.put(spiderId, cooldown - 1);
        }

        Player target = findNearestTarget(spider.getWorld(), spider.getLocation());
        if (target == null) {
            return;
        }
        spider.setTarget(target);

        Vector toTarget = target.getLocation().toVector().subtract(spider.getLocation().toVector());
        applyWallClimbAssist(spider, toTarget);

        if (!spider.isOnGround()) {
            return;
        }

        double horizontalDistance = Math.sqrt(toTarget.getX() * toTarget.getX() + toTarget.getZ() * toTarget.getZ());
        if (horizontalDistance < LEAP_MIN_DISTANCE || horizontalDistance > LEAP_MAX_DISTANCE) {
            return;
        }
        if (cooldown > 0) {
            return;
        }

        Vector launch = new Vector(toTarget.getX(), 0.0, toTarget.getZ());
        if (launch.lengthSquared() <= 1.0e-6) {
            return;
        }
        launch.normalize().multiply(LEAP_HORIZONTAL);
        launch.setY(LEAP_VERTICAL);
        spider.setVelocity(spider.getVelocity().add(launch));
        leapCooldownTicks.put(spiderId, LEAP_COOLDOWN_TICKS);
    }

    private void applyWallClimbAssist(Spider spider, Vector toTarget) {
        if (toTarget.getY() <= 0.35) {
            return;
        }
        if (!isTouchingWall(spider)) {
            return;
        }

        Vector velocity = spider.getVelocity();
        Vector pull = new Vector(toTarget.getX(), 0.0, toTarget.getZ());
        if (pull.lengthSquared() > 1.0e-6) {
            pull.normalize().multiply(CLIMB_FORWARD_PULL);
        }

        velocity.setX(velocity.getX() * 0.55 + pull.getX());
        velocity.setZ(velocity.getZ() * 0.55 + pull.getZ());
        velocity.setY(Math.min(CLIMB_MAX_VERTICAL, Math.max(velocity.getY(), CLIMB_VERTICAL_BOOST)));
        spider.setVelocity(velocity);
    }

    private boolean isTouchingWall(Spider spider) {
        Location base = spider.getLocation();
        return isSolidAt(base, 0.62, 0.20, 0.0)
                || isSolidAt(base, -0.62, 0.20, 0.0)
                || isSolidAt(base, 0.0, 0.20, 0.62)
                || isSolidAt(base, 0.0, 0.20, -0.62)
                || isSolidAt(base, 0.62, 1.00, 0.0)
                || isSolidAt(base, -0.62, 1.00, 0.0)
                || isSolidAt(base, 0.0, 1.00, 0.62)
                || isSolidAt(base, 0.0, 1.00, -0.62);
    }

    private boolean isSolidAt(Location base, double xOffset, double yOffset, double zOffset) {
        return base.clone().add(xOffset, yOffset, zOffset).getBlock().getType().isSolid();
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
}
