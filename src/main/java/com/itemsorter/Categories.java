package com.itemsorter;

import com.itemsorter.mixin.CreativeModeTabAccessor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts every item into a category based on the Creative inventory tabs.
 */
final class Categories {
	/** The order in which categories fill the chests. */
	private static final List<ResourceKey<CreativeModeTab>> VANILLA_ORDER = List.of(
			CreativeModeTabs.BUILDING_BLOCKS,
			CreativeModeTabs.COLORED_BLOCKS,
			CreativeModeTabs.NATURAL_BLOCKS,
			CreativeModeTabs.FUNCTIONAL_BLOCKS,
			CreativeModeTabs.REDSTONE_BLOCKS,
			CreativeModeTabs.TOOLS_AND_UTILITIES,
			CreativeModeTabs.COMBAT,
			CreativeModeTabs.FOOD_AND_DRINKS,
			CreativeModeTabs.INGREDIENTS,
			CreativeModeTabs.SPAWN_EGGS,
			CreativeModeTabs.OP_BLOCKS);

	/** @param category position of the category in chest order; @param position position of the item inside it */
	record Slot(int category, int position) {
	}

	private final Map<Item, Slot> slots = new HashMap<>();
	private final List<Component> names = new ArrayList<>();
	private final int otherCategory;

	Categories(Level level) {
		CreativeModeTab.ItemDisplayParameters parameters =
				new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), true, level.registryAccess());

		List<CreativeModeTab> tabs = new ArrayList<>();
		for (ResourceKey<CreativeModeTab> key : VANILLA_ORDER) {
			tabs.add(BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(key));
		}
		for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
			if (tab.getType() == CreativeModeTab.Type.CATEGORY && !tabs.contains(tab)) {
				tabs.add(tab);
			}
		}
		for (CreativeModeTab tab : tabs) {
			names.add(tab.getDisplayName());
		}
		otherCategory = names.size();
		names.add(Component.literal("Other"));

		// Food is claimed first so crops such as carrots don't end up with the natural blocks.
		int food = VANILLA_ORDER.indexOf(CreativeModeTabs.FOOD_AND_DRINKS);
		claim(tabs.get(food), food, parameters);
		for (int i = 0; i < tabs.size(); i++) {
			if (i != food) {
				claim(tabs.get(i), i, parameters);
			}
		}
	}

	// Runs the tab's generator into our own collector. CreativeModeTab.buildContents would rewrite
	// what the Creative inventory shows.
	private void claim(CreativeModeTab tab, int category, CreativeModeTab.ItemDisplayParameters parameters) {
		int[] position = {0};
		((CreativeModeTabAccessor) tab).itemsorter$getDisplayItemsGenerator().accept(parameters,
				(ItemStack stack, CreativeModeTab.TabVisibility visibility) ->
						slots.putIfAbsent(stack.getItem(), new Slot(category, position[0]++)));
	}

	Slot of(Item item) {
		Slot slot = slots.get(item);
		return slot != null ? slot : new Slot(unlisted(item), Integer.MAX_VALUE);
	}

	/** A few obtainable items, such as treasure maps and written books, aren't in any Creative tab. */
	private int unlisted(Item item) {
		String id = BuiltInRegistries.ITEM.getKey(item).getPath();
		if (id.endsWith("_map") || id.endsWith("_book")) {
			return VANILLA_ORDER.indexOf(CreativeModeTabs.TOOLS_AND_UTILITIES);
		}
		if (id.endsWith("_spawn_egg")) {
			return VANILLA_ORDER.indexOf(CreativeModeTabs.SPAWN_EGGS);
		}
		if (item instanceof BlockItem) {
			return VANILLA_ORDER.indexOf(CreativeModeTabs.BUILDING_BLOCKS);
		}
		return otherCategory;
	}

	Component name(int category) {
		return names.get(category);
	}
}
