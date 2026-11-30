package net.season6.wide_hotbar.client;

import org.jspecify.annotations.Nullable;

/** Implemented by the inventory screens that show hotbar slots 10-15: the panel's current layout (null = none). */
public interface WingHolder {
	HotbarWing.@Nullable Layout wide_hotbar$getWing();
}
