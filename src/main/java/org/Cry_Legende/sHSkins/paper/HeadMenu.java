package org.Cry_Legende.sHSkins.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextDecoration;
import org.Cry_Legende.sHSkins.config.Messages;
import org.Cry_Legende.socle.Dons;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Le catalogue de tetes.yml en images : un clic copie le texte à écrire dans un menu, un clic droit donne la tête. */
final class HeadMenu implements Listener {

    private static final int SIZE = 54;
    private static final int PREVIOUS = 48;
    private static final int NEXT = 50;
    private static final List<Integer> SLOTS = contentSlots();

    private final HeadCatalog catalog;
    private final Messages messages;

    HeadMenu(HeadCatalog catalog, Messages messages) {
        this.catalog = catalog;
        this.messages = messages;
    }

    /** Une page ouverte : les noms affichés, dans l'ordre des cases. */
    private static final class Page implements InventoryHolder {
        private final int number;
        private final List<String> names;
        private Inventory inventory;

        private Page(int number, List<String> names) {
            this.number = number;
            this.names = names;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    void open(Player player, int number) {
        List<String> names = catalog.names();
        int pages = Math.max(1, (names.size() + SLOTS.size() - 1) / SLOTS.size());
        int current = Math.clamp(number, 0, pages - 1);
        int from = current * SLOTS.size();
        Page page = new Page(current, names.subList(from, Math.min(names.size(), from + SLOTS.size())));
        page.inventory = Bukkit.createInventory(page, SIZE, text("heads-title", "page", String.valueOf(current + 1), "pages", String.valueOf(pages)));
        for (int slot = 0; slot < SIZE; slot++) {
            if (!SLOTS.contains(slot)) {
                page.inventory.setItem(slot, named(ItemStack.of(Material.BLACK_STAINED_GLASS_PANE), Component.empty(), List.of()));
            }
        }
        for (int i = 0; i < page.names.size(); i++) {
            String name = page.names.get(i);
            page.inventory.setItem(SLOTS.get(i), named(catalog.item(name), text("heads-name", "name", name), lore(name)));
        }
        if (current > 0) {
            page.inventory.setItem(PREVIOUS, named(ItemStack.of(Material.ARROW), text("heads-previous"), List.of()));
        }
        if (current < pages - 1) {
            page.inventory.setItem(NEXT, named(ItemStack.of(Material.ARROW), text("heads-next"), List.of()));
        }
        player.openInventory(page.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Page page) || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot == PREVIOUS && page.number > 0) {
            open(player, page.number - 1);
        } else if (slot == NEXT && event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.ARROW) {
            open(player, page.number + 1);
        }
        int index = SLOTS.indexOf(slot);
        if (index < 0 || index >= page.names.size()) {
            return;
        }
        String name = page.names.get(index);
        if (event.isRightClick()) {
            Dons.donner(player, catalog.item(name));
        } else {
            String material = material(name);
            player.sendMessage(text("heads-copy", "name", name, "text", material).clickEvent(ClickEvent.copyToClipboard(material)));
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof Page) {
            event.setCancelled(true);
        }
    }

    /** Ce qui s'écrit après « material: » dans un menu DeluxeMenus. */
    static String material(String name) {
        return "basehead-%shskins_tete_" + name + "%";
    }

    private List<Component> lore(String name) {
        String lore = messages.text("heads-lore", "name", name, "text", material(name));
        List<Component> lines = new ArrayList<>();
        if (lore != null) {
            for (String line : lore.split("\n", -1)) {
                lines.add(Messages.colored(line));
            }
        }
        return lines;
    }

    private Component text(String key, String... pairs) {
        Component component = messages.component(key, pairs);
        return component == null ? Component.empty() : component;
    }

    private static ItemStack named(ItemStack item, Component name, List<Component> lore) {
        item.editMeta(meta -> {
            meta.displayName(name.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
            meta.lore(lore.stream().map(line -> line.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)).toList());
        });
        return item;
    }

    private static List<Integer> contentSlots() {
        List<Integer> slots = new ArrayList<>();
        for (int row = 1; row <= 4; row++) {
            for (int column = 1; column <= 7; column++) {
                slots.add(row * 9 + column);
            }
        }
        return List.copyOf(slots);
    }
}
