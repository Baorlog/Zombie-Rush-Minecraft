package com.baorlog.zombierush;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.Event;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public class GrenadeListener implements Listener {
    private final ZombieRushPlugin plugin;
    private final NamespacedKey grenadeTypeKey;

    private final Map<UUID, ActiveGrenade> activeGrenades = new HashMap<>();
    private final Map<UUID, UUID> grenadeByProjectile = new HashMap<>();
    private final Map<UUID, UUID> grenadeByMarker = new HashMap<>();
    private final BukkitTask tickTask;

    public GrenadeListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
        this.grenadeTypeKey = new NamespacedKey(plugin, "zr_grenade_type");
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickGrenades, 1L, 1L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        for (ActiveGrenade grenade : new ArrayList<>(activeGrenades.values())) {
            cleanupGrenadeEntities(grenade);
            cancelTasks(grenade);
        }
        activeGrenades.clear();
        grenadeByProjectile.clear();
        grenadeByMarker.clear();
    }

    public GrenadeType parseGrenadeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "frag", "grenade" -> GrenadeType.FRAG;
            case "molotov", "molo", "fire" -> GrenadeType.MOLOTOV;
            case "pipe", "pipebomb", "pipe-bomb" -> GrenadeType.PIPE;
            default -> null;
        };
    }

    public Location findNearestPipeBomb(Location from, double radius) {
        if (from == null || from.getWorld() == null || activeGrenades.isEmpty() || radius <= 0.0) {
            return null;
        }
        double radiusSq = radius * radius;
        Location best = null;
        double bestDist = radiusSq + 1.0;

        for (ActiveGrenade grenade : activeGrenades.values()) {
            if (grenade == null || grenade.detonated || grenade.type != GrenadeType.PIPE) {
                continue;
            }
            Location loc = resolveGrenadeLocation(grenade);
            if (loc == null || loc.getWorld() == null || !loc.getWorld().equals(from.getWorld())) {
                continue;
            }
            double distSq = loc.distanceSquared(from);
            if (distSq > radiusSq || distSq >= bestDist) {
                continue;
            }
            bestDist = distSq;
            best = loc;
        }

        return best == null ? null : best.clone();
    }

    public ItemStack createGrenadeItem(GrenadeType type) {
        ItemStack item = new ItemStack(type.material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }

        if (type == GrenadeType.MOLOTOV && meta instanceof PotionMeta potionMeta) {
            potionMeta.setBasePotionType(PotionType.WATER);
            potionMeta.setColor(org.bukkit.Color.fromRGB(245, 122, 36));
            meta = potionMeta;
        }

        meta.setDisplayName(type.displayName);
        meta.getPersistentDataContainer().set(grenadeTypeKey, PersistentDataType.STRING, type.id);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler(ignoreCancelled = false, priority = EventPriority.LOWEST)
    public void onThrowGrenade(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand == null) {
            return;
        }

        ItemStack used = event.getItem();
        GrenadeType type = getGrenadeType(used);
        if (type == null) {
            return;
        }

        Player player = event.getPlayer();
        if (!consumeOneFromHand(player, hand)) {
            return;
        }
        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setCancelled(true);
        throwGrenade(player, type);
    }

    @EventHandler(ignoreCancelled = false, priority = EventPriority.HIGHEST)
    public void onGrenadeProjectileHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        UUID grenadeId = grenadeByProjectile.remove(projectile.getUniqueId());
        if (grenadeId == null) {
            return;
        }
        ActiveGrenade grenade = activeGrenades.get(grenadeId);
        if (grenade == null || grenade.detonated) {
            return;
        }

        Location markerLoc = computeMarkerLocation(event, projectile.getLocation());
        grenade.lastKnownLocation = markerLoc.clone();
        grenade.projectileId = null;
        if (projectile.isValid() && !projectile.isDead()) {
            projectile.remove();
        }

        if (grenade.type == GrenadeType.MOLOTOV) {
            detonate(grenadeId);
            return;
        }

        ItemDisplay marker = markerLoc.getWorld().spawn(markerLoc, ItemDisplay.class);
        marker.setItemStack(createVisualStack(grenade.type));
        marker.setInvulnerable(true);
        marker.setGravity(false);
        grenade.markerId = marker.getUniqueId();
        grenadeByMarker.put(grenade.markerId, grenadeId);
    }

    private void throwGrenade(Player player, GrenadeType type) {
        Snowball projectile = player.launchProjectile(Snowball.class);
        projectile.setVelocity(player.getEyeLocation().getDirection().normalize().multiply(1.55));
        projectile.setItem(createVisualStack(type));

        int fuseTicks = getFuseTicks(type);
        ActiveGrenade grenade = new ActiveGrenade(
                type,
                player.getUniqueId(),
                projectile.getUniqueId(),
                projectile.getLocation().clone(),
                fuseTicks,
                System.currentTimeMillis() + fuseTicks * 50L
        );

        UUID grenadeId = UUID.randomUUID();
        activeGrenades.put(grenadeId, grenade);
        grenadeByProjectile.put(projectile.getUniqueId(), grenadeId);

        grenade.detonationTask = Bukkit.getScheduler().runTaskLater(plugin, () -> detonate(grenadeId), fuseTicks);
        if (type == GrenadeType.PIPE) {
            startPipeTask(grenadeId, grenade);
        }

        World world = player.getWorld();
        world.playSound(player.getLocation(), Sound.ENTITY_SNOWBALL_THROW, 0.8f, 0.85f);
    }

    private void tickGrenades() {
        if (activeGrenades.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        List<UUID> toDetonate = new ArrayList<>();
        for (Map.Entry<UUID, ActiveGrenade> entry : activeGrenades.entrySet()) {
            UUID grenadeId = entry.getKey();
            ActiveGrenade grenade = entry.getValue();
            if (grenade.detonated) {
                continue;
            }
            Location current = resolveGrenadeLocation(grenade);
            if (current != null) {
                grenade.lastKnownLocation = current.clone();
            }
            if (now >= grenade.explodeAtMs) {
                toDetonate.add(grenadeId);
            }
        }
        for (UUID grenadeId : toDetonate) {
            detonate(grenadeId);
        }
    }

    private void detonate(UUID grenadeId) {
        ActiveGrenade grenade = activeGrenades.remove(grenadeId);
        if (grenade == null || grenade.detonated) {
            return;
        }
        grenade.detonated = true;

        cancelTasks(grenade);
        Location explodeLoc = resolveGrenadeLocation(grenade);
        cleanupGrenadeEntities(grenade);
        if (explodeLoc == null || explodeLoc.getWorld() == null) {
            return;
        }

        switch (grenade.type) {
            case FRAG -> detonateFrag(grenade, explodeLoc);
            case MOLOTOV -> detonateMolotov(grenade, explodeLoc);
            case PIPE -> detonatePipe(grenade, explodeLoc);
        }
    }

    private void detonateFrag(ActiveGrenade grenade, Location loc) {
        World world = loc.getWorld();
        Player thrower = Bukkit.getPlayer(grenade.throwerId);

        float power = (float) plugin.getConfig().getDouble("grenades.frag.explosion-power", 4.8);
        world.createExplosion(loc, power, false, false, thrower);
        applyExplosionDamageToPlayers(
                loc,
                Math.max(2.5, power * 1.85),
                plugin.getConfig().getDouble("grenades.frag.player-damage-max", 16.0),
                plugin.getConfig().getDouble("grenades.frag.player-damage-min", 2.0)
        );
        world.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.35f, 0.92f);
        world.spawnParticle(Particle.EXPLOSION, loc, 12, 0.8, 0.4, 0.8, 0.05);
    }

    private void detonatePipe(ActiveGrenade grenade, Location loc) {
        World world = loc.getWorld();
        Player thrower = Bukkit.getPlayer(grenade.throwerId);

        float power = (float) plugin.getConfig().getDouble("grenades.pipe.explosion-power", 5.2);
        world.createExplosion(loc, power, false, false, thrower);
        applyExplosionDamageToPlayers(
                loc,
                Math.max(3.0, power * 1.95),
                plugin.getConfig().getDouble("grenades.pipe.player-damage-max", 18.0),
                plugin.getConfig().getDouble("grenades.pipe.player-damage-min", 2.5)
        );
        world.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.6f, 0.72f);
        world.playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.2f, 0.75f);
        world.spawnParticle(Particle.EXPLOSION, loc, 18, 1.1, 0.5, 1.1, 0.06);
    }

    private void detonateMolotov(ActiveGrenade grenade, Location loc) {
        World world = loc.getWorld();
        Player thrower = Bukkit.getPlayer(grenade.throwerId);
        FileConfiguration cfg = plugin.getConfig();

        double radius = Math.max(0.8, cfg.getDouble("grenades.molotov.radius", 3.0));
        int fireTicks = Math.max(20, cfg.getInt("grenades.molotov.entity-fire-ticks", 100));
        int burnDurationTicks = Math.max(20, cfg.getInt("grenades.molotov.burn-duration-ticks", 100));
        double damage = Math.max(0.0, cfg.getDouble("grenades.molotov.direct-damage", 2.0));

        world.playSound(loc, Sound.ITEM_FIRECHARGE_USE, 1.35f, 0.74f);
        world.playSound(loc, Sound.ENTITY_GENERIC_BURN, 1.0f, 0.95f);
        world.spawnParticle(Particle.FLAME, loc.clone().add(0, 0.25, 0), 40, 1.0, 0.35, 1.0, 0.02);
        world.spawnParticle(Particle.LAVA, loc.clone().add(0, 0.2, 0), 10, 0.7, 0.2, 0.7, 0.01);

        for (LivingEntity target : world.getLivingEntities()) {
            if (target.getLocation().distanceSquared(loc) > radius * radius) {
                continue;
            }
            if (target.getUniqueId().equals(grenade.throwerId)) {
                continue;
            }
            target.setFireTicks(Math.max(target.getFireTicks(), fireTicks));
            if (damage > 0.0) {
                target.damage(damage, thrower);
            }
        }

        List<Block> ignitedBlocks = igniteArea(loc, radius);
        if (!ignitedBlocks.isEmpty()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> clearIgnitedBlocks(ignitedBlocks), burnDurationTicks);
        }
    }

    private void startPipeTask(UUID grenadeId, ActiveGrenade grenade) {
        int intervalTicks = Math.max(2, plugin.getConfig().getInt("grenades.pipe.beep-interval-ticks", 8));
        grenade.pipeTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            ActiveGrenade current = activeGrenades.get(grenadeId);
            if (current == null || current.detonated) {
                BukkitTask task = current != null ? current.pipeTask : null;
                if (task != null) {
                    task.cancel();
                }
                return;
            }

            Location loc = resolveGrenadeLocation(current);
            if (loc == null || loc.getWorld() == null) {
                return;
            }

            double totalMs = Math.max(1.0, current.fuseTicks * 50.0);
            double remainingMs = Math.max(0.0, current.explodeAtMs - System.currentTimeMillis());
            double ratio = 1.0 - (remainingMs / totalMs);
            float pitch = (float) (1.0 + Math.min(0.9, ratio * 0.9));

            World world = loc.getWorld();
            world.playSound(loc, Sound.BLOCK_NOTE_BLOCK_HAT, 1.45f, pitch);
            world.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 0.8f, 0.72f + pitch * 0.12f);

            double radius = Math.max(4.0, plugin.getConfig().getDouble("grenades.pipe.aggro-radius", 28.0));
            double pullStrength = Math.max(0.03, plugin.getConfig().getDouble("grenades.pipe.pull-strength", 0.12));
            pullNearbyManagedMobs(loc, radius, pullStrength);
        }, 2L, intervalTicks);
    }

    private void pullNearbyManagedMobs(Location center, double radius, double pullStrength) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }

        double radiusSq = radius * radius;

        for (Spider spider : world.getEntitiesByClass(Spider.class)) {
            if (!spider.getScoreboardTags().contains(SpiderHordeManager.TAG_ZR_SPIDER)) {
                continue;
            }
            if (spider.getLocation().distanceSquared(center) > radiusSq) {
                continue;
            }
            pullEntityToward(spider, center, pullStrength, 0.44);
        }

        for (Creeper creeper : world.getEntitiesByClass(Creeper.class)) {
            if (!creeper.getScoreboardTags().contains(SpecialCreeperManager.TAG_ZR_CREEPER)) {
                continue;
            }
            if (creeper.getLocation().distanceSquared(center) > radiusSq) {
                continue;
            }
            pullEntityToward(creeper, center, pullStrength, 0.42);
        }

        for (Skeleton skeleton : world.getEntitiesByClass(Skeleton.class)) {
            if (!skeleton.getScoreboardTags().contains(SpecialSkeletonManager.TAG_ZR_SKELETON)) {
                continue;
            }
            if (skeleton.getLocation().distanceSquared(center) > radiusSq) {
                continue;
            }
            pullEntityToward(skeleton, center, pullStrength, 0.42);
        }
    }

    private void pullEntityToward(LivingEntity entity, Location target, double pullStrength, double horizontalCap) {
        Vector toward = target.toVector().subtract(entity.getLocation().toVector());
        toward.setY(0.0);
        if (toward.lengthSquared() <= 1.0e-6) {
            return;
        }
        toward.normalize().multiply(pullStrength);

        Vector next = entity.getVelocity().add(toward);
        if (entity.isOnGround()) {
            next.setY(Math.max(next.getY(), 0.08));
        }
        double horizontalSq = next.getX() * next.getX() + next.getZ() * next.getZ();
        double capSq = horizontalCap * horizontalCap;
        if (horizontalSq > capSq) {
            double scale = horizontalCap / Math.sqrt(horizontalSq);
            next.setX(next.getX() * scale);
            next.setZ(next.getZ() * scale);
        }
        entity.setVelocity(next);
    }

    private List<Block> igniteArea(Location center, double radius) {
        List<Block> ignited = new ArrayList<>();
        World world = center.getWorld();
        if (world == null) {
            return ignited;
        }

        int baseX = center.getBlockX();
        int baseY = center.getBlockY();
        int baseZ = center.getBlockZ();
        int r = (int) Math.ceil(radius);
        double radiusSq = radius * radius;

        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if ((x * x + z * z) > radiusSq) {
                    continue;
                }

                if (tryIgniteBlock(world, baseX + x, baseY, baseZ + z, ignited)) {
                    continue;
                }
                tryIgniteBlock(world, baseX + x, baseY + 1, baseZ + z, ignited);
            }
        }
        return ignited;
    }

    private boolean tryIgniteBlock(World world, int x, int y, int z, List<Block> ignited) {
        Block fireBlock = world.getBlockAt(x, y, z);
        Block below = world.getBlockAt(x, y - 1, z);
        if (!fireBlock.getType().isAir() || !below.getType().isSolid()) {
            return false;
        }
        fireBlock.setType(Material.FIRE, false);
        ignited.add(fireBlock);
        return true;
    }

    private void clearIgnitedBlocks(List<Block> ignited) {
        for (Block block : ignited) {
            if (block.getType() == Material.FIRE) {
                block.setType(Material.AIR, false);
            }
        }
    }

    private void applyExplosionDamageToPlayers(
            Location center,
            double radius,
            double maxDamage,
            double minDamage
    ) {
        World world = center.getWorld();
        if (world == null || radius <= 0.0 || maxDamage <= 0.0) {
            return;
        }
        double clampedMin = Math.max(0.0, Math.min(minDamage, maxDamage));
        double radiusSq = radius * radius;
        for (Player player : world.getPlayers()) {
            if (player.isDead()) {
                continue;
            }
            double distSq = player.getLocation().distanceSquared(center);
            if (distSq > radiusSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            double t = Math.max(0.0, Math.min(1.0, dist / radius));
            double damage = maxDamage - (maxDamage - clampedMin) * t;
            if (damage <= 0.0) {
                continue;
            }
            player.damage(damage);
        }
    }

    private Location computeMarkerLocation(ProjectileHitEvent event, Location fallback) {
        if (event.getHitBlock() != null) {
            return event.getHitBlock().getLocation().add(0.5, 1.02, 0.5);
        }
        if (event.getHitEntity() != null) {
            return event.getHitEntity().getLocation().add(0.0, 0.2, 0.0);
        }
        return fallback.clone();
    }

    private Location resolveGrenadeLocation(ActiveGrenade grenade) {
        if (grenade.markerId != null) {
            Entity marker = Bukkit.getEntity(grenade.markerId);
            if (marker != null && marker.isValid() && !marker.isDead()) {
                return marker.getLocation();
            }
        }
        if (grenade.projectileId != null) {
            Entity projectile = Bukkit.getEntity(grenade.projectileId);
            if (projectile != null && projectile.isValid() && !projectile.isDead()) {
                return projectile.getLocation();
            }
        }
        return grenade.lastKnownLocation != null ? grenade.lastKnownLocation.clone() : null;
    }

    private void cleanupGrenadeEntities(ActiveGrenade grenade) {
        if (grenade.projectileId != null) {
            grenadeByProjectile.remove(grenade.projectileId);
            Entity projectile = Bukkit.getEntity(grenade.projectileId);
            if (projectile != null && projectile.isValid() && !projectile.isDead()) {
                projectile.remove();
            }
            grenade.projectileId = null;
        }
        if (grenade.markerId != null) {
            grenadeByMarker.remove(grenade.markerId);
            Entity marker = Bukkit.getEntity(grenade.markerId);
            if (marker != null && marker.isValid() && !marker.isDead()) {
                marker.remove();
            }
            grenade.markerId = null;
        }
    }

    private void cancelTasks(ActiveGrenade grenade) {
        if (grenade.detonationTask != null) {
            grenade.detonationTask.cancel();
            grenade.detonationTask = null;
        }
        if (grenade.pipeTask != null) {
            grenade.pipeTask.cancel();
            grenade.pipeTask = null;
        }
    }

    private int getFuseTicks(GrenadeType type) {
        FileConfiguration cfg = plugin.getConfig();
        return switch (type) {
            case FRAG -> Math.max(5, cfg.getInt("grenades.frag.fuse-ticks", 60));
            case MOLOTOV -> Math.max(5, cfg.getInt("grenades.molotov.fuse-ticks", 24));
            case PIPE -> Math.max(5, cfg.getInt("grenades.pipe.fuse-ticks", 70));
        };
    }

    private ItemStack createVisualStack(GrenadeType type) {
        ItemStack stack = new ItemStack(type.material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(type.displayName);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private GrenadeType getGrenadeType(ItemStack item) {
        if (item == null) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        String id = meta.getPersistentDataContainer().get(grenadeTypeKey, PersistentDataType.STRING);
        if (id == null || id.isBlank()) {
            return null;
        }
        return parseGrenadeType(id);
    }

    private boolean consumeOneFromHand(Player player, EquipmentSlot hand) {
        ItemStack stack = hand == EquipmentSlot.HAND
                ? player.getInventory().getItemInMainHand()
                : player.getInventory().getItemInOffHand();
        if (stack == null || stack.getAmount() <= 0) {
            return false;
        }
        int next = stack.getAmount() - 1;
        if (next <= 0) {
            if (hand == EquipmentSlot.HAND) {
                player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            } else {
                player.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
            }
            return true;
        }
        stack.setAmount(next);
        if (hand == EquipmentSlot.HAND) {
            player.getInventory().setItemInMainHand(stack);
        } else {
            player.getInventory().setItemInOffHand(stack);
        }
        return true;
    }

    public enum GrenadeType {
        FRAG("frag", Material.SNOWBALL, ChatColor.DARK_GRAY + "Baorlog Frag Grenade"),
        MOLOTOV("molotov", Material.SPLASH_POTION, ChatColor.GOLD + "Baorlog Molotov"),
        PIPE("pipe", Material.EGG, ChatColor.RED + "Baorlog Pipe Bomb");

        private final String id;
        private final Material material;
        private final String displayName;

        GrenadeType(String id, Material material, String displayName) {
            this.id = id;
            this.material = material;
            this.displayName = displayName;
        }
    }

    private static final class ActiveGrenade {
        private final GrenadeType type;
        private final UUID throwerId;
        private final int fuseTicks;
        private final long explodeAtMs;
        private UUID projectileId;
        private UUID markerId;
        private Location lastKnownLocation;
        private BukkitTask detonationTask;
        private BukkitTask pipeTask;
        private boolean detonated;

        private ActiveGrenade(
                GrenadeType type,
                UUID throwerId,
                UUID projectileId,
                Location startLocation,
                int fuseTicks,
                long explodeAtMs
        ) {
            this.type = type;
            this.throwerId = throwerId;
            this.projectileId = projectileId;
            this.lastKnownLocation = startLocation;
            this.fuseTicks = fuseTicks;
            this.explodeAtMs = explodeAtMs;
            this.detonated = false;
        }
    }
}
