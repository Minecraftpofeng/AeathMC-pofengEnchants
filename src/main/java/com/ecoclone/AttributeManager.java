package com.ecoclone;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 元素系统核心（v1.4.10.0）。
 * 物品侧：汇总物品上全部自定义附魔的元素强度，写进 PDC，并在 lore 里显示。
 * 玩家侧：汇总主手 / 副手 / 四件护甲的元素强度，供 AttributeListener 结算战斗效果。
 */
public final class AttributeManager {

    private final EcoClonePlugin plugin;
    private final NamespacedKey itemKey;
    private final Map<String, Map<Elements, Double>> perLevel = new HashMap<>();

    private boolean enabled = true;
    private boolean showLore = true;
    private int regenInterval = 5;
    private BukkitTask task;

    public AttributeManager(EcoClonePlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "attributes");
    }

    // ---------- 配置 ----------

    public void load(ConfigurationSection config) {
        perLevel.clear();
        ConfigurationSection root = config == null ? null : config.getConfigurationSection("attributes");
        if (root != null) {
            enabled = root.getBoolean("enabled", true);
            showLore = root.getBoolean("show-lore", true);
            regenInterval = Math.max(1, root.getInt("regen-interval-seconds", 5));
        }
        for (Map.Entry<String, YamlConfiguration> e : plugin.manager().allEnchantConfigs().entrySet()) {
            Map<Elements, Double> parsed = parse(e.getValue().getConfigurationSection("attributes"));
            if (!parsed.isEmpty()) {
                perLevel.put(e.getKey(), parsed);
            }
        }
    }

    private Map<Elements, Double> parse(ConfigurationSection section) {
        Map<Elements, Double> out = new EnumMap<>(Elements.class);
        if (section == null) {
            return out;
        }
        for (String rawKey : section.getKeys(false)) {
            Elements element = Elements.byId(rawKey);
            if (element == null) {
                plugin.getLogger().warning("[元素] 未知元素 " + rawKey + "，已忽略");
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
                out.put(element, per);
            }
        }
        return out;
    }

    public boolean enabled() {
        return enabled;
    }

    public int regenInterval() {
        return regenInterval;
    }

    /** 某个附魔在指定等级提供的元素强度（每级 × 等级） */
    public Map<Elements, Double> of(String key, int level) {
        Map<Elements, Double> out = new EnumMap<>(Elements.class);
        Map<Elements, Double> base = perLevel.get(key);
        if (base == null || level <= 0) {
            return out;
        }
        for (Map.Entry<Elements, Double> e : base.entrySet()) {
            out.put(e.getKey(), e.getValue() * level);
        }
        return out;
    }

    /** 某个附魔每级元素强度（附魔书 lore 展示用） */
    public Map<Elements, Double> perLevelOf(String key) {
        Map<Elements, Double> base = perLevel.get(key);
        return base == null ? Map.of() : new EnumMap<>(base);
    }

    public boolean hasAny(String key) {
        return perLevel.containsKey(key);
    }

    // ---------- 物品侧 ----------

    /** 重新计算整件物品的元素汇总（附魔变化后调用），并刷新 lore */
    public void refresh(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        Map<Elements, Double> totals = compute(item);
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

    /** 按物品当前自定义附魔等级现算元素强度 */
    private Map<Elements, Double> compute(ItemStack item) {
        Map<Elements, Double> totals = new EnumMap<>(Elements.class);
        if (item == null || item.getType().isAir()) {
            return totals;
        }
        for (EnchantDef def : Enchants.definitions()) {
            int lv = Enchants.level(item, def.key);
            if (lv <= 0) {
                continue;
            }
            for (Map.Entry<Elements, Double> e : of(def.key, lv).entrySet()) {
                totals.merge(e.getKey(), e.getValue(), Double::sum);
            }
        }
        return totals;
    }

    /** 读取物品上已存的元素汇总 */
    public Map<Elements, Double> read(ItemStack item) {
        Map<Elements, Double> out = new EnumMap<>(Elements.class);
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
            Elements element = Elements.byId(pair.substring(0, i));
            if (element == null) {
                continue;
            }
            try {
                out.put(element, Double.parseDouble(pair.substring(i + 1)));
            } catch (NumberFormatException ignored) {
                // 损坏数据直接跳过
            }
        }
        return out;
    }

    private String encode(Map<Elements, Double> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Elements, Double> e : map.entrySet()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(e.getKey().id()).append('=').append(Elements.format(e.getValue()));
        }
        return sb.toString();
    }

    /** 把元素行写进 lore：去掉旧的元素行再追加，保留原有描述 */
    private void rewriteLore(ItemMeta meta, Map<Elements, Double> totals) {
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
            for (Map.Entry<Elements, Double> e : sorted(totals)) {
                keep.add(Component.text("§8• " + e.getKey().color() + e.getKey().cn() + " "
                        + e.getKey().en() + " §f" + e.getKey().display(e.getValue())));
            }
        }
        meta.lore(keep.isEmpty() ? null : keep);
    }

    private List<Map.Entry<Elements, Double>> sorted(Map<Elements, Double> totals) {
        List<Map.Entry<Elements, Double>> list = new ArrayList<>(totals.entrySet());
        list.sort((a, b) -> a.getKey().ordinal() - b.getKey().ordinal());
        return list;
    }

    /** 给附魔书 / 卷轴补上「每级元素」行 */
    public void decorateBook(ItemStack book, String key) {
        if (!showLore || book == null) {
            return;
        }
        Map<Elements, Double> per = perLevelOf(key);
        if (per.isEmpty()) {
            return;
        }
        book.editMeta(meta -> {
            List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            lore.add(Component.text("§8§m          "));
            for (Map.Entry<Elements, Double> e : sorted(per)) {
                lore.add(Component.text("§8• 每级 " + e.getKey().color() + e.getKey().cn()
                        + " " + e.getKey().en() + " §f" + e.getKey().display(e.getValue())));
            }
            meta.lore(lore);
        });
    }

    // ---------- 玩家侧 ----------

    /** 汇总玩家身上（主手 / 副手 / 四件护甲）的全部元素强度 */
    public Map<Elements, Double> totals(Player player) {
        Map<Elements, Double> out = new EnumMap<>(Elements.class);
        if (player == null) {
            return out;
        }
        List<ItemStack> items = new ArrayList<>();
        items.add(player.getInventory().getItemInMainHand());
        items.add(player.getInventory().getItemInOffHand());
        for (ItemStack piece : player.getInventory().getArmorContents()) {
            items.add(piece);
        }
        for (ItemStack item : items) {
            Map<Elements, Double> vals = read(item);
            if (vals.isEmpty()) {
                // 老物品没写过 PDC，按附魔等级现算，避免升级后元素凭空消失
                vals = compute(item);
            }
            for (Map.Entry<Elements, Double> e : vals.entrySet()) {
                out.merge(e.getKey(), e.getValue(), Double::sum);
            }
        }
        return out;
    }

    /** 单个元素强度（已按上限截断） */
    public double value(Player player, Elements element) {
        return clamp(totals(player).getOrDefault(element, 0.0), element);
    }

    private double clamp(double v, Elements element) {
        return Math.max(0.0, Math.min(element.cap(), v));
    }

    /** 生命回复：每 regenInterval 秒按自然元素强度回血 */
    public void regen(Player player) {
        if (!enabled || player == null || !player.isOnline() || player.isDead()) {
            return;
        }
        double nature = value(player, Elements.NATURE);
        if (nature <= 0) {
            return;
        }
        player.setHealth(Math.min(maxHealth(player), player.getHealth() + nature * 0.05));
    }

    /** 当前版本原版最大生命值（走 Registry 解析，避免版本常量差异） */
    public double maxHealth(Player player) {
        Attribute attr = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("generic.max_health"));
        if (attr == null) {
            attr = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"));
        }
        AttributeInstance inst = attr == null ? null : player.getAttribute(attr);
        return inst == null ? 20.0 : inst.getValue();
    }

    public void start() {
        stop();
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!enabled) {
                return;
            }
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                regen(p);
            }
        }, regenInterval * 20L, regenInterval * 20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    // ---------- 指令输出 ----------

    /** /aeath attrs [玩家]：列出该玩家身上的元素强度 */
    public List<String> describe(Player player, EnchantManager manager) {
        List<String> lines = new ArrayList<>();
        Map<Elements, Double> totals = totals(player);
        if (totals.isEmpty()) {
            lines.add(manager.color(" &7身上没有元素加成 / no elemental bonus"));
            return lines;
        }
        for (Map.Entry<Elements, Double> e : sorted(totals)) {
            if (e.getValue() <= 0) {
                continue;
            }
            lines.add(manager.color(" &8• " + e.getKey().color() + e.getKey().cn() + " "
                    + e.getKey().en() + " &f" + e.getKey().display(e.getValue())
                    + " &8(" + e.getKey().tip() + ")"));
        }
        return lines;
    }

    /** /enchantinfo：某个附魔每级提供的元素 */
    public List<String> linesOf(String key, EnchantManager manager) {
        List<String> lines = new ArrayList<>();
        Map<Elements, Double> per = perLevelOf(key);
        if (per.isEmpty()) {
            lines.add(manager.color("&7元素 Elements: &8无 none"));
            return lines;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(manager.color("&7元素 Elements (每级/level): &f"));
        int i = 0;
        for (Map.Entry<Elements, Double> e : sorted(per)) {
            if (i++ > 0) {
                sb.append(manager.color("&7, "));
            }
            sb.append(manager.color(e.getKey().color() + e.getKey().cn() + " " + e.getKey().en()
                    + " +" + Elements.format(e.getValue())));
        }
        lines.add(sb.toString());
        return lines;
    }
}
