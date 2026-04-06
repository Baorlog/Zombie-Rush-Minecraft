package com.baorlog.zombierush;

import java.util.Comparator;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public class SpecialSkeletonManager implements Listener {
    public static final String TAG_ZR_SKELETON = "zr_special_skeleton";
    public static final String TAG_ZR_SKELETON_ARROW = "zr_special_skeleton_arrow";

    private static final double SPAWN_SPREAD_FALLBACK = 2.0;
    private static final int EXTRA_ARROWS_PER_SHOT = 2;
    private static final int ARROW_FIRE_TICKS = 100;
    private static final int ARROW_DESPAWN_TICKS = 100; // 5 seconds
    private static final double ARROW_SPREAD_HORIZONTAL = 0.18;
    private static final double ARROW_SPREAD_VERTICAL = 0.11;

    private final ZombieRushPlugin plugin;
    private final Random random = new Random();
    private BukkitTask aiTask;

    public SpecialSkeletonManager(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    public int spawnSpecialSkeletons(String preferredWorldName, int count) {
        return spawnSpecialSkeletons(preferredWorldName, count, null);
    }

    public int spawnSpecialSkeletons(String preferredWorldName, int count, Location spawnAnchorOverride) {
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

            Skeleton skeleton = world.spawn(loc, Skeleton.class);
            configureSkeleton(skeleton);
            Player target = findNearestTarget(world, loc);
            if (target != null) {
                skeleton.setTarget(target);
            }
            spawned++;
        }

        ensureAiTaskRunning();
        return spawned;
    }

    public int clearSpecialSkeletons() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Skeleton skeleton : world.getEntitiesByClass(Skeleton.class)) {
                if (!skeleton.getScoreboardTags().contains(TAG_ZR_SKELETON)) {
                    continue;
                }
                skeleton.remove();
                removed++;
            }
        }
        shutdown();
        return removed;
    }

    public void shutdown() {
        if (aiTask != null) {
            aiTask.cancel();
            aiTask = null;
        }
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

    private void configureSkeleton(Skeleton skeleton) {
        skeleton.addScoreboardTag(TAG_ZR_SKELETON);
        skeleton.setCanPickupItems(false);
        skeleton.setPersistent(true);
        skeleton.setRemoveWhenFarAway(false);

        setAttribute(skeleton, Attribute.MAX_HEALTH, 20.0);
        skeleton.setHealth(20.0);
        setAttribute(skeleton, Attribute.FOLLOW_RANGE, 96.0);
        setAttribute(skeleton, Attribute.MOVEMENT_SPEED, 0.29);
    }

    private void setAttribute(Skeleton skeleton, Attribute attribute, double value) {
        AttributeInstance instance = skeleton.getAttribute(attribute);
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
            for (Skeleton skeleton : world.getEntitiesByClass(Skeleton.class)) {
                if (!skeleton.getScoreboardTags().contains(TAG_ZR_SKELETON)) {
                    continue;
                }
                alive++;
                Player nearest = findNearestTarget(world, skeleton.getLocation());
                if (nearest != null) {
                    skeleton.setTarget(nearest);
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

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onSpecialSkeletonShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Skeleton skeleton)) {
            return;
        }
        if (!skeleton.getScoreboardTags().contains(TAG_ZR_SKELETON)) {
            return;
        }
        if (!(event.getProjectile() instanceof Arrow baseArrow)) {
            return;
        }

        applyArrowTraits(baseArrow);

        Vector velocity = baseArrow.getVelocity();
        double speed = Math.max(1.5, velocity.length());
        Vector direction = velocity.clone().normalize();
        Location origin = skeleton.getEyeLocation().add(direction.clone().multiply(0.25));

        for (int i = 0; i < EXTRA_ARROWS_PER_SHOT; i++) {
            Vector spreadDirection = direction.clone().add(new Vector(
                    (random.nextDouble() - 0.5) * ARROW_SPREAD_HORIZONTAL,
                    (random.nextDouble() - 0.5) * ARROW_SPREAD_VERTICAL,
                    (random.nextDouble() - 0.5) * ARROW_SPREAD_HORIZONTAL
            ));
            if (spreadDirection.lengthSquared() <= 1.0e-6) {
                spreadDirection = direction.clone();
            }
            spreadDirection.normalize();

            Arrow extraArrow = skeleton.getWorld().spawnArrow(origin, spreadDirection, (float) speed, 0.0f);
            extraArrow.setShooter(skeleton);
            applyArrowTraits(extraArrow);
        }
    }

    private void applyArrowTraits(Arrow arrow) {
        arrow.addScoreboardTag(TAG_ZR_SKELETON_ARROW);
        arrow.setFireTicks(ARROW_FIRE_TICKS);
        arrow.setPierceLevel(127);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (arrow.isValid() && !arrow.isDead()) {
                arrow.remove();
            }
        }, ARROW_DESPAWN_TICKS);
    }
}
