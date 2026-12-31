package justfatlard.rain_walker;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RainWalker implements ModInitializer {
	public static final String MOD_ID = "rain-walker";
	private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static final ResourceKey<Enchantment> RAIN_WALKER =
		ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(MOD_ID, "rain_walker"));

	// Track ice platforms for removal (position -> removal tick)
	/** Where the ice went, what it stood in for, and when it goes again. */
	private record Platform(BlockState replaced, long removeAt) {}

	private static final Map<GlobalPos, Platform> icePlatforms = new ConcurrentHashMap<>();
	/** Ticks between asking for land that has not come: a ticket lasts longer than this. */
	private static final int ASK_AGAIN = 100;

	@Override
	public void onInitialize() {
		// Guarded class load: BookOfferDialogue names village-quests types.
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) {
			justfatlard.rain_walker.integration.BookOfferDialogue.register();
		}

		if (PandoricalApi.isAvailable()) {
			PandoricalApi.content().registerModAssets(MOD_ID);
		}

		LOGGER.info("Rain Walker enchantment loaded");

		// Sweep expired ice platforms each server tick
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			long currentTick = server.overworld().getGameTime();
			Iterator<Map.Entry<GlobalPos, Platform>> iterator = icePlatforms.entrySet().iterator();

			while (iterator.hasNext()) {
				Map.Entry<GlobalPos, Platform> entry = iterator.next();
				long late = currentTick - entry.getValue().removeAt();
				if (late < 0) continue;
				if (!isLandHere(server, entry.getKey())) {
					if (late % ASK_AGAIN == 0) askForLand(server, entry.getKey());
					continue;
				}
				iterator.remove();
				restore(server, entry.getKey(), entry.getValue());
			}
		});

		// Whatever is still waiting to melt goes back before the world saves, or it would stay ice.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			icePlatforms.forEach((pos, platform) -> restore(server, pos, platform));
			icePlatforms.clear();
		});
	}

	/** Whether the ice and what lies beside it, which putting a block back reads, can be read without the server stopping to load them. */
	private static boolean isLandHere(MinecraftServer server, GlobalPos where) {
		ServerLevel world = server.getLevel(where.dimension());
		if (world == null) return true;
		BlockPos pos = where.pos();
		for (int x = pos.getX() - 1 >> 4; x <= pos.getX() + 1 >> 4; x++) {
			for (int z = pos.getZ() - 1 >> 4; z <= pos.getZ() + 1 >> 4; z++) {
				if (world.getChunkSource().getChunkNow(x, z) == null) return false;
			}
		}
		return true;
	}

	/** Whoever laid it has gone, by a portal or a teleport. It is loaded in its own time, and the ice melts then. */
	private static void askForLand(MinecraftServer server, GlobalPos where) {
		server.getLevel(where.dimension()).getChunkSource().addTicketAndLoadWithRadius(TicketType.PORTAL, ChunkPos.containing(where.pos()), 1);
	}

	private static void restore(MinecraftServer server, GlobalPos where, Platform platform) {
		ServerLevel world = server.getLevel(where.dimension());
		BlockPos pos = where.pos();
		// Back to what it stood in for, water and lava included: a source it had frozen over
		// is still a source, not a hole in the lake.
		if (world != null && world.getBlockState(pos).is(Blocks.ICE)) {
			world.setBlock(pos, platform.replaced(), 3);
		}
	}

	public static boolean createIcePlatform(LivingEntity entity, Level world, int level) {
		// As vanilla's Frost Walker: a mob only changes the world where mobs are allowed to grief it.
		if (!mayChangeBlocks(entity, world)) return false;

		BlockPos entityPos = entity.blockPosition();
		BlockPos belowPos = entityPos.below();

		if (!world.isRainingAt(entityPos)) {
			return false;
		}

		BlockState currentBelow = world.getBlockState(belowPos);

		if (!currentBelow.isAir() && !currentBelow.liquid()) {
			return false;
		}

		// Use regular ice (not frosted ice which melts to water)
		BlockState ice = Blocks.ICE.defaultBlockState();

		if (ice.canSurvive(world, belowPos) && world.isUnobstructed(ice, belowPos, CollisionContext.empty())) {
			world.setBlock(belowPos, ice, 3);
			// Schedule removal after 1-2 seconds (20-40 ticks)
			long removalTick = world.getGameTime() + Mth.nextInt(entity.getRandom(), 20, 40);
			icePlatforms.put(GlobalPos.of(world.dimension(), belowPos.immutable()), new Platform(currentBelow, removalTick));
			return true;
		}

		return false;
	}

	/** Players and armour stands always; a mob only with the mob_griefing game rule on. */
	public static boolean mayChangeBlocks(LivingEntity entity, Level world) {
		return !(entity instanceof Mob) || (world instanceof ServerLevel level && level.getGameRules().get(GameRules.MOB_GRIEFING));
	}
}
