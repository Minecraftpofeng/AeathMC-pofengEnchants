package com.ecoclone;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 属性系统（v1.4.9.0）。
 *
 * 数据流：
 * 1. 每个附魔 yml 的 attributes 段给出「每级」属性加成；
 * 2. 附魔落到物品时，把该物品所有自定义附魔的属性汇总写进 PDC（可跨服重启保留）；
 * 3. 每秒把手持 / 副手 / 四件护甲上的属性汇总，套成玩家级 AttributeModifier；
 * 4. 暴击 / 闪避 / 吸血 / 穿透 / 经验 / 回复由 AttributeListener 结算。
 */
public final class AttributeManager {

    private final EcoClonePlugin plugin;
    private final NamespacedKey itemKey;
    private final Map<String, Map<Attributes, Double>> perLevel = new HashMap<>();
    private final Map<Attributes, NamespacedKey> modifierKeys = new EnumMap<>(Attributes.class);

    private boolean enabled = true;
    private boolean showLore = true;
    private double critBaseMultiplier = 1.5;
    private double penetrationFactor = 0.5;
    private int regenInterval = 5;
    private int taskId = -1;

    public AttributeManager(EcoClonePlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "attributes");
        for (Attributes a : Attributes.values()) {
            modifierKeys.put(a, new NamespacedKey(plugin, "attr_" + a.id()));
        }
    }

    // ---------- 加载 ----------

    public void load(YamlConfiguration config) {
        perLevel.clear();
        ConfigurationSection root = config == null ? null : config.getConfigurationSection("attributes");
        if (root != null) {
            enabled = root.getBoolean("enabled", true);
            showLore = root.getBoolean("show-lore", true);
            critBaseMultiplier = root.getDouble("crit-base-multiplier", 1.5);
            penetrationFactor = root.getDouble("penetration-factor", 0.5);
            regenInterval = Math.max(1, root.getInt("regen-interval-seconds", 5));
        }
        for (Map.Entry<String, YamlConfiguration> e : plugin.manager().allEnchantConfigs().entrySet()) {
            Map<Attributes, Double> parsed = parse(e.getValue().getConfigurationSection("attributes"));
            if (!parsed.isEmpty()) {
                perLevel.put(e.getKey(), parsed);
            }
        }
    }

    private Map<Attributes, Double> parse(ConfigurationSection section) {
        Map<Attributes, Double> out = new EnumMap<>(Attributes.class);
        if (section == null) {
            return out;
        }
        for (String rawKey : section.getKeys(false)) {
            Attributes attr = Attributes.byId(rawKey);
            if (attr == null) {
                plugin.getLogger().warning("[属性] 未知属性 " + rawKey + "，已忽略");
                continue;
            }
            Object v = section.get(rawKey);
            double per;
            if (v instanceof ConfigurationSection cs) {
                per = cs.getDouble("per-level", cs.getDouble("value", 0.0));
            } else if (v instanceof Number n) {
                per = n.doubleValue();
            } else {
                per = section.getDouble(rawKey, 0.0);
            }
            if (Math.abs(per) > 1e-9) {
                out.put(attr, per);
            }
        }
        return out;
    }

    /** 某个附魔在指定等级提供的属性（每级 × 等级） */
    public Map<Attributes, Double> of(String key, int level) {
        Map<Attributes, Double> out = new EnumMap<>(Attributes.class);
        Map<Attributes, Double> base = perLevel.get(key);
        if (base == null || level <= 0) {
            return out;
        }
        for (Map.Entry<Attributes, Double> e : base.entrySet()) {
            out.put(e.getKey(), e.getValue() * level);
        }
        return out;
    }

    /** 某个附魔每级属性（附魔书 lore 展示用） */
    public Map<Attributes, Double> perLevelOf(String key) {
        Map<Attributes, Double> base = perLevel.get(key);
        return base == null ? Map.of() : new EnumMap<>(base);
    }

    public boolean enabled() {
        return enabled;
    }

    public double critBaseMultiplier() {
        return critBaseMultiplier;
    }

    public double penetrationFactor() {
        return penetrationFactor;
    }

    public int regenInterval() {
        return regenInterval;
    }

    // ---------- 物品侧 ----------

    /** 重新计算整件物品的属性汇总（附魔变化后调用），并刷新 lore */
    public void refresh(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        Map<Attributes, Double> totals = new EnumMap<>(Attributes.class);
        for (EnchantDef def : Enchants.definitions()) {
            int lv = Enchants.level(item, def.key);
            if (lv <= 0) {
                continue;
            }
            for (Map.Entry<Attributes, Double> e : of(def.key, lv).entrySet()) {
                totals.merge(e.getKey(), e.getValue(), Double::sum);
            }
        }
        item.editMeta(meta -> {
            if (totals.isEmpty()) {
                meta.getPersistentDataContainer().remove(itemKey);
            } else {
                meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, encode(totals));
            }
            if (showLore) {
                rewriteLore(meta, totals);
            }
        });
    }

    /** 读取物品上已存的属性汇总 */
    public Map<Attributes, Double> read(ItemStack item) {
        Map<Attributes, Double> out = new EnumMap<>(Attributes.class);
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return out;
        }
        ItemMeta meta = item.getItemMeta();
        String raw = meta.getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String pair : raw.split(";")) {
            int i = pair.indexOf('=');
            if (i <= 0) {
                continue;
            }
            Attributes attr = Attributes.byId(pair.substring(0, i));
            if (attr == null) {
                continue;
            }
            try {
                out.put(attr, Double.parseDouble(pair.substring(i + 1)));
            } catch (NumberFormatException ignored) {
                // 损坏数据直接跳过
            }
        }
        return out;
    }

    private String encode(Map<Attributes, Double> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Attributes, Double> e : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(e.getKey().id()).append('=').append(Attributes.format(e.getValue()));
        }
        return sb.toString();
    }

    /** 把统计行写进 lore：去掉旧的属性行再追加，保留原有描述 */
    private void rewriteLore(ItemMeta meta, Map<Attributes, Double> totals) {
        List<Component> keep = new ArrayList<>();
        if (meta.lore() != null) {
            for (Component line : meta.lore()) {
                String plain = PlainTextComponentSerializer.plainText().serialize(line);
                if (!plain.startsWith("• ")) {
                    keep.add(line);
                }
            }
        }
        if (!totals.isEmpty()) {
            keep.add(Component.text("§8§m          "));
            for (Map.Entry<Attributes, Double> e : sorted(totals)) {
                keep.add(Component.text("§8• §7" + e.getKey().cn() + " §f" + e.getKey().display(e.getValue())));
            }
        }
        meta.lore(keep.isEmpty() ? null : keep);
    }

    private List<Map.Entry<Attributes, Double>> sorted(Map<Attributes, Double> totals) {
        List<Map.Entry<Attributes, Double>> list = new ArrayList<>(totals.entrySet());
        list.sort((a, b) -> a.getKey().ordinal() - b.getKey().ordinal());
        return list;
    }

    /** 给附魔书补上「每级属性」行 */
    public void decorateBook(ItemStack book, String key) {
        if (!showLore || book == null) {
            return;
        }
        Map<Attributes, Double> per = perLevelOf(key);
        if (per.isEmpty()) {
            return;
        }
        book.editMeta(meta -> {
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(Component.text("§8§m          "));
            for (Map.Entry<Attributes, Double> e : sorted(per)) {
                lore.add(Component.text("§8• §7每级 " + e.getKey().cn() + " §f"
                        + e.getKey().display(e.getValue())));
            }
            meta.lore(lore);
        });
    }

    // ---------- 玩家侧 ----------

    /** 汇总玩家身上（主手 / 副手 / 四件护甲）的全部属性 */
    public Map<Attributes, Double> totals(Player player) {
        Map<Attributes, Double> out = new EnumMap<>(Attributes.class);
        List<ItemStack> items = new ArrayList<>();
        items.add(player.getInventory().getItemInMainHand());
        items.add(player.getInventory().getItemInOffHand());
        for (ItemStack piece : player.getInventory().getArmorContents()) {
            items.add(piece);
        }
        for (ItemStack item : items) {
            Map<Attributes, Double> vals = read(item);
            if (vals.isEmpty()) {
                // 老物品没写过 PDC，按附魔等级现算，避免升级后属性凭空消失
                vals = compute(item);
            }
            for (Map.Entry<Attributes, Double> e : vals.entrySet()) {
                out.merge(e.getKey(), e.getValue(), Double::sum);
            }
        }
        return out;
    }

    /** 按物品当前自定义附魔等级现算属性（不依赖 PDC 缓存） */
    private Map<Attributes, Double> compute(ItemStack item) {
        Map<Attributes, Double> totals = new EnumMap<>(Attributes.class);
        if (item == null || item.getType().isAir()) {
            return totals;
        }
        for (EnchantDef def : Enchants.definitions()) {
            int lv = Enchants.level(item, def.key);
            if (lv <= 0) {
                continue;
            }
            for (Map.Entry<Attributes, Double> e : of(def.key, lv).entrySet()) {
                totals.merge(e.getKey(), e.getValue(), Double::sum);
            }
        }
        return totals;
    }

    /** 把属性套成玩家级原版 AttributeModifier（先撤旧的再加新的） */
    public void apply(Player player) {
        if (!enabled || player == null || !player.isOnline()) {
            return;
        }
        Map<Attributes, Double> totals = totals(player);
        for (Attributes attr : Attributes.values()) {
            Attribute vanilla = attr.vanilla();
            if (vanilla == null) {
                continue;
            }
            AttributeInstance inst = player.getAttribute(vanilla);
            if (inst == null) {
                continue;
            }
            NamespacedKey key = modifierKeys.get(attr);
            inst.getModifiers().stream()
                    .filter(m -> key.equals(m.getKey()))
                    .toList()
                    .forEach(inst::removeModifier);
            double v = clamp(totals.getOrDefault(attr, 0.0), attr);
            if (Math.abs(v) < 1e-9) {
                continue;
            }
            double amount = attr.scalar() ? v / 100.0 : v;
            AttributeModifier mod = new AttributeModifier(key, amount,
                    attr.scalar() ? AttributeModifier.Operation.MULTIPLY_SCALAR_1
                            : AttributeModifier.Operation.ADD_NUMBER);
            inst.addModifier(mod);
        }
    }

    private double clamp(double v, Attributes attr) {
        double cap = attr.cap();
        return Math.max(-cap, Math.min(cap, v));
    }

    /** 生命回复：每 regenInterval 秒按属性值回血 */
    public void regen(Player player) {
        if (!enabled || player == null || !player.isOnline() || player.isDead()) {
            return;
        }
        double regen = totals(player).getOrDefault(Attributes.REGEN, 0.0);
        if (regen <= 0) {
            return;
        }
        AttributeInstance maxAttr = player.getAttribute(Attributes.MAX_HEALTH.vanilla());
        double max = maxAttr == null ? 20.0 : maxAttr.getValue();
        player.setHealth(Math.min(max, player.getHealth() + regen));
    }

    public void start() {
        if (taskId != -1) {
            return;
        }
        int tick = Math.max(1, regenInterval) * 20;
        taskId = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                apply(player);
                regen(player);
            }
        }, 20L, tick).getTaskId();
    }

    public void stop() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
            taskId = -1;
        }
    }

    /** 指令用：列出某个玩家的属性总览 */
    public List<String> describe(Player player, EnchantManager manager) {
        List<String> lines = new ArrayList<>();
        Map<Attributes, Double> totals = totals(player);
        if (totals.isEmpty()) {
            lines.add(manager.color("&7该玩家当前没有任何附魔属性加成。"));
            return lines;
        }
        for (Map.Entry<Attributes, Double> e : sorted(totals)) {
            lines.add(manager.color("&8• &7" + e.getKey().cn() + " &8(" + e.getKey().id() + ") &f"
                    + e.getKey().display(e.getValue())));
        }
        return lines;
    }

    /** 附魔提供的属性列表（/enchantinfo 用） */
    public List<String> linesOf(String key, EnchantManager manager) {
        List<String> lines = new ArrayList<>();
        Map<Attributes, Double> per = perLevelOf(key);
        if (per.isEmpty()) {
            return lines;
        }
        List<String> parts = new ArrayList<>();
        for (Map.Entry<Attributes, Double> e : sorted(per)) {
            parts.add(e.getKey().cn() + " " + e.getKey().display(e.getValue()));
        }
        lines.add(manager.color("&7每级属性 Per-level: &f" + String.join(" &8/ &f", parts)));
        return lines;
    }

    /** 供其它监听器读取的便捷方法 */
    public double value(Player player, Attributes attr) {
        return totals(player).getOrDefault(attr, 0.0);
    }

    /** 给附魔书 + 卷轴统一补属性行 */
    public void decorateAny(ItemStack item, String key) {
        decorateBook(item, key);
    }

    public Collection<String> keysWithAttributes() {
        return new LinkedHashMap<>(perLevel).keySet();
    }
}
