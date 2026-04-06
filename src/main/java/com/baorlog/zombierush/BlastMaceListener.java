package com.baorlog.zombierush;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public class BlastMaceListener implements Listener {
    private static final double MIN_FALL_DISTANCE = 0.5;
    private static final long SMASH_TRIGGER_COOLDOWN_MS = 3000L;
    private static final long SELF_BLAST_IMMUNITY_MS = 1500L;
    private static final double BLAST_OFFSET = 2.8;
    private static final float BLAST_POWER_MIN = 3.8f;
    private static final float BLAST_POWER_MAX = 7.0f;
    private static final double FALL_DISTANCE_FOR_MAX_POWER = 12.0;

    private final ZombieRushPlugin plugin;
    private final Map<UUID, Long> nextSmashAllowedAt = new HashMap<>();
    private final Map<UUID, Long> blastImmuneUntil = new HashMap<>();
    private final Map<UUID, BukkitTask> cooldownDisplayTasks = new HashMap<>();

    public BlastMaceListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = false, priority = EventPriority.LOWEST)
    public void onBlastMaceSlamHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (!plugin.isBlastMace(player.getInventory().getItemInMainHand())
                && !plugin.isBlastMace(player.getInventory().getItemInOffHand())) {
            return;
        }
        if (player.getFallDistance() < MIN_FALL_DISTANCE) {
            return;
        }
        long now = System.currentTimeMillis();
        long allowedAt = nextSmashAllowedAt.getOrDefault(player.getUniqueId(), 0L);
        if (now < allowedAt) {
            double remainSec = (allowedAt - now) / 1000.0;
            player.sendActionBar(Component.text(String.format("Blast Mace recharging... %.1fs", remainSec)));
            return;
        }
        nextSmashAllowedAt.put(player.getUniqueId(), now + SMASH_TRIGGER_COOLDOWN_MS);
        startCooldownDisplay(player);
        blastImmuneUntil.put(player.getUniqueId(), now + SELF_BLAST_IMMUNITY_MS);

        float blastPower = computeBlastPower(player.getFallDistance());
        Location center = player.getLocation();
        createBlast(center.clone().add(new Vector(BLAST_OFFSET, 0.0, 0.0)), player, blastPower);
        createBlast(center.clone().add(new Vector(-BLAST_OFFSET, 0.0, 0.0)), player, blastPower);
        createBlast(center.clone().add(new Vector(0.0, 0.0, BLAST_OFFSET)), player, blastPower);
        createBlast(center.clone().add(new Vector(0.0, 0.0, -BLAST_OFFSET)), player, blastPower);

        player.getWorld().playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.86f);
        player.getWorld().spawnParticle(Particle.EXPLOSION, center.clone().add(0.0, 0.5, 0.0), 16, 1.4, 0.6, 1.4, 0.05);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        BukkitTask task = cooldownDisplayTasks.remove(playerId);
        if (task != null) {
            task.cancel();
        }
        nextSmashAllowedAt.remove(playerId);
        blastImmuneUntil.remove(playerId);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onSelfExplosionDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                && cause != EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) {
            return;
        }

        long now = System.currentTimeMillis();
        long immuneUntil = blastImmuneUntil.getOrDefault(player.getUniqueId(), 0L);
        if (now <= immuneUntil) {
            event.setCancelled(true);
            return;
        }
        blastImmuneUntil.remove(player.getUniqueId());
    }

    private float computeBlastPower(double fallDistance) {
        double clamped = Math.max(MIN_FALL_DISTANCE, Math.min(FALL_DISTANCE_FOR_MAX_POWER, fallDistance));
        double t = (clamped - MIN_FALL_DISTANCE) / (FALL_DISTANCE_FOR_MAX_POWER - MIN_FALL_DISTANCE);
        return (float) (BLAST_POWER_MIN + t * (BLAST_POWER_MAX - BLAST_POWER_MIN));
    }

    private void startCooldownDisplay(Player player) {
        UUID playerId = player.getUniqueId();
        BukkitTask oldTask = cooldownDisplayTasks.remove(playerId);
        if (oldTask != null) {
            oldTask.cancel();
        }

        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                BukkitTask t = cooldownDisplayTasks.remove(playerId);
                if (t != null) {
                    t.cancel();
                }
                return;
            }

            long now = System.currentTimeMillis();
            long allowedAt = nextSmashAllowedAt.getOrDefault(playerId, 0L);
            if (now >= allowedAt) {
                player.sendActionBar(Component.text("Blast Mace ready"));
                BukkitTask t = cooldownDisplayTasks.remove(playerId);
                if (t != null) {
                    t.cancel();
                }
                return;
            }

            double remainSec = (allowedAt - now) / 1000.0;
            player.sendActionBar(Component.text(String.format("Blast Mace recharging... %.1fs", remainSec)));
        }, 0L, 2L);

        cooldownDisplayTasks.put(playerId, task);
    }

    private void createBlast(Location location, Player source, float power) {
        source.getWorld().createExplosion(location, power, false, false, source);
    }
}
