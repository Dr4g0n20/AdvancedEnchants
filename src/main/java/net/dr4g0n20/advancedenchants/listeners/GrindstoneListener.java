package net.dr4g0n20.advancedenchants.listeners;

import net.dr4g0n20.advancedenchants.AdvancedEnchantsPlugin;
import net.dr4g0n20.advancedenchants.enchantments.ItemEnchantmentStorage;
import net.dr4g0n20.advancedenchants.enchantments.StoredEnchantment;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A 1.12.2-compatible grindstone built on the anvil block texture and GUI.
 * Only anvils made from the special recipe are registered as grindstones.
 */
public final class GrindstoneListener implements Listener {
    private static final String ITEM_MARKER = "ADVANCEDENCHANTS_GRINDSTONE";
    private static final Enchantment[] CURSES = {
            Enchantment.BINDING_CURSE, Enchantment.VANISHING_CURSE
    };

    private final AdvancedEnchantsPlugin plugin;

    public GrindstoneListener(AdvancedEnchantsPlugin plugin) {
        this.plugin = plugin;
        registerRecipe();
    }

    private void registerRecipe() {
        ItemStack result = createGrindstoneItem();
        NamespacedKey key = new NamespacedKey(plugin, "grindstone");
        Bukkit.addRecipe(new ShapedRecipe(key, result)
                .shape("SAS", "P P")
                .setIngredient('S', Material.STICK)
                .setIngredient('A', Material.STONE_SLAB)
                .setIngredient('P', Material.WOOD));
    }

    private ItemStack createGrindstoneItem() {
        ItemStack item = new ItemStack(Material.ANVIL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§r§8Grindstone");
        meta.setLocalizedName(ITEM_MARKER);
        List<String> lore = new ArrayList<String>();
        lore.add("§7Removes enchantments and repairs matching items.");
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isGrindstoneItem(ItemStack item) {
        return item != null && item.getType() == Material.ANVIL
                && item.hasItemMeta()
                && ITEM_MARKER.equals(item.getItemMeta().getLocalizedName());
    }

    private String blockKey(Block block) {
        return "grindstones." + block.getWorld().getName() + "."
                + block.getX() + "." + block.getY() + "." + block.getZ();
    }

    private boolean isGrindstone(Block block) {
        return block != null && block.getType() == Material.ANVIL
                && plugin.getConfig().getBoolean(blockKey(block), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!isGrindstoneItem(event.getItemInHand())) return;
        plugin.getConfig().set(blockKey(event.getBlockPlaced()), true);
        plugin.saveConfig();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isGrindstone(block)) return;
        event.setDropItems(false);
        block.getWorld().dropItemNaturally(block.getLocation(), createGrindstoneItem());
        plugin.getConfig().set(blockKey(block), null);
        plugin.saveConfig();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || !isGrindstone(event.getClickedBlock())) {
            return;
        }
        event.setCancelled(true);
        GrindstoneHolder holder = new GrindstoneHolder(event.getClickedBlock().getLocation());
        Inventory inventory = Bukkit.createInventory(holder, InventoryType.ANVIL, "Grindstone");
        holder.setInventory(inventory);
        event.getPlayer().openInventory(inventory);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof GrindstoneHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (event.getClickedInventory() != top) return;

        int slot = event.getRawSlot();
        Player player = (Player) event.getWhoClicked();
        if (slot == 0 || slot == 1) {
            ItemStack cursor = event.getCursor();
            ItemStack existing = top.getItem(slot);
            if (cursor != null && cursor.getType() != Material.AIR && cursor.getAmount() > 1) {
                player.sendMessage("§7Place one item at a time in the grindstone.");
                return;
            }
            top.setItem(slot, cursor == null || cursor.getType() == Material.AIR ? null : cursor.clone());
            player.setItemOnCursor(existing == null || existing.getType() == Material.AIR
                    ? null : existing.clone());
            updateResult(top);
            return;
        }

        if (slot == 2) {
            GrindstoneResult result = calculate(top.getItem(0), top.getItem(1));
            if (result == null || result.item == null) return;
            ItemStack cursor = event.getCursor();
            if (cursor != null && cursor.getType() != Material.AIR
                    && (!cursor.isSimilar(result.item)
                    || cursor.getAmount() + result.item.getAmount() > cursor.getMaxStackSize())) {
                return;
            }
            if (cursor == null || cursor.getType() == Material.AIR) {
                player.setItemOnCursor(result.item.clone());
            } else {
                cursor.setAmount(cursor.getAmount() + result.item.getAmount());
                player.setItemOnCursor(cursor);
            }
            consumeOne(top, 0);
            consumeOne(top, 1);
            if (result.experience > 0) player.giveExp(result.experience);
            updateResult(top);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GrindstoneHolder) {
            event.setCancelled(true);
        }
    }

