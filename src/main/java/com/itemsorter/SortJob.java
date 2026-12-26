package com.itemsorter;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalComposite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One run of /sort, done the way a player would: walk to every chest and look into it, work out where
 * everything belongs, then carry items between the chests until each one holds its share.
 */
final class SortJob {
	private enum Step {
		WALK, AIM, OPENING, OPEN, CLOSING
	}

	private static final int TICKS_PER_CLICK = 2;
	private static final int TICKS_TO_LOOK = 4;
	private static final int TICKS_TO_LOAD = 6;
	private static final int TICKS_BETWEEN_CHESTS = 4;
	private static final int OPEN_TIMEOUT = 60;
	private static final int WALK_TIMEOUT = 20 * 60;

	private final Minecraft client;
	private final ClientLevel level;
	private final IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
	private final List<ChestFinder.Chest> chests;
	private final int blocked;
	private int unreachable;
	/** What was in each chest when it was last open; null for a chest that hasn't been read. */
	private final List<List<ItemStack>> contents = new ArrayList<>();
	/** Null while the chests are still being checked. */
	private Sorting.Plan plan;
	private Categories categories;
	/** Inventory slots that were empty at the start and are used to carry items. */
	private final Set<Integer> work = new LinkedHashSet<>();
	/** What those slots held when the last chest was closed. */
	private final Map<Integer, ItemStack> carried = new LinkedHashMap<>();
	private final Set<Integer> stuck = new HashSet<>();
	private final Set<Integer> failed = new HashSet<>();
	private final int[] failures;

	private int current;
	private Step step;
	private int timer;
	private int wait;
	private int idle;
	private boolean retried;
	private int containerId = -1;
	private final Deque<ChestMoves.Click> clicks = new ArrayDeque<>();
	private int moves;
	private float health;
	private Goal goal;
	private final List<Runnable> restoreSettings = new ArrayList<>();
	private boolean finished;

