package net.dr4g0n20.advancedenchants.enchantments;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Stores custom enchantments in an invisible lore payload. This avoids
 * localized-name display bugs in some 1.12.2/Eaglercraft clients.
 * Legacy AE1 localized-name payloads remain readable and migrate on write.
 */
public final class ItemEnchantmentStorage {
    private static final String PREFIX = "AE1:";
    private static final String EMPTY_ORIGINAL = "-";
    private static final String HIDDEN_MARKER = "\u2063\u2063";
    private static final char VS_BASE = '\uFE00';
    private static volatile boolean globallyDisabled;

    private ItemEnchantmentStorage() {}

    public static void setGloballyDisabled(boolean disabled) {
        globallyDisabled = disabled;
    }

    public static boolean isGloballyDisabled() {
        return globallyDisabled;
    }

    public static List<StoredEnchantment> getEnchantments(ItemStack item) {
        if (globallyDisabled) return Collections.emptyList();
        ItemMeta meta = getMeta(item);
        if (meta == null) return Collections.emptyList();
        return Collections.unmodifiableList(readData(meta).enchantments);
    }

    public static int getLevel(ItemStack item, String enchantmentId) {
        if (enchantmentId == null) return 0;
        String id = enchantmentId.toLowerCase(Locale.ENGLISH);
        for (StoredEnchantment e : getEnchantments(item)) {
            if (e.getId().equals(id)) return e.getLevel();
        }
        return 0;
    }

    public static boolean hasEnchantment(ItemStack item, String enchantmentId) {
        return getLevel(item, enchantmentId) > 0;
    }

