package com.ecoclone.command;

import com.ecoclone.EcoClonePlugin;
import com.ecoclone.EnchantManager;
import com.ecoclone.Enchants;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/**
 * /enchantinfo <enchant> — 查看某个附魔的信息（描述、最大等级、稀有度、适用物品、冲突）。
 */
public final class EnchantInfoCommand implements CommandExecutor {

    private final EcoClonePlugin plugin;
    private final EnchantManager manager;

    public EnchantInfoCommand(EcoClonePlugin plugin, EnchantManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("ecoenchants.command.enchantinfo")) {
            sender.sendMessage(manager.prefix() + manager.msg("commands.no-permission"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(manager.prefix() + manager.color("&c用法：/enchantinfo <附魔键名>"));
            return true;
        }

        String key = args[0].toLowerCase();
        if (Enchants.get(key) == null) {
            sender.sendMessage(manager.prefix() + manager.msg("commands.enchant-not-found")
                    .replace("%enchant%", key));
            return true;
        }

        sender.sendMessage(manager.color(manager.msg("enchantinfo.header").replace("%name%", manager.name(key))));
        sender.sendMessage(manager.color(manager.msg("enchantinfo.description")
                .replace("%description%", manager.description(key))));
        sender.sendMessage(manager.color(manager.msg("enchantinfo.max-level")
                .replace("%level%", String.valueOf(manager.maxLevel(key)))));
        sender.sendMessage(manager.color(manager.msg("enchantinfo.rarity")
                .replace("%rarity%", manager.rarity(key))));
        // 配置
        com.ecoclone.EnchantType type = manager.type(key);
        sender.sendMessage(manager.color("&7类型 Type: &f" + type.id() + " &8(" + type.cn() + ")"));
        if (type == com.ecoclone.EnchantType.SPELL) {
            sender.sendMessage(manager.color("&7激活方式 Activation: &f右键 Right-click"
                    + " &8(弓/弩/三叉戟/鱼竿为左键) &7冷却 Cooldown: &f"
                    + manager.spellCooldown(key) + "s"));
        }
        java.util.List<String> required = manager.requiredList(key);
        if (!required.isEmpty()) {
            sender.sendMessage(manager.color("&7前置 Required: &f" + String.join(", ", required)));
        }
        java.util.List<String> requirements = manager.requirements(key);
        if (!requirements.isEmpty()) {
            sender.sendMessage(manager.color("&7条件 Requirements: &f" + String.join(", ", requirements)));
        }
        java.util.List<String> notMet = manager.notMetLore(key);
        if (!notMet.isEmpty()) {
            sender.sendMessage(manager.color("&7未满足提示 Not-met: &f" + String.join(" / ", notMet)));
        }
        java.util.List<String> noWorlds = manager.disabledWorlds(key);
        if (!noWorlds.isEmpty()) {
            sender.sendMessage(manager.color("&7禁用世界 Disabled worlds: &f" + String.join(", ", noWorlds)));
        }
        if (manager.typeLimit(type) > 0) {
            sender.sendMessage(manager.color("&7单件上限 Per-item limit: &f" + manager.typeLimit(type)));
        }
        // 标签决定能从哪些渠道流进服务器，这里直接显示结果
        java.util.List<String> channels = new java.util.ArrayList<>();
        if (manager.villagerTypes().contains(type) && manager.tradeable(key)) {
            channels.add("村民柜台 Villager");
        }
        if (manager.lootTypes().contains(type)
                && manager.lootTypeWeights().getOrDefault(type, 0.0) > 0) {
            if (manager.discoverableChannel(key, "chests")) {
                channels.add("战利品箱 Chests");
            }
            if (manager.discoverableChannel(key, "fishing")) {
                channels.add("钓鱼 Fishing");
            }
            if (manager.discoverableChannel(key, "mob-drops")) {
                channels.add("生物掉落 Mobs");
            }
            if (manager.discoverableChannel(key, "raids")) {
                channels.add("袭击 Raids");
            }
        }
        sender.sendMessage(manager.color("&7获取渠道 Obtainable: &f"
                + (channels.isEmpty() ? "仅指令 Grant only" : String.join(" / ", channels))));
        sender.sendMessage(manager.color("&7交易 / 附魔台 / 拖拽 Trade / Table / Drag: &f"
                + (manager.tradeable(key) ? "可交易 Yes" : "不可 No") + " &8/ &f"
                + (manager.enchantable(key) ? "可上桌 Yes" : "不可 No") + " &8/ &f"
                + (manager.dragDropEnabled(key) ? "允许 Yes" : "禁止 No")));
        java.util.List<String> conflicts = manager.conflicts(key);
        if (!conflicts.isEmpty()) {
            sender.sendMessage(manager.color("&7互斥 Conflicts: &f" + String.join(", ", conflicts)));
        }
        double dragPrice = manager.dragDropPrice(key, 1);
        if (dragPrice > 0) {
            sender.sendMessage(manager.color("&7拖拽价格 Drag price: &f"
                    + EnchantManager.num(dragPrice) + " &8(Lv1)"));
        }
        if (plugin.attributes() != null) {
            for (String line : plugin.attributes().linesOf(key, manager)) {
                sender.sendMessage(line);
            }
        }
        return true;
    }
}
