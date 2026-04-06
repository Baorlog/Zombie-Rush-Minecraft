package com.baorlog.zombierush;

import org.bukkit.attribute.Attribute;
import org.bukkit.Material;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Spider;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public class CombatListener implements Listener {
    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerHitSpecialCreeper(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Creeper creeper)) {
            return;
        }
        if (!creeper.getScoreboardTags().contains(SpecialCreeperManager.TAG_ZR_CREEPER)) {
            return;
        }
        if (!isDamagedByPlayer(event)) {
            return;
        }

        event.setCancelled(true);
        creeper.setNoDamageTicks(0);
        creeper.setHealth(0.0);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerHitSpecialSkeleton(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Skeleton skeleton)) {
            return;
        }
        if (!skeleton.getScoreboardTags().contains(SpecialSkeletonManager.TAG_ZR_SKELETON)) {
            return;
        }
        if (!isDamagedByPlayer(event)) {
            return;
        }

        double maxHealth = skeleton.getAttribute(Attribute.MAX_HEALTH) != null
                ? skeleton.getAttribute(Attribute.MAX_HEALTH).getBaseValue()
                : skeleton.getHealth();
        double perHitDamage = Math.max(0.1, maxHealth / 2.0);
        double healthAfterHit = skeleton.getHealth() - perHitDamage;

        event.setCancelled(true);
        skeleton.setNoDamageTicks(0);
        if (healthAfterHit <= 0.0) {
            skeleton.setHealth(0.0);
            return;
        }
        skeleton.setHealth(healthAfterHit);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerHitSpecialSpider(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Spider spider)) {
            return;
        }
        if (!(event.getDamager() instanceof Player)) {
            return;
        }
        if (!spider.getScoreboardTags().contains(SpiderHordeManager.TAG_ZR_SPIDER)) {
            return;
        }

        double maxHealth = spider.getAttribute(Attribute.MAX_HEALTH) != null
                ? spider.getAttribute(Attribute.MAX_HEALTH).getBaseValue()
                : spider.getHealth();
        double perHitDamage = Math.max(0.1, maxHealth / 3.0);
        double healthAfterHit = spider.getHealth() - perHitDamage;

        event.setCancelled(true);
        spider.setNoDamageTicks(0);
        if (healthAfterHit <= 0.0) {
            spider.setHealth(0.0);
            return;
        }
        spider.setHealth(healthAfterHit);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onPlayerHitManagedZombie(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie)) {
            return;
        }
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (!zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ZR_ZOMBIE)) {
            return;
        }
        Material weapon = player.getInventory().getItemInMainHand().getType();
        if (weapon != Material.DIAMOND_SWORD && weapon != Material.NETHERITE_SWORD) {
            // Lower tier weapons follow vanilla Minecraft combat rules.
            return;
        }

        int hitsToKill = getCalibratedHitsToKill(zombie, 10);

        double maxHealth = zombie.getAttribute(Attribute.MAX_HEALTH) != null
                ? zombie.getAttribute(Attribute.MAX_HEALTH).getBaseValue()
                : zombie.getHealth();
        double perHitDamage = Math.max(0.1, maxHealth / hitsToKill);
        double healthAfterHit = zombie.getHealth() - perHitDamage;

        event.setCancelled(true);
        zombie.setNoDamageTicks(0);
        if (healthAfterHit <= 0.0) {
            zombie.setHealth(0.0);
            return;
        }
        zombie.setHealth(healthAfterHit);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onAutoBowArrowHitManagedZombie(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) {
            return;
        }
        if (!arrow.getScoreboardTags().contains(AutoBowListener.TAG_AUTO_BOW_ARROW)) {
            return;
        }
        if (!(event.getEntity() instanceof Zombie zombie)) {
            return;
        }
        if (!zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ZR_ZOMBIE)) {
            return;
        }

        int hitsToKill = getCalibratedHitsToKill(zombie, 10);
        double maxHealth = zombie.getAttribute(Attribute.MAX_HEALTH) != null
                ? zombie.getAttribute(Attribute.MAX_HEALTH).getBaseValue()
                : zombie.getHealth();
        double perHitDamage = Math.max(0.1, maxHealth / hitsToKill);
        double healthAfterHit = zombie.getHealth() - perHitDamage;

        event.setCancelled(true);
        zombie.setNoDamageTicks(0);
        if (healthAfterHit <= 0.0) {
            zombie.setHealth(0.0);
        } else {
            zombie.setHealth(healthAfterHit);
        }

        Vector kb = arrow.getVelocity().clone();
        if (kb.lengthSquared() > 1.0e-6) {
            kb.normalize().multiply(0.52);
            kb.setY(Math.max(0.12, kb.getY() + 0.08));
            zombie.setVelocity(zombie.getVelocity().add(kb));
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onSpecialSkeletonArrowHitManagedMob(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Arrow arrow)) {
            return;
        }
        if (!arrow.getScoreboardTags().contains(SpecialSkeletonManager.TAG_ZR_SKELETON_ARROW)) {
            return;
        }

        if (event.getEntity() instanceof Zombie zombie
                && zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ZR_ZOMBIE)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Spider spider
                && spider.getScoreboardTags().contains(SpiderHordeManager.TAG_ZR_SPIDER)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Creeper creeper
                && creeper.getScoreboardTags().contains(SpecialCreeperManager.TAG_ZR_CREEPER)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Skeleton skeleton
                && skeleton.getScoreboardTags().contains(SpecialSkeletonManager.TAG_ZR_SKELETON)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Zombie zombie)) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ZR_ZOMBIE)) {
            return;
        }

        int durationTicks = 30;
        int amplifier = 0;
        double extraKnockback = 0.18;
        double verticalBoost = 0.06;

        if (zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ARMORED)) {
            durationTicks = 40;
            extraKnockback = 0.23;
            verticalBoost = 0.08;
        } else if (zombie.getScoreboardTags().contains(ZombieRushManager.TAG_BRUTE)) {
            durationTicks = 60;
            amplifier = 1;
            extraKnockback = 0.28;
            verticalBoost = 0.10;
        }

        player.addPotionEffect(new PotionEffect(
                PotionEffectType.SLOWNESS,
                durationTicks,
                amplifier,
                true,
                true,
                true
        ));

        Vector push = player.getLocation().toVector().subtract(zombie.getLocation().toVector());
        if (push.lengthSquared() < 1.0e-6) {
            return;
        }
        push.normalize().multiply(extraKnockback);
        push.setY(verticalBoost);

        Vector next = player.getVelocity().add(push);
        double horizontalSq = next.getX() * next.getX() + next.getZ() * next.getZ();
        double horizontalCap = 0.55;
        double capSq = horizontalCap * horizontalCap;
        if (horizontalSq > capSq) {
            double scale = horizontalCap / Math.sqrt(horizontalSq);
            next.setX(next.getX() * scale);
            next.setZ(next.getZ() * scale);
        }
        next.setY(Math.min(next.getY(), 0.35));
        player.setVelocity(next);
    }

    @EventHandler(ignoreCancelled = true)
    public void onZombieFallDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }
        if (event.getEntity() instanceof Zombie zombie
                && zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ZR_ZOMBIE)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Spider spider
                && spider.getScoreboardTags().contains(SpiderHordeManager.TAG_ZR_SPIDER)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Creeper creeper
                && creeper.getScoreboardTags().contains(SpecialCreeperManager.TAG_ZR_CREEPER)) {
            event.setCancelled(true);
            return;
        }
        if (event.getEntity() instanceof Skeleton skeleton
                && skeleton.getScoreboardTags().contains(SpecialSkeletonManager.TAG_ZR_SKELETON)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onSpecialSpiderHitPlayer(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Spider spider)) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!spider.getScoreboardTags().contains(SpiderHordeManager.TAG_ZR_SPIDER)) {
            return;
        }

        event.setDamage(1.0); // Lighter than vanilla spider damage.
        // Force-apply to guarantee timer reset on every spider hit.
        player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 200, 0, true, true, true), true); // 10s
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 1, true, true, true), true); // 5s
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 100, 0, true, true, true), true); // 5s
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onManagedZombieDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie)) {
            return;
        }
        if (!zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ZR_ZOMBIE)) {
            return;
        }
        event.getDrops().removeIf(item -> item != null && item.getType() == Material.ROTTEN_FLESH);
    }

    private int getCalibratedHitsToKill(Zombie zombie, int bruteHits) {
        if (zombie.getScoreboardTags().contains(ZombieRushManager.TAG_ARMORED)) {
            return 3;
        }
        if (zombie.getScoreboardTags().contains(ZombieRushManager.TAG_BRUTE)) {
            return bruteHits;
        }
        return 1;
    }

    private boolean isDamagedByPlayer(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player) {
            return true;
        }
        if (event.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player) {
            return true;
        }
        return false;
    }
}
