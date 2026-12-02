package ru.cloudseller.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ru.cloudseller.CloudSeller;
import ru.cloudseller.lot.LotCategory;
import ru.cloudseller.lot.LotDefinition;
import ru.cloudseller.pricing.SaleQuote;
import ru.cloudseller.towny.TownyBridge;
import ru.cloudseller.util.ItemUtil;
import ru.cloudseller.util.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SellerMenu implements InventoryHolder {

    private final CloudSeller plugin;
    private final Player player;
    private final Inventory inventory;
    private long windowStart;

    public SellerMenu(CloudSeller plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
        this.windowStart = plugin.rotation().windowStart();
        this.inventory = Bukkit.createInventory(this, MenuLayout.SIZE,
                Text.component(plugin.settings().getString("gui.title", "&8Купец &7— &eАссортимент")));
        buildInto();
    }

    public void open() {
        player.openInventory(inventory);
        playSound("open");
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void refresh() {
        this.windowStart = plugin.rotation().windowStart();
        buildInto();
    }

    public void handleClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() != this) {
            return;
        }

        int rawSlot = event.getRawSlot();
        if (rawSlot >= inventory.getSize()) {
            // The top inventory is always completely filled, so normal clicks in the
            // player's own inventory can be left alone.
            return;
        }
        event.setCancelled(true);

        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.SHIFT_LEFT) {
            return;
        }

        if (windowStart != plugin.rotation().windowStart()) {
            refresh();
            return;
        }

        LotDefinition lot = plugin.rotation().lotAtSlot(rawSlot);
        if (lot == null) {
            return;
        }

        if (plugin.isClickOnCooldown(player)) {
            return;
        }

        int available = ItemUtil.count(player, lot);
        if (available <= 0) {
            plugin.settings().send(player, "nothing", Map.of("item", lot.displayName()));
            playSound("error");
            return;
        }

        int requested = click == ClickType.SHIFT_LEFT
                ? available
                : Math.min(plugin.settings().stackSize(), available);

        if (lot.hot()) {
            int remaining = plugin.rotation().hotRemaining();
            if (remaining <= 0) {
                plugin.settings().send(player, "hot-empty");
                playSound("error");
                return;
            }
            requested = Math.min(requested, remaining);
        }

        if (requested <= 0) {
            plugin.settings().send(player, "nothing", Map.of("item", lot.displayName()));
            playSound("error");
            return;
        }

        SaleQuote quote = plugin.prices().quote(player, lot, requested);
        if (quote.gross() <= 0.0) {
            plugin.settings().send(player, "economy-error");
            playSound("error");
            return;
        }

        if (isBankRequired() && !plugin.towny().canPayFromServer(quote.gross())) {
            sendBankEmpty(quote.gross());
            playSound("error");
            return;
        }

        ItemUtil.Removed removed = ItemUtil.remove(player, lot, requested);
        if (removed.count() <= 0) {
            plugin.settings().send(player, "nothing", Map.of("item", lot.displayName()));
            playSound("error");
            return;
        }

        if (removed.count() != requested) {
            quote = plugin.prices().quote(player, lot, removed.count());
            if (isBankRequired() && !plugin.towny().canPayFromServer(quote.gross())) {
                ItemUtil.restore(player, removed.items());
                sendBankEmpty(quote.gross());
                playSound("error");
                return;
            }
        }

        boolean paid = pay(quote);
        if (!paid) {
            ItemUtil.restore(player, removed.items());
            playSound("error");
            return;
        }

        plugin.rotation().recordSale(lot, removed.count());
        plugin.rotation().markDirty();

        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("amount", String.valueOf(removed.count()));
        placeholders.put("item", lot.displayName());
        placeholders.put("gross", plugin.economy().format(quote.gross()));
        placeholders.put("net", plugin.economy().format(quote.net()));
        placeholders.put("tax", plugin.economy().format(quote.tax()));
        placeholders.put("town", quote.townName());
        placeholders.put("reduction", formatPercent(quote.reductionPercent()));
        placeholders.put("bonus", formatPercent(quote.bonusPercent()));

        plugin.settings().send(player, "sold", placeholders);
        if (quote.tax() > 0.0) {
            plugin.settings().send(player, "sold-tax", placeholders);
        }
        if (lot.hot() && removed.count() < available) {
            plugin.settings().send(player, "hot-limited", placeholders);
        }

        playSound("success");
        refresh();
    }

    private boolean pay(SaleQuote quote) {
        if (isBankRequired()) {
            TownyBridge.PaymentResult result = plugin.towny().pay(player, quote);
            if (result == TownyBridge.PaymentResult.SUCCESS) {
                return true;
            }
            if (result == TownyBridge.PaymentResult.BANK_EMPTY) {
                sendBankEmpty(quote.gross());
                return false;
            }
            if (result == TownyBridge.PaymentResult.NO_TOWNY) {
                return plugin.economy().deposit(player, quote.net());
            }
            plugin.settings().send(player, "economy-error");
            return false;
        }

        if (!plugin.economy().deposit(player, quote.net())) {
            plugin.settings().send(player, "economy-error");
            return false;
        }
        return true;
    }

    private boolean isBankRequired() {
        return plugin.settings().worldBankEnabled() && plugin.towny().isAvailable();
    }

    private void sendBankEmpty(double required) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("account", plugin.towny().serverAccountName());
        placeholders.put("balance", plugin.economy().format(plugin.towny().serverBalance()));
        placeholders.put("required", plugin.economy().format(required));
        plugin.settings().send(player, "bank-empty", placeholders);
    }

    private void buildInto() {
        ItemStack filler = filler();
        for (int slot = 0; slot < MenuLayout.SIZE; slot++) {
            inventory.setItem(slot, filler);
        }

        for (LotCategory category : LotCategory.values()) {
            inventory.setItem(MenuLayout.labelSlot(category), categoryItem(category));
        }

        for (LotCategory category : LotCategory.values()) {
            List<LotDefinition> lots = plugin.rotation().current(category);
            int[] slots = MenuLayout.slots(category);
            for (int index = 0; index < slots.length && index < lots.size(); index++) {
                inventory.setItem(slots[index], lotItem(lots.get(index)));
            }
        }

        inventory.setItem(MenuLayout.INFO_SLOT, infoItem());
    }

    private ItemStack filler() {
        Material material = Material.matchMaterial(
                plugin.settings().getString("gui.filler-material", "BLACK_STAINED_GLASS_PANE"));
        if (material == null) {
            material = Material.BLACK_STAINED_GLASS_PANE;
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.component(" "));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack categoryItem(LotCategory category) {
        ItemStack item = new ItemStack(category.icon());
        ItemMeta meta = item.getItemMeta();
        String name = plugin.settings().getString("gui.category-name", "&6&l%category%")
                .replace("%category%", category.displayName());
        meta.displayName(Text.component(name));

        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("category", category.displayName());
        placeholders.put("count", String.valueOf(plugin.rotation().current(category).size()));
        placeholders.put("next", plugin.rotation().nextResetFormatted());
        meta.lore(Text.components(apply(plugin.settings().getStringList("gui.category-lore"), placeholders)));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack lotItem(LotDefinition lot) {
        ItemStack item = new ItemStack(lot.material());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.component("&f" + lot.displayName()));

        SaleQuote preview = plugin.prices().quote(player, lot, 1);
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("item", lot.displayName());
        placeholders.put("stack", String.valueOf(plugin.settings().stackSize()));
        placeholders.put("price_per_64", plugin.economy().format(preview.pricePer64()));
        placeholders.put("price_per_unit", plugin.economy().format(preview.pricePerUnit()));
        placeholders.put("base_price", plugin.economy().format(preview.basePricePer64()));
        placeholders.put("sold", String.valueOf(preview.sold()));
        placeholders.put("reduction", formatPercent(preview.reductionPercent()));
        placeholders.put("bonus", formatPercent(preview.bonusPercent()));
        placeholders.put("hot_left", String.valueOf(preview.hotRemaining()));
        placeholders.put("hot_limit", String.valueOf(plugin.rotation().hotLimit()));

        List<String> lines = new ArrayList<>();
        for (String line : plugin.settings().getStringList("gui.lot-lore")) {
            if (lot.hot() && line.contains("%reduction%")) {
                lines.add(plugin.settings().getString("gui.hot-no-reduction", "&7Снижение цены: &fне действует"));
            } else {
                lines.add(Text.apply(line, placeholders));
            }
        }
        if (lot.hot()) {
            lines.add(Text.apply(plugin.settings().getString("gui.hot-lore-extra",
                    "&6Осталось на сервере: &e%hot_left%&7/&e%hot_limit%"), placeholders));
        }

        meta.lore(Text.components(lines));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack infoItem() {
        Material material = Material.matchMaterial(
                plugin.settings().getString("gui.info-material", "CLOCK"));
        if (material == null) {
            material = Material.CLOCK;
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Text.component(plugin.settings().getString("gui.info-name", "&e&lИнформация")));

        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("next", plugin.rotation().nextResetFormatted());
        placeholders.put("countdown", plugin.rotation().countdown());
        placeholders.put("bank", plugin.towny().isAvailable()
                ? plugin.economy().format(plugin.towny().serverBalance())
                : "недоступен");
        placeholders.put("hot_left", String.valueOf(plugin.rotation().hotRemaining()));
        placeholders.put("hot_limit", String.valueOf(plugin.rotation().hotLimit()));
        placeholders.put("bonus", formatPercent(plugin.settings().merchantBonus(player)));
        placeholders.put("tax", formatPercent(plugin.settings().taxPercent()));

        meta.lore(Text.components(apply(plugin.settings().getStringList("gui.info-lore"), placeholders)));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private List<String> apply(List<String> lines, Map<String, String> placeholders) {
        List<String> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            result.add(Text.apply(line, placeholders));
        }
        return result;
    }

    private String formatPercent(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private void playSound(String key) {
        String name = plugin.settings().sound(key);
        if (name == null || name.isBlank()) {
            return;
        }
        Sound sound = resolveSound(name);
        if (sound != null) {
            player.playSound(player.getLocation(), sound, 0.7f, 1.1f);
        }
    }

    /**
     * Sound is an interface on modern Paper, so enum-style names cannot use
     * {@code valueOf}. Public constants are read reflectively and namespaced keys
     * such as {@code minecraft:entity.experience_orb.pickup} go through the registry.
     */
    private Sound resolveSound(String name) {
        String trimmed = name.trim();
        try {
            return (Sound) Sound.class.getField(trimmed.toUpperCase(Locale.ROOT)).get(null);
        } catch (ReflectiveOperationException | ClassCastException ignored) {
            // Not an enum-style constant; try a namespaced key below.
        }
        try {
            NamespacedKey key = NamespacedKey.fromString(trimmed.toLowerCase(Locale.ROOT));
            return key == null ? null : Registry.SOUNDS.get(key);
        } catch (RuntimeException ignored) {
            // Invalid sound names are ignored rather than breaking a sale.
            return null;
        }
    }
}
