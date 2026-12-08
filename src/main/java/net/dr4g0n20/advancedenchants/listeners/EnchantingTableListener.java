package net.dr4g0n20.advancedenchants.listeners;

import net.dr4g0n20.advancedenchants.AdvancedEnchantsPlugin;
import net.dr4g0n20.advancedenchants.enchantments.EnchantmentApplyResult;
import net.dr4g0n20.advancedenchants.enchantments.EnchantmentDefinition;
import net.dr4g0n20.advancedenchants.enchantments.ItemEnchantmentStorage;
import net.dr4g0n20.advancedenchants.enchantments.StoredEnchantment;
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
 * Supplements table results with custom enchantments, makes Mending available,
 * and gives enchanted books a larger set of mostly high-level vanilla enchants.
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
        if (!plugin.getConfig().getBoolean("acquisition.enchanting-table.enabled", true)) {
            return;
        }

        if (!plugin.isHighEnchantingMode()) {
            applyNormalEnchanting(event);
            return;
        }

        ItemStack item = event.getItem();
        if (item == null || item.getType() == Material.AIR) {
            return;
        }

        Map<Enchantment, Integer> additions = event.getEnchantsToAdd();
        additions.remove(Enchantment.BINDING_CURSE);
        additions.remove(Enchantment.VANISHING_CURSE);

        if (item.getType() == Material.BOOK || item.getType() == Material.ENCHANTED_BOOK) {
            populateEnchantedBook(additions, event.getExpLevelCost());
            return;
        }

        // Raise each vanilla roll to the top two levels available at this
        // table option, without exceeding the option's level cap.
        for (Map.Entry<Enchantment, Integer> entry
                : new ArrayList<Map.Entry<Enchantment, Integer>>(additions.entrySet())) {
            int available = getLevelForEnchantingCost(
                    event.getExpLevelCost(), entry.getKey().getMaxLevel());
            additions.put(entry.getKey(), rollTopAvailableLevel(available));
        }

        // Mending is treasure-only in vanilla. Add it to eligible gear occasionally.
        double gearMendingChance = clampChance(plugin.getConfig().getDouble(
                "acquisition.enchanting-table.mending-gear-chance", 15.0D));
        if (!additions.containsKey(Enchantment.MENDING)
                && Enchantment.MENDING.canEnchantItem(item)
                && rollChance(gearMendingChance)) {
            additions.put(Enchantment.MENDING, 1);
        }

        int vanillaCount = item.getEnchantments().size();
        for (Enchantment added : additions.keySet()) {
            if (!item.getEnchantments().containsKey(added)) {
                vanillaCount++;
            }
        }
        int customCount = ItemEnchantmentStorage.getEnchantments(item).size();
        int minimumTotal = Math.max(3, plugin.getConfig().getInt(
                "acquisition.enchanting-table.minimum-total-enchantments", 3));
        int targetCount = Math.max(minimumTotal, vanillaCount + customCount);

        int fourEnchantments = plugin.getConfig().getInt(
                "acquisition.enchanting-table.four-enchantment-target", 4);
        fourEnchantments = Math.max(2, Math.min(4, fourEnchantments));

        int maximumOptionCost = plugin.getConfig().getInt(
                "acquisition.enchanting-table.maximum-option-cost", 3);
        boolean isMaximumOption = event.getExpLevelCost() >= maximumOptionCost;
        double fourChance = clampChance(plugin.getConfig().getDouble(
                "acquisition.enchanting-table.four-enchantment-chance", 35.0D));

        if (isMaximumOption && rollChance(fourChance)) {
            targetCount = Math.max(targetCount, fourEnchantments);
        }

        int maximum = plugin.getEnchantmentApplicator().getMaximumEnchantments();
        targetCount = Math.min(targetCount, vanillaCount + maximum);

        int attempts = 0;
        while (vanillaCount + ItemEnchantmentStorage.getEnchantments(item).size()
                < targetCount && attempts++ < maximum) {
            List<EnchantmentDefinition> candidates = getEligibleEnchantments(item);
            if (candidates.isEmpty()) {
                break;
            }

            EnchantmentDefinition selected = chooseByRarity(candidates);
            if (selected == null) {
                break;
            }

            int level = rollTopAvailableLevel(
                    getLevelForEnchantingCost(event.getExpLevelCost(), selected.getMaximumLevel()));
            EnchantmentApplyResult result = plugin.getEnchantmentApplicator()
                    .apply(item, selected.getId(), level);

            if (result != EnchantmentApplyResult.APPLIED
                    && result != EnchantmentApplyResult.UPGRADED) {
                break;
            }

            if (plugin.getConfig().getBoolean("general.debug", false)) {
                event.getEnchanter().sendMessage(
                        "§dCustom enchantment: §f" + selected.getDisplayName()
                                + " " + toRoman(level));
            }
        }
    }


    /**
     * Normal mode preserves vanilla rolls, with only the configured rare
     * Mending and maximum-level bonuses on the level-30 option.
     */
    private void applyNormalEnchanting(EnchantItemEvent event) {
        Map<Enchantment, Integer> additions = event.getEnchantsToAdd();
        additions.remove(Enchantment.BINDING_CURSE);
        additions.remove(Enchantment.VANISHING_CURSE);

        if (!plugin.getConfig().getBoolean("acquisition.enchanting-table.enabled", true)
                || event.getExpLevelCost() < 3) {
            return;
        }

        ItemStack item = event.getItem();
        if (item == null || item.getType() == Material.AIR) {
            return;
        }

        double mendingChance = clampChance(plugin.getConfig().getDouble(
                "acquisition.enchanting-table.mending-chance", 2.0D));
        if (!additions.containsKey(Enchantment.MENDING)
                && (item.getType() == Material.BOOK
                || Enchantment.MENDING.canEnchantItem(item))
                && rollChance(mendingChance)) {
            additions.put(Enchantment.MENDING, 1);
        }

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

    /**
     * Enchanted books can hold mutually incompatible enchantments. Fill them
     * to at least the configured count, choosing mostly maximum-level rolls.
     */
    private void populateEnchantedBook(Map<Enchantment, Integer> additions, int currentEnchantingCost) {
        double mendingChance = clampChance(plugin.getConfig().getDouble(
                "acquisition.enchanting-table.mending-book-chance", 5.0D));
        if (!additions.containsKey(Enchantment.MENDING) && rollChance(mendingChance)) {
            additions.put(Enchantment.MENDING, 1);
        }

        // Keep levels within what this table option can offer, then choose
        // its highest or second-highest available level.
        for (Map.Entry<Enchantment, Integer> entry
                : new ArrayList<Map.Entry<Enchantment, Integer>>(additions.entrySet())) {
            int available = getLevelForEnchantingCost(
                    currentEnchantingCost, entry.getKey().getMaxLevel());
            additions.put(entry.getKey(), rollTopAvailableLevel(available));
        }

        int minimum = Math.max(3, plugin.getConfig().getInt(
                "acquisition.enchanting-table.book-minimum-enchantments", 3));
        List<Enchantment> candidates = new ArrayList<Enchantment>();
        for (Enchantment enchantment : Enchantment.values()) {
            if (enchantment != Enchantment.MENDING
                    && enchantment != Enchantment.BINDING_CURSE
                    && enchantment != Enchantment.VANISHING_CURSE
                    && !additions.containsKey(enchantment)) {
                candidates.add(enchantment);
            }
        }

        while (additions.size() < minimum && !candidates.isEmpty()) {
            int index = ThreadLocalRandom.current().nextInt(candidates.size());
            Enchantment selected = candidates.remove(index);
            int available = getLevelForEnchantingCost(
                    currentEnchantingCost, selected.getMaxLevel());
            additions.put(selected, rollTopAvailableLevel(available));
        }
    }

    private int rollTopAvailableLevel(int highestAvailable) {
        int highest = Math.max(1, highestAvailable);
        if (highest == 1 || ThreadLocalRandom.current().nextBoolean()) {
            return highest;
        }
        return highest - 1;
    }

    private boolean rollChance(double chance) {
        return ThreadLocalRandom.current().nextDouble(100.0D) < chance;
    }

    private double clampChance(double chance) {
        return Math.max(0.0D, Math.min(100.0D, chance));
    }

    private List<EnchantmentDefinition> getEligibleEnchantments(ItemStack item) {
        List<EnchantmentDefinition> candidates = new ArrayList<EnchantmentDefinition>();
        List<StoredEnchantment> existing = ItemEnchantmentStorage.getEnchantments(item);
        int maximum = plugin.getEnchantmentApplicator().getMaximumEnchantments();
        if (existing.size() >= maximum) {
            return candidates;
        }

        for (EnchantmentDefinition definition
                : plugin.getEnchantmentRegistry().getAll()) {
            if (!definition.canApplyTo(item.getType())
                    || ItemEnchantmentStorage.hasEnchantment(item, definition.getId())) {
                continue;
            }

            boolean conflict = false;
            for (StoredEnchantment stored : existing) {
                EnchantmentDefinition other =
                        plugin.getEnchantmentRegistry().get(stored.getId());
                if (definition.isIncompatibleWith(stored.getId())
                        || (other != null
                        && other.isIncompatibleWith(definition.getId()))) {
                    conflict = true;
                    break;
                }
            }

            if (!conflict) {
                candidates.add(definition);
            }
        }
        return candidates;
    }

    private EnchantmentDefinition chooseByRarity(
            List<EnchantmentDefinition> candidates) {
        double totalWeight = 0.0D;
        for (EnchantmentDefinition candidate : candidates) {
            totalWeight += getRarityWeight(candidate.getRarity());
        }
        if (totalWeight <= 0.0D) {
            return null;
        }

        double roll = ThreadLocalRandom.current().nextDouble(totalWeight);
        for (EnchantmentDefinition candidate : candidates) {
            roll -= getRarityWeight(candidate.getRarity());
            if (roll < 0.0D) {
                return candidate;
            }
        }
        return candidates.get(candidates.size() - 1);
    }

    private double getRarityWeight(String rarity) {
        if (rarity == null) {
            return 1.0D;
        }
        switch (rarity.toUpperCase(java.util.Locale.ENGLISH)) {
            case "COMMON":
            case "UNASSIGNED":
                return 1.0D;
            case "UNCOMMON":
                return 0.75D;
            case "RARE":
                return 0.50D;
            case "EPIC":
                return 0.30D;
            case "LEGENDARY":
                return 0.15D;
            case "MYTHIC":
                return 0.08D;
            default:
                return 1.0D;
        }
    }

    private int getLevelForEnchantingCost(int cost, int maximumLevel) {
        // Bukkit 1.12 reports the selected table option as a cost of 1, 2, or 3.
        int availableLevel = cost >= 3 ? maximumLevel : (cost == 2
                ? Math.max(1, (maximumLevel + 1) / 2) : 1);
        return Math.max(1, Math.min(maximumLevel, availableLevel));
    }

    private String toRoman(int number) {
        String[] numerals = {"X", "IX", "V", "IV", "I"};
        int[] values = {10, 9, 5, 4, 1};
        StringBuilder result = new StringBuilder();
        int remaining = number;
        for (int i = 0; i < values.length; i++) {
            while (remaining >= values[i]) {
                result.append(numerals[i]);
                remaining -= values[i];
            }
        }
        return result.toString();
    }
}
