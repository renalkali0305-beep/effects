package me.fx;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;
import java.text.Collator;
import java.util.*;

class Menu implements Listener {
    private final EggEffects plugin;
    private final Map<UUID, Integer> sorting = new HashMap<>();
    Menu(EggEffects plugin) { this.plugin = plugin; }

    private enum Page { MAIN, EFFECTS, COLORS, CONFIRM }

    private static class Holder implements InventoryHolder {
        final Page page;
        final Map<Integer, Entry> slots = new HashMap<>();
        Entry pending;
        Inventory inv;
        Holder(Page page) { this.page = page; }
        @Override public Inventory getInventory() { return inv; }
    }

    /** Товар: эффект или цвет. */
    private record Entry(boolean color, String id, String title, String gradient, Material icon, List<String> about) {
        String ownId() { return color ? "color_" + id : id; }
        String key() { return color ? "color" : "effect"; }
    }

    private static final int[] SLOTS = {19,20,21,22,23,24,25,28,29,30,31,32,33,34};
    private static final String[] SORTS = {"Сначала дешёвые", "Сначала дорогие", "По алфавиту (А-Я)", "По алфавиту (Я-А)"};
    private static final String LINE = "<dark_gray><st>                        </st>";

    private static Entry color(String id, String title, String gradient, Material icon) {
        return new Entry(true, id, title, gradient, icon, List.of("Цвет ника в чате,", "табе и над головой"));
    }

    private static final List<Entry> COLORS = List.of(
        color("red", "Красный", "#ff5555:#ff1744", Material.RED_DYE),
        color("gold", "Золотой", "#ffc400:#ff8f00", Material.ORANGE_DYE),
        color("yellow", "Жёлтый", "#ffff55:#ffea00", Material.YELLOW_DYE),
        color("green", "Лаймовый", "#76ff03:#55ff55", Material.LIME_DYE),
        color("dark_green", "Зелёный", "#00aa00:#2e7d32", Material.GREEN_DYE),
        color("aqua", "Голубой", "#55ffff:#40c4ff", Material.LIGHT_BLUE_DYE),
        color("dark_aqua", "Бирюзовый", "#00aaaa:#00bfa5", Material.CYAN_DYE),
        color("blue", "Синий", "#5555ff:#2979ff", Material.BLUE_DYE),
        color("light_purple", "Розовый", "#ff55ff:#ff80ab", Material.PINK_DYE),
        color("dark_purple", "Фиолетовый", "#aa00aa:#7c4dff", Material.PURPLE_DYE),
        color("gray", "Серый", "#cfd8dc:#90a4ae", Material.LIGHT_GRAY_DYE),
        color("dark_red", "Бордовый", "#aa0000:#880e4f", Material.REDSTONE));

    private static Entry entry(Effect e) {
        return new Entry(false, e.name(), e.title, e.gradient, e.icon, List.of("Редкость: " + e.rarity, e.line1, e.line2));
    }

    private static Component mm(String s) {
        return MiniMessage.miniMessage().deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private static String fancy(Entry e) { return "<bold><gradient:" + e.gradient + ">" + e.title + "</gradient></bold>"; }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        var meta = it.getItemMeta();
        meta.displayName(mm(name));
        meta.lore(Arrays.stream(lore).map(Menu::mm).toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        it.setItemMeta(meta);
        return it;
    }

    private long price(Entry e) {
        return e.color() ? plugin.getConfig().getLong("color-price") : plugin.getConfig().getLong("prices." + e.id());
    }

    private void fill(Inventory inv, Material m, int from, int to) {
        ItemStack glass = item(m, " ");
        for (int i = from; i < to; i++) inv.setItem(i, glass);
    }

    private Holder create(Page page, int size, String title) {
        Holder h = new Holder(page);
        h.inv = Bukkit.createInventory(h, size, mm(title));
        return h;
    }

    private void sound(Player p, Sound s, float pitch) { p.playSound(p, s, .7f, pitch); }

    void openMain(Player p) {
        Holder h = create(Page.MAIN, 27, "<dark_aqua>Выбери раздел");
        fill(h.inv, Material.BLACK_STAINED_GLASS_PANE, 0, 27);
        h.inv.setItem(11, item(Material.NETHERITE_SWORD, "<bold><gradient:#00e5ff:#2962ff>Эффекты убийств", "<gray>Нажми, чтобы открыть"));
        h.inv.setItem(15, item(Material.NAME_TAG, "<bold><gradient:#80deea:#7c4dff>Цвет ника", "<gray>Нажми, чтобы открыть"));
        p.openInventory(h.inv);
        sound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f);
    }

