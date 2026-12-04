package com.deleye.headandheartthing.mixin;

import com.deleye.headandheartthing.HeadAndHeartThing;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CraftingMenu.class)
public abstract class CraftingMenuMixin {
	@Inject(method = "slotChangedCraftingGrid", at = @At("TAIL"))
	private static void headAndHeart$disableRevivalHeartRecipe(
			AbstractContainerMenu menu,
			ServerLevel level,
			Player player,
			CraftingContainer input,
			ResultContainer result,
			RecipeHolder<?> recipe,
			CallbackInfo callback
	) {
		if (recipe != null
				&& recipe.id().location().equals(ResourceLocation.fromNamespaceAndPath(HeadAndHeartThing.MOD_ID, "revival_heart"))
				&& !level.getServer().getGameRules().getBoolean(HeadAndHeartThing.RULE_REVIVAL_HEART_ENABLED)) {
			result.setItem(0, ItemStack.EMPTY);
		}
	}
}
