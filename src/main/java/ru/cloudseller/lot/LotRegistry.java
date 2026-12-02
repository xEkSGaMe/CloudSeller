package ru.cloudseller.lot;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.cloudseller.CloudSeller;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class LotRegistry {

    private final CloudSeller plugin;
    private final Map<String, LotDefinition> byId = new LinkedHashMap<>();
    private final Map<LotCategory, List<LotDefinition>> byCategory = new EnumMap<>(LotCategory.class);

    public LotRegistry(CloudSeller plugin) {
        this.plugin = plugin;
        for (LotCategory category : LotCategory.values()) {
            byCategory.put(category, new ArrayList<>());
        }
    }

    public void load() {
        byId.clear();
        for (List<LotDefinition> list : byCategory.values()) {
            list.clear();
        }

        File file = new File(plugin.getDataFolder(), "lots.yml");
        if (!file.exists()) {
            plugin.saveResource("lots.yml", false);
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        int loaded = 0;

        for (LotCategory category : LotCategory.values()) {
            ConfigurationSection section = yaml.getConfigurationSection(category.key());
            if (section == null) {
                plugin.getLogger().warning("В lots.yml отсутствует категория '" + category.key() + "'.");
                continue;
            }
            for (String key : section.getKeys(false)) {
                ConfigurationSection item = section.getConfigurationSection(key);
                if (item == null) {
                    continue;
                }
                String materialName = item.getString("material", "");
                Material material = Material.matchMaterial(materialName);
                if (material == null || material.isAir()) {
                    plugin.getLogger().warning("Неизвестный материал '" + materialName + "' у лота " + category.key() + "." + key);
                    continue;
                }
                double price = item.getDouble("price", 0.0);
                if (price <= 0.0) {
                    plugin.getLogger().warning("Некорректная цена у лота " + category.key() + "." + key);
                    continue;
                }
                String id = category.key() + "_" + key;
                String displayName = item.getString("name", key);
                String matchTag = item.getString("match-tag", null);
                if (matchTag != null && matchTag.isBlank()) {
                    matchTag = null;
                }
                LotDefinition definition = new LotDefinition(id, category, material, displayName, price, matchTag);
                byId.put(id, definition);
                byCategory.get(category).add(definition);
                loaded++;
            }
        }

        plugin.getLogger().info("Загружено лотов: " + loaded + " ("
                + LotCategory.FARMING.displayName() + ": " + byCategory.get(LotCategory.FARMING).size() + ", "
                + LotCategory.MINING.displayName() + ": " + byCategory.get(LotCategory.MINING).size() + ", "
                + LotCategory.HUNTING.displayName() + ": " + byCategory.get(LotCategory.HUNTING).size() + ", "
                + LotCategory.HOT.displayName() + ": " + byCategory.get(LotCategory.HOT).size() + ").");

        for (LotCategory category : LotCategory.values()) {
            int required = plugin.settings().amountFor(category);
            int available = byCategory.get(category).size();
            if (available < required) {
                plugin.getLogger().warning("В категории " + category.key() + " только " + available
                        + " лотов, а требуется " + required + ". Будут выбраны все доступные.");
            }
        }
    }

    public LotDefinition byId(String id) {
        return byId.get(id);
    }

    public List<LotDefinition> byCategory(LotCategory category) {
        return Collections.unmodifiableList(byCategory.get(category));
    }

    public Collection<LotDefinition> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public int count(LotCategory category) {
        return byCategory.get(category).size();
    }
}
