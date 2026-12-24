package justfatlard.dead_heads;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import justfatlard.dead_heads.integration.LostHeadQuests;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.village_quests.VillageQuests;
import justfatlard.village_quests.manager.ActiveQuestManager;
import justfatlard.village_quests.quest.VillagerQuest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** The pictures of a lost head's errand: a cartographer offering it, and the map they drew. */
public final class LostHeadPictures implements FabricClientGameTest {
	private static final long SEED = 20261218L;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);
			BlockPos lawn = server.computeOnServer(s -> {
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos flat = Pictures.flattest(s.overworld(), spawn, "minecraft:plains", 600, 16);
				return flat == null ? spawn : flat;
			});
			Pictures.look(server, Vec3.atBottomCenterOf(lawn).add(0, 4, -8), Vec3.atBottomCenterOf(lawn));
			Pictures.settle(context, connection);
			BlockPos stand = server.computeOnServer(s -> {
				BlockPos ground = Pictures.ground(s.overworld(), lawn.getX(), lawn.getZ());
				Pictures.clearAround(s.overworld(), ground, 8, 6);
				return ground;
			});
			server.runCommand("gamemode survival @a");
			Villager villager = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				Villager v = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				BlockPos feet = Pictures.ground(level, stand.getX(), stand.getZ() + 3);
				v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.CARTOGRAPHER));
				v.snapTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 180F, 0F);
				v.setYHeadRot(180F);
				v.setYBodyRot(180F);
				v.setNoAi(true);
				v.setPersistenceRequired();
				level.addFreshEntity(v);
				return v;
			});
			Pictures.look(server, Vec3.atBottomCenterOf(stand), villager.position().add(0, 1.5, 0));
			Pictures.settle(context, connection);

			VillagerQuest quest = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = s.overworld();
				BlockPos head = new BlockPos(stand.getX() - 170, level.getSeaLevel() - 22, stand.getZ() - 130);
				LostHeadErrands.put(level, head, UUID.randomUUID(), 74, false, List.of(Kept.loose(new ItemStack(Items.DIAMOND_PICKAXE)),
					Kept.loose(new ItemStack(Items.TORCH, 40)), Kept.loose(new ItemStack(Items.BREAD, 12)),
					Kept.loose(new ItemStack(Items.IRON_CHESTPLATE)), Kept.loose(new ItemStack(Items.OAK_LOG, 20))));
				VillagerQuest offer = LostHeadQuests.offer(villager, VillageQuests.getNameManager().getName(villager), 10, new Random(3) {
					@Override
					public float nextFloat() { return 0F; }
				}, player.getUUID());
				if (offer == null) throw new AssertionError("nothing was offered");
				offerOnScreen(player, villager, offer);
				return offer;
			});
			context.waitFor(client -> client.gui.screen() != null);
			context.waitTicks(10);
			Pictures.shoot(context, connection, "lost-head-offer");

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				PandoricalApi.dialogs().close(player);
				player.getInventory().clearContent();
				player.getInventory().setSelectedSlot(0);
				player.connection.send(new ClientboundSetHeldSlotPacket(0));
				ActiveQuestManager.acceptQuest(player, quest, null);
				if (!player.getMainHandItem().is(Items.FILLED_MAP)) throw new AssertionError("the map is not in hand");
			});
			// Staging hides the hand with the HUD, and the hand is what holds the map.
			context.runOnClient(client -> { if (client.gui.hud.isHidden()) client.gui.hud.toggle(); });
			context.waitTicks(40);
			Pictures.look(server, Vec3.atBottomCenterOf(stand), Vec3.atBottomCenterOf(stand).add(0, 0.3, -1.6));
			context.waitTicks(20);
			Pictures.shoot(context, connection, "lost-head-map");
		}
	}

	/** As asking for work does, but for which quest comes of it. */
	@SuppressWarnings("unchecked")
	private static void offerOnScreen(ServerPlayer player, Villager villager, VillagerQuest quest) {
		try {
			Object dialogue = VillageQuests.getDialogueManager();
			Field pending = dialogue.getClass().getDeclaredField("pendingWorkQuests");
			pending.setAccessible(true);
			((Map<UUID, VillagerQuest>) pending.get(dialogue)).put(player.getUUID(), quest);
			Method offer = dialogue.getClass().getDeclaredMethod("sendWorkOffer", ServerPlayer.class, Villager.class, VillagerQuest.class);
			offer.setAccessible(true);
			offer.invoke(dialogue, player, villager, quest);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("the offer could not be shown", e);
		}
	}
}
