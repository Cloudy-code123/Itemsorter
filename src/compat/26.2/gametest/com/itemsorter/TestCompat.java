package com.itemsorter;

import net.minecraft.world.item.component.BundleContents;

/** Test calls that differ between Minecraft versions. This is the 26.2 copy. */
final class TestCompat {
	private TestCompat() {
	}

	static BundleContents.Mutable emptyBundle() {
		return new BundleContents.Mutable(BundleContents.EMPTY);
	}
}
