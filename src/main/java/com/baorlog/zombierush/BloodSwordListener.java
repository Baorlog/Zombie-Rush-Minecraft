package com.baorlog.zombierush;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

public class BloodSwordListener implements Listener {
    private static final double SELF_DAMAGE = 3.0;
    private static final double SWEEP_RADIUS_XZ = 7.2;
    private static final double SWEEP_RADIUS_Y = 3.2;
    private static final double SPLASH_DAMAGE_MULTIPLIER = 0.85;
    private static final double SPLASH_DAMAGE_MIN = 5.0;
    private static final int FIRE_TICKS = 120;
    private static final double KNOCKBACK = 0.95;
    private static final double KNOCKBACK_Y = 0.22;

    private final ZombieRushPlugin plugin;
    private final Set<UUID> processingPlayers = new HashSet<>();

    public BloodSwordListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onBloodSwordHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity)) {
            return;
        }
        if (!plugin.isBloodSword(player.getInventory().getItemInMainHand())) {
            return;
        }
        if (!processingPlayers.add(player.getUniqueId())) {
            return;
        }

        try {
            drainPlayerHealth(player);
            double splashDamage = Math.max(SPLASH_DAMAGE_MIN, event.getFinalDamage() * SPLASH_DAMAGE_MULTIPLIER);
            for (Entity nearby : player.getNearbyEntities(SWEEP_RADIUS_XZ, SWEEP_RADIUS_Y, SWEEP_RADIUS_XZ)) {
                if (!(nearby instanceof LivingEntity target)) {
                    continue;
                }
                if (target == player || target.isDead()) {
                    continue;
                }

                target.damage(splashDamage, player);
                applyCombatEffects(player, target);
            }

            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.85f, 0.78f);
            player.getWorld().spawnParticle(
                    Particle.FLAME,
                    player.getLocation().add(0.0, 1.0, 0.0),
                    60,
                    0.95,
                    0.45,
                    0.95,
                    0.02
            );
        } finally {
            processingPlayers.remove(player.getUniqueId());
        }
    }

    private void drainPlayerHealth(Player player) {
        double nextHealth = Math.max(0.0, player.getHealth() - SELF_DAMAGE);
        player.setHealth(nextHealth);
    }

    private void applyCombatEffects(Player player, LivingEntity target) {
        target.setFireTicks(Math.max(target.getFireTicks(), FIRE_TICKS));

        Vector kb = target.getLocation().toVector().subtract(player.getLocation().toVector());
        kb.setY(0.0);
        if (kb.lengthSquared() <= 1.0e-6) {
            return;
        }
        kb.normalize().multiply(KNOCKBACK);
        kb.setY(KNOCKBACK_Y);
        target.setVelocity(target.getVelocity().add(kb));
    }
}
