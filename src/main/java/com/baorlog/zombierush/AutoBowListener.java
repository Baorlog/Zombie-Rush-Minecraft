package com.baorlog.zombierush;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public class AutoBowListener implements Listener {
    public static final String TAG_AUTO_BOW_ARROW = "zr_auto_bow_arrow";

    private static final int MAG_SIZE = 30;
    private static final int RELOAD_TICKS = 40;
    private static final int FIRE_INTERVAL_TICKS = 2; // 10 arrows/s
    private static final int ARROW_DESPAWN_TICKS = 100;

    private final ZombieRushPlugin plugin;
    private final Map<UUID, AutoBowState> states = new HashMap<>();
    private final BukkitTask monitorTask;

    public AutoBowListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
        this.monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::monitorHeldAutoBows, 1L, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        if (!plugin.isAutoBow(player.getInventory().getItemInMainHand())) {
            return;
        }
        AutoBowState state = getState(player);
        state.triggerHeld = true;
        startFiringLoop(player, state);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!plugin.isAutoBow(event.getBow())) {
            return;
        }
        // Auto bow handles firing on hold; cancel vanilla release shot.
        event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onStopUsingItem(PlayerStopUsingItemEvent event) {
        Player player = event.getPlayer();
        AutoBowState state = states.get(player.getUniqueId());
        if (state == null) {
            return;
        }
        state.triggerHeld = false;
        stopFiring(state);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        AutoBowState state = getState(player);
        state.triggerHeld = false;
        stopFiring(state);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (!plugin.isAutoBow(player.getInventory().getItemInMainHand())) {
                return;
            }
            beginReload(player, getState(player));
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        AutoBowState state = getState(player);
        state.triggerHeld = false;
        stopFiring(state);

        ItemStack nextItem = player.getInventory().getItem(event.getNewSlot());
        if (!plugin.isAutoBow(nextItem)) {
            return;
        }
        // Per requested behavior: switching to this bow always requires reload.
        beginReload(player, state);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        AutoBowState state = states.remove(event.getPlayer().getUniqueId());
        if (state == null) {
            return;
        }
        state.triggerHeld = false;
        stopFiring(state);
        if (state.reloadTask != null) {
            state.reloadTask.cancel();
            state.reloadTask = null;
        }
    }

    private void monitorHeldAutoBows() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            AutoBowState state = states.get(player.getUniqueId());
            boolean holdingAutoBow = plugin.isAutoBow(player.getInventory().getItemInMainHand());

            if (!holdingAutoBow) {
                if (state != null) {
                    state.triggerHeld = false;
                    stopFiring(state);
                }
                continue;
            }

            if (state == null) {
                state = getState(player);
            }

            if (state.reloading) {
                sendReloadingActionbar(player, state);
            }

            if (player.isHandRaised()) {
                state.triggerHeld = true;
                startFiringLoop(player, state);
            } else if (state.firingTask != null && !state.reloading) {
                state.triggerHeld = false;
                stopFiring(state);
            }
        }
    }

    private AutoBowState getState(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new AutoBowState());
    }

    private void beginReload(Player player, AutoBowState state) {
        state.reloading = true;
        state.ammo = 0;
        state.fireCooldownTicks = 0;
        state.reloadEndsAtMs = System.currentTimeMillis() + RELOAD_TICKS * 50L;
        sendReloadingActionbar(player, state);

        if (state.reloadTask != null) {
            state.reloadTask.cancel();
        }
        state.reloadTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            state.reloadTask = null;
            state.reloading = false;
            state.reloadEndsAtMs = 0L;
            state.ammo = MAG_SIZE;
            if (player.isOnline() && plugin.isAutoBow(player.getInventory().getItemInMainHand())) {
                sendAmmoActionbar(player, state.ammo);
            }
        }, RELOAD_TICKS);
    }

    private void startFiringLoop(Player player, AutoBowState state) {
        if (state.firingTask != null) {
            return;
        }
        state.fireCooldownTicks = 0;
        state.firingTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                stopFiring(state);
                return;
            }
            if (!plugin.isAutoBow(player.getInventory().getItemInMainHand())) {
                stopFiring(state);
                return;
            }
            if (!state.triggerHeld) {
                stopFiring(state);
                return;
            }
            if (state.reloading) {
                sendReloadingActionbar(player, state);
                return;
            }

            if (state.fireCooldownTicks > 0) {
                state.fireCooldownTicks--;
                return;
            }
            if (state.ammo <= 0) {
                beginReload(player, state);
                return;
            }

            fireArrow(player);
            state.ammo--;
            state.fireCooldownTicks = FIRE_INTERVAL_TICKS;
            sendAmmoActionbar(player, state.ammo);

            if (state.ammo <= 0) {
                beginReload(player, state);
            }
        }, 0L, 1L);
    }

    private void stopFiring(AutoBowState state) {
        if (state.firingTask == null) {
            return;
        }
        state.firingTask.cancel();
        state.firingTask = null;
    }

    private void fireArrow(Player player) {
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();
        Location origin = eye.clone().add(direction.clone().multiply(0.3));

        Arrow arrow = player.getWorld().spawnArrow(origin, direction, 3.0f, 0.0f);
        arrow.setShooter(player);
        arrow.setCritical(true);
        arrow.setKnockbackStrength(2);
        arrow.addScoreboardTag(TAG_AUTO_BOW_ARROW);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (arrow.isValid() && !arrow.isDead()) {
                arrow.remove();
            }
        }, ARROW_DESPAWN_TICKS);

        player.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.6f, 1.05f);
    }

    private void sendAmmoActionbar(Player player, int ammo) {
        player.sendActionBar(Component.text("Ammo " + ammo + "/" + MAG_SIZE));
    }

    private void sendReloadingActionbar(Player player, AutoBowState state) {
        long now = System.currentTimeMillis();
        double remainSec = Math.max(0.0, (state.reloadEndsAtMs - now) / 1000.0);
        player.sendActionBar(Component.text(String.format("Reloading... %.1fs", remainSec)));
    }

    private static final class AutoBowState {
        private int ammo = 0;
        private int fireCooldownTicks = 0;
        private boolean reloading = false;
        private boolean triggerHeld = false;
        private long reloadEndsAtMs = 0L;
        private BukkitTask reloadTask;
        private BukkitTask firingTask;
    }
}
