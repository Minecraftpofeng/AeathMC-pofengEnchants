package com.ecoclone;

import java.util.Locale;

/**
 * 元素属性枚举（v1.4.10.0 元素系统）。
 * 每个元素都由 AttributeListener 在战斗里真实结算，没有数值面板属性。
 * 附魔 yml 的 attributes 段写的是「每级元素强度」，物品实际强度 = 每级 × 等级。
 */
public enum Elements {

    WIND("wind", "风", "Wind", "§b", 30.0,
            "命中追加击退，自身获得短暂加速"),
    RAIN("rain", "雨", "Rain", "§9", 20.0,
            "命中使目标减速，对燃烧目标额外伤害"),
    THUNDER("thunder", "雷", "Thunder", "§e", 30.0,
            "命中追加真实伤害，并可能触发闪电"),
    FIRE("fire", "火", "Fire", "§c", 30.0,
            "命中点燃目标，强度越高燃烧越久"),
    WATER("water", "水", "Water", "§3", 24.0,
            "命中熄灭目标身上的火，并回复自身生命"),
    ICE("ice", "冰", "Ice", "§b", 24.0,
            "命中叠加缓慢，强度越高等级越高"),
    EARTH("earth", "土", "Earth", "§2", 30.0,
            "受到伤害时按强度减伤"),
    LIGHT("light", "光", "Light", "§f", 30.0,
            "命中回复自身生命，强度越高回得越多"),
    DARK("dark", "暗", "Dark", "§8", 30.0,
            "命中吸血，并可能使目标失明"),
    POISON("poison", "毒", "Poison", "§a", 24.0,
            "命中使目标中毒"),
    VOID("void", "虚空", "Void", "§5", 24.0,
            "命中追加无视护甲的真实伤害"),
    NATURE("nature", "自然", "Nature", "§d", 30.0,
            "持续生命回复");

    private final String id;
    private final String cn;
    private final String en;
    private final String color;
    private final double cap;
    private final String tip;

    Elements(String id, String cn, String en, String color, double cap, String tip) {
        this.id = id;
        this.cn = cn;
        this.en = en;
        this.color = color;
        this.cap = cap;
        this.tip = tip;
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

    public String color() {
        return color;
    }

    public double cap() {
        return cap;
    }

    public String tip() {
        return tip;
    }

    /** 展示用文本，如 +12；带元素颜色 */
    public String display(double value) {
        String v = format(value);
        return (value >= 0 ? "+" : "") + v;
    }

    /** 按 id 查元素，找不到返回 null */
    public static Elements byId(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        for (Elements e : values()) {
            if (e.id.equals(k)) {
                return e;
            }
        }
        return null;
    }

    /** 纯数值文本，整数不带小数点 */
    public static String format(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) {
            return String.valueOf((long) Math.round(v));
        }
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
