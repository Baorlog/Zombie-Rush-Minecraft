package com.baorlog.zombierush;

import net.kyori.adventure.text.Component;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;

public class HealingPotionListener implements Listener {
    private static final double HEAL_AMOUNT = 8.0; // 4 hearts

    private final ZombieRushPlugin plugin;

    public HealingPotionListener(ZombieRushPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onConsumeHealingPotion(PlayerItemConsumeEvent event) {
        ItemStack consumed = event.getItem();
        if (!plugin.isHealingPotion(consumed)) {
            return;
        }

        Player player = event.getPlayer();
        double maxHealth = getMaxHealth(player);
        player.setHealth(Math.min(maxHealth, player.getHealth() + HEAL_AMOUNT));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.45f, 1.6f);
        player.sendActionBar(Component.text("+4 hearts"));
    }

    private double getMaxHealth(Player player) {
        AttributeInstance maxHealthAttr = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealthAttr == null) {
            return 20.0;
        }
        return maxHealthAttr.getValue();
    }
}
