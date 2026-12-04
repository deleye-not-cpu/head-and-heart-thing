package com.deleye.headandheartthing.mixin;

import com.deleye.headandheartthing.HeadAndHeartThing;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin {
	@Inject(method = "setRemoved", at = @At("TAIL"))
	private void headAndHeart$returnWhenDestroyed(CallbackInfo callback) {
		BlockEntity blockEntity = (BlockEntity) (Object) this;
		if (blockEntity instanceof SkullBlockEntity skull) {
			HeadAndHeartThing.returnDestroyedUnbanHead(skull.getLevel(), skull);
		}
	}
}
