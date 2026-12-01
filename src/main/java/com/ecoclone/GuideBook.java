package com.ecoclone;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 指南书（v1.4.11.2）。
 *
 * /aeath book 发一本书；右手拿着书右键 → 打开卷轴菜单（目录 GUI）；
 * 点目录里的选项 → 切到对应章节 GUI，章节里全是命名牌：牌子名是标题，lore 是介绍。
 * 书本身只有封面、使用说明与目录文字。
 *
 * config.yml 的 book 段控制进服发放与章节开关（1 开 / 0 关）。
 */
public final class GuideBook implements Listener {

    private static final String[] ALL_CHAPTERS = {"version", "content", "updates", "credits"};

    private final EcoClonePlugin plugin;
    private final NamespacedKey bookKey;
    private final NamespacedKey givenKey;
    private final NamespacedKey openKey;
    private final NamespacedKey backKey;
    private final NamespacedKey closeKey;
    private final NamespacedKey chapterNavKey;

    private boolean onJoin = true;
    private boolean once = true;
    private boolean pageVersion = true;
    private boolean pageContent = true;
    private boolean pageUpdates = true;
    private boolean pageCredits = true;
    private String title = "以太之境 · 指南";
    private String author = "Aether Studio";
    /** 物品栏里显示的 16 进制渐变书名；书内顶部标题受原版限制只能用传统色 */
    private String displayName = "以太之境 · 指南";
    private String colorFrom = "#7A5CFF";
    private String colorTo = "#FFD166";

    private String latestTag;
    private String latestUrl;

    /** 双手都拿书时 Bukkit 会触发两次事件，做个 400ms 去抖 */
    private final Map<UUID, Long> lastOpen = new HashMap<>();

    public GuideBook(EcoClonePlugin plugin) {
        this.plugin = plugin;
        this.bookKey = new NamespacedKey(plugin, "guidebook");
        this.givenKey = new NamespacedKey(plugin, "guide-given");
        this.openKey = new NamespacedKey(plugin, "guide-open");
        this.backKey = new NamespacedKey(plugin, "guide-back");
        this.closeKey = new NamespacedKey(plugin, "guide-close");
        this.chapterNavKey = new NamespacedKey(plugin, "guide-chapter-nav");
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
            displayName = root.getString("display-name", displayName);
            colorFrom = root.getString("color-from", colorFrom);
            colorTo = root.getString("color-to", colorTo);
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

    // ---------- 书本 ----------

    public ItemStack buildBook() {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta == null) {
            return book;
        }
        meta.setTitle(color(title));
        meta.setAuthor(color(author));
        meta.displayName(gradient(displayName, colorFrom, colorTo));
        meta.addPage(String.join("\n", List.of(
                "§8§m··············",
                "§0§l以太之境",
                "§0§lAeathMC 指南",
                "§8§m··············",
                "§8以太之境工作室",
                "§8Aether Studio",
                "",
                "§0欢迎来到以太之境。"
        )));
        meta.addPage(String.join("\n", List.of(
                "§0§l怎么用这本书",
                "§8§m··············",
                "§0右手拿着它",
                "§0右键（不用潜行）",
                "§0就会打开卷轴菜单",
                "",
                "§8也可以直接输入",
                "§8/aeath book menu",
                "§8打开同样的菜单"
        )));
        List<String> toc = new ArrayList<>();
        toc.add("§0§l目录");
        toc.add("§8§m··············");
        for (String c : enabledChapters()) {
            toc.add("§8· §0" + chapterName(c));
        }
        toc.add("§8§m··············");
        toc.add("§8点菜单里的选项");
        toc.add("§8即可进入该章节");
        meta.addPage(String.join("\n", toc));
        meta.getPersistentDataContainer().set(bookKey, PersistentDataType.BYTE, (byte) 1);
        book.setItemMeta(meta);
        return book;
    }

    public void give(Player player) {
        ItemStack book = buildBook();
        if (player.getInventory().firstEmpty() == -1) {
            player.getWorld().dropItemNaturally(player.getLocation(), book);
        } else {
            player.getInventory().addItem(book);
        }
    }

    private String color(String s) {
        return plugin.manager().color(s);
    }