    public static boolean setEnchantment(ItemStack item, String enchantmentId, int level) {
        if (globallyDisabled || item == null || item.getType() == Material.AIR || enchantmentId == null
                || enchantmentId.trim().isEmpty() || level < 1) return false;
        ItemMeta meta = getMeta(item);
        if (meta == null) return false;
        ParsedData parsed = readData(meta);
        List<StoredEnchantment> entries = new ArrayList<StoredEnchantment>(parsed.enchantments);
        String id = enchantmentId.toLowerCase(Locale.ENGLISH);
        boolean replaced = false;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).getId().equals(id)) {
                entries.set(i, new StoredEnchantment(id, level));
                replaced = true;
                break;
            }
        }
        if (!replaced) entries.add(new StoredEnchantment(id, level));
        return write(meta, item, parsed.originalLocalizedName, entries);
    }

    public static boolean removeEnchantment(ItemStack item, String enchantmentId) {
        if (item == null || enchantmentId == null) return false;
        ItemMeta meta = getMeta(item);
        if (meta == null) return false;
        ParsedData parsed = readData(meta);
        List<StoredEnchantment> entries = new ArrayList<StoredEnchantment>(parsed.enchantments);
        String id = enchantmentId.toLowerCase(Locale.ENGLISH);
        boolean removed = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).getId().equals(id)) {
                entries.remove(i);
                removed = true;
            }
        }
        return removed && write(meta, item, parsed.originalLocalizedName, entries);
    }

    public static boolean clearEnchantments(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        ItemMeta meta = getMeta(item);
        if (meta == null) return false;
        ParsedData parsed = readData(meta);
        if (parsed.enchantments.isEmpty() && findHiddenPayload(meta) == null) return false;
        removeHiddenPayload(meta);
        meta.setLocalizedName(parsed.originalLocalizedName);
        item.setItemMeta(meta);
        return true;
    }

    public static boolean hasStoredData(ItemStack item) {
        ItemMeta meta = getMeta(item);
        if (meta == null) return false;
        String localized = meta.getLocalizedName();
        return findHiddenPayload(meta) != null || (localized != null && localized.startsWith(PREFIX));
    }

    private static ItemMeta getMeta(ItemStack item) {
        return item == null || item.getType() == Material.AIR ? null : item.getItemMeta();
    }

    private static ParsedData readData(ItemMeta meta) {
        String localized = meta.hasLocalizedName() ? meta.getLocalizedName() : null;
        String hidden = findHiddenPayload(meta);
        if (hidden != null) {
            ParsedData decoded = parse(hidden);
            return decoded == null
                    ? new ParsedData(localized, new ArrayList<StoredEnchantment>())
                    : new ParsedData(localized, decoded.enchantments);
        }
        if (localized != null && localized.startsWith(PREFIX)) {
            ParsedData legacy = parse(localized);
            if (legacy != null) return legacy;
            return new ParsedData(null, new ArrayList<StoredEnchantment>());
        }
        return new ParsedData(localized, new ArrayList<StoredEnchantment>());
    }

    private static ParsedData parse(String value) {
        try {
            String[] parts = value.split(":", 3);
            if (parts.length != 3 || !"AE1".equals(parts[0])) return null;
            String original = EMPTY_ORIGINAL.equals(parts[1]) ? null
                    : new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            List<StoredEnchantment> entries = new ArrayList<StoredEnchantment>();
            if (!parts[2].isEmpty()) {
                for (String encoded : parts[2].split(",")) {
                    int separator = encoded.lastIndexOf('=');
                    if (separator <= 0 || separator == encoded.length() - 1) return null;
                    String id = encoded.substring(0, separator);
                    int level = Integer.parseInt(encoded.substring(separator + 1));
                    if (id.trim().isEmpty() || level < 1) return null;
                    entries.add(new StoredEnchantment(id, level));
                }
            }
            return new ParsedData(original, entries);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static boolean write(ItemMeta meta, ItemStack item, String original,
                                 List<StoredEnchantment> entries) {
        removeHiddenPayload(meta);
        if (entries.isEmpty()) {
            meta.setLocalizedName(original);
            item.setItemMeta(meta);
            return true;
        }
        String encodedOriginal = original == null ? EMPTY_ORIGINAL
                : Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(original.getBytes(StandardCharsets.UTF_8));
        StringBuilder payload = new StringBuilder(PREFIX).append(encodedOriginal).append(':');
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) payload.append(',');
            StoredEnchantment e = entries.get(i);
            payload.append(e.getId()).append('=').append(e.getLevel());
        }
        List<String> lore = meta.hasLore()
                ? new ArrayList<String>(meta.getLore()) : new ArrayList<String>();
        lore.add(encodeHiddenPayload(payload.toString()));
        meta.setLore(lore);
        meta.setLocalizedName(original);
        item.setItemMeta(meta);
        return true;
    }

    private static String encodeHiddenPayload(String payload) {
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        StringBuilder hidden = new StringBuilder(HIDDEN_MARKER);
        for (byte b : bytes) {
            int value = b & 0xFF;
            hidden.append((char) (VS_BASE + ((value >>> 4) & 15)));
            hidden.append((char) (VS_BASE + (value & 15)));
        }
        return hidden.toString();
    }

    private static String findHiddenPayload(ItemMeta meta) {
        if (!meta.hasLore()) return null;
        for (String line : meta.getLore()) {
            if (line != null && line.startsWith(HIDDEN_MARKER)) return decodeHiddenPayload(line);
        }
        return null;
    }

    private static String decodeHiddenPayload(String hidden) {
        try {
            String encoded = hidden.substring(HIDDEN_MARKER.length());
            if (encoded.isEmpty() || encoded.length() % 2 != 0) return null;
            byte[] bytes = new byte[encoded.length() / 2];
            for (int i = 0; i < encoded.length(); i += 2) {
                int high = encoded.charAt(i) - VS_BASE;
                int low = encoded.charAt(i + 1) - VS_BASE;
                if (high < 0 || high > 15 || low < 0 || low > 15) return null;
                bytes[i / 2] = (byte) ((high << 4) | low);
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static void removeHiddenPayload(ItemMeta meta) {
        if (!meta.hasLore()) return;
        List<String> lore = new ArrayList<String>(meta.getLore());
        for (int i = lore.size() - 1; i >= 0; i--) {
            String line = lore.get(i);
            if (line != null && line.startsWith(HIDDEN_MARKER)) lore.remove(i);
        }
        meta.setLore(lore.isEmpty() ? null : lore);
    }

    private static final class ParsedData {
        private final String originalLocalizedName;
        private final List<StoredEnchantment> enchantments;
        private ParsedData(String originalLocalizedName, List<StoredEnchantment> enchantments) {
            this.originalLocalizedName = originalLocalizedName;
            this.enchantments = enchantments;
        }
    }
}
