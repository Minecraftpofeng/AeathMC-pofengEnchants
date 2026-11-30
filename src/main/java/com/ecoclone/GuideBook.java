package com.ecoclone;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * 新手手册（v1.4.11.0）。
 *
 * 1. /aeath book 给玩家一本成书，书内就是目录：I 插件版本（当前 / 最新 / 下载链接，与 OP 后台一致）
 *    II 插件内容与介绍 + 最新更新内容  III 鸣谢名单（以太之境工作室 Aether Studio / 感谢下载 / 总开发 Minecraft_pofeng）。
 * 2. /aeath book menu 打开 GUI 菜单，点条目直接拿对应章节的小册子。
 * 3. config.yml 的 book.on-join：1 表示玩家进服自动发放，0 表示不发放；book.once：1 只发一次。
 * 4. 每章节都有独立开关（page-version / page-content / page-updates / page-credits，1 开 0 关）。
 */
public final class GuideBook implements Listener {

    private static final String[] ALL_CHAPTERS = {"version", "content", "updates", "credits"};

    private final EcoClonePlugin plugin;
    private final NamespacedKey bookKey;
    private final NamespacedKey chaptersKey;
    private final NamespacedKey givenKey;
    private final NamespacedKey chapterKey;

    private boolean onJoin = true;
    private boolean once = true;
    private boolean pageVersion = true;
    private boolean pageContent = true;
    private boolean pageUpdates = true;
    private boolean pageCredits = true;
    private String title = "以太之境 · 指南";
    private String author = "Aether Studio";

    private String latestTag;
    private String latestUrl;

    public GuideBook(EcoClonePlugin plugin) {
        this.plugin = plugin;
        this.bookKey = new NamespacedKey(plugin, "guidebook");
        this.chaptersKey = new NamespacedKey(plugin, "guide-chapters");
        this.givenKey = new NamespacedKey(plugin, "guide-given");
        this.chapterKey = new NamespacedKey(plugin, "guide-chapter");
        reload();
    }

    public void reload() {
        ConfigurationSection root = plugin.manager().rawConfig().getConfigurationSection("book");
        if (root != null) {
            onJoin = flag(root, "on-join", true);
            once = flag(root, "once", true);
            pageVersion = flag(root, "page-version", true);
            pageContent = flag(root, "page-content", true);
            pageUpdates = flag(root, "page-updates", true);
            pageCredits = flag(root, "page-credits", true);
            title = root.getString("title", title);
            author = root.getString("author", author);
        }
        String[] rel = plugin.releaseCacheOrNull();
        if (rel != null) {
            latestTag = rel[0];
            latestUrl = rel[1];
        }
    }