    /** 逐字插值出 16 进制渐变（#RRGGBB → #RRGGBB） */
    private net.kyori.adventure.text.Component gradient(String text, String fromHex, String toHex) {
        int[] a = rgb(fromHex, 0x7A5CFF);
        int[] b = rgb(toHex, 0xFFD166);
        int n = text.length();
        net.kyori.adventure.text.Component out = net.kyori.adventure.text.Component.text("");
        for (int i = 0; i < n; i++) {
            double t = n <= 1 ? 0.0 : (double) i / (n - 1);
            int r = (int) Math.round(a[0] + (b[0] - a[0]) * t);
            int g = (int) Math.round(a[1] + (b[1] - a[1]) * t);
            int blue = (int) Math.round(a[2] + (b[2] - a[2]) * t);
            out = out.append(net.kyori.adventure.text.Component
                    .text(String.valueOf(text.charAt(i)))
                    .color(net.kyori.adventure.text.format.TextColor.color(r, g, blue)));
        }
        return out;
    }

    private int[] rgb(String hex, int def) {
        if (hex != null) {
            String h = hex.trim();
            if (h.startsWith("#")) {
                h = h.substring(1);
            }
            if (h.length() == 3) {
                h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
            }
            if (h.length() == 6) {
                try {
                    int v = Integer.parseInt(h, 16);
                    return new int[]{(v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF};
                } catch (NumberFormatException ignored) {
                    // fall through
                }
            }
        }
        return new int[]{(def >> 16) & 0xFF, (def >> 8) & 0xFF, def & 0xFF};
    }

    /** 异步拉一次最新版本，供版本章节显示；GUI 每次打开都会重读 */
    public void ensureLatest(Player player) {
        plugin.fetchReleaseAsync(rel -> {
            if (rel == null) {
                return;
            }
            latestTag = rel[0];
            latestUrl = rel[1];
        });
    }

    private boolean isGuide(ItemStack item) {
        if (item == null || item.getType() != Material.WRITTEN_BOOK || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer()
                .has(bookKey, PersistentDataType.BYTE);
    }

    // ---------- 卷轴 GUI ----------

    /** 目录 GUI */
    public void openMenu(Player player) {
        List<String> chapters = enabledChapters();
        if (chapters.isEmpty()) {
            player.sendMessage(plugin.manager().prefix() + plugin.manager().color(
                    "&c所有章节都被 config.yml 关掉了（page-version / page-content / page-updates / page-credits）。"));
            return;
        }
        MenuHolder holder = new MenuHolder(false, null);
        Inventory inv = Bukkit.createInventory(holder, 54, gradient(displayName, colorFrom, colorTo));
        holder.bind(inv);
        frame(inv, "§0以太之境 · 指南");
        int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < chapters.size() && i < slots.length; i++) {
            String c = chapters.get(i);
            ItemStack item = icon(chapterIcon(c), "§b" + roman(i + 1) + "  §f" + chapterName(c),
                    List.of("§7" + chapterSummary(c), "§8点击进入该章节"));
            pdcBytes(item, openKey, c.getBytes(StandardCharsets.UTF_8));
            inv.setItem(slots[i], item);
        }
        inv.setItem(45, icon(Material.BOOK, "§a领取整本", List.of("§8再拿一本书备用")));
        inv.setItem(49, icon(Material.BARRIER, "§c关闭", List.of()));
        inv.setItem(51, icon(Material.PAPER, "§8目录 / Index",
                List.of("§8共 " + chapters.size() + " 个章节")));
        pdcByte(inv.getItem(45), chapterNavKey, (byte) -2);
        pdcByte(inv.getItem(49), closeKey, (byte) 1);
        player.openInventory(inv);
    }

    /** 章节 GUI：一页命名牌，名字是标题，lore 是介绍 */
    public void openChapter(Player player, String chapter) {
        if (!enabled(chapter)) {
            player.sendMessage(plugin.manager().prefix() + plugin.manager().color("&c该章节已在 config.yml 关闭。"));
            return;
        }
        MenuHolder holder = new MenuHolder(true, chapter);
        Inventory inv = Bukkit.createInventory(holder, 54, gradient(chapterName(chapter), colorFrom, colorTo));
        holder.bind(inv);
        frame(inv, "§0" + chapterName(chapter));

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        List<Entry> entries = entriesOf(chapter);
        for (int i = 0; i < slots.length && i < entries.size(); i++) {
            Entry e = entries.get(i);
            inv.setItem(slots[i], icon(Material.NAME_TAG, e.name(), e.lore()));
        }
        inv.setItem(28, icon(Material.PAPER, "§8§o" + chapterName(chapter),
                List.of("§8上面是本章介绍", "§8命名牌名字 = 标题", "§8灰色字 = lore 说明")));

        List<String> chapters = enabledChapters();
        int idx = chapters.indexOf(chapter);
        String prev = chapters.get((idx + chapters.size() - 1) % chapters.size());
        String next = chapters.get((idx + 1) % chapters.size());
        inv.setItem(45, icon(Material.ARROW, "§e返回目录", List.of("§8回到卷轴目录")));
        inv.setItem(47, icon(Material.ARROW, "§e◀ " + chapterName(prev), List.of("§8上一章")));
        inv.setItem(49, icon(Material.BARRIER, "§c关闭", List.of()));
        inv.setItem(51, icon(Material.PAPER, "§8" + roman(idx + 1) + "  " + chapterName(chapter),
                List.of("§8第 " + (idx + 1) + " / " + chapters.size() + " 章")));
        inv.setItem(53, icon(Material.ARROW, "§e" + chapterName(next) + " ▶", List.of("§8下一章")));
        pdcByte(inv.getItem(45), backKey, (byte) 1);
        pdcByte(inv.getItem(47), chapterNavKey, (byte) -1);
        pdcByte(inv.getItem(49), closeKey, (byte) 1);
        pdcByte(inv.getItem(53), chapterNavKey, (byte) 1);
        player.openInventory(inv);
    }

    private String chapterSummary(String chapter) {
        return switch (chapter) {
            case "version" -> "当前版本 / 最新版本 / 下载地址";
            case "content" -> "十二元素 / 233 附魔 / 宝石 / 神器";
            case "updates" -> "最近更新与升级方式";
            case "credits" -> "以太之境工作室与开发者";
            default -> "";
        };
    }

    private Material chapterIcon(String chapter) {
        return switch (chapter) {
            case "version" -> Material.ENCHANTED_BOOK;
            case "content" -> Material.BOOK;
            case "updates" -> Material.WRITABLE_BOOK;
            default -> Material.NAME_TAG;
        };
    }

    /** 卷轴外观：羊皮纸铺底 + 上下木轴 + 两侧卷边 + 顶轴木牌 */
    private void frame(Inventory inv, String header) {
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
        inv.setItem(4, icon(Material.OAK_SIGN, header, List.of("§8Aether Studio")));
    }

    private record Entry(String name, List<String> lore) {
    }

    /** 每章的命名牌条目：名字 = 标题，lore = 介绍 */
    private List<Entry> entriesOf(String chapter) {
        List<Entry> list = new ArrayList<>();
        switch (chapter) {
            case "version" -> {
                list.add(new Entry("§b当前版本 / Current", List.of(
                        "§7正在运行：§f" + plugin.getDescription().getVersion(),
                        "§7jar：§fAeathMC-pofengEnchants.jar")));
                list.add(new Entry("§b最新版本 / Latest", List.of(
                        "§7最新 tag：§f" + (latestTag == null ? "§7检测中…" : latestTag),
                        "§7来源：GitHub Releases",
                        "§8与 /aeath update、OP 进服提示同源")));
                list.add(new Entry("§b更新状态 / Status", List.of(
                        "§7" + stateLine(),
                        "§7重开本界面即重新读取")));
                list.add(new Entry("§bGitHub 发布页", List.of(
                        "§7https://github.com/Minecraftpofeng",
                        "§7/AeathMC-pofengEnchants/releases")));
                list.add(new Entry("§bSpigotMC 资源页", List.of(
                        "§7https://www.spigotmc.org",
                        "§7/resources/aeathmc-pofengenchants-rpg.139838")));
                list.add(new Entry("§b检测更新指令", List.of(
                        "§7/aeath update",
                        "§8控制台也能执行，输出与这里一致")));
            }
            case "content" -> {
                list.add(new Entry("§6十二元素 / Elements", List.of(
                        "§7风 雨 雷 火 水 冰",
                        "§7土 光 暗 毒 虚空 自然",
                        "§8每点元素都有独立战斗效果")));
                list.add(new Entry("§6233 个附魔 / Enchants", List.of(
                        "§7全部自定义附魔书",
                        "§7附魔台 / 战利品箱 / 钓鱼",
                        "§7村民柜台 / 生物掉落 / 拖拽")));
                list.add(new Entry("§6宝石 / Gems", List.of(
                        "§7装备开槽后镶嵌",
                        "§7/aeath gems 看全部宝石",
                        "§7/aeath geminfo 看手持槽位")));
                list.add(new Entry("§6神器 / Artifacts", List.of(
                        "§7专属粒子与强力特效",
                        "§7/aeath artifact 获取")));
                list.add(new Entry("§6防具 / Armor", List.of(
                        "§7无尽防具套装",
                        "§7每件带独立触发效果")));
                list.add(new Entry("§6指令速查 / Commands", List.of(
                        "§7/aeath help 全部子命令",
                        "§7/enchantinfo <键> 看单个附魔",
                        "§7/aeath attrs 看元素面板")));
            }
            case "updates" -> {
                list.add(new Entry("§dv1.4.11.2 右键开菜单", List.of(
                        "§7书右键直接打开卷轴 GUI",
                        "§7目录选中 → 切章节 GUI")));
                list.add(new Entry("§dv1.4.11.1 卷轴菜单", List.of(
                        "§7羊皮纸 + 上下木轴界面",
                        "§7左右翻页 / 页码 / 整本领取")));
                list.add(new Entry("§dv1.4.10.0 元素系统", List.of(
                        "§7十二元素真实生效",
                        "§7233 附魔全部配元素",
                        "§7移除旧数值属性层")));
                list.add(new Entry("§d升级方式 / Update", List.of(
                        "§7替换 jar → 重启服务器",
                        "§7或 /aeath reload 重载配置",
                        "§8老 config.yml 需补 book 段")));
            }
            case "credits" -> {
                list.add(new Entry("§e以太之境工作室", List.of(
                        "§7Aether Studio",
                        "§8全部内容与美术的署名方")));
                list.add(new Entry("§e总开发", List.of(
                        "§7Minecraft_pofeng",
                        "§8插件本体 / 附魔 / 配置")));
                list.add(new Entry("§e感谢下载", List.of(
                        "§7感谢每一位玩家",
                        "§7在以太之境的陪伴")));
            }
            default -> {
            }
        }
        return list;
    }

    private String stateLine() {
        if (latestTag == null) {
            return "§7检测中，稍后重开界面";
        }
        return latestTag.equalsIgnoreCase(plugin.getDescription().getVersion())
                ? "§a已是最新 up to date"
                : "§e发现新版 available：" + latestTag;
    }

    private ItemStack icon(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        if (!name.equals("§r")) {
            meta.displayName(net.kyori.adventure.text.Component.text(color(name)));
        }
        List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
        for (String l : lore) {
            lines.add(net.kyori.adventure.text.Component.text(color(l)));
        }
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }

    private void pdcBytes(ItemStack item, NamespacedKey key, byte[] value) {
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE_ARRAY, value);
        item.setItemMeta(meta);
    }

