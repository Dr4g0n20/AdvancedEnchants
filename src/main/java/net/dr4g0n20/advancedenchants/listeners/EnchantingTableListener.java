package net.dr4g0n20.advancedenchants.listeners;

import net.dr4g0n20.advancedenchants.AdvancedEnchantsPlugin;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Leaves normal vanilla enchanting-table results untouched, except for two
 * rare bonuses on the level-30 option. Custom enchantments are never added
 * through the enchanting table, and curses are always removed from its result.
 */
public final class EnchantingTableListener implements Listener {

    private final AdvancedEnchantsPlugin plugin;

    public EnchantingTableListener(AdvancedEnchantsPlugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("Plugin cannot be null.");
        }
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchantItem(EnchantItemEvent event) {
        Map<Enchantment, Integer> additions = event.getEnchantsToAdd();

        // Neither vanilla curse may be obtained from an enchanting table.
        additions.remove(Enchantment.BINDING_CURSE);
        additions.remove(Enchantment.VANISHING_CURSE);

        // Do not alter vanilla results or add any custom enchantments when the
        // optional rare-bonus feature is disabled.
        if (!plugin.getConfig().getBoolean("acquisition.enchanting-table.enabled", true)
                || event.getExpLevelCost() < 3) {
            return;
        }

        ItemStack item = event.getItem();
        if (item == null || item.getType() == Material.AIR) {
            return;
        }

        // Rarely add Mending to a level-30 enchanting result.
        double mendingChance = clampChance(plugin.getConfig().getDouble(
                "acquisition.enchanting-table.mending-chance", 2.0D));
        if (!additions.containsKey(Enchantment.MENDING)
                && (item.getType() == Material.BOOK
                || Enchantment.MENDING.canEnchantItem(item))
                && rollChance(mendingChance)) {
            additions.put(Enchantment.MENDING, 1);
        }

        // On a separate rare roll, upgrade one naturally rolled enchantment
        // to its actual maximum level. All other vanilla rolls remain intact.
        double maximumLevelChance = clampChance(plugin.getConfig().getDouble(
                "acquisition.enchanting-table.maximum-level-chance", 5.0D));
        if (rollChance(maximumLevelChance)) {
            List<Enchantment> eligible = new ArrayList<Enchantment>();
            for (Enchantment enchantment : additions.keySet()) {
                if (enchantment != Enchantment.MENDING
                        && enchantment != Enchantment.BINDING_CURSE
                        && enchantment != Enchantment.VANISHING_CURSE
                        && enchantment.getMaxLevel() > additions.get(enchantment)) {
                    eligible.add(enchantment);
                }
            }

            if (!eligible.isEmpty()) {
                Enchantment selected = eligible.get(
                        ThreadLocalRandom.current().nextInt(eligible.size()));
                additions.put(selected, selected.getMaxLevel());
            }
        }
    }

    private boolean rollChance(double chance) {
        return ThreadLocalRandom.current().nextDouble(100.0D) < chance;
    }

    private double clampChance(double chance) {
        return Math.max(0.0D, Math.min(100.0D, chance));
    }
}
