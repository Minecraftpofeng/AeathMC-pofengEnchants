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
    private final NamespacedKey navKey;
    private final NamespacedKey wholeKey;
    private final NamespacedKey closeKey;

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
        this.navKey = new NamespacedKey(plugin, "guide-nav");
        this.wholeKey = new NamespacedKey(plugin, "guide-whole");
        this.closeKey = new NamespacedKey(plugin, "guide-close");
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
        p.add("§8打开卷轴菜单");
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

    /** 卷轴式菜单：一章一页，左右翻页，点条目领该章小册子 */
    public void openMenu(Player player) {
        openMenu(player, 0);
    }

    public void openMenu(Player player, int page) {
        List<String> pages = enabledChapters();
        if (pages.isEmpty()) {
            player.sendMessage(plugin.manager().prefix() + plugin.manager().color(
                    "&c所有章节都被 config.yml 关掉了（page-version / page-content / page-updates / page-credits）。"));
            return;
        }
        int total = pages.size();
        if (page < 0) {
            page = total - 1;
        }
        if (page >= total) {
            page = 0;
        }
        String chapter = pages.get(page);
        MenuHolder holder = new MenuHolder(page, total, chapter);
        Inventory inv = Bukkit.createInventory(holder, 54, color("§0以太之境 · 指南"));
        holder.bind(inv);

        ItemStack parchment = icon(Material.PAPER, "§r", List.of());
        ItemStack border = icon(Material.BROWN_STAINED_GLASS_PANE, "§r", List.of());
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, parchment);
        }
        for (int i = 0; i <= 8; i++) {
            inv.setItem(i, border);
            inv.setItem(45 + i, border);
        }
        for (int r = 1; r <= 4; r++) {
            inv.setItem(r * 9, border);
            inv.setItem(r * 9 + 8, border);
        }
        // 卷轴顶轴上的书名
        inv.setItem(4, icon(Material.OAK_SIGN, "§0以太之境 · 指南", List.of("§8Aether Studio")));

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        List<Entry> entries = entriesOf(chapter);
        for (int i = 0; i < slots.length && i < entries.size(); i++) {
            Entry e = entries.get(i);
            ItemStack item = icon(e.material(), e.name(), e.lore());
            inv.setItem(slots[i], item);
        }
        // 页脚
        inv.setItem(28, icon(Material.PAPER, "§8§o" + chapterName(chapter), List.of("§8本页 · 点条目领取")));
        inv.setItem(32, icon(Material.PAPER, "§8§o点击条目", List.of("§8领取该章节成书")));

        inv.setItem(45, icon(Material.ARROW, "§e◀ 上一页", List.of("§8" + chapterName(pages.get((page + total - 1) % total)))));
        inv.setItem(47, icon(Material.BOOK, "§a领取整本", List.of("§8四个章节合成一本")));
        inv.setItem(49, icon(Material.BARRIER, "§c关闭", List.of()));
        inv.setItem(51, icon(Material.PAPER, "§8第 " + (page + 1) + " / " + total + " 页",
                List.of("§8" + roman(page + 1) + " " + chapterName(chapter))));
        inv.setItem(53, icon(Material.ARROW, "§e下一页 ▶", List.of("§8" + chapterName(pages.get((page + 1) % total)))));

        pdc(inv.getItem(45), navKey, (byte) -1);
        pdc(inv.getItem(53), navKey, (byte) 1);
        pdc(inv.getItem(47), wholeKey, (byte) 1);
        pdc(inv.getItem(49), closeKey, (byte) 1);
        player.openInventory(inv);
    }

    private record Entry(Material material, String name, List<String> lore) {
    }

    private List<Entry> entriesOf(String chapter) {
        List<Entry> list = new ArrayList<>();
        switch (chapter) {
            case "version" -> {
                list.add(new Entry(Material.ENCHANTED_BOOK, "§b当前版本", List.of(
                        "§f" + plugin.getDescription().getVersion(), "§8已加载的运行版本")));
                list.add(new Entry(Material.MAP, "§b最新版本", List.of(
                        "§f" + (latestTag == null ? "§7检测中…" : latestTag),
                        "§8GitHub Releases 最新 tag")));
                list.add(new Entry(Material.COMPASS, "§b更新检测", List.of(
                        "§8与 OP / 控制台一致", "§8/aeath update 同源" + (latestTag == null ? "" : " · " + stateLine()))));
                list.add(new Entry(Material.BOOK, "§bGitHub 下载", List.of(
                        "§8github.com/Minecraftpofeng", "§8/AeathMC-pofengEnchants")));
                list.add(new Entry(Material.BOOK, "§bSpigotMC 下载", List.of(
                        "§8spigotmc.org", "§8/resources/139838")));
                list.add(new Entry(Material.PAPER, "§b版本页说明", List.of(
                        "§8书页会异步刷新最新 tag", "§8重看一次即更新")));
            }
            case "content" -> {
                list.add(new Entry(Material.BLAZE_POWDER, "§6十二元素", List.of(
                        "§7风 雨 雷 火 水 冰", "§7土 光 暗 毒 虚空 自然")));
                list.add(new Entry(Material.ENCHANTED_BOOK, "§6233 个附魔", List.of(
                        "§7附魔台 战利品 钓鱼", "§7村民 掉落 拖拽")));
                list.add(new Entry(Material.EMERALD, "§6宝石系统", List.of(
                        "§7开槽 / 镶嵌 / 取出", "§8/aeath gems")));
                list.add(new Entry(Material.NETHER_STAR, "§6神器与防具", List.of(
                        "§7无尽套装 · 专属特效")));
                list.add(new Entry(Material.WRITABLE_BOOK, "§6指令速查", List.of(
                        "§8/aeath help", "§8/enchantinfo <键>")));
                list.add(new Entry(Material.PAPER, "§6获取渠道", List.of(
                        "§7附魔台 战利品箱", "§7村民柜台 生物掉落")));
            }
            case "updates" -> {
                list.add(new Entry(Material.WRITABLE_BOOK, "§dv1.4.11.0 指南手册", List.of(
                        "§7新增 /aeath book", "§7卷轴菜单 + 进服发放开关")));
                list.add(new Entry(Material.WRITABLE_BOOK, "§dv1.4.10.0 元素系统", List.of(
                        "§7十二元素真实生效", "§7233 附魔全部配元素")));
                list.add(new Entry(Material.CLOCK, "§d如何更新", List.of(
                        "§8替换 jar → /aeath reload", "§8或 /aeath update 看版本")));
            }
            case "credits" -> {
                list.add(new Entry(Material.NAME_TAG, "§e以太之境工作室", List.of(
                        "§8Aether Studio")));
                list.add(new Entry(Material.GOLD_INGOT, "§e总开发", List.of(
                        "§8Minecraft_pofeng")));
                list.add(new Entry(Material.PAPER, "§e感谢下载", List.of(
                        "§8感谢每一位玩家", "§8在以太之境的陪伴")));
            }
            default -> {
            }
        }
        return list;
    }

    private ItemStack icon(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(net.kyori.adventure.text.Component.text(color(name)));
        List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(net.kyori.adventure.text.Component.text(color(l)));
        }
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }

    private void pdc(ItemStack item, NamespacedKey key, byte value) {
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, value);
        item.setItemMeta(meta);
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
                    "&a已收到《以太之境 · 指南》，输入 &e/aeath book menu &a打开卷轴菜单。"));
            ensureLatest(p);
        }, 20L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) {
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
        var data = clicked.getItemMeta().getPersistentDataContainer();

        if (data.has(closeKey, PersistentDataType.BYTE)) {
            p.closeInventory();
            return;
        }
        if (data.has(wholeKey, PersistentDataType.BYTE)) {
            p.closeInventory();
            p.getInventory().addItem(buildBook());
            p.sendMessage(plugin.manager().prefix() + plugin.manager().color("&a已领取整本《以太之境 · 指南》。"));
            ensureLatest(p);
            return;
        }
        Byte nav = data.get(navKey, PersistentDataType.BYTE);
        if (nav != null) {
            openMenu(p, holder.page() + nav);
            return;
        }
        // 其余条目：领取当前页的章节
        String chapter = holder.chapter();
        if (chapter == null) {
            return;
        }
        p.closeInventory();
        p.getInventory().addItem(buildBook(List.of(chapter)));
        p.sendMessage(plugin.manager().prefix() + plugin.manager().color(
                "&a已领取章节 &e" + chapterName(chapter) + "&a。"));
    }

    /** 卷轴菜单用的 InventoryHolder */
    public static final class MenuHolder implements InventoryHolder {
        private final int page;
        private final int total;
        private final String chapter;
        private Inventory inventory;

        MenuHolder(int page, int total, String chapter) {
            this.page = page;
            this.total = total;
            this.chapter = chapter;
        }

        public int page() {
            return page;
        }

        public int total() {
            return total;
        }

        public String chapter() {
            return chapter;
        }

        void bind(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