	SortJob(Minecraft client, ChestFinder.Result found) {
		this.client = client;
		this.level = client.level;
		this.chests = new ArrayList<>(found.chests());
		this.blocked = found.blocked();
		this.unreachable = found.unreachable();
		this.failures = new int[chests.size()];
		chests.forEach(chest -> contents.add(null));
		Inventory inventory = client.player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (inventory.getItem(slot).isEmpty()) {
				work.add(slot);
				carried.put(slot, ItemStack.EMPTY);
			}
		}
		health = client.player.getHealth();
	}

	boolean canCarry() {
		return !work.isEmpty();
	}

	int freeSlots() {
		return work.size();
	}

	void start() {
		baritone.getPathingBehavior().cancelEverything();
		Settings settings = BaritoneAPI.getSettings();
		// A storage room must not be dug through or built in, and the camera should follow the walking.
		set(settings.allowBreak, false);
		set(settings.allowPlace, false);
		set(settings.allowParkour, false);
		set(settings.allowParkourPlace, false);
		set(settings.allowWaterBucketFall, false);
		set(settings.allowInventory, false);
		set(settings.freeLook, false);
		visit(0);
	}

	private <T> void set(Settings.Setting<T> setting, T value) {
		T old = setting.value;
		setting.value = value;
		restoreSettings.add(() -> setting.value = old);
	}

	boolean finished() {
		return finished;
	}

	void tick() {
		LocalPlayer player = client.player;
		if (player == null || client.level != level) {
			end();
			return;
		}
		if (client.isPaused()) {
			return;
		}
		if (player.getHealth() < health || player.isDeadOrDying()) {
			stop("you took damage");
			return;
		}
		health = player.getHealth();
		if (wait > 0) {
			wait--;
			return;
		}
		timer++;
		switch (step) {
			case WALK -> walk(player);
			case AIM -> aim(player);
			case OPENING -> opening(player);
			case OPEN -> open(player);
			case CLOSING -> close(player);
		}
	}

	/** Stops early. Anything being carried stays in the inventory. */
	void stop(String reason) {
		if (finished) {
			return;
		}
		LocalPlayer player = client.player;
		if (player != null && client.level == level && isOurMenu(player)) {
			// Finish the move so that nothing is left on the cursor.
			while (!clicks.isEmpty()) {
				click(player, clicks.poll());
			}
			player.closeContainer();
		}
		end();
		int held = carriedItems();
		say("Sorting stopped: " + reason + "."
				+ (held > 0 ? " " + held + " item(s) you were carrying are still in your inventory." : ""));
	}

	private void end() {
		finished = true;
		baritone.getPathingBehavior().cancelEverything();
		restoreSettings.forEach(Runnable::run);
		restoreSettings.clear();
	}

	private void visit(int chest) {
		current = chest;
		retried = false;
		moves = 0;
		goal = null;
		change(Step.WALK);
	}

	private void change(Step next) {
		step = next;
		timer = 0;
		idle = 0;
	}

	private void walk(LocalPlayer player) {
		ChestFinder.Chest chest = chests.get(current);
		if (goal == null) {
			if (player.onGround() && ChestFinder.sight(level, player, player.getEyePosition(), chest.parts(),
					reach(player)) != null) {
				change(Step.AIM);
				return;
			}
			progress((plan == null ? "Checking" : "Sorting") + " chest " + (current + 1) + "/" + chests.size()
					+ ": walking there" + carrying());
			// After a failed try, don't count the block we're already in as good enough.
			List<BlockPos> spots = retried ? chest.standingSpots().stream()
					.filter(spot -> !spot.equals(player.blockPosition())).toList() : chest.standingSpots();
			goal = new GoalComposite((spots.isEmpty() ? chest.standingSpots() : spots).stream()
					.map(GoalBlock::new).toArray(Goal[]::new));
			baritone.getCustomGoalProcess().setGoalAndPath(goal);
			return;
		}
		if (baritone.getCustomGoalProcess().isActive() || baritone.getPathingBehavior().isPathing()) {
			idle = 0;
			if (timer > WALK_TIMEOUT) {
				fail("couldn't walk to it in time");
			}
			return;
		}
		// Baritone has stopped: it arrived, or it found no path.
		if (++idle < 10 || !player.onGround()) {
			if (timer > WALK_TIMEOUT) {
				fail("couldn't walk to it in time");
			}
			return;
		}
		if (ChestFinder.sight(level, player, player.getEyePosition(), chest.parts(), reach(player)) != null) {
			change(Step.AIM);
		} else {
			fail("no path to it");
		}
	}

	private void aim(LocalPlayer player) {
		if (client.gui.screen() != null) {
			return;
		}
		ChestFinder.Chest chest = chests.get(current);
		BlockHitResult hit = ChestFinder.sight(level, player, player.getEyePosition(), chest.parts(), reach(player));
		if (hit == null) {
			fail("can't see it");
			return;
		}
		player.lookAt(EntityAnchorArgument.Anchor.EYES, hit.getLocation());
		if (timer < TICKS_TO_LOOK) {
			return;
		}
		client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
		player.swing(InteractionHand.MAIN_HAND,
				player.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
		change(Step.OPENING);
	}

	private void opening(LocalPlayer player) {
		if (player.containerMenu instanceof ChestMenu menu && client.gui.screen() != null
				&& menu.getRowCount() * 9 == chests.get(current).size()) {
			containerId = menu.containerId;
			change(Step.OPEN);
			wait = TICKS_TO_LOAD;
		} else if (timer > OPEN_TIMEOUT) {
			fail("it wouldn't open");
		}
	}

	private void open(LocalPlayer player) {
		if (!isOurMenu(player)) {
			stop("the chest was closed");
			return;
		}
		ChestFinder.Chest chest = chests.get(current);
		if (timer == 1) {
			// Something picked up off the ground isn't ours to put into the chests.
			work.removeIf(slot -> carried.get(slot).isEmpty() && !player.getInventory().getItem(slot).isEmpty());
		}
		if (plan == null) {
			List<ItemStack> slots = chestSlots(player);
			progress("Checking chest " + (current + 1) + "/" + chests.size() + ": "
					+ slots.stream().mapToInt(ItemStack::getCount).sum() + " items");
			contents.set(current, slots);
			change(Step.CLOSING);
			wait = TICKS_BETWEEN_CHESTS;
			return;
		}
		if (clicks.isEmpty()) {
			List<Integer> menuSlots = work.stream().map(slot -> menuSlot(chest, slot)).toList();
			List<ItemStack> all = player.containerMenu.slots.stream().map(Slot::getItem).toList();
			List<ChestMoves.Click> next = new ChestMoves(all, plan.contents()[current], menuSlots).next();
			// A hopper or another player changing the chest could otherwise keep this going forever.
			if (next.isEmpty() || moves > 500) {
				contents.set(current, chestSlots(player));
				change(Step.CLOSING);
				wait = TICKS_BETWEEN_CHESTS;
				return;
			}
			clicks.addAll(next);
			moves++;
			progress("Sorting chest " + (current + 1) + "/" + chests.size() + carrying());
		}
		click(player, clicks.poll());
		wait = TICKS_PER_CLICK - 1;
	}

	private void close(LocalPlayer player) {
		if (isOurMenu(player)) {
			work.forEach(slot -> carried.put(slot, player.getInventory().getItem(slot).copy()));
			player.closeContainer();
			wait = TICKS_BETWEEN_CHESTS;
			return;
		}
		if (plan == null) {
			checkNext(current + 1);
			return;
		}
		if (moves == 0) {
			stuck.add(current);
		} else {
			stuck.clear();
		}
		sortNext();
	}

	private void fail(String reason) {
		baritone.getPathingBehavior().cancelEverything();
		if (client.player.containerMenu instanceof ChestMenu) {
			client.player.closeContainer();
		}
		if (!retried) {
			retried = true;
			goal = null;
			change(Step.WALK);
			wait = 20;
			return;
		}
		say("Skipping the chest at " + chests.get(current).pos().toShortString() + ": " + reason + ".");
		if (plan == null) {
			// Leave it out of the plan altogether.
			chests.remove(current);
			contents.remove(current);
			unreachable++;
			checkNext(current);
		} else {
			if (++failures[current] >= 2) {
				failed.add(current);
			}
			stuck.add(current);
			sortNext();
		}
	}

	private void checkNext(int next) {
		if (next < chests.size()) {
			visit(next);
			return;
		}
		if (chests.isEmpty()) {
			end();
			say("Nothing sorted: none of the chests could be opened.");
			return;
		}
		categories = new Categories(level);
		plan = Sorting.plan(contents, categories);
		say("Found " + plan.report().items() + " items in " + chests.size() + " chests. Sorting them now..."
				+ (work.size() < 5 ? " (Only " + work.size() + " empty inventory slot(s): this takes more trips.)" : ""));
		sortNext();
	}

	/** Walks to the chest where the most can be done, preferring close ones. */
	private void sortNext() {
		int best = -1;
		double bestScore = Double.NEGATIVE_INFINITY;
		Vec3 position = client.player.position();
		for (int chest = 0; chest < chests.size(); chest++) {
			if (stuck.contains(chest) || failed.contains(chest) || isDone(chest)) {
				continue;
			}
			int useful = useful(chest);
			if (useful == 0) {
				continue;
			}
			double score = useful * 8 - Math.sqrt(chests.get(chest).pos().distToCenterSqr(position));
			if (score > bestScore) {
				best = chest;
				bestScore = score;
			}
		}
		if (best < 0) {
			end();
			report();
		} else {
			visit(best);
		}
	}

	private boolean isDone(int chest) {
		List<ItemStack> slots = contents.get(chest);
		ItemStack[] wanted = plan.contents()[chest];
		for (int slot = 0; slot < wanted.length; slot++) {
			if (!ItemStack.matches(slots.get(slot), wanted[slot])) {
				return false;
			}
		}
		return true;
	}

	/** Roughly how many stacks a visit to the chest would move. */
	private int useful(int chest) {
		List<ItemStack> slots = contents.get(chest);
		ItemStack[] wanted = plan.contents()[chest];
		List<ItemStack> held = work.stream().map(carried::get).filter(stack -> !stack.isEmpty()).toList();
		int free = work.size() - held.size();
		int deliveries = 0;
		for (ItemStack stack : held) {
			for (int slot = 0; slot < wanted.length; slot++) {
				if (ChestMoves.same(stack, wanted[slot]) && !ItemStack.matches(slots.get(slot), wanted[slot])) {
					deliveries++;
					break;
				}
			}
		}
		int pickups = 0;
		int swaps = 0;
		for (int slot = 0; slot < wanted.length; slot++) {
			ItemStack present = slots.get(slot);
			if (present.isEmpty() || ItemStack.matches(present, wanted[slot])) {
				continue;
			}
			if (!ChestMoves.same(present, wanted[slot]) || present.getCount() > wanted[slot].getCount()) {
				pickups++;
			}
			for (ItemStack target : wanted) {
				if (ChestMoves.same(present, target)) {
					swaps = 1;
					break;
				}
			}
		}
		return deliveries + Math.min(pickups, free + deliveries) + swaps;
	}

	private void report() {
		long done = 0;
		for (int chest = 0; chest < chests.size(); chest++) {
			if (isDone(chest)) {
				done++;
			}
		}
		Sorting.Report report = plan.report();
		if (done == chests.size()) {
			say("Sorted " + report.items() + " items across " + report.chests() + " chests.");
			for (Sorting.CategoryReport category : report.categories()) {
				say(Component.literal("  ").append(categories.name(category.category()))
						.append(": " + category.items() + " items in " + category.chests() + " chest(s)"));
			}
		} else {
			say("Sorted " + done + " of " + chests.size() + " chests. The others couldn't be finished, "
					+ "probably because items changed or a chest was out of reach. Run /sort again.");
		}
		int held = carriedItems();
		if (held > 0) {
			say(held + " item(s) couldn't be put away and are still in your inventory. "
					+ "Put them in any chest and run /sort again.");
		}
		if (blocked > 0) {
			say("Left " + blocked + " chest(s) with a block on top alone.");
		}
		if (unreachable > 0) {
			say("Couldn't reach " + unreachable + " chest(s).");
		}
	}

	private int carriedItems() {
		if (client.player == null) {
			return 0;
		}
		return work.stream().mapToInt(slot -> client.player.getInventory().getItem(slot).getCount()).sum();
	}

	private String carrying() {
		long stacks = work.stream().filter(slot -> !client.player.getInventory().getItem(slot).isEmpty()).count();
		return stacks == 0 ? "" : " (carrying " + stacks + " stack(s))";
	}

	private boolean isOurMenu(LocalPlayer player) {
		return player.containerMenu instanceof ChestMenu menu && menu.containerId == containerId
				&& client.gui.screen() != null;
	}

	private List<ItemStack> chestSlots(LocalPlayer player) {
		return player.containerMenu.slots.subList(0, chests.get(current).size()).stream()
				.map(slot -> slot.getItem().copy()).toList();
	}

	/** Where an inventory slot is on the chest screen: after the chest, main inventory first, then hotbar. */
	private static int menuSlot(ChestFinder.Chest chest, int inventorySlot) {
		return chest.size() + (inventorySlot < 9 ? 27 + inventorySlot : inventorySlot - 9);
	}

	private void click(LocalPlayer player, ChestMoves.Click click) {
		client.gameMode.handleContainerInput(containerId, click.slot(), click.button(), ContainerInput.PICKUP, player);
	}

	/** A little less than the normal reach, to stay clear of the server's limit. */
	private static double reach(LocalPlayer player) {
		return player.blockInteractionRange() - 0.1;
	}

	private void progress(String message) {
		client.player.sendOverlayMessage(Component.literal(message));
	}

	private void say(String message) {
		say(Component.literal(message));
	}

	private void say(Component message) {
		if (client.player != null) {
			client.player.sendSystemMessage(message);
		}
	}
}
