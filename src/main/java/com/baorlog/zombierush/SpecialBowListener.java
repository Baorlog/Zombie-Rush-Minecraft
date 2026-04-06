package com.baorlog.zombierush;

import java.util.Random;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;

public class SpecialBowListener implements Listener {
    private static final int CENTER_EXTRA_ARROW_COUNT = 8;
    private static final int WIDE_EXTRA_ARROW_COUNT = 9;
    private static final int TOTAL_ARROWS_PER_SHOT = CENTER_EXTRA_ARROW_COUNT + WIDE_EXTRA_ARROW_COUNT + 1;
    private static final int FIRE_TICKS = 100;
    private static final int DESPAWN_TICKS = 100;
    private static final int KNOCKBACK_STRENGTH = 1;

    private final ZombieRushPlugin plugin;
    private final Random random = new Random();

    public SpecialBowListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onShootSpecialBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!(event.getProjectile() instanceof Arrow baseArrow)) {
            return;
        }

        ItemStack bow = event.getBow();
        if (!plugin.isSpecialBow(bow)) {
            return;
        }
        if (!consumeVolleyArrows(player, TOTAL_ARROWS_PER_SHOT, event)) {
            return;
        }

        applyArrowTraits(baseArrow);

        Vector baseVelocity = baseArrow.getVelocity();
        double speed = Math.max(1.2, baseVelocity.length());
        Vector baseDirection = baseVelocity.clone().normalize();
        Location origin = player.getEyeLocation().add(baseDirection.clone().multiply(0.25));

        for (int i = 0; i < CENTER_EXTRA_ARROW_COUNT; i++) {
            Vector spreadDirection = baseDirection.clone().add(new Vector(
                    (random.nextDouble() - 0.5) * 0.10,
                    (random.nextDouble() - 0.5) * 0.06,
                    (random.nextDouble() - 0.5) * 0.10
            ));
            if (spreadDirection.lengthSquared() <= 1.0e-6) {
                spreadDirection = baseDirection.clone();
            }
            spreadDirection.normalize();

            Arrow extraArrow = player.getWorld().spawnArrow(origin, spreadDirection, (float) speed, 0.0f);
            extraArrow.setShooter(player);
            applyArrowTraits(extraArrow);
        }

        for (int i = 0; i < WIDE_EXTRA_ARROW_COUNT; i++) {
            Vector spreadDirection = baseDirection.clone().add(new Vector(
                    (random.nextDouble() - 0.5) * 0.58,
                    (random.nextDouble() - 0.5) * 0.34,
                    (random.nextDouble() - 0.5) * 0.58
            ));
            if (spreadDirection.lengthSquared() <= 1.0e-6) {
                spreadDirection = baseDirection.clone();
            }
            spreadDirection.normalize();

            Arrow wideArrow = player.getWorld().spawnArrow(origin, spreadDirection, (float) speed, 0.0f);
            wideArrow.setShooter(player);
            applyArrowTraits(wideArrow);
        }
    }

    private boolean consumeVolleyArrows(Player player, int required, EntityShootBowEvent event) {
        if (player.getGameMode() == GameMode.CREATIVE) {
            return true;
        }

        PlayerInventory inventory = player.getInventory();
        int arrowCount = countArrowItems(inventory);
        if (arrowCount < required) {
            event.setCancelled(true);
            player.sendMessage("Need at least " + required + " arrows for Baorlog Storm Bow.");
            return false;
        }

        event.setConsumeItem(false);
        removeArrowItems(inventory, required);
        player.updateInventory();
        return true;
    }

    private int countArrowItems(PlayerInventory inventory) {
        int total = 0;
        for (ItemStack stack : inventory.getContents()) {
            if (stack == null || !isArrowItem(stack.getType())) {
                continue;
            }
            total += stack.getAmount();
        }
        return total;
    }

    private void removeArrowItems(PlayerInventory inventory, int amountToRemove) {
        int remaining = amountToRemove;
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (remaining <= 0) {
                break;
            }
            ItemStack stack = inventory.getItem(slot);
            if (stack == null || !isArrowItem(stack.getType())) {
                continue;
            }

            int take = Math.min(remaining, stack.getAmount());
            int left = stack.getAmount() - take;
            if (left <= 0) {
                inventory.setItem(slot, null);
            } else {
                stack.setAmount(left);
                inventory.setItem(slot, stack);
            }
            remaining -= take;
        }
    }

    private boolean isArrowItem(Material material) {
        return material == Material.ARROW
                || material == Material.SPECTRAL_ARROW
                || material == Material.TIPPED_ARROW;
    }

    private void applyArrowTraits(Arrow arrow) {
        arrow.setCritical(true);
        arrow.setFireTicks(FIRE_TICKS);
        arrow.setKnockbackStrength(KNOCKBACK_STRENGTH);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (arrow.isValid() && !arrow.isDead()) {
                arrow.remove();
            }
        }, DESPAWN_TICKS);
    }
}