    /** yml 写 1 / 0 或 true / false 都能识别 */
    private boolean flag(ConfigurationSection section, String key, boolean def) {
        if (!section.isSet(key)) {
            return def;
        }
        Object v = section.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.intValue() == 1;
        }
        String s = String.valueOf(v).trim();
        return s.equals("1") || s.equalsIgnoreCase("true");
    }

    private boolean enabled(String chapter) {
        return switch (chapter) {
            case "version" -> pageVersion;
            case "content" -> pageContent;
            case "updates" -> pageUpdates;
            case "credits" -> pageCredits;
            default -> false;
        };
    }

    private List<String> enabledChapters() {
        List<String> list = new ArrayList<>();
        for (String c : ALL_CHAPTERS) {
            if (enabled(c)) {
                list.add(c);
            }
        }
        return list;
    }

    // ---------- 书本内容 ----------

    public ItemStack buildBook(List<String> chapters) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta == null) {
            return book;
        }
        meta.setTitle(color(title));
        meta.setAuthor(color(author));
        List<List<String>> pages = new ArrayList<>();
        pages.add(coverPage());
        if (!chapters.isEmpty()) {
            pages.add(tocPage(chapters));
        }
        for (String c : chapters) {
            pages.addAll(chapterPages(c));
        }
        for (List<String> page : pages) {
            meta.addPage(String.join("\n", page));
        }
        meta.getPersistentDataContainer().set(bookKey, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(chaptersKey, PersistentDataType.STRING, String.join(",", chapters));
        book.setItemMeta(meta);
        return book;
    }

    public ItemStack buildBook() {
        return buildBook(enabledChapters());
    }

    private String color(String s) {
        return plugin.manager().color(s);
    }

    private List<String> coverPage() {
        List<String> p = new ArrayList<>();
        p.add("§8§m··············");
        p.add("§0§l以太之境");
        p.add("§0§lAeathMC 指南");
        p.add("§8§m··············");
        p.add("§8以太之境工作室");
        p.add("§8Aether Studio");
        p.add("");
        p.add("§0欢迎来到以太之境。");
        p.add("§0这本书里写着插件");
        p.add("§0的全部内容与更新。");
        return p;
    }

    private List<String> tocPage(List<String> chapters) {
        List<String> p = new ArrayList<>();
        p.add("§0§l目录");
        int i = 0;
        for (String c : chapters) {
            i++;
            p.add("§8" + roman(i) + "  §0" + chapterName(c));
        }
        p.add("§8§m··············");
        p.add("§8/aeath book menu");
        p.add("§8打开菜单选择章节");
        return p;
    }

    private String roman(int i) {
        return switch (i) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> "IV";
        };
    }

    private String chapterName(String chapter) {
        return switch (chapter) {
            case "version" -> "插件版本";
            case "content" -> "插件内容与介绍";
            case "updates" -> "最新更新内容";
            case "credits" -> "鸣谢名单";
            default -> chapter;
        };
    }

    private List<List<String>> chapterPages(String chapter) {
        List<List<String>> pages = new ArrayList<>();
        switch (chapter) {
            case "version" -> {
                List<String> p = new ArrayList<>();
                p.add("§0§lI 插件版本");
                p.add("§8当前版本 / current");
                p.add("§f" + plugin.getDescription().getVersion());
                p.add("");
                p.add("§8最新版本 / latest");
                p.add("§f" + (latestTag == null ? "§7检测中…" : latestTag));
                p.add("§8" + (latestTag == null ? "稍后重看本书" : stateLine()));
                p.add("");
                p.add("§8下载地址");
                p.add("§8GitHub 发布页");
                p.add("§8github.com/Minecraftpofeng");
                p.add("§8SpigotMC 资源 139838");
                pages.add(p);
            }
            case "content" -> {
                List<String> a = new ArrayList<>();
                a.add("§0§lII 插件内容");
                a.add("§8元素 / Element");
                a.add("§0风 雨 雷 火 水 冰");
                a.add("§0土 光 暗 毒 虚空 自然");
                a.add("§8十二元素真实生效");
                a.add("§8附魔 / Enchant");
                a.add("§0233 个自定义附魔");
                a.add("§8附魔台 战利品 钓鱼");
                a.add("§8村民 掉落 拖拽");
                pages.add(a);
                List<String> b = new ArrayList<>();
                b.add("§8宝石 / Gem");
                b.add("§8神器 / Artifact");
                b.add("§8无尽防具套装");
                b.add("§8条件与触发器");
                b.add("§8指令 /aeath help");
                b.add("§8附魔详情 /enchantinfo");
                b.add("§8元素面板 /aeath attrs");
                pages.add(b);
            }
            case "updates" -> {
                List<String> p = new ArrayList<>();
                p.add("§0§l最新更新");
                p.add("§fv1.4.10.0");
                p.add("§0元素系统上线");
                p.add("§8十二元素真实生效");
                p.add("§8233 附魔全部配元素");
                p.add("§8移除旧的数值属性层");
                p.add("§8新增 /aeath attrs");
                p.add("§8新增本书 /aeath book");
                p.add("");
                p.add("§8控制台 /aeath update");
                p.add("§8可查最新版本");
                pages.add(p);
            }
            case "credits" -> {
                List<String> p = new ArrayList<>();
                p.add("§0§lIII 鸣谢");
                p.add("§8以太之境工作室");
                p.add("§8Aether Studio");
                p.add("§8§m··············");
                p.add("§0感谢下载");
                p.add("§0总开发");
                p.add("§8Minecraft_pofeng");
                p.add("");
                p.add("§8感谢每一位玩家");
                p.add("§8在以太之境的陪伴");
                pages.add(p);
            }
            default -> {
            }
        }
        return pages;
    }

    private String stateLine() {
        String cur = plugin.getDescription().getVersion();
        if (latestTag == null) {
            return "§7稍后重看本书";
        }
        return latestTag.equalsIgnoreCase(cur) ? "§a已是最新 up to date" : "§e有新版 available";
    }

    // ---------- 发放与菜单 ----------

    public boolean onJoinEnabled() {
        return onJoin;
    }

    public void give(Player player) {
        ItemStack book = buildBook();
        if (player.getInventory().firstEmpty() == -1) {
            player.getWorld().dropItemNaturally(player.getLocation(), book);
        } else {
            player.getInventory().addItem(book);
        }
    }

    /** 异步补上最新版本号，拿到后刷新玩家背包里的手册 */
    public void ensureLatest(Player player) {
        plugin.fetchReleaseAsync(rel -> {
            if (rel == null) {
                return;
            }
            latestTag = rel[0];
            latestUrl = rel[1];
            refreshBooks(player);
        });
    }

    /** 重新生成背包与副手里的手册（保留原章节组合） */
    public void refreshBooks(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (!isGuide(item)) {
                continue;
            }
            String csv = item.getItemMeta().getPersistentDataContainer()
                    .get(chaptersKey, PersistentDataType.STRING);
            List<String> chapters = new ArrayList<>();
            if (csv != null && !csv.isBlank()) {
                for (String c : csv.split(",")) {
                    if (enabled(c)) {
                        chapters.add(c);
                    }
                }
            }
            if (chapters.isEmpty()) {
                chapters = enabledChapters();
            }
            player.getInventory().setItem(slot, buildBook(chapters));
        }
    }

    private boolean isGuide(ItemStack item) {
        if (item == null || item.getType() != Material.WRITTEN_BOOK || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(bookKey, PersistentDataType.BYTE);
    }

    public void openMenu(Player player) {
        MenuHolder holder = new MenuHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, color("§0以太之境 · 指南"));
        holder.bind(inv);
        List<String> chapters = enabledChapters();
        int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < chapters.size() && i < slots.length; i++) {
            String c = chapters.get(i);
            inv.setItem(slots[i], menuButton(c, roman(i + 1)));
        }
        player.openInventory(inv);
    }

    private ItemStack menuButton(String chapter, String num) {
        Material mat = switch (chapter) {
            case "version" -> Material.ENCHANTED_BOOK;
            case "content" -> Material.BOOK;
            case "updates" -> Material.WRITABLE_BOOK;
            default -> Material.PAPER;
        };
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(net.kyori.adventure.text.Component.text(
                color("§b" + num + " §f" + chapterName(chapter))));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(net.kyori.adventure.text.Component.text(color("§7点击领取该章节")));
        lore.add(net.kyori.adventure.text.Component.text(color("§8/aeath book " + chapter)));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(chapterKey, PersistentDataType.STRING, chapter);
        item.setItemMeta(meta);
        return item;
    }

    // ---------- 事件 ----------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!onJoin) {
            return;
        }
        Player p = event.getPlayer();
        boolean given = p.getPersistentDataContainer().has(givenKey, PersistentDataType.BYTE);
        if (once && given) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) {
                return;
            }
            give(p);
            p.getPersistentDataContainer().set(givenKey, PersistentDataType.BYTE, (byte) 1);
            p.sendMessage(plugin.manager().prefix() + plugin.manager().color(
                    "&a已收到《以太之境 · 指南》，输入 &e/aeath book menu &a可打开菜单。"));
            ensureLatest(p);
        }, 20L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p)) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) {
            return;
        }
        String chapter = clicked.getItemMeta().getPersistentDataContainer()
                .get(chapterKey, PersistentDataType.STRING);
        if (chapter == null) {
            return;
        }
        p.closeInventory();
        p.getInventory().addItem(buildBook(List.of(chapter)));
        p.sendMessage(plugin.manager().prefix() + plugin.manager().color(
                "&a已领取章节 &e" + chapterName(chapter) + "&a。"));
    }

    /** 菜单用的 InventoryHolder，便于识别点击来源 */
    public static final class MenuHolder implements InventoryHolder {
        private Inventory inventory;

        void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
