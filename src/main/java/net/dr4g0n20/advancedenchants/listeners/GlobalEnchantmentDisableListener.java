package net.dr4g0n20.advancedenchants.listeners;

import net.dr4g0n20.advancedenchants.AdvancedEnchantsPlugin;
import net.dr4g0n20.advancedenchants.enchantments.ItemEnchantmentStorage;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Removes custom enchantments from player-held storage after the global
 * shutdown switch has been enabled, including for players who were offline.
 */
public final class GlobalEnchantmentDisableListener implements Listener {

    private final AdvancedEnchantsPlugin plugin;

    public GlobalEnchantmentDisableListener(AdvancedEnchantsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!plugin.areCustomEnchantmentsDisabled()) {
            return;
        }
        removeCustomEnchantments(event.getPlayer());
    }

    public static void removeCustomEnchantments(Player player) {
        if (player == null) {
            return;
        }

        PlayerInventory inventory = player.getInventory();

        ItemStack[] contents = inventory.getContents();
        clear(contents);
        inventory.setContents(contents);

        ItemStack[] armour = inventory.getArmorContents();
        clear(armour);
        inventory.setArmorContents(armour);

        ItemStack offHand = inventory.getItemInOffHand();
        ItemEnchantmentStorage.clearEnchantments(offHand);
        inventory.setItemInOffHand(offHand);

        ItemStack cursor = player.getItemOnCursor();
        if (ItemEnchantmentStorage.clearEnchantments(cursor)) {
            player.setItemOnCursor(cursor);
        }

        ItemStack[] enderChest = player.getEnderChest().getContents();
        clear(enderChest);
        player.getEnderChest().setContents(enderChest);
    }

    private static void clear(ItemStack[] items) {
        for (ItemStack item : items) {
            ItemEnchantmentStorage.clearEnchantments(item);
        }
    }
}
