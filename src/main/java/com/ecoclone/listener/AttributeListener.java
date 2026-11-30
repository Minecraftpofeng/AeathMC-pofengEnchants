package com.ecoclone.listener;

import com.ecoclone.AttributeManager;
import com.ecoclone.EcoClonePlugin;
import com.ecoclone.Elements;
import com.ecoclone.EnchantManager;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.Map;

/**
 * 元素结算（v1.4.10.0）。
 * 火 / 雷 / 冰 / 雨 / 毒 / 虚空 / 暗 / 光 / 水 / 风 在命中时结算，土 在受击时减伤，
 * 自然 由 AttributeManager 的定时任务回血。元素强度全部来自 AttributeManager.totals()。
 */
public final class AttributeListener implements Listener {

    private final EcoClonePlugin plugin;
    private final EnchantManager manager;
    private final AttributeManager attrs;

    public AttributeListener(EcoClonePlugin plugin, EnchantManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        this.attrs = plugin.attributes();
    }

    /** 打出伤害的一方：玩家本人或玩家射出的投掷物 */
    private Player shooter(org.bukkit.entity.Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    private double capped(Map<Elements, Double> totals, Elements element) {
        double v = totals.getOrDefault(element, 0.0);
        return Math.max(0.0, Math.min(element.cap(), v));
    }

    private void heal(Player player, double amount) {
        if (amount <= 0) {
            return;
        }
        player.setHealth(Math.min(attrs.maxHealth(player), player.getHealth() + amount));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!attrs.enabled()) {
            return;
        }
        Player attacker = shooter(event.getDamager());
        if (attacker == null) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        double base = event.getDamage();
        if (base <= 0) {
            return;
        }
        Map<Elements, Double> el = attrs.totals(attacker);

        // 直接追加伤害：雷 + 虚空，雨天对燃烧目标额外伤害
        double bonus = capped(el, Elements.THUNDER) * 0.15 + capped(el, Elements.VOID) * 0.12;
        if (capped(el, Elements.RAIN) > 0 && victim.getFireTicks() > 0) {
            bonus += capped(el, Elements.RAIN) * 0.2;
        }
        bonus = Math.min(10.0, bonus);
        event.setDamage(base + bonus);

        // 火：点燃
        double fire = capped(el, Elements.FIRE);
        if (fire > 0) {
            int ticks = (int) Math.min(160, fire * 6);
            victim.setFireTicks(Math.max(victim.getFireTicks(), ticks));
        }

        // 水：灭火 + 自身回血
        double water = capped(el, Elements.WATER);
        if (water > 0) {
            victim.setFireTicks(0);
            heal(attacker, water * 0.08);
        }

        // 冰：缓慢，强度越高等级越高
        double ice = capped(el, Elements.ICE);
        if (ice > 0) {
            int amp = (int) Math.min(2, ice / 8);
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, amp));
        }

        // 雨：减速
        double rain = capped(el, Elements.RAIN);
        if (rain > 0) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 0));
        }

        // 毒：中毒
        double poison = capped(el, Elements.POISON);
        if (poison > 0) {
            int amp = (int) Math.min(1, poison / 10);
            victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 80, amp));
        }

        // 雷：闪电特效
        double thunder = capped(el, Elements.THUNDER);
        if (thunder > 0 && Math.random() < 0.15) {
            victim.getWorld().strikeLightningEffect(victim.getLocation());
            victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.4f);
        }

        // 风：击退目标 + 自身短暂加速
        double wind = capped(el, Elements.WIND);
        if (wind > 0) {
            Vector push = victim.getLocation().toVector().subtract(attacker.getLocation().toVector());
            if (push.lengthSquared() > 1e-4) {
                push = push.normalize().multiply(Math.min(1.2, wind / 25.0));
                push.setY(0.25);
                victim.setVelocity(victim.getVelocity().add(push));
            }
            attacker.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0));
        }

        // 暗：吸血 + 有几率致盲
        double dark = capped(el, Elements.DARK);
        if (dark > 0) {
            heal(attacker, dark * 0.15);
            if (Math.random() < 0.15) {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0));
            }
        }

        // 光：命中回血
        heal(attacker, capped(el, Elements.LIGHT) * 0.12);

        // 虚空：命中处粒子，便于肉眼确认
        if (capped(el, Elements.VOID) > 0) {
            victim.getWorld().spawnParticle(org.bukkit.Particle.PORTAL, victim.getLocation().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.05);
        }
    }

    /** 土：受到伤害时按强度减伤 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIncoming(EntityDamageEvent event) {
        if (!attrs.enabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        double earth = capped(attrs.totals(player), Elements.EARTH);
        if (earth <= 0) {
            return;
        }
        double reduce = Math.min(0.25, earth * 0.006);
        event.setDamage(event.getDamage() * (1.0 - reduce));
    }
}
