package net.tfminecraft.companionpets.gui;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import net.kyori.adventure.text.Component;

import net.tfminecraft.companionpets.text.Texts;

/** The last row belongs to navigation: Back at the left, Next at the right. */
public final class MenuNavigation {
    private MenuNavigation() { }
    public static int backSlot(Inventory inventory) { return inventory.getSize() - 9; }
    public static int nextSlot(Inventory inventory) { return inventory.getSize() - 1; }
    /** @param where the lines under the button's name */
    public static void back(Inventory inventory, List<Component> where) {
        List<Component> lines = new ArrayList<>(List.of(Texts.button("back")));
        lines.addAll(where);
        inventory.setItem(backSlot(inventory), Texts.icon(new ItemStack(Material.ITEM_FRAME), lines));
    }
    public static int pages(Inventory inventory, int page, int count, List<Component> backWhere) {
        int pages = Math.max(1, (count + backSlot(inventory) - 1) / backSlot(inventory));
        if (backWhere != null) back(inventory, backWhere);
        inventory.setItem(nextSlot(inventory), Texts.icon(new ItemStack(Material.ARROW),
                Texts.lines("menu.next", "next", Texts.button("next"), "page", page + 1, "pages", pages)));
        return pages;
    }
    public static boolean turn(org.bukkit.entity.Player player, int page, int pages, boolean previous) {
        if (previous ? page > 0 : page + 1 < pages) return true;
        net.tfminecraft.companionpets.fx.PetFx.cue(player, org.bukkit.Sound.ENTITY_VILLAGER_NO, 1F);
        return false;
    }
}