    private void openShop(Player p, Page page) {
        boolean colors = page == Page.COLORS;
        Holder h = create(page, 54, colors ? "<dark_aqua>Цвет ника" : "<dark_aqua>Эффекты убийств");
        fill(h.inv, Material.CYAN_STAINED_GLASS_PANE, 0, 9);
        fill(h.inv, Material.BLUE_STAINED_GLASS_PANE, 45, 54);
        h.inv.setItem(4, profile(p));
        h.inv.setItem(53, item(Material.BARRIER, "<red>Назад к разделам"));

        List<Entry> list = new ArrayList<>();
        if (colors) list.addAll(COLORS);
        else {
            for (Effect e : Effect.values()) list.add(entry(e));
            int mode = sorting.getOrDefault(p.getUniqueId(), 0);
            Collator ru = Collator.getInstance(Locale.forLanguageTag("ru"));
            Comparator<Entry> byName = (a, b) -> ru.compare(a.title(), b.title());
            Comparator<Entry> byPrice = Comparator.comparingLong(this::price);
            list.sort(switch (mode) {
                case 0 -> byPrice.thenComparing(byName);
                case 1 -> byPrice.reversed().thenComparing(byName);
                case 2 -> byName;
                default -> byName.reversed();
            });
            String[] lore = new String[SORTS.length + 2];
            lore[0] = LINE;
            for (int i = 0; i < SORTS.length; i++) lore[i + 1] = (i == mode ? "<aqua>▶ " : "<gray>   ") + SORTS[i];
            lore[SORTS.length + 1] = "<yellow>ЛКМ — переключить";
            h.inv.setItem(45, item(Material.HOPPER, "<bold><gradient:#00e5ff:#2962ff>Сортировка", lore));
        }

        for (int i = 0; i < list.size() && i < SLOTS.length; i++) {
            Entry e = list.get(i);
            boolean selected = e.id().equals(plugin.data.getString(plugin.path(p, e.key())));
            List<String> lore = new ArrayList<>();
            lore.add(LINE);
            e.about().forEach(s -> lore.add("<gray>" + s));
            lore.add(LINE);
            if (selected) { lore.add("<green>✔ Выбрано"); lore.add("<dark_gray>Нажми, чтобы снять"); }
            else if (plugin.owns(p, e.ownId())) lore.add("<aqua>✔ Куплено — нажми, чтобы выбрать");
            else { lore.add("<white>Цена: <yellow>" + price(e) + " яичек"); lore.add("<gradient:#00e5ff:#2962ff>▶ ЛКМ — купить"); }
            if (!e.color()) lore.add("<gray>ПКМ — посмотреть");
            ItemStack it = item(e.icon(), fancy(e), lore.toArray(new String[0]));
            if (selected) {
                var meta = it.getItemMeta();
                meta.setEnchantmentGlintOverride(true);
                it.setItemMeta(meta);
            }
            h.inv.setItem(SLOTS[i], it);
            h.slots.put(SLOTS[i], e);
        }
        p.openInventory(h.inv);
    }

    private ItemStack profile(Player p) {
        EggEconomy eco = Bukkit.getServicesManager().load(EggEconomy.class);
        ItemStack head = item(Material.PLAYER_HEAD, "<bold><gradient:#00e5ff:#2962ff>" + p.getName(), LINE,
            "<gradient:#4dd0e1:#448aff>Баланс: " + (eco == null ? "—" : eco.balance(p.getUniqueId())) + " яичек", LINE);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setPlayerProfile(p.getPlayerProfile());
        head.setItemMeta(meta);
        return head;
    }

    private void openConfirm(Player p, Entry e) {
        Holder h = create(Page.CONFIRM, 9, "<dark_aqua>Подтверждение покупки");
        h.pending = e;
        fill(h.inv, Material.BLACK_STAINED_GLASS_PANE, 0, 9);
        h.inv.setItem(2, item(Material.RED_STAINED_GLASS_PANE, "<bold><red>✖ Отказаться", "<gray>Вернуться в магазин"));
        h.inv.setItem(4, item(e.icon(), fancy(e), "<white>Цена: <yellow>" + price(e) + " яичек"));
        h.inv.setItem(6, item(Material.LIME_STAINED_GLASS_PANE, "<bold><green>✔ Купить", "<gray>Списать " + price(e) + " яичек"));
        p.openInventory(h.inv);
    }

    private void toggle(Player p, Entry e) {
        String path = plugin.path(p, e.key());
        plugin.data.set(path, e.id().equals(plugin.data.getString(path)) ? null : e.id());
        plugin.save();
        if (e.color()) plugin.applyColor(p);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder h)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p)) return;
        int slot = event.getRawSlot();
        boolean right = event.isRightClick();
        // открывать меню прямо во время обработки клика небезопасно, поэтому на следующий тик
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.getOpenInventory().getTopInventory().getHolder() == h) click(p, h, slot, right);
        });
    }

    private void click(Player p, Holder h, int slot, boolean right) {
        if (h.page == Page.MAIN) {
            if (slot != 11 && slot != 15) return;
            sound(p, Sound.ITEM_BOOK_PAGE_TURN, 1.2f);
            openShop(p, slot == 11 ? Page.EFFECTS : Page.COLORS);
            return;
        }
        if (h.page == Page.CONFIRM) {
            Entry e = h.pending;
            Page back = e.color() ? Page.COLORS : Page.EFFECTS;
            if (slot == 2) { sound(p, Sound.BLOCK_NOTE_BLOCK_BASS, .8f); openShop(p, back); }
            if (slot == 6) {
                if (plugin.buy(p, e.ownId(), price(e))) {
                    if (!e.id().equals(plugin.data.getString(plugin.path(p, e.key())))) toggle(p, e);
                    sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1.6f);
                    sound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.8f);
                } else sound(p, Sound.ENTITY_VILLAGER_NO, 1f);
                openShop(p, back);
            }
            return;
        }
        if (slot == 53) { sound(p, Sound.ITEM_BOOK_PAGE_TURN, .8f); openMain(p); return; }
        if (slot == 45 && h.page == Page.EFFECTS) {
            sorting.put(p.getUniqueId(), (sorting.getOrDefault(p.getUniqueId(), 0) + 1) % SORTS.length);
            sound(p, Sound.UI_BUTTON_CLICK, 1.4f);
            openShop(p, h.page);
            return;
        }
        Entry e = h.slots.get(slot);
        if (e == null) return;
        if (!e.color() && right) {
            sound(p, Sound.UI_BUTTON_CLICK, 1f);
            p.closeInventory();
            plugin.animations.preview(Effect.valueOf(e.id()), p);
        } else if (plugin.owns(p, e.ownId())) {
            toggle(p, e);
            sound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.3f);
            openShop(p, h.page);
        } else {
            sound(p, Sound.UI_BUTTON_CLICK, 1.2f);
            openConfirm(p, e);
        }
    }
}
