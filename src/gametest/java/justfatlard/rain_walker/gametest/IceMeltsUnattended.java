package justfatlard.rain_walker.gametest;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Map;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.rain_walker.RainWalker;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Ice left behind by somebody who has gone far away melts back to water without the server stopping to load the land it is on. */
public final class IceMeltsUnattended implements FabricClientGameTest {
	private static final BlockPos ICE = new BlockPos(100_008, 100, 8);
	/** Land never made, which cannot come back in the same tick by itself, as land only just put away can. */
	private static final BlockPos NOWHERE = new BlockPos(200_008, 100, 8);
	private static volatile long due;
	private static volatile boolean swept, waited;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		due = -1;
		swept = waited = false;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runOnServer(s -> s.overworld().setBlock(ICE, Blocks.ICE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
			server.waitFor(s -> !here(s.overworld(), ICE), 1200);
			// Heard after the mod's own sweep, in the same tick: land it had waited for would be there already.
			ServerTickEvents.END_SERVER_TICK.register(s -> {
				if (due < 0 || s.overworld().getGameTime() < due) return;
				due = -1;
				waited = here(s.overworld(), NOWHERE);
				swept = true;
			});
			if (server.computeOnServer(s -> here(s.overworld(), NOWHERE))) throw new AssertionError("the land nobody has been to is there, so this shows nothing");
			server.runOnServer(s -> {
				long at = s.overworld().getGameTime() + 5;
				for (BlockPos pos : new BlockPos[] {ICE, NOWHERE}) melting().put(GlobalPos.of(s.overworld().dimension(), pos), melts(Blocks.WATER.defaultBlockState(), at));
				due = at;
			});
			server.waitFor(s -> swept, 100);
			if (waited) throw new AssertionError("melting ice stopped the server to load the land it was on");
			server.waitFor(s -> melting().isEmpty(), 600);
			server.runOnServer(s -> {
				if (!s.overworld().getBlockState(ICE).is(Blocks.WATER)) throw new AssertionError("ice left behind became " + s.overworld().getBlockState(ICE));
			});
		}
		System.out.println("[rain walker test] PASSED IceMeltsUnattended");
	}

	private static boolean here(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}

	@SuppressWarnings("unchecked")
	private static Map<GlobalPos, Object> melting() {
		try {
			Field field = RainWalker.class.getDeclaredField("icePlatforms");
			field.setAccessible(true);
			return (Map<GlobalPos, Object>) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Object melts(BlockState into, long at) {
		try {
			Constructor<?> make = Class.forName("justfatlard.rain_walker.RainWalker$Platform").getDeclaredConstructor(BlockState.class, long.class);
			make.setAccessible(true);
			return make.newInstance(into, at);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
