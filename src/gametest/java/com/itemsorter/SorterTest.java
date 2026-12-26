package com.itemsorter;

import baritone.api.BaritoneAPI;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Plays /sort in a real world: Baritone walks, the player opens chests and clicks items around. */
public class SorterTest implements FabricClientGameTest {
	private static final List<Item> ITEMS = List.of(Items.STONE, Items.COBBLESTONE, Items.OAK_LOG, Items.OAK_PLANKS,
			Items.DIRT, Items.SAND, Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.BREAD, Items.APPLE,
			Items.COOKED_BEEF, Items.DIAMOND_SWORD, Items.IRON_PICKAXE, Items.BOW, Items.ARROW, Items.REDSTONE,
			Items.REPEATER, Items.HOPPER, Items.TORCH, Items.WOOL.white(), Items.WOOL.red(), Items.ENDER_PEARL,
			Items.BUCKET, Items.LAVA_BUCKET, Items.SHIELD, Items.BONE_MEAL, Items.WHEAT_SEEDS, Items.GLASS,
			Items.SKELETON_SPAWN_EGG);

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			context.waitTicks(60);
			server.runCommand("gamemode survival @a");
			server.runCommand("time set noon");
			BlockPos origin = context.computeOnClient(client -> client.player.blockPosition());

			mixedChests(context, server, origin);
			fullChestsAndOneFreeSlot(context, server, origin);
			stopHalfway(context, server, origin);
		}
	}

	private void mixedChests(ClientGameTestContext context, TestServerContext server, BlockPos origin) {
		clear(server, origin);
		List<BlockPos> blocks = new ArrayList<>();
		blocks.add(chest(server, origin, 0, 0, 6, "chest"));
		blocks.add(chest(server, origin, 2, 0, 6, "chest[facing=north,type=left]"));
		blocks.add(chest(server, origin, 3, 0, 6, "chest[facing=north,type=right]"));
		blocks.add(chest(server, origin, 6, 0, 6, "chest"));
		blocks.add(chest(server, origin, 6, 1, 6, "chest"));
		blocks.add(chest(server, origin, 8, 0, 6, "trapped_chest"));
		blocks.add(chest(server, origin, 10, 0, 6, "copper_chest"));
		// These are behind a wall, so the player has to walk around it.
		server.runCommand("fill " + at(origin, -8, 0, -5) + " " + at(origin, 8, 2, -5) + " minecraft:stone_bricks");
		blocks.add(chest(server, origin, -2, 0, -7, "chest"));
		blocks.add(chest(server, origin, 2, 0, -7, "chest"));
		blocks.add(chest(server, origin, 2, 0, -10, "chest"));
		// Far enough to be a separate storage area.
		blocks.add(chest(server, origin, -20, 0, 3, "chest"));

		server.runOnServer(minecraft -> {
			Random random = new Random(1);
			for (BlockPos pos : blocks) {
				ChestBlockEntity chest = (ChestBlockEntity) minecraft.overworld().getBlockEntity(pos);
				for (int slot = 0; slot < 27; slot++) {
					if (random.nextInt(3) == 0) {
						chest.setItem(slot, randomStack(random));
					}
				}
			}
			ChestBlockEntity first = (ChestBlockEntity) minecraft.overworld().getBlockEntity(blocks.getFirst());
			ItemStack bundle = new ItemStack(Items.BUNDLE);
			BundleContents.Mutable inside = new BundleContents.Mutable();
			inside.tryInsert(new ItemStack(Items.FLINT, 12));
			bundle.set(DataComponents.BUNDLE_CONTENTS, inside.toImmutable());
			first.setItem(5, bundle);
			ItemStack named = new ItemStack(Items.STONE, 7);
			named.set(DataComponents.CUSTOM_NAME, Component.literal("Special"));
			first.setItem(6, named);

			Inventory inventory = player(minecraft.overworld()).getInventory();
			inventory.setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
			inventory.setItem(1, new ItemStack(Items.DIRT, 10));
			inventory.setItem(20, new ItemStack(Items.BREAD, 3));
		});
		context.waitTicks(20);

		List<ItemStack> own = inventory(server);
		int chests = sortAndVerify(context, server, "mixed", blocks);
		check(chests == 10, "expected 10 chests, found " + chests);
		checkSameInventory(own, inventory(server));
		for (int x = -8; x <= 8; x++) {
			for (int y = 0; y <= 2; y++) {
				BlockPos wall = origin.offset(x, y, -5);
				check(server.computeOnServer(minecraft -> !minecraft.overworld().getBlockState(wall).isAir()),
						"wall was broken at " + wall);
			}
		}
		context.takeScreenshot("after-mixed");
	}

	private void fullChestsAndOneFreeSlot(ClientGameTestContext context, TestServerContext server, BlockPos origin) {
		clear(server, origin);
		List<BlockPos> blocks = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			blocks.add(chest(server, origin, i * 2 - 3, 0, 4, "chest"));
		}
		server.runOnServer(minecraft -> {
			Random random = new Random(7);
			List<Item> unstackable = List.of(Items.DIAMOND_SWORD, Items.IRON_PICKAXE, Items.BOW, Items.SHIELD,
					Items.LAVA_BUCKET, Items.BUNDLE);
			for (BlockPos pos : blocks) {
				ChestBlockEntity chest = (ChestBlockEntity) minecraft.overworld().getBlockEntity(pos);
				for (int slot = 0; slot < 27; slot++) {
					chest.setItem(slot, new ItemStack(unstackable.get(random.nextInt(unstackable.size()))));
				}
			}
			Inventory inventory = player(minecraft.overworld()).getInventory();
			for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
				inventory.setItem(slot, slot == 13 ? ItemStack.EMPTY : new ItemStack(Items.DIRT, 64));
			}
		});
		context.waitTicks(20);

		List<ItemStack> own = inventory(server);
		sortAndVerify(context, server, "full", blocks);
		checkSameInventory(own, inventory(server));
	}

	private void stopHalfway(ClientGameTestContext context, TestServerContext server, BlockPos origin) {
		clear(server, origin);
		List<BlockPos> blocks = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			blocks.add(chest(server, origin, i * 3 - 4, 0, 5, "chest"));
		}
		server.runOnServer(minecraft -> {
			Random random = new Random(3);
			for (BlockPos pos : blocks) {
				ChestBlockEntity chest = (ChestBlockEntity) minecraft.overworld().getBlockEntity(pos);
				for (int slot = 0; slot < 27; slot++) {
					chest.setItem(slot, randomStack(random));
				}
			}
			player(minecraft.overworld()).getInventory().clearContent();
		});
		context.waitTicks(20);

		Map<String, Integer> before = count(server, blocks);
		boolean allowBreak = BaritoneAPI.getSettings().allowBreak.value;
		start(context);
		context.waitFor(client -> !client.player.containerMenu.getCarried().isEmpty()
				&& client.gui.screen() != null, 20 * 120);
		context.takeScreenshot("sorting");
		context.runOnClient(client -> client.player.connection.sendCommand("sort stop"));
		context.waitTicks(20);

		check(!context.computeOnClient(client -> ItemSorterClient.isSorting()), "still sorting after stop");
		check(context.computeOnClient(client -> client.gui.screen() == null), "chest still open after stop");
		check(server.computeOnServer(minecraft -> player(minecraft.overworld()).containerMenu.getCarried().isEmpty()),
				"item left on the cursor");
		check(BaritoneAPI.getSettings().allowBreak.value == allowBreak, "Baritone settings weren't restored");
		Map<String, Integer> after = count(server, blocks);
		for (ItemStack stack : inventory(server)) {
			add(after, stack);
		}
		check(before.equals(after), "items changed by stopping: " + before + " -> " + after);
	}

	private static void start(ClientGameTestContext context) {
		context.runOnClient(client -> client.player.connection.sendCommand("sort"));
		context.waitTick();
		check(context.computeOnClient(client -> ItemSorterClient.isSorting()), "sorting didn't start");
	}

	/** Runs /sort and checks on the server that the chests hold exactly the planned layout. */
	private static int sortAndVerify(ClientGameTestContext context, TestServerContext server, String name,
			List<BlockPos> blocks) {
		Map<String, Integer> before = count(server, blocks);
		List<List<BlockPos>> order = context.computeOnClient(client ->
				ChestFinder.find(client.level, client.player, 5).chests().stream().map(ChestFinder.Chest::parts).toList());
		start(context);
		int ticks = context.waitFor(client -> !ItemSorterClient.isSorting(), 20 * 600);
		context.waitTicks(10);
		System.out.println("[itemsorter-test] " + name + ": sorted in " + ticks + " ticks");

		Map<String, Integer> after = count(server, blocks);
		check(before.equals(after), name + ": items changed: " + before + " -> " + after);
		String problem = server.computeOnServer(minecraft -> {
			ServerLevel level = minecraft.overworld();
			List<List<ItemStack>> contents = order.stream().map(parts -> parts.stream().flatMap(pos -> {
				ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(pos);
				return java.util.stream.IntStream.range(0, 27).mapToObj(slot -> chest.getItem(slot).copy());
			}).toList()).toList();
			Sorting.Plan plan = Sorting.plan(contents, new Categories(level));
			for (int chest = 0; chest < contents.size(); chest++) {
				for (int slot = 0; slot < contents.get(chest).size(); slot++) {
					ItemStack actual = contents.get(chest).get(slot);
					ItemStack wanted = plan.contents()[chest][slot];
					if (!ItemStack.matches(actual, wanted)) {
						return "chest " + order.get(chest).getFirst() + " slot " + slot + " has " + actual
								+ " instead of " + wanted;
					}
				}
			}
			return "";
		});
		check(problem.isEmpty(), name + ": " + problem);
		check(server.computeOnServer(minecraft -> player(minecraft.overworld()).containerMenu.getCarried().isEmpty()),
				name + ": item left on the cursor");
		return order.size();
	}

	private static void clear(TestServerContext server, BlockPos origin) {
		server.runCommand("fill " + at(origin, -24, 0, -14) + " " + at(origin, 15, 3, 15) + " minecraft:air");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runCommand("tp @a " + at(origin, 0, 0, 0));
		server.runOnServer(minecraft -> player(minecraft.overworld()).getInventory().clearContent());
	}

	private static BlockPos chest(TestServerContext server, BlockPos origin, int x, int y, int z, String block) {
		server.runCommand("setblock " + at(origin, x, y, z) + " minecraft:" + block);
		return origin.offset(x, y, z);
	}

	private static String at(BlockPos origin, int x, int y, int z) {
		return (origin.getX() + x) + " " + (origin.getY() + y) + " " + (origin.getZ() + z);
	}

	private static ItemStack randomStack(Random random) {
		Item item = ITEMS.get(random.nextInt(ITEMS.size()));
		ItemStack stack = new ItemStack(item);
		stack.setCount(1 + random.nextInt(stack.getMaxStackSize()));
		return stack;
	}

	private static ServerPlayer player(ServerLevel level) {
		return level.getServer().getPlayerList().getPlayers().getFirst();
	}

	private static List<ItemStack> inventory(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			Inventory inventory = player(minecraft.overworld()).getInventory();
			return java.util.stream.IntStream.range(0, Inventory.INVENTORY_SIZE)
					.mapToObj(slot -> inventory.getItem(slot).copy()).toList();
		});
	}

	private static void checkSameInventory(List<ItemStack> before, List<ItemStack> after) {
		for (int slot = 0; slot < before.size(); slot++) {
			check(ItemStack.matches(before.get(slot), after.get(slot)), "inventory slot " + slot + " was "
					+ before.get(slot) + " and is now " + after.get(slot));
		}
	}

	private static Map<String, Integer> count(TestServerContext server, List<BlockPos> blocks) {
		return server.computeOnServer(minecraft -> {
			Map<String, Integer> counts = new HashMap<>();
			for (BlockPos pos : blocks) {
				ChestBlockEntity chest = (ChestBlockEntity) minecraft.overworld().getBlockEntity(pos);
				for (int slot = 0; slot < 27; slot++) {
					add(counts, chest.getItem(slot));
				}
			}
			return counts;
		});
	}

	private static void add(Map<String, Integer> counts, ItemStack stack) {
		if (!stack.isEmpty()) {
			counts.merge(stack.getItem() + " " + stack.getComponentsPatch(), stack.getCount(), Integer::sum);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
