package com.itemsorter;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Sorting {
	/** @param chests how many chests the category occupies */
	record CategoryReport(int category, long items, int chests) {
	}

	record Report(long items, int chests, List<CategoryReport> categories) {
	}

	/** @param contents what each chest should hold, slot by slot */
	record Plan(ItemStack[][] contents, Report report) {
	}

	private static final class Variant {
		final ItemStack template;
		long count;

		Variant(ItemStack template) {
			this.template = template;
		}
	}

	private record Entry(Categories.Slot slot, ItemStack stack) {
	}

	private static final Comparator<Entry> ORDER = Comparator
			.<Entry>comparingInt(entry -> entry.slot().category())
			.thenComparingInt(entry -> entry.slot().position())
			.thenComparing(entry -> entry.stack().typeHolder().getRegisteredName())
			.thenComparing(entry -> entry.stack().getHoverName().getString())
			.thenComparingInt(entry -> entry.stack().getDamageValue())
			.thenComparing(entry -> entry.stack().getComponentsPatch().toString())
			.thenComparingInt(entry -> -entry.stack().getCount());

	/**
	 * Decides where everything should end up.
	 *
	 * @param chests every slot of each chest
	 */
	static Plan plan(List<List<ItemStack>> chests, Categories categories) {
		List<ItemStack> originals = new ArrayList<>();
		for (List<ItemStack> chest : chests) {
			for (ItemStack stack : chest) {
				if (!stack.isEmpty()) {
					originals.add(stack.copy());
				}
			}
		}

		List<Entry> entries = new ArrayList<>();
		for (ItemStack stack : merge(originals)) {
			entries.add(new Entry(categories.of(stack.getItem()), stack));
		}
		entries.sort(ORDER);

		ItemStack[][] plan = new ItemStack[chests.size()][];
		for (int i = 0; i < plan.length; i++) {
			plan[i] = new ItemStack[chests.get(i).size()];
			Arrays.fill(plan[i], ItemStack.EMPTY);
		}
		Map<Integer, CategoryReport> reports = new LinkedHashMap<>();
		int chest = 0;
		int slot = 0;
		int free = chests.stream().mapToInt(List::size).sum();
		int category = -1;
		int lastChest = -1;
		for (int i = 0; i < entries.size(); i++) {
			Entry entry = entries.get(i);
			boolean newCategory = entry.slot().category() != category;
			category = entry.slot().category();
			// Give a new category its own chest, unless that would leave too little room for the rest.
			if (newCategory && slot > 0) {
				int left = plan[chest].length - slot;
				if (entries.size() - i <= free - left) {
					free -= left;
					chest++;
					slot = 0;
				}
			}
			plan[chest][slot] = entry.stack();
			CategoryReport old = reports.getOrDefault(category, new CategoryReport(category, 0, 0));
			boolean newChest = newCategory || chest != lastChest;
			reports.put(category, new CategoryReport(category, old.items() + entry.stack().getCount(),
					old.chests() + (newChest ? 1 : 0)));
			lastChest = chest;
			free--;
			if (++slot == plan[chest].length) {
				chest++;
				slot = 0;
			}
		}

		long before = originals.stream().mapToLong(ItemStack::getCount).sum();
		long after = entries.stream().mapToLong(entry -> entry.stack().getCount()).sum();
		if (before != after) {
			throw new IllegalStateException("Sort plan has " + after + " items, expected " + before);
		}
		return new Plan(plan, new Report(before, chests.size(), List.copyOf(reports.values())));
	}

	/** Combines partial stacks of identical items. Never returns more stacks than it was given. */
	private static List<ItemStack> merge(List<ItemStack> stacks) {
		Map<Item, List<Variant>> variants = new HashMap<>();
		List<ItemStack> merged = new ArrayList<>();
		for (ItemStack stack : stacks) {
			// Splitting an oversized stack could need more slots than the chests have.
			if (stack.getCount() > stack.getMaxStackSize()) {
				merged.add(stack);
				continue;
			}
			List<Variant> sameItem = variants.computeIfAbsent(stack.getItem(), item -> new ArrayList<>());
			Variant variant = sameItem.stream()
					.filter(candidate -> ItemStack.isSameItemSameComponents(candidate.template, stack))
					.findFirst()
					.orElseGet(() -> {
						Variant created = new Variant(stack);
						sameItem.add(created);
						return created;
					});
			variant.count += stack.getCount();
		}
		for (List<Variant> sameItem : variants.values()) {
			for (Variant variant : sameItem) {
				int max = variant.template.getMaxStackSize();
				for (long left = variant.count; left > 0; left -= max) {
					merged.add(variant.template.copyWithCount((int) Math.min(left, max)));
				}
			}
		}
		return merged;
	}
}
