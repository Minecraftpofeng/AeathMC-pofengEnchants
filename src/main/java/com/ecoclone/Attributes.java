package com.ecoclone;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;

/**
 * 玩家属性枚举（v1.4.9.0 属性系统）。
 * 每个属性都能真实生效：带 vanillaKey 的交给原版 Attribute 系统，
 * 其余（暴击 / 闪避 / 吸血 / 穿透 / 经验 / 回复）由 AttributeListener 在战斗与经验事件里结算。
 */
public enum Attributes {

    ATTACK_DAMAGE("attack_damage", "攻击力", "Attack Damage", false, 60.0, "generic.attack_damage", false),
    ATTACK_SPEED("attack_speed", "攻击速度", "Attack Speed", true, 80.0, "generic.attack_speed", true),
    CRIT_CHANCE("crit_chance", "暴击率", "Crit Chance", true, 100.0, null, false),
    CRIT_DAMAGE("crit_damage", "暴击伤害", "Crit Damage", true, 300.0, null, false),
    LIFESTEAL("lifesteal", "吸血", "Lifesteal", true, 30.0, null, false),
    ARMOR("armor", "护甲", "Armor", false, 40.0, "generic.armor", false),
    ARMOR_TOUGHNESS("armor_toughness", "护甲韧性", "Armor Toughness", false, 25.0, "generic.armor_toughness", false),
    MAX_HEALTH("max_health", "生命上限", "Max Health", false, 40.0, "generic.max_health", false),
    MOVEMENT_SPEED("movement_speed", "移动速度", "Movement Speed", true, 60.0, "generic.movement_speed", true),
    DODGE("dodge", "闪避", "Dodge", true, 50.0, null, false),
    PENETRATION("penetration", "护甲穿透", "Armor Penetration", true, 60.0, null, false),
    XP_BONUS("xp_bonus", "经验加成", "XP Bonus", true, 150.0, null, false),
    REGEN("regen", "生命回复", "Health Regen", false, 12.0, null, false),
    LUCK("luck", "幸运", "Luck", false, 20.0, "generic.luck", false),
    KNOCKBACK_RESISTANCE("knockback_resistance", "击退抗性", "Knockback Resistance", true, 100.0,
            "generic.knockback_resistance", true);

    private final String id;
    private final String cn;
    private final String en;
    private final boolean percent;
    private final double cap;
    private final String vanillaKey;
    private final boolean scalar;

    Attributes(String id, String cn, String en, boolean percent, double cap, String vanillaKey, boolean scalar) {
        this.id = id;
        this.cn = cn;
        this.en = en;
        this.percent = percent;
        this.cap = cap;
        this.vanillaKey = vanillaKey;
        this.scalar = scalar;
    }

    public String id() {
        return id;
    }

    public String cn() {
        return cn;
    }

    public String en() {
        return en;
    }

    /** 是否以百分比展示（内部数值仍是百分点，如 2.5 表示 2.5%） */
    public boolean percent() {
        return percent;
    }

    public double cap() {
        return cap;
    }

    public String vanillaKey() {
        return vanillaKey;
    }

    public boolean scalar() {
        return scalar;
    }

    /** 原版属性句柄，没有对应原版属性的返回 null */
    public Attribute vanilla() {
        if (vanillaKey == null) {
            return null;
        }
        Attribute hit = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(vanillaKey));
        if (hit == null && vanillaKey.startsWith("generic.")) {
            // 1.21.2+ 起原版属性键去掉了 generic. 前缀，这里做一次兜底
            hit = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(vanillaKey.substring("generic.".length())));
        }
        return hit;
    }

    /** 按 id 查属性，找不到返回 null */
    public static Attributes byId(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase().replace('-', '_');
        for (Attributes a : values()) {
            if (a.id.equals(k)) {
                return a;
            }
        }
        return null;
    }

    /** 展示用文本，如 +12 或 +2.5% */
    public String display(double value) {
        String v = format(value);
        String sign = value >= 0 ? "+" : "";
        return sign + v + (percent ? "%" : "");
    }

    /** 纯数值文本，整数不带小数点 */
    public static String format(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) {
            return String.valueOf((long) Math.round(v));
        }
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }
}
