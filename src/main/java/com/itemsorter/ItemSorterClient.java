package com.itemsorter;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class ItemSorterClient implements ClientModInitializer {
	private static final int DEFAULT_RADIUS = 5;
	private static SortJob job;

	@Override
	public void onInitializeClient() {
		Compat.init();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registries) -> dispatcher.register(
				ClientCommands.literal("sort")
						.executes(context -> sort(DEFAULT_RADIUS))
						.then(ClientCommands.argument("chunks", IntegerArgumentType.integer(1, 8))
								.executes(context -> sort(IntegerArgumentType.getInteger(context, "chunks"))))
						.then(ClientCommands.literal("stop")
								.executes(context -> stop()))));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (job != null) {
				job.tick();
				if (job.finished()) {
					job = null;
				}
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			if (job != null) {
				job.stop("you left the world");
				job = null;
			}
		});
	}

	public static boolean isSorting() {
		return job != null;
	}

	private static int sort(int radius) {
		Minecraft client = Minecraft.getInstance();
		if (job != null) {
			say("Already sorting. Use /sort stop first.");
			return 0;
		}
		if (client.player.isSpectator()) {
			say("Spectators can't open chests.");
			return 0;
		}
		ChestFinder.Result found = ChestFinder.find(client.level, client.player, radius);
		if (found.chests().isEmpty()) {
			say("No chests you can reach within " + radius + " chunk(s)."
					+ (found.blocked() > 0 ? " " + found.blocked() + " have a block on top." : ""));
			return 0;
		}
		SortJob created = new SortJob(client, found);
		if (!created.canCarry()) {
			say("Empty at least one inventory slot first; the sorter carries items in empty slots.");
			return 0;
		}
		say("Checking " + found.chests().size() + " chest(s), using " + created.freeSlots()
				+ " empty inventory slot(s). Type /sort stop to stop.");
		job = created;
		job.start();
		return found.chests().size();
	}

	private static int stop() {
		if (job == null) {
			say("Nothing is being sorted.");
			return 0;
		}
		job.stop("you asked to");
		job = null;
		return 1;
	}

	private static void say(String message) {
		Minecraft.getInstance().player.sendSystemMessage(Component.literal(message));
	}
}