    private void updateResult(Inventory inventory) {
        GrindstoneResult result = calculate(inventory.getItem(0), inventory.getItem(1));
        inventory.setItem(2, result == null ? null : result.item);
    }

    private void consumeOne(Inventory inventory, int slot) {
        ItemStack item = inventory.getItem(slot);
        if (item == null || item.getType() == Material.AIR) return;
        if (item.getAmount() <= 1) inventory.setItem(slot, null);
        else {
            item.setAmount(item.getAmount() - 1);
            inventory.setItem(slot, item);
        }
    }

    private GrindstoneResult calculate(ItemStack first, ItemStack second) {
        if (isEmpty(first) && isEmpty(second)) return null;
        if (!isEmpty(first) && !isEmpty(second) && first.getType() != second.getType()) return null;

        boolean combining = !isEmpty(first) && !isEmpty(second);
        ItemStack result = (!isEmpty(first) ? first : second).clone();
        int xp = stripNonCurseEnchantments(result);
        boolean repaired = false;

        if (combining) {
            int maximumDurability = result.getType().getMaxDurability();
            if (maximumDurability > 0) {
                int firstDamage = first.getDurability();
                int secondDamage = second.getDurability();
                int newDamage = Math.max(0, firstDamage + secondDamage
                        - Math.max(1, (int) Math.floor(maximumDurability * 0.05D)));
                result.setDurability((short) Math.min(maximumDurability, newDamage));
                repaired = newDamage < firstDamage;
            }
            xp += stripNonCurseEnchantments(second.clone());
            copyCurses(first, result);
            copyCurses(second, result);
        }

        if (xp == 0 && !repaired) return null;
        return new GrindstoneResult(result, xp);
    }

    private int stripNonCurseEnchantments(ItemStack item) {
        int levels = 0;
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof EnchantmentStorageMeta) {
            EnchantmentStorageMeta book = (EnchantmentStorageMeta) meta;
            for (Map.Entry<Enchantment, Integer> entry
                    : new ArrayList<Map.Entry<Enchantment, Integer>>(
                            book.getStoredEnchants().entrySet())) {
                if (!isCurse(entry.getKey())) {
                    levels += entry.getValue();
                    book.removeStoredEnchant(entry.getKey());
                }
            }
            item.setItemMeta(book);
        } else {
            for (Map.Entry<Enchantment, Integer> entry
                    : new ArrayList<Map.Entry<Enchantment, Integer>>(item.getEnchantments().entrySet())) {
                if (!isCurse(entry.getKey())) {
                    levels += entry.getValue();
                    item.removeEnchantment(entry.getKey());
                }
            }
        }
        for (StoredEnchantment enchantment : ItemEnchantmentStorage.getEnchantments(item)) {
            levels += enchantment.getLevel();
        }
        ItemEnchantmentStorage.clearEnchantments(item);
        return levels;
    }

    private void copyCurses(ItemStack source, ItemStack target) {
        ItemMeta sourceMeta = source.getItemMeta();
        if (sourceMeta instanceof EnchantmentStorageMeta) {
            EnchantmentStorageMeta sourceBook = (EnchantmentStorageMeta) sourceMeta;
            ItemMeta targetMeta = target.getItemMeta();
            if (targetMeta instanceof EnchantmentStorageMeta) {
                EnchantmentStorageMeta targetBook = (EnchantmentStorageMeta) targetMeta;
                for (Enchantment curse : CURSES) {
                    if (sourceBook.hasStoredEnchant(curse)) {
                        targetBook.addStoredEnchant(curse,
                                sourceBook.getStoredEnchantLevel(curse), true);
                    }
                }
                target.setItemMeta(targetBook);
            }
            return;
        }
        for (Enchantment curse : CURSES) {
            if (source.containsEnchantment(curse)) {
                target.addUnsafeEnchantment(curse, source.getEnchantmentLevel(curse));
            }
        }
    }

    private boolean isCurse(Enchantment enchantment) {
        return enchantment == Enchantment.BINDING_CURSE
                || enchantment == Enchantment.VANISHING_CURSE;
    }

    private boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR;
    }

    private static final class GrindstoneResult {
        private final ItemStack item;
        private final int experience;
        private GrindstoneResult(ItemStack item, int experience) {
            this.item = item;
            this.experience = experience;
        }
    }

    private static final class GrindstoneHolder implements InventoryHolder {
        private final org.bukkit.Location location;
        private Inventory inventory;
        private GrindstoneHolder(org.bukkit.Location location) { this.location = location; }
        @Override public Inventory getInventory() { return inventory; }
        private void setInventory(Inventory inventory) { this.inventory = inventory; }
        public org.bukkit.Location getLocation() { return location; }
    }
}
