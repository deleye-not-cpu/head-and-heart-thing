package com.deleye.headandheartthing.mixin;

import com.deleye.headandheartthing.HeadAndHeartThing;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuMixin {
	@Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
	private void headAndHeart$blockDisabledRevivalHeartTake(int slotId, int button, ClickType clickType, Player player, CallbackInfo callback) {
		if (slotId != 0
				|| !((Object) this instanceof CraftingMenu menu)
				|| player.getServer() == null
				|| player.getServer().getGameRules().getBoolean(HeadAndHeartThing.RULE_REVIVAL_HEART_ENABLED)) return;

		ItemStack result = menu.getSlot(0).getItem();
		if (HeadAndHeartThing.isRevivalHeart(result)) {
			menu.getSlot(0).set(ItemStack.EMPTY);
			callback.cancel();
		}
	}
}
