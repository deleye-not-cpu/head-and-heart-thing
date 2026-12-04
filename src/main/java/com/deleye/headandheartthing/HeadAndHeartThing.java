package com.deleye.headandheartthing;

import com.mojang.authlib.GameProfile;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import com.deleye.headandheartthing.UnbanHeadData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

public class HeadAndHeartThing implements ModInitializer {
	public static final String MOD_ID = "head-and-heart-thing";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	public static final GameRules.Key<GameRules.BooleanValue> RULE_LOSE_HEART_ON_DEATH =
			GameRuleRegistry.register("hhLoseHeartOnDeath", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));
	public static final GameRules.Key<GameRules.BooleanValue> RULE_REVIVAL_HEART_ENABLED =
			GameRuleRegistry.register("hhRevivalHeart", GameRules.Category.MISC, GameRuleFactory.createBooleanRule(false,
					(server, rule) -> {
						if (!rule.get()) clearZeroHeartBans(server);
					}));
	private static final String HEAD_OWNER_TAG = "head_and_heart_owner";
	private static final String HEART_DYE_TAG = "head_and_heart_heart_dye";
	private static final String REVIVAL_HEART_TAG = "head_and_heart_revival_heart";
	private static final String HEAD_KILLER_TAG = "head_and_heart_killer";
	private static final Map<UUID, List<ItemStack>> PENDING_HEADS = new HashMap<>();
	private static final Map<UUID, String> ZERO_HEART_BANS = new LinkedHashMap<>();
	private static final Set<UUID> PENDING_REVIVALS = new LinkedHashSet<>();
	private static Path revivalDataPath;

	@Override
	public void onInitialize() {
		ServerLivingEntityEvents.AFTER_DEATH.register(HeadAndHeartThing::onDeath);
		ServerTickEvents.END_SERVER_TICK.register(HeadAndHeartThing::deliverPendingHeads);
		UseBlockCallback.EVENT.register(HeadAndHeartThing::onBlockUse);
		PlayerBlockBreakEvents.AFTER.register(HeadAndHeartThing::onBlockBreak);
		UseItemCallback.EVENT.register(HeadAndHeartThing::onItemUse);
		ServerLifecycleEvents.SERVER_STARTED.register(HeadAndHeartThing::loadRevivalData);
		ServerLifecycleEvents.SERVER_STOPPED.register(HeadAndHeartThing::saveRevivalData);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			UUID id = handler.player.getUUID();
			if (PENDING_REVIVALS.remove(id)) {
				AttributeInstance maxHealth = handler.player.getAttribute(Attributes.MAX_HEALTH);
				if (maxHealth != null) maxHealth.setBaseValue(2.0);
				handler.player.setHealth(2.0F);
				handler.player.sendSystemMessage(Component.literal("You were revived with one heart!"));
				saveRevivalData(server);
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
				Commands.literal("dhh")
						.requires(source -> source.hasPermission(2))
						.then(Commands.literal("giveheadofunban")
								.then(Commands.argument("playername", EntityArgument.player())
										.executes(context -> giveHeadForUnban(context.getSource().getPlayerOrException(), EntityArgument.getPlayer(context, "playername")))))
						.then(Commands.literal("giveheart")
								.then(Commands.argument("username", EntityArgument.player())
										.then(Commands.argument("how_many", IntegerArgumentType.integer(1))
											.executes(context -> changeHearts(context.getSource().getPlayerOrException(), EntityArgument.getPlayer(context, "username"), IntegerArgumentType.getInteger(context, "how_many"))))))
						.then(Commands.literal("takeheart")
								.then(Commands.argument("username", EntityArgument.player())
										.then(Commands.argument("how_many", IntegerArgumentType.integer(1))
											.executes(context -> changeHearts(context.getSource().getPlayerOrException(), EntityArgument.getPlayer(context, "username"), -IntegerArgumentType.getInteger(context, "how_many"))))))
		));
		LOGGER.info("Head and Heart Thing server rules loaded");
	}

	private static int giveHeadForUnban(ServerPlayer source, ServerPlayer target) {
		ItemStack head = new ItemStack(Items.PLAYER_HEAD);
		head.set(DataComponents.PROFILE, new ResolvableProfile(target.getGameProfile()));
		head.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY.update(tag -> {
			tag.putString(HEAD_OWNER_TAG, target.getUUID().toString());
			tag.putString(HEAD_KILLER_TAG, source.getUUID().toString());
		}));
		if (!source.getInventory().add(head)) source.drop(head, false);
		source.sendSystemMessage(Component.literal("Gave you " + target.getGameProfile().getName() + "'s unban head."));
		return 1;
	}

	private static int changeHearts(ServerPlayer source, ServerPlayer target, int heartCount) {
		AttributeInstance maxHealth = target.getAttribute(Attributes.MAX_HEALTH);
		if (maxHealth == null) return 0;
		double updated = Math.max(2.0, Math.min(40.0, maxHealth.getBaseValue() + heartCount * 2.0));
		int actual = (int) Math.round((updated - maxHealth.getBaseValue()) / 2.0);
		maxHealth.setBaseValue(updated);
		if (target.getHealth() > updated) target.setHealth((float) updated);
		source.sendSystemMessage(Component.literal("Changed " + target.getGameProfile().getName() + "'s hearts by " + actual + "."));
		if (source != target) target.sendSystemMessage(Component.literal("Your hearts were changed by " + actual + " by an admin."));
		return actual;
	}

	public static ItemStack createHeartDye() {
		ItemStack dye = new ItemStack(Items.RED_DYE);
		dye.set(DataComponents.CUSTOM_NAME, Component.literal("Heart Dye"));
		dye.set(DataComponents.RARITY, Rarity.UNCOMMON);
		dye.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		dye.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY.update(tag -> tag.putBoolean(HEART_DYE_TAG, true)));
		return dye;
	}

	public static ItemStack createRevivalHeart() {
		ItemStack heart = new ItemStack(Items.RED_DYE);
		heart.set(DataComponents.CUSTOM_NAME, Component.literal("Revival Heart"));
		heart.set(DataComponents.RARITY, Rarity.EPIC);
		heart.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		heart.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY.update(tag -> tag.putBoolean(REVIVAL_HEART_TAG, true)));
		return heart;
	}

	private static InteractionResult onItemUse(Player player, net.minecraft.world.level.Level level, net.minecraft.world.InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.PASS;
		}
		if (isRevivalHeart(held)) {
			if (!serverPlayer.getServer().getGameRules().getBoolean(RULE_REVIVAL_HEART_ENABLED)) {
				serverPlayer.sendSystemMessage(Component.literal("Revival Hearts are disabled in the mod config."));
				return InteractionResult.FAIL;
			}
			openRevivalPicker(serverPlayer);
			return InteractionResult.SUCCESS;
		}
		if (!isHeartDye(held)) return InteractionResult.PASS;

		AttributeInstance maxHealth = serverPlayer.getAttribute(Attributes.MAX_HEALTH);
		if (maxHealth == null || maxHealth.getBaseValue() >= 40.0) {
			serverPlayer.sendSystemMessage(Component.literal("You already have the maximum number of hearts."));
			return InteractionResult.FAIL;
		}

		maxHealth.setBaseValue(Math.min(40.0, maxHealth.getBaseValue() + 2.0));
		if (serverPlayer.getHealth() < maxHealth.getBaseValue()) {
			serverPlayer.heal(2.0F);
		}
		if (!serverPlayer.getAbilities().instabuild) held.shrink(1);
		serverPlayer.sendSystemMessage(Component.literal("You gained a heart!"));
		return InteractionResult.SUCCESS;
	}

	}

	public static boolean isRevivalHeart(ItemStack stack) {
		return stack.is(Items.RED_DYE)
				&& stack.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY)
				.copyTag().getBoolean(REVIVAL_HEART_TAG).orElse(false);
	}

	private static void openRevivalPicker(ServerPlayer user) {
		MinecraftServer server = user.getServer();
		if (server == null) return;
		if (!server.getGameRules().getBoolean(RULE_REVIVAL_HEART_ENABLED)) {
			user.sendSystemMessage(Component.literal("Revival Hearts are disabled by this world's gamerule."));
			return;
		}
		List<Map.Entry<UUID, String>> eligible = ZERO_HEART_BANS.entrySet().stream()
				.filter(entry -> server.getPlayerList().getBans().isBanned(profileFor(server, entry.getKey(), entry.getValue())))
				.toList();
		if (eligible.isEmpty()) {
			user.sendSystemMessage(Component.literal("There are no players banned for reaching zero hearts to revive."));
			return;
		}

		int rows = Math.min(6, Math.max(1, (eligible.size() + 8) / 9));
		SimpleContainer contents = new SimpleContainer(rows * 9);
		for (int i = 0; i < Math.min(eligible.size(), contents.getContainerSize()); i++) {
			Map.Entry<UUID, String> target = eligible.get(i);
			ItemStack icon = new ItemStack(Items.PLAYER_HEAD);
			icon.set(DataComponents.CUSTOM_NAME, Component.literal(target.getValue()));
			icon.set(DataComponents.PROFILE, new ResolvableProfile(profileFor(server, target.getKey(), target.getValue())));
			contents.setItem(i, icon);
		}

		MenuType<?> menuType = switch (rows) {
			case 1 -> MenuType.GENERIC_9x1;
			case 2 -> MenuType.GENERIC_9x2;
			case 3 -> MenuType.GENERIC_9x3;
			case 4 -> MenuType.GENERIC_9x4;
			case 5 -> MenuType.GENERIC_9x5;
			default -> MenuType.GENERIC_9x6;
		};
		user.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new ChestMenu(menuType, id, inventory, contents, rows) {
			@Override
			public void clicked(int slotId, int button, ClickType clickType, Player clicker) {
				if (slotId >= 0 && slotId < contents.getContainerSize()) {
					if (clickType == ClickType.PICKUP && slotId < eligible.size()) {
						reviveZeroHeartPlayer((ServerPlayer) clicker, eligible.get(slotId));
						((ServerPlayer) clicker).closeContainer();
					}
					return;
				}
				super.clicked(slotId, button, clickType, clicker);
			}

			@Override
			public ItemStack quickMoveStack(Player clicker, int slotId) {
				return slotId < contents.getContainerSize() ? ItemStack.EMPTY : super.quickMoveStack(clicker, slotId);
			}
		}, Component.literal("Choose someone to revive")));
	}

	private static void reviveZeroHeartPlayer(ServerPlayer user, Map.Entry<UUID, String> target) {
		MinecraftServer server = user.getServer();
		if (server == null || !server.getGameRules().getBoolean(RULE_REVIVAL_HEART_ENABLED) || !ZERO_HEART_BANS.containsKey(target.getKey())) return;
		GameProfile profile = profileFor(server, target.getKey(), target.getValue());
		if (!server.getPlayerList().getBans().isBanned(profile)) {
			ZERO_HEART_BANS.remove(target.getKey());
			saveRevivalData(server);
			user.sendSystemMessage(Component.literal("That player is no longer banned."));
			return;
		}
		int heartSlot = findRevivalHeart(user);
		if (heartSlot < 0) {
			user.sendSystemMessage(Component.literal("You need a Revival Heart to revive someone."));
			return;
		}
		user.getInventory().getItem(heartSlot).shrink(1);
		server.getPlayerList().getBans().remove(profile);
		ZERO_HEART_BANS.remove(target.getKey());
		PENDING_REVIVALS.add(target.getKey());
		saveRevivalData(server);
		user.sendSystemMessage(Component.literal("You revived " + target.getValue() + ". They will return with one heart."));
	}

	private static int findRevivalHeart(ServerPlayer player) {
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			if (isRevivalHeart(player.getInventory().getItem(slot))) return slot;
		}
		return -1;
	}

	private static GameProfile profileFor(MinecraftServer server, UUID id, String name) {
		return server.getProfileCache().get(id).orElseGet(() -> new GameProfile(id, name));
	}

	private static void loadRevivalData(MinecraftServer server) {
		revivalDataPath = server.getWorldPath(LevelResource.ROOT).resolve("head-and-heart-revival.txt");
		ZERO_HEART_BANS.clear();
		PENDING_REVIVALS.clear();
		if (!Files.exists(revivalDataPath)) return;
		try {
			for (String line : Files.readAllLines(revivalDataPath)) {
				String[] fields = line.split("\\t", 3);
				if (fields.length < 2) continue;
				UUID id = UUID.fromString(fields[1]);
				if (fields[0].equals("Z") && fields.length == 3) ZERO_HEART_BANS.put(id, fields[2]);
				if (fields[0].equals("R")) PENDING_REVIVALS.add(id);
			}
		} catch (IOException | IllegalArgumentException exception) {
			LOGGER.error("Could not load zero-heart revival data", exception);
		}
		if (!server.getGameRules().getBoolean(RULE_REVIVAL_HEART_ENABLED)) clearZeroHeartBans(server);
	}

	private static void clearZeroHeartBans(MinecraftServer server) {
		for (Map.Entry<UUID, String> entry : ZERO_HEART_BANS.entrySet()) {
			server.getPlayerList().getBans().remove(profileFor(server, entry.getKey(), entry.getValue()));
		}
		ZERO_HEART_BANS.clear();
		PENDING_REVIVALS.clear();
		saveRevivalData(server);
	}

	private static void saveRevivalData(MinecraftServer server) {
		if (revivalDataPath == null) revivalDataPath = server.getWorldPath(LevelResource.ROOT).resolve("head-and-heart-revival.txt");
		List<String> lines = new ArrayList<>();
		ZERO_HEART_BANS.forEach((id, name) -> lines.add("Z\t" + id + "\t" + name.replace("\t", " ")));
		PENDING_REVIVALS.forEach(id -> lines.add("R\t" + id));
		try {
			Files.write(revivalDataPath, lines);
		} catch (IOException exception) {
			LOGGER.error("Could not save zero-heart revival data", exception);
		}
	}

	private static boolean isHeartDye(ItemStack stack) {
		return stack.is(Items.RED_DYE)
				&& stack.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY)
				.copyTag().getBoolean(HEART_DYE_TAG).orElse(false);
	}

	private static void onDeath(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
		if (!(entity instanceof ServerPlayer victim)) return;

		AttributeInstance victimMaxHealth = victim.getAttribute(Attributes.MAX_HEALTH);
		boolean diedAtOneHeart = victimMaxHealth != null && victimMaxHealth.getBaseValue() <= 2.0;
		MinecraftServer server = victim.getServer();
		boolean loseHeartOnDeath = server != null && server.getGameRules().getBoolean(RULE_LOSE_HEART_ON_DEATH);
		boolean revivalHeartEnabled = server != null && server.getGameRules().getBoolean(RULE_REVIVAL_HEART_ENABLED);
		boolean reachedZeroHearts = loseHeartOnDeath && revivalHeartEnabled && diedAtOneHeart;
		boolean halfHeartWithoutBan = loseHeartOnDeath && !revivalHeartEnabled && diedAtOneHeart;
		// Heart loss can be disabled. Otherwise, without Revival Hearts, the last heart becomes a half-heart.
		if (!loseHeartOnDeath) {
			// No max-health change for this death.
		} else if (halfHeartWithoutBan && victimMaxHealth != null) {
			victimMaxHealth.setBaseValue(1.0);
			if (victim.getHealth() > 1.0F) victim.setHealth(1.0F);
		} else {
			changeMaxHealth(victim, -2.0);
		}

		if (reachedZeroHearts && server != null) {
			ZERO_HEART_BANS.put(victim.getUUID(), victim.getGameProfile().getName());
			saveRevivalData(server);
			server.getPlayerList().getBans().add(new UserBanListEntry(victim.getGameProfile()));
			victim.connection.disconnect(Component.literal("You ran out of hearts. A Revival Heart can bring you back."));
		}

		// Only a directly responsible player triggers the usual ban and earns a heart.
		if (!(source.getEntity() instanceof ServerPlayer killer) || killer == victim) return;
		changeMaxHealth(killer, 2.0);
		if (server == null || halfHeartWithoutBan) return;
		if (!reachedZeroHearts) {
			server.getPlayerList().getBans().add(new UserBanListEntry(victim.getGameProfile()));
			victim.connection.disconnect(Component.literal("You were eliminated by " + killer.getName().getString() + ". Place your head to return."));
		}

		ItemStack head = new ItemStack(Items.PLAYER_HEAD);
		head.set(DataComponents.PROFILE, new ResolvableProfile(victim.getGameProfile()));
		head.set(DataComponents.CUSTOM_DATA, head.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY)
				.update(tag -> {
					tag.putString(HEAD_OWNER_TAG, victim.getUUID().toString());
					tag.putString(HEAD_KILLER_TAG, killer.getUUID().toString());
				}));
		queueHead(server, killer.getUUID(), head);
	}

	private static void changeMaxHealth(ServerPlayer player, double amount) {
		AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
		if (maxHealth == null) return;
		double updated = Math.max(2.0, Math.min(20.0, maxHealth.getBaseValue() + amount));
		maxHealth.setBaseValue(updated);
		if (player.getHealth() > updated) player.setHealth((float) updated);
	}

	private static void deliverPendingHeads(MinecraftServer server) {
		PENDING_HEADS.entrySet().removeIf(entry -> {
			ServerPlayer recipient = server.getPlayerList().getPlayer(entry.getKey());
			if (recipient == null) return false;
			List<ItemStack> heads = entry.getValue();
			heads.removeIf(head -> {
				if (!recipient.getInventory().add(head)) return false;
				recipient.sendSystemMessage(Component.literal("You received an unban head. Place it to unban its owner."));
				return true;
			});
			return heads.isEmpty();
		});
	}

	private static InteractionResult onBlockUse(Player player, net.minecraft.world.level.Level level, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
		if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;
		ItemStack held = serverPlayer.getItemInHand(hand);
		if (!held.is(Items.PLAYER_HEAD)) return InteractionResult.PASS;
		String ownerId = held.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getString(HEAD_OWNER_TAG).orElse("");
		if (ownerId.isEmpty()) return InteractionResult.PASS;

		BlockPlaceContext placeContext = new BlockPlaceContext(serverPlayer, hand, held, hit);
		BlockPos placeAt = placeContext.getClickedPos();
		if (!level.getBlockState(placeAt).canBeReplaced() || !level.getFluidState(placeAt).isEmpty()) return InteractionResult.FAIL;
		Direction face = hit.getDirection();
		net.minecraft.world.level.block.state.BlockState headState;
		if (face.getAxis().isHorizontal()) {
			headState = net.minecraft.world.level.block.Blocks.PLAYER_WALL_HEAD.getStateForPlacement(placeContext);
		} else if (face == Direction.UP) {
			headState = net.minecraft.world.level.block.Blocks.PLAYER_HEAD.getStateForPlacement(placeContext);
		} else {
			return InteractionResult.FAIL;
		}
		if (headState == null || !headState.canSurvive(level, placeAt) || !level.setBlock(placeAt, headState, 3)) return InteractionResult.FAIL;
		if (!(level.getBlockEntity(placeAt) instanceof SkullBlockEntity skull)) {
			level.removeBlock(placeAt, false);
			return InteractionResult.FAIL;
		}
		String killerId = held.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().getString(HEAD_KILLER_TAG).orElse("");
		if (held.has(DataComponents.PROFILE)) skull.setOwner(held.get(DataComponents.PROFILE));
		((UnbanHeadData) skull).headAndHeart$setIds(ownerId, killerId);
		skull.setChanged();
		held.shrink(1);

		try {
			UUID owner = UUID.fromString(ownerId);
			MinecraftServer server = serverPlayer.getServer();
			if (server != null && ZERO_HEART_BANS.containsKey(owner)) {
				serverPlayer.sendSystemMessage(Component.literal("This player reached zero hearts. Use a Revival Heart to bring them back."));
			} else if (server != null) {
				server.getPlayerList().getBans().remove(server.getProfileCache().get(owner).orElse(null));
			}
		} catch (IllegalArgumentException ignored) {
			LOGGER.warn("Ignored player head with invalid owner UUID: {}", ownerId);
		}
		return InteractionResult.SUCCESS;
	}

	private static void onBlockBreak(net.minecraft.world.level.Level level, Player player, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
		if (!(blockEntity instanceof SkullBlockEntity skull)) return;
		UnbanHeadData headData = (UnbanHeadData) skull;
		if (!headData.headAndHeart$wasReturned()) returnDestroyedUnbanHead(level, skull);
		if (!headData.headAndHeart$wasReturned()) return;
		// Vanilla drops an ordinary player-head item; remove that duplicate because
		// the tagged, unban-capable head is being returned directly to its killer.
		for (ItemEntity dropped : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0))) {
			if (dropped.getItem().is(Items.PLAYER_HEAD)) {
				dropped.discard();
				break;
			}
		}
	}

	public static void returnDestroyedUnbanHead(net.minecraft.world.level.Level level, SkullBlockEntity skull) {
		if (level == null || level.isClientSide()) return;
		if (level.getBlockState(skull.getBlockPos()).is(net.minecraft.world.level.block.Blocks.PLAYER_HEAD)
				|| level.getBlockState(skull.getBlockPos()).is(net.minecraft.world.level.block.Blocks.PLAYER_WALL_HEAD)) return;

		UnbanHeadData headData = (UnbanHeadData) skull;
		String ownerId = headData.headAndHeart$getOwnerId();
		String killerId = headData.headAndHeart$getKillerId();
		if (ownerId.isEmpty() || killerId.isEmpty()) return;
		try {
			UUID killer = UUID.fromString(killerId);
			ItemStack returnedHead = new ItemStack(Items.PLAYER_HEAD);
			if (skull.getOwnerProfile() != null) returnedHead.set(DataComponents.PROFILE, skull.getOwnerProfile());
			returnedHead.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY.update(tag -> {
				tag.putString(HEAD_OWNER_TAG, ownerId);
				tag.putString(HEAD_KILLER_TAG, killerId);
			}));
			headData.headAndHeart$setIds("", "");
			headData.headAndHeart$markReturned();
			MinecraftServer server = level.getServer();
			if (server != null) queueHead(server, killer, returnedHead);
		} catch (IllegalArgumentException ignored) {
			LOGGER.warn("Destroyed unban head had an invalid killer UUID: {}", killerId);
		}
	}

	private static void queueHead(MinecraftServer server, UUID recipientId, ItemStack head) {
		ServerPlayer recipient = server.getPlayerList().getPlayer(recipientId);
		if (recipient != null && recipient.getInventory().add(head)) {
			recipient.sendSystemMessage(Component.literal("Your unban head was returned to your inventory."));
			return;
		}
		PENDING_HEADS.computeIfAbsent(recipientId, ignored -> new ArrayList<>()).add(head);
	}
}
