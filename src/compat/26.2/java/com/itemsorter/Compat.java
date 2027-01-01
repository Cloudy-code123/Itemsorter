package com.itemsorter;

import baritone.api.BaritoneAPI;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;

/** Calls that differ between Minecraft versions. This is the 26.2 copy. */
final class Compat {
	private Compat() {
	}

	/**
	 * Baritone 1.19.0 never stops its background threads, so Minecraft 26.2 reports a crash when you quit.
	 * Stop them once the game thread has finished.
	 */
	static void init() {
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			Thread game = Thread.currentThread();
			Thread stopper = new Thread(() -> {
				try {
					game.join();
					stopBaritoneThreads();
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}, "itemsorter-stop-baritone");
			stopper.setDaemon(true);
			stopper.start();
		});
	}

	private static void stopBaritoneThreads() {
		// The thread pool isn't part of Baritone's API and its method name is obfuscated.
		for (Method method : BaritoneAPI.getProvider().getPrimaryBaritone().getClass().getMethods()) {
			if (Modifier.isStatic(method.getModifiers()) && method.getReturnType() == Executor.class
					&& method.getParameterCount() == 0) {
				try {
					((ExecutorService) method.invoke(null)).shutdownNow();
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException("Couldn't stop Baritone's threads", e);
				}
			}
		}
	}

	static void swing(LocalPlayer player) {
		player.swing(InteractionHand.MAIN_HAND);
	}
}
