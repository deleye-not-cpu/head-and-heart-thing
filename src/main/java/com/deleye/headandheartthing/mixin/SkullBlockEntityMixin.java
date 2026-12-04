package com.deleye.headandheartthing.mixin;

import com.deleye.headandheartthing.UnbanHeadData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkullBlockEntity.class)
public abstract class SkullBlockEntityMixin implements UnbanHeadData {
	@Unique private String headAndHeart$ownerId = "";
	@Unique private String headAndHeart$killerId = "";
	@Unique private boolean headAndHeart$returned;

	@Override
	public void headAndHeart$setIds(String ownerId, String killerId) {
		this.headAndHeart$ownerId = ownerId;
		this.headAndHeart$killerId = killerId;
	}

	@Override
	public String headAndHeart$getOwnerId() {
		return headAndHeart$ownerId;
	}

	@Override
	public String headAndHeart$getKillerId() {
		return headAndHeart$killerId;
	}

	@Override
	public void headAndHeart$markReturned() {
		this.headAndHeart$returned = true;
	}

	@Override
	public boolean headAndHeart$wasReturned() {
		return headAndHeart$returned;
	}

	@Inject(method = "saveAdditional", at = @At("TAIL"))
	private void headAndHeart$save(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
		if (!headAndHeart$ownerId.isEmpty()) tag.putString("HeadAndHeartOwner", headAndHeart$ownerId);
		if (!headAndHeart$killerId.isEmpty()) tag.putString("HeadAndHeartKiller", headAndHeart$killerId);
	}

	@Inject(method = "loadAdditional", at = @At("TAIL"))
	private void headAndHeart$load(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
		headAndHeart$ownerId = tag.getString("HeadAndHeartOwner").orElse("");
		headAndHeart$killerId = tag.getString("HeadAndHeartKiller").orElse("");
	}
}
