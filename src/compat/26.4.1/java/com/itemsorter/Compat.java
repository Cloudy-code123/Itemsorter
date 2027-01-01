package com.itemsorter;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/** Calls that differ between Minecraft versions. This is the 26.4.1 copy. */
final class Compat {
	private Compat() {
	}

	static void init() {
	}

	static void swing(LocalPlayer player) {
		player.swing(InteractionHand.MAIN_HAND,
				player.getItemInHand(InteractionHand.MAIN_HAND).getInteractAnimation(), false);
	}
}
