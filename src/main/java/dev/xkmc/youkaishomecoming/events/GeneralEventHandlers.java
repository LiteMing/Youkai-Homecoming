package dev.xkmc.youkaishomecoming.events;

import dev.xkmc.l2library.init.events.GeneralEventHandler;
import dev.xkmc.fastprojectileapi.spellcircle.CustomSpellCircleStorage;
import dev.xkmc.fastprojectileapi.spellcircle.EntitySpellCircleManager;
import dev.xkmc.youkaishomecoming.compat.curios.CuriosManager;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlService;
import dev.xkmc.youkaishomecoming.content.block.variants.LeftClickBlock;
import dev.xkmc.youkaishomecoming.content.capability.FrogGodCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.KoishiAttackCapability;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHostProxy;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.entity.rumia.RumiaEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.item.curio.hat.FlyingToken;
import dev.xkmc.youkaishomecoming.content.item.curio.hat.TouhouHatItem;
import dev.xkmc.youkaishomecoming.content.item.fluid.SakeFluidWrapper;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.TagRef;
import dev.xkmc.youkaishomecoming.init.data.YHDamageTypes;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.data.YHTagGen;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import dev.xkmc.youkaishomecoming.init.registrate.YHItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = YoukaisHomecoming.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class GeneralEventHandlers {

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void isolateDanmakuProxy(LivingAttackEvent event) {
		if (event.getEntity() instanceof DanmakuHostProxy) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void isolateDanmakuProxy(LivingHurtEvent event) {
		if (event.getEntity() instanceof DanmakuHostProxy) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void isolateDanmakuProxy(LivingDamageEvent event) {
		if (event.getEntity() instanceof DanmakuHostProxy) event.setCanceled(true);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void isolateDanmakuProxy(LivingDeathEvent event) {
		if (event.getEntity() instanceof DanmakuHostProxy) event.setCanceled(true);
	}

	@SubscribeEvent
	public static void registerCapabilities(AttachCapabilitiesEvent<ItemStack> event) {
		if (event.getObject().is(Items.GLASS_BOTTLE)) {
			event.addCapability(YoukaisHomecoming.loc("bottle"), new SakeFluidWrapper(event.getObject()));
		}
		if (event.getObject().is(Items.BOWL)) {
			event.addCapability(YoukaisHomecoming.loc("bowl"), new SakeFluidWrapper(event.getObject()));
		}
	}

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		var e = event.player;
		if (e instanceof ServerPlayer player) {
			ClassicControlService.tick(player);
		}
		if (e.hasEffect(YHEffects.FAIRY.get()) && CuriosManager.hasAnyWings(e)) {
			FlyingToken.tickFlying(e);
		}
	}

	/**
	 * Picking up a certified reward item clears its pending marker so the
	 * creator cannot claim a second copy via /yhdev certification claim.
	 */
	@SubscribeEvent
	public static void onItemPickup(net.minecraftforge.event.entity.player.PlayerEvent.ItemPickupEvent event) {
		var itemEntity = event.getOriginalEntity();
		if (itemEntity instanceof dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellRewardService.CertifiedRewardItem reward) {
			String hash = dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator
					.getCertifiedHash(reward.getItem());
			if (hash != null && !hash.isEmpty()
					&& event.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) {
				if (!reward.isOwnerLocked() || sp.getUUID().equals(reward.ownerId())) {
					dev.xkmc.youkaishomecoming.content.spell.certification.PendingRewardStorage.claim(
							sp.server, reward.ownerId(), hash);
				}
			}
		}
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END || event.level.isClientSide()) return;
		if (event.level instanceof ServerLevel level) {
			EntitySpellCircleManager.tickServerLevel(level);
		}
	}

	@SubscribeEvent
	public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
		if (event.getItemStack().is(Items.DEBUG_STICK)) return;
		var level = event.getLevel();
		var pos = event.getPos();
		var state = level.getBlockState(pos);
		LeftClickBlock block;
		if (state.getBlock() instanceof LeftClickBlock b)
			block = b;
		else if (level.getBlockEntity(pos) instanceof LeftClickBlock b)
			block = b;
		else return;
		if (block.leftClick(state, level, pos, event.getEntity())) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.CONSUME);
		}
	}

	@SubscribeEvent
	public static void onShieldBlock(ShieldBlockEvent event) {
		if (event.getDamageSource().is(YHDamageTypes.KOISHI)) {
			if (event.getEntity() instanceof Player player) {
				KoishiAttackCapability.HOLDER.get(player).onBlock();
			}
		}
		if (event.getDamageSource().getDirectEntity() instanceof RumiaEntity rumia) {
			rumia.state.onBlocked();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void collectBlood(LivingDeathEvent event) {
		clearPlayerSpells(event.getEntity());
		if (!event.getEntity().getType().is(YHTagGen.FLESH_SOURCE)) return;
		if (event.getSource().getEntity() instanceof LivingEntity le) {
			if (le.getMainHandItem().is(TagRef.TOOLS_KNIVES) &&
					EffectEventHandlers.isYoukai(le))
				spawnBlood(le);
			if (le.getItemBySlot(EquipmentSlot.HEAD).is(YHItems.RUMIA_HAIRBAND.get()))
				spawnBlood(le);
		}
	}

	private static void spawnBlood(LivingEntity le) {
		if (!le.getOffhandItem().is(Items.GLASS_BOTTLE)) return;
		le.getOffhandItem().shrink(1);
		if (le instanceof Player player) {
			player.getInventory().add(YHItems.BLOOD_BOTTLE.asStack(1));
		} else {
			le.spawnAtLocation(YHItems.BLOOD_BOTTLE.asStack(1));
		}
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onDamage(LivingDamageEvent event) {
		if (event.getSource().is(YHDamageTypes.DANMAKU) && event.getSource().getEntity() instanceof YoukaiEntity e) {
			LivingEntity le = event.getEntity();
			double min = e.percentageDamage(le);
			if (event.getAmount() < le.getMaxHealth() * min) {
				event.setAmount(le.getMaxHealth() * (float) min);
			}
		}
		if (event.getEntity() instanceof AbstractVillager e &&
				YHModConfig.COMMON.reimuSummonKill.get() &&
				event.getSource().getEntity() instanceof ServerPlayer sp &&
				EffectEventHandlers.isYoukai(sp)
		) {
			GeneralEventHandler.schedule(() -> {
				if (e.isAlive()) {
					ReimuEventHandlers.hurtWarn(sp);
				}
			});

		}
	}

	@SubscribeEvent
	public static void startTracking(PlayerEvent.StartTracking event) {
		if (event.getTarget() instanceof Frog frog) {
			FrogGodCapability.startTracking(frog, event.getEntity());
		}
		if (event.getEntity() instanceof ServerPlayer player) {
			EntitySpellCircleManager.syncToPlayer(event.getTarget(), player);
		}
	}

	@SubscribeEvent
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			ClassicControlService.reset(player);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void syncSpellCircleDefinitions(OnDatapackSyncEvent event) {
		// L2Library sends its resource-pack config first; custom definitions must follow it.
		var definitions = CustomSpellCircleStorage.loadAllIntoConfig(event.getPlayerList().getServer());
		if (event.getPlayer() != null) {
			CustomSpellCircleStorage.syncAllToPlayer(event.getPlayer(), definitions);
			return;
		}
		for (ServerPlayer player : event.getPlayerList().getPlayers()) {
			CustomSpellCircleStorage.syncAllToPlayer(player, definitions);
		}
	}

	@SubscribeEvent
	public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		clearPlayerSpells(event.getEntity());
		if (event.getEntity() instanceof ServerPlayer player) {
			dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager.INSTANCE
					.clearQuote(player.getUUID());
		}
	}

	@SubscribeEvent
	public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		clearPlayerSpells(event.getEntity());
		if (event.getEntity() instanceof ServerPlayer player) {
			dev.xkmc.youkaishomecoming.content.spell.certification.CertificationManager.INSTANCE
					.clearQuote(player.getUUID());
		}
	}

	@SubscribeEvent
	public static void onPlayerClone(PlayerEvent.Clone event) {
		if (event.isWasDeath()) {
			clearPlayerSpells(event.getEntity());
		}
	}

	@SubscribeEvent
	public static void onEntityKilled(LivingDeathEvent event) {
		if (event.getEntity() instanceof Villager && YHModConfig.COMMON.reimuSummonKill.get()) {
			if (event.getSource().getEntity() instanceof LivingEntity le) {
				if (EffectEventHandlers.isYoukai(le))
					ReimuEventHandlers.triggerReimuResponse(le, 16, false);
			}
		}
	}

	public static boolean preventPhantomSpawn(ServerPlayer player) {
		return player.hasEffect(YHEffects.SOBER.get()) || CuriosManager.hasHead(player, YHItems.CAMELLIA.get(), false);
	}

	public static boolean supressVibration(Entity self) {
		if (self instanceof TraceableEntity item) {
			if (item.getOwner() instanceof LivingEntity le) {
				self = le;
			}
		}
		if (self instanceof LivingEntity le) {
			return le.hasEffect(YHEffects.UDUMBARA.get());
		}
		return false;
	}

	public static DamageSource modifyDamageType(LivingEntity le, DamageSource type, IYHDanmaku danmaku) {
		ItemStack stack = le.getItemBySlot(EquipmentSlot.HEAD);
		if (stack.getItem() instanceof TouhouHatItem hat) {
			return hat.modifyDamageType(stack, le, danmaku, type);
		}
		return type;
	}

	private static void clearPlayerSpells(LivingEntity entity) {
		if (entity instanceof ServerPlayer player) {
			ClassicControlService.reset(player);
			GrazeCapability.HOLDER.get(player).clearCombatState(true);
			SpellContainer.clear(player);
		}
	}

}
