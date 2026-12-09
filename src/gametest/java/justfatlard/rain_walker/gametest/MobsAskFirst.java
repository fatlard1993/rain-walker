package justfatlard.rain_walker.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.rain_walker.RainWalker;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * A mob wearing Rain Walker only lays ice where mobs may change the world.
 *
 * <p>Vanilla's Frost Walker asks the mob_griefing rule before a mob's boots freeze anything (26.4),
 * and a zombie can spawn in Rain Walker boots, so these ask it too. A zombie in the boots is dropped
 * through the rain with the rule off, and again with it on: ice only the second time. The second
 * drop is also what shows the first one could have made ice at all.
 */
public final class MobsAskFirst implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runOnServer(s -> {
				s.setDifficulty(Difficulty.NORMAL, true);
				s.setWeatherParameters(0, 24000, true, false);
			});
			// Rain comes on over a few seconds rather than at once.
			server.waitFor(s -> s.overworld().isRaining(), 400);

			int off = drop(context, server, false, 0);
			if (off != 0) throw new AssertionError("a zombie in Rain Walker boots laid " + off + " ice with mob_griefing off");
			int on = drop(context, server, true, 12);
			if (on == 0) throw new AssertionError("a zombie in Rain Walker boots laid no ice with mob_griefing on");
		}
	}

	/** Drops a zombie in the boots through open rain; how many times ice was seen under it. */
	private static int drop(ClientGameTestContext context, TestServerContext server, boolean griefing, int along) {
		int[] seen = {0};
		Zombie[] zombie = new Zombie[1];
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			level.getGameRules().set(GameRules.MOB_GRIEFING, griefing, s);
			ServerPlayer player = s.getPlayerList().getPlayers().get(0);
			BlockPos spot = player.blockPosition().offset(6 + along, 30, 0);
			Zombie mob = new Zombie(EntityTypes.ZOMBIE, level);
			mob.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
			mob.setPersistenceRequired();
			ItemStack boots = new ItemStack(Items.LEATHER_BOOTS);
			boots.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(RainWalker.RAIN_WALKER), 1);
			mob.setItemSlot(EquipmentSlot.FEET, boots);
			level.addFreshEntity(mob);
			zombie[0] = mob;
		});
		for (int t = 0; t < 40; t++) {
			context.waitTick();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos under = zombie[0].blockPosition().below();
				for (int dy = 0; dy < 3; dy++) {
					if (level.getBlockState(under.below(dy)).is(Blocks.ICE)) seen[0]++;
				}
			});
		}
		server.runOnServer(s -> zombie[0].discard());
		return seen[0];
	}
}
