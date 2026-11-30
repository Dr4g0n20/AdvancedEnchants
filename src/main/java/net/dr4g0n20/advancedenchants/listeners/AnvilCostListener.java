package net.dr4g0n20.advancedenchants.listeners;

import net.dr4g0n20.advancedenchants.AdvancedEnchantsPlugin;
import net.dr4g0n20.advancedenchants.enchantments.ItemEnchantmentStorage;
import net.dr4g0n20.advancedenchants.enchantments.StoredEnchantment;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.AnvilPrepareEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Replaces vanilla anvil pricing with the configured low-cost formula.
 */
public final class AnvilCostListener implements Listener {

    private final AdvancedEnchantsPlugin plugin;

    public AnvilCostListener(AdvancedEnchantsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvilPrepare(AnvilPrepareEvent event) {
        if (!plugin.getConfig().getBoolean("anvil.enabled", true)) {
            return;
        }

        ItemStack result = event.getResult();
        if (result == null || result.getType() == Material.AIR) {
            return;
        }

        int totalLevels = 0;
        for (Integer level : result.getEnchantments().values()) {
            if (level != null && level > 0) {
                totalLevels += level;
            }
        }

        List<StoredEnchantment> custom = ItemEnchantmentStorage.getEnchantments(result);
        for (StoredEnchantment enchantment : custom) {
            totalLevels += enchantment.getLevel();
        }

        int cost = totalLevels / 3;
        event.getInventory().setRepairCost(cost);

        int configuredMaximum = Math.max(1,
                plugin.getConfig().getInt("anvil.maximum-cost", 10000));
        event.getInventory().setMaximumRepairCost(configuredMaximum);
    }
}