    private void pdcByte(ItemStack item, NamespacedKey key, byte value) {
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, value);
        item.setItemMeta(meta);
    }

    private String readChapter(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        byte[] raw = item.getItemMeta().getPersistentDataContainer()
                .get(openKey, PersistentDataType.BYTE_ARRAY);
        return raw == null ? null : new String(raw, StandardCharsets.UTF_8);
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

    // ---------- 事件 ----------

    /** 右手拿着指南书右键 → 打开卷轴目录 */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        Action a = event.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack used = event.getItem();
        if (!isGuide(used)) {
            return;
        }
        long now = System.currentTimeMillis();
        UUID id = event.getPlayer().getUniqueId();
        Long last = lastOpen.get(id);
        if (last != null && now - last < 400L) {
            event.setCancelled(true);
            return;
        }
        lastOpen.put(id, now);
        event.setCancelled(true);
        openMenu(event.getPlayer());
    }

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
                    "&a已收到《以太之境 · 指南》，&e右键 &a这本书打开卷轴菜单。"));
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
        if (data.has(backKey, PersistentDataType.BYTE)) {
            openMenu(p);
            return;
        }
        Byte nav = data.get(chapterNavKey, PersistentDataType.BYTE);
        if (nav != null) {
            if (nav == -2) {
                p.closeInventory();
                p.getInventory().addItem(buildBook());
                p.sendMessage(plugin.manager().prefix() + plugin.manager().color("&a已领取一本《以太之境 · 指南》。"));
                return;
            }
            List<String> chapters = enabledChapters();
            int idx = chapters.indexOf(holder.chapter());
            if (idx < 0) {
                openMenu(p);
                return;
            }
            int target = (idx + nav + chapters.size()) % chapters.size();
            openChapter(p, chapters.get(target));
            return;
        }
        String chapter = readChapter(clicked);
        if (chapter != null) {
            openChapter(p, chapter);
        }
    }

    /** 卷轴 GUI 的 InventoryHolder */
    public static final class MenuHolder implements InventoryHolder {
        private final boolean chapterMode;
        private final String chapter;
        private Inventory inventory;

        MenuHolder(boolean chapterMode, String chapter) {
            this.chapterMode = chapterMode;
            this.chapter = chapter;
        }

        public boolean chapterMode() {
            return chapterMode;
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
