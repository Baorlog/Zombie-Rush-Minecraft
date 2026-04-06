package com.baorlog.zombierush;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;

public class PierceBowListener implements Listener {
    private static final long SHOT_COOLDOWN_MS = 1500L;
    private static final int SHOT_COOLDOWN_TICKS = 30;
    private static final int ARROW_DESPAWN_TICKS = 100; // 5 seconds
    private static final int PIERCE_LEVEL = 127;
    private static final double PIERCE_ARROW_DAMAGE = 14.0;
    private static final int KNOCKBACK_STRENGTH = 2;

    private final ZombieRushPlugin plugin;
    private final Map<UUID, Long> nextShotAt = new HashMap<>();

    public PierceBowListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onShootPierceBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!plugin.isPierceBow(event.getBow())) {
            return;
        }
        if (!(event.getProjectile() instanceof Arrow arrow)) {
            return;
        }

        long now = System.currentTimeMillis();
        long allowedAt = nextShotAt.getOrDefault(player.getUniqueId(), 0L);
        if (now < allowedAt) {
            event.setCancelled(true);
            long remainMs = Math.max(0L, allowedAt - now);
            double remainSec = remainMs / 1000.0;
            player.sendActionBar(Component.text(String.format("Reloading... %.1fs", remainSec)));
            return;
        }

        nextShotAt.put(player.getUniqueId(), now + SHOT_COOLDOWN_MS);
        player.setCooldown(Material.BOW, SHOT_COOLDOWN_TICKS);

        arrow.setCritical(true);
        arrow.setPierceLevel(PIERCE_LEVEL);
        arrow.setDamage(PIERCE_ARROW_DAMAGE);
        arrow.setKnockbackStrength(KNOCKBACK_STRENGTH);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (arrow.isValid() && !arrow.isDead()) {
                arrow.remove();
            }
        }, ARROW_DESPAWN_TICKS);
    }
}
