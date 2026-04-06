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

public class SpecialSwordListener implements Listener {
    private static final double SWEEP_RADIUS_XZ = 2.7;
    private static final double SWEEP_RADIUS_Y = 1.6;
    private static final double SWEEP_DAMAGE_MULTIPLIER = 0.65;
    private static final double SWEEP_KNOCKBACK = 0.48;
    private static final double SWEEP_KNOCKBACK_Y = 0.16;

    private final ZombieRushPlugin plugin;
    private final Set<UUID> sweepingPlayers = new HashSet<>();

    public SpecialSwordListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onSpecialSwordHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity primaryTarget)) {
            return;
        }
        if (!plugin.isSpecialSword(player.getInventory().getItemInMainHand())) {
            return;
        }
        if (!sweepingPlayers.add(player.getUniqueId())) {
            return;
        }

        try {
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.1f, 0.95f);
            player.getWorld().spawnParticle(
                    Particle.SWEEP_ATTACK,
                    player.getLocation().add(0.0, 1.0, 0.0),
                    1,
                    0.15,
                    0.10,
                    0.15,
                    0.0
            );

            double splashDamage = Math.max(2.0, event.getFinalDamage() * SWEEP_DAMAGE_MULTIPLIER);
            for (Entity nearby : primaryTarget.getNearbyEntities(SWEEP_RADIUS_XZ, SWEEP_RADIUS_Y, SWEEP_RADIUS_XZ)) {
                if (!(nearby instanceof LivingEntity target)) {
                    continue;
                }
                if (target == player || target == primaryTarget || target.isDead()) {
                    continue;
                }

                target.damage(splashDamage, player);

                Vector kb = target.getLocation().toVector().subtract(player.getLocation().toVector());
                kb.setY(0.0);
                if (kb.lengthSquared() <= 1.0e-6) {
                    continue;
                }
                kb.normalize().multiply(SWEEP_KNOCKBACK);
                kb.setY(SWEEP_KNOCKBACK_Y);
                target.setVelocity(target.getVelocity().add(kb));
            }
        } finally {
            sweepingPlayers.remove(player.getUniqueId());
        }
    }
}
