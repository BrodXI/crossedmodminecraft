package com.branrod.crossednomad.registry;

import com.branrod.crossednomad.CrossedNomad;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModItems {
	public static final Item SCATTERED_CROSSED_SPAWN_EGG = Registry.register(
			Registries.ITEM,
			id("scattered_crossed_spawn_egg"),
			new SpawnEggItem(ModEntities.SCATTERED_CROSSED, 0x4B4A43, 0x8D1515, new Item.Settings()));
	public static final Item PACK_CROSSED_SPAWN_EGG = Registry.register(
			Registries.ITEM,
			id("pack_crossed_spawn_egg"),
			new SpawnEggItem(ModEntities.PACK_CROSSED, 0x3B403A, 0xAA2929, new Item.Settings()));
	public static final Item HUNTER_CROSSED_SPAWN_EGG = Registry.register(
			Registries.ITEM,
			id("hunter_crossed_spawn_egg"),
			new SpawnEggItem(ModEntities.HUNTER_CROSSED, 0x242821, 0xC34D28, new Item.Settings()));
	public static final Item NAMED_CREW_CROSSED_SPAWN_EGG = Registry.register(
			Registries.ITEM,
			id("named_crew_crossed_spawn_egg"),
			new SpawnEggItem(ModEntities.NAMED_CREW_CROSSED, 0x181716, 0xD8B14A, new Item.Settings()));

	private ModItems() {
	}

	public static void register() {
		ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> {
			entries.add(SCATTERED_CROSSED_SPAWN_EGG);
			entries.add(PACK_CROSSED_SPAWN_EGG);
			entries.add(HUNTER_CROSSED_SPAWN_EGG);
			entries.add(NAMED_CREW_CROSSED_SPAWN_EGG);
		});
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}
}
