package com.itemsorter;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decides which mouse clicks to make in an open chest screen. Slots are the screen's slots: first the chest,
 * then the player's inventory. Each call returns the clicks for one move, which always leaves the cursor empty.
 */
final class ChestMoves {
	/** @param button 0 for a left click, 1 for a right click */
	record Click(int slot, int button) {
	}

	private record Source(int slot, int available) {
	}

	private final List<ItemStack> slots;
	private final ItemStack[] target;
	/** The inventory slots that may be used to carry items. */
	private final List<Integer> work;

	ChestMoves(List<ItemStack> slots, ItemStack[] target, List<Integer> work) {
		this.slots = slots;
		this.target = target;
		this.work = work;
	}

	/** @return the clicks of the next useful move, or nothing when there is no more to do in this chest */
	List<Click> next() {
		// Put items where they belong.
		for (int slot = 0; slot < target.length; slot++) {
			if (need(slot) > 0 && (slots.get(slot).isEmpty() || same(slots.get(slot), target[slot]))) {
				Source source = source(target[slot], slot);
				if (source != null) {
					int amount = Math.min(Math.min(need(slot), source.available()), room(slot, slots.get(source.slot())));
					if (amount > 0) {
						return transfer(source.slot(), slot, amount);
					}
				}
			}
		}
		// Make space for an item that belongs in an occupied slot.
		for (int slot = 0; slot < target.length; slot++) {
			ItemStack occupant = slots.get(slot);
			if (need(slot) == 0 || occupant.isEmpty() || same(occupant, target[slot])) {
				continue;
			}
			Source source = source(target[slot], slot);
			if (source == null) {
				continue;
			}
			for (int spare : work) {
				if (room(spare, occupant) >= occupant.getCount()) {
					return transfer(slot, spare, occupant.getCount());
				}
			}
			ItemStack incoming = slots.get(source.slot());
			if (source.available() == incoming.getCount()) {
				// Swapped with a right click: a left click with or onto a bundle would put the other item inside it.
				return List.of(new Click(source.slot(), 0), new Click(slot, 1), new Click(source.slot(), 0));
			}
			for (int empty = 0; empty < target.length; empty++) {
				if (slots.get(empty).isEmpty()) {
					return transfer(slot, empty, occupant.getCount());
				}
			}
		}
		// Take out what belongs somewhere else.
		for (int slot = 0; slot < target.length; slot++) {
			if (wrong(slot) > 0) {
				for (int spare : work) {
					if (!slots.get(spare).isEmpty() && room(spare, slots.get(slot)) > 0) {
						return transfer(slot, spare, Math.min(wrong(slot), room(spare, slots.get(slot))));
					}
				}
				for (int spare : work) {
					if (slots.get(spare).isEmpty()) {
						return transfer(slot, spare, wrong(slot));
					}
				}
			}
		}
		return List.of();
	}

	/** How many more of its planned item a chest slot needs. */
	private int need(int slot) {
		return target[slot].getCount() - right(slot);
	}

	/** How many items in a chest slot don't belong there. */
	private int wrong(int slot) {
		return slots.get(slot).getCount() - right(slot);
	}

	private int right(int slot) {
		return same(slots.get(slot), target[slot]) ? Math.min(slots.get(slot).getCount(), target[slot].getCount()) : 0;
	}

	private Source source(ItemStack wanted, int except) {
		for (int slot = 0; slot < target.length; slot++) {
			if (slot != except && wrong(slot) > 0 && same(slots.get(slot), wanted)) {
				return new Source(slot, wrong(slot));
			}
		}
		for (int slot : work) {
			if (same(slots.get(slot), wanted)) {
				return new Source(slot, slots.get(slot).getCount());
			}
		}
		return null;
	}

	/** How many of {@code stack} can still be put into the slot. */
	private int room(int slot, ItemStack stack) {
		ItemStack present = slots.get(slot);
		if (present.isEmpty()) {
			return Math.max(stack.getMaxStackSize(), stack.getCount());
		}
		return same(present, stack) ? Math.max(0, present.getMaxStackSize() - present.getCount()) : 0;
	}

	/** Moves {@code amount} items onto an empty slot or a stack of the same item, with as few clicks as possible. */
	private List<Click> transfer(int from, int to, int amount) {
		int count = slots.get(from).getCount();
		if (amount == count) {
			return List.of(new Click(from, 0), new Click(to, 0));
		}
		List<Click> clicks = new ArrayList<>();
		clicks.add(new Click(from, 0));
		if (amount <= count - amount) {
			clicks.addAll(Collections.nCopies(amount, new Click(to, 1)));
			clicks.add(new Click(from, 0));
		} else {
			clicks.addAll(Collections.nCopies(count - amount, new Click(from, 1)));
			clicks.add(new Click(to, 0));
		}
		return clicks;
	}

	static boolean same(ItemStack first, ItemStack second) {
		return !first.isEmpty() && !second.isEmpty() && ItemStack.isSameItemSameComponents(first, second);
	}
}
