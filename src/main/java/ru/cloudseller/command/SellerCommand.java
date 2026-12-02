package ru.cloudseller.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import ru.cloudseller.CloudSeller;
import ru.cloudseller.gui.SellerMenu;
import ru.cloudseller.util.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SellerCommand implements CommandExecutor, TabCompleter {

    private final CloudSeller plugin;

    public SellerCommand(CloudSeller plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("reload")) {
                if (!sender.hasPermission("cloudseller.admin")) {
                    plugin.settings().send(sender, "no-permission");
                    return true;
                }
                plugin.reloadAll();
                plugin.settings().send(sender, "reload");
                return true;
            }
            if (sub.equals("rotate")) {
                if (!sender.hasPermission("cloudseller.admin")) {
                    plugin.settings().send(sender, "no-permission");
                    return true;
                }
                plugin.rotateNow();
                plugin.settings().send(sender, "rotate", Map.of("next", plugin.rotation().nextResetFormatted()));
                return true;
            }
            if (sub.equals("info")) {
                if (!sender.hasPermission("cloudseller.use")) {
                    plugin.settings().send(sender, "no-permission");
                    return true;
                }
                sendInfo(sender);
                return true;
            }
            sender.sendMessage(Text.component("&eИспользование: &f/seller&7, &f/buyer&7, &f/seller reload&7, &f/seller rotate"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            plugin.settings().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("cloudseller.use")) {
            plugin.settings().send(player, "no-permission");
            return true;
        }
        if (!plugin.economy().isReady()) {
            plugin.settings().send(player, "economy-error");
            return true;
        }

        new SellerMenu(plugin, player).open();
        return true;
    }

    private void sendInfo(CommandSender sender) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("next", plugin.rotation().nextResetFormatted());
        placeholders.put("countdown", plugin.rotation().countdown());
        placeholders.put("bank", plugin.towny().isAvailable()
                ? plugin.economy().format(plugin.towny().serverBalance())
                : "недоступен");
        placeholders.put("hot_left", String.valueOf(plugin.rotation().hotRemaining()));
        placeholders.put("hot_limit", String.valueOf(plugin.rotation().hotLimit()));
        plugin.settings().send(sender, "info", placeholders);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        List<String> completions = new ArrayList<>();
        if (sender.hasPermission("cloudseller.admin")) {
            completions.add("reload");
            completions.add("rotate");
        }
        if (sender.hasPermission("cloudseller.use")) {
            completions.add("info");
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        completions.removeIf(value -> !value.startsWith(prefix));
        return completions;
    }
}
