package ru.cloudseller.config;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import ru.cloudseller.CloudSeller;
import ru.cloudseller.lot.LotCategory;
import ru.cloudseller.util.Text;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class Config {

    private final CloudSeller plugin;
    private FileConfiguration configuration;

    public Config(CloudSeller plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        plugin.reloadConfig();
        this.configuration = plugin.getConfig();
    }

    public FileConfiguration raw() {
        return configuration;
    }

    public String getString(String path, String fallback) {
        return configuration.getString(path, fallback);
    }

    public int getInt(String path, int fallback) {
        return configuration.getInt(path, fallback);
    }

    public double getDouble(String path, double fallback) {
        return configuration.getDouble(path, fallback);
    }

    public boolean getBoolean(String path, boolean fallback) {
        return configuration.getBoolean(path, fallback);
    }

    public List<String> getStringList(String path) {
        List<String> list = configuration.getStringList(path);
        return list == null ? Collections.emptyList() : list;
    }

    public ConfigurationSection getSection(String path) {
        return configuration.getConfigurationSection(path);
    }

    public String prefix() {
        return getString("prefix", "&8[&6Купец&8] &r");
    }

    public String rawMessage(String key) {
        String path = "messages." + key;
        if (configuration.isList(path)) {
            return String.join("\n", getStringList(path));
        }
        return configuration.getString(path, key);
    }

    public String message(String key, Map<String, String> placeholders) {
        return prefix() + Text.apply(rawMessage(key), placeholders);
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        String raw = message(key, placeholders);
        for (String line : raw.split("\\n", -1)) {
            sender.sendMessage(Text.component(line));
        }
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Collections.emptyMap());
    }

    public ZoneId zone() {
        String id = getString("rotation.timezone", "Europe/Moscow");
        try {
            return ZoneId.of(id);
        } catch (DateTimeException exception) {
            plugin.getLogger().warning("Неизвестный часовой пояс '" + id + "', используется Europe/Moscow.");
            return ZoneId.of("Europe/Moscow");
        }
    }

    public int resetHour() {
        return Math.max(0, Math.min(23, getInt("rotation.reset-hour", 18)));
    }

    public int intervalHours() {
        return Math.max(1, Math.min(24, getInt("rotation.interval-hours", 12)));
    }

    public int amountFor(LotCategory category) {
        int fallback = category == LotCategory.HOT ? 3 : 4;
        return Math.max(0, getInt("rotation.amounts." + category.key(), fallback));
    }

    public boolean broadcastRotation() {
        return getBoolean("rotation.broadcast", true);
    }

    public int stackSize() {
        return Math.max(1, getInt("pricing.stack-size", 64));
    }

    public int reductionPerItems() {
        return Math.max(1, getInt("pricing.reduction-per-items", 128));
    }

    public double reductionPerPercent() {
        return Math.max(0.0, getDouble("pricing.reduction-per-percent", 1.0));
    }

    public double minPricePercent() {
        return Math.max(0.0, Math.min(100.0, getDouble("pricing.min-price-percent", 10.0)));
    }

    public int hotLimit() {
        return Math.max(0, getInt("hot.limit", 64));
    }

    public boolean worldBankEnabled() {
        return getBoolean("world-bank.enabled", true);
    }

    public boolean requireTowny() {
        return getBoolean("world-bank.require-towny", true);
    }

    public String serverAccountName() {
        return getString("world-bank.account-name", "towny-server");
    }

    public boolean taxEnabled() {
        return getBoolean("towny.tax-enabled", true);
    }

    public double taxPercent() {
        return Math.max(0.0, Math.min(100.0, getDouble("towny.tax-percent", 5.0)));
    }

    public int saveIntervalSeconds() {
        return Math.max(5, getInt("performance.save-interval-seconds", 60));
    }

    public long clickCooldownMillis() {
        return Math.max(0L, getInt("performance.click-cooldown-ms", 150));
    }

    public String sound(String key) {
        return getString("sounds." + key, "");
    }

    public boolean debug() {
        return getBoolean("debug", false);
    }

    public double merchantBonus(Player player) {
        ConfigurationSection section = getSection("merchant.multipliers");
        if (section == null) {
            return 0.0;
        }
        double best = 0.0;
        for (String key : section.getKeys(false)) {
            String permission = key.contains(".") ? key : "cloudseller.multiplier." + key;
            if (player.hasPermission(permission)) {
                best = Math.max(best, section.getDouble(key, 0.0));
            }
        }
        return Math.max(0.0, best);
    }
}
