package com.ecoclone.listener;

import com.ecoclone.AttributeManager;
import com.ecoclone.Attributes;
import com.ecoclone.EcoClonePlugin;
import com.ecoclone.EnchantManager;
import org.bukkit.Sound;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;

/**
 * 属性结算（v1.4.9.0）：暴击、闪避、吸血、护甲穿透、经验加成。
 * 只处理属性带来的加成，不重复实现附魔本身的效果。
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

        // 护甲穿透：按比例折算成额外伤害（原版护甲最多减伤约八成）
        double pen = attrs.value(attacker, Attributes.PENETRATION);
        if (pen > 0) {
            base += base * (Math.min(100.0, pen) / 100.0) * attrs.penetrationFactor();
        }

        // 暴击
        double critChance = attrs.value(attacker, Attributes.CRIT_CHANCE);
        double critDamage = attrs.value(attacker, Attributes.CRIT_DAMAGE);
        boolean crit = critChance > 0 && Math.random() * 100.0 < critChance;
        if (crit) {
            base *= attrs.critBaseMultiplier() + Math.max(0.0, critDamage) / 100.0;
            victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.0f);
        }
        event.setDamage(base);

        // 吸血按最终伤害结算
        double lifesteal = attrs.value(attacker, Attributes.LIFESTEAL);
        if (lifesteal > 0) {
            double heal = event.getFinalDamage() * (Math.min(30.0, lifesteal) / 100.0);
            if (heal > 0) {
                AttributeInstance maxAttr = attacker.getAttribute(Attributes.MAX_HEALTH.vanilla());
                double max = maxAttr == null ? 20.0 : maxAttr.getValue();
                attacker.setHealth(Math.min(max, attacker.getHealth() + heal));
            }
        }
    }

    /** 闪避：玩家的受击判定，命中则整段伤害取消 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIncoming(EntityDamageEvent event) {
        if (!attrs.enabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        double dodge = attrs.value(player, Attributes.DODGE);
        if (dodge <= 0) {
            return;
        }
        if (Math.random() * 100.0 < Math.min(50.0, dodge)) {
            event.setCancelled(true);
            player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.6f);
            player.sendActionBar(net.kyori.adventure.text.Component.text("§7闪避 Dodge"));
        }
    }

    /** 经验加成 */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onExp(PlayerExpChangeEvent event) {
        if (!attrs.enabled()) {
            return;
        }
        double bonus = attrs.value(event.getPlayer(), Attributes.XP_BONUS);
        if (bonus <= 0) {
            return;
        }
        int extra = (int) Math.round(event.getAmount() * (Math.min(150.0, bonus) / 100.0));
        if (extra > 0) {
            event.setAmount(event.getAmount() + extra);
        }
    }
}
