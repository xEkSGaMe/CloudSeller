package ru.cloudseller.util;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.cloudseller.lot.LotDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ItemUtil {

    public record Removed(List<ItemStack> items, int count) {
    }

    private ItemUtil() {
    }

    public static boolean matches(ItemStack item, LotDefinition definition) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (definition.matchTag() != null) {
            Tag<Material> tag = resolveTag(definition.matchTag());
            if (tag != null) {
                return tag.isTagged(item.getType());
            }
        }
        return item.getType() == definition.material();
    }

    private static Tag<Material> resolveTag(String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        if (value.equals("wool") || value.equals("minecraft:wool")) {
            return Tag.WOOL;
        }
        NamespacedKey key = NamespacedKey.fromString(value);
        if (key == null) {
            return null;
        }
        return Bukkit.getTag(Tag.REGISTRY_ITEMS, key, Material.class);
    }

    public static int count(Player player, LotDefinition definition) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (matches(item, definition)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    /**
     * Removes up to {@code maximum} matching items from the player's storage inventory.
     * The exact removed stacks are returned so a failed sale can be rolled back without
     * losing colour/metadata (important for tag-based lots such as wool).
     */
    public static Removed remove(Player player, LotDefinition definition, int maximum) {
        if (maximum <= 0) {
            return new Removed(List.of(), 0);
        }

        ItemStack[] contents = player.getInventory().getStorageContents();
        List<ItemStack> removed = new ArrayList<>();
        int left = maximum;

        for (int index = 0; index < contents.length && left > 0; index++) {
            ItemStack item = contents[index];
            if (!matches(item, definition)) {
                continue;
            }
            int take = Math.min(left, item.getAmount());
            ItemStack copy = item.clone();
            copy.setAmount(take);
            removed.add(copy);

            int remaining = item.getAmount() - take;
            if (remaining <= 0) {
                contents[index] = null;
            } else {
                item.setAmount(remaining);
            }
            left -= take;
        }

        player.getInventory().setStorageContents(contents);
        player.updateInventory();
        return new Removed(removed, maximum - left);
    }

    public static void restore(Player player, List<ItemStack> items) {
        if (items.isEmpty()) {
            return;
        }
        for (ItemStack item : items) {
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item.clone());
            for (ItemStack leftover : leftovers.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }
        player.updateInventory();
    }
}
