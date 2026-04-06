package com.baorlog.zombierush;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class SpearListener implements Listener {
    private static final int THRUST_DURATION_TICKS = 40; // 2s
    private static final int FATIGUE_TICKS = 60; // 3s
    private static final int HIT_INTERVAL_TICKS = 4;
    private static final double HIT_RANGE = 6.0;
    private static final double HIT_RADIUS_Y = 2.0;
    private static final double CONE_DOT_THRESHOLD = 0.82; // Narrow cone (~35 degrees)
    private static final double MIN_FORWARD_DISTANCE = 0.45;
    private static final double SPEAR_DAMAGE = 12.0;
    private static final double KNOCKBACK = 0.85;
    private static final double KNOCKBACK_Y = 0.14;

    private final ZombieRushPlugin plugin;
    private final Map<UUID, SpearState> states = new HashMap<>();
    private final Map<UUID, Long> targetDamageCooldown = new HashMap<>();
    private final BukkitTask tickTask;

    public SpearListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::onTick, 1L, 1L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        if (!plugin.isSpear(player.getInventory().getItemInMainHand())) {
            return;
        }
        event.setCancelled(true);
        tryActivateSpear(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (!plugin.isSpear(player.getInventory().getItemInMainHand())) {
            return;
        }
        event.setCancelled(true);
        tryActivateSpear(player);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident trident)) {
            return;
        }
        if (!(trident.getShooter() instanceof Player player)) {
            return;
        }
        if (!plugin.isSpear(player.getInventory().getItemInMainHand())) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        states.remove(event.getPlayer().getUniqueId());
    }

    private SpearState getState(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), ignored -> new SpearState());
    }

    private void tryActivateSpear(Player player) {
        SpearState state = getState(player);
        if (state.fatigueTicksLeft > 0) {
            player.sendActionBar(Component.text(String.format(
                    "Spear recovering... %.1fs",
                    state.fatigueTicksLeft / 20.0
            )));
            return;
        }
        if (state.thrustTicksLeft > 0) {
            player.sendActionBar(Component.text(String.format(
                    "Spear engaged... %.1fs",
                    state.thrustTicksLeft / 20.0
            )));
            return;
        }
        state.thrustTicksLeft = THRUST_DURATION_TICKS;
        state.hitTickCooldown = 0;
        player.sendActionBar(Component.text(String.format(
                "Spear engaged... %.1fs",
                THRUST_DURATION_TICKS / 20.0
        )));
    }

    private void onTick() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            SpearState state = getState(player);
            boolean holdingSpear = plugin.isSpear(player.getInventory().getItemInMainHand());
            boolean thrustActive = state.thrustTicksLeft > 0;

            if (state.fatigueTicksLeft > 0) {
                state.fatigueTicksLeft--;
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 5, 1, true, false, true));
                if (holdingSpear) {
                    player.sendActionBar(Component.text(String.format(
                            "Spear recovering... %.1fs",
                            state.fatigueTicksLeft / 20.0
                    )));
                }
                if (state.fatigueTicksLeft <= 0 && holdingSpear) {
                    player.sendActionBar(Component.text("Spear ready"));
                }
            }

            if (!thrustActive) {
                continue;
            }

            state.thrustTicksLeft--;
            if (holdingSpear) {
                // Speed buff is active only during engaged state.
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 8, 1, true, false, true));
                if (state.hitTickCooldown > 0) {
                    state.hitTickCooldown--;
                } else {
                    damageAhead(player, now);
                    state.hitTickCooldown = HIT_INTERVAL_TICKS;
                }

                player.getWorld().spawnParticle(
                        Particle.CRIT,
                        player.getEyeLocation().add(player.getEyeLocation().getDirection().normalize().multiply(1.2)),
                        5,
                        0.16,
                        0.16,
                        0.16,
                        0.01
                );
                player.sendActionBar(Component.text(String.format(
                        "Spear engaged... %.1fs",
                        Math.max(0.0, state.thrustTicksLeft / 20.0)
                )));
            }

            if (state.thrustTicksLeft <= 0) {
                state.fatigueTicksLeft = FATIGUE_TICKS;
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, FATIGUE_TICKS, 1, true, true, true));
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_HURT, 1.0f, 0.75f);
                player.sendActionBar(Component.text(String.format(
                        "Exhausted... %.1fs",
                        FATIGUE_TICKS / 20.0
                )));
            }
        }
    }

    private void damageAhead(Player player, long now) {
        Vector dir = player.getEyeLocation().getDirection().normalize();
        for (Entity nearby : player.getNearbyEntities(HIT_RANGE, HIT_RADIUS_Y, HIT_RANGE)) {
            if (!(nearby instanceof LivingEntity target)) {
                continue;
            }
            if (target == player || target.isDead()) {
                continue;
            }

            Vector toTarget = target.getLocation().toVector().subtract(player.getEyeLocation().toVector());
            double distance = toTarget.length();
            if (distance <= MIN_FORWARD_DISTANCE || distance > HIT_RANGE) {
                continue;
            }

            Vector toTargetNorm = toTarget.clone().normalize();
            if (dir.dot(toTargetNorm) < CONE_DOT_THRESHOLD) {
                continue;
            }

            long allowedAt = targetDamageCooldown.getOrDefault(target.getUniqueId(), 0L);
            if (now < allowedAt) {
                continue;
            }
            targetDamageCooldown.put(target.getUniqueId(), now + 230L);

            target.damage(SPEAR_DAMAGE, player);
            Vector kb = dir.clone().multiply(KNOCKBACK);
            kb.setY(KNOCKBACK_Y);
            target.setVelocity(target.getVelocity().add(kb));
        }
    }

    private static final class SpearState {
        private int thrustTicksLeft;
        private int fatigueTicksLeft;
        private int hitTickCooldown;
    }
}
