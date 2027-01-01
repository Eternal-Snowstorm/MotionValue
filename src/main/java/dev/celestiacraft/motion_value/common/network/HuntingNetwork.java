package dev.celestiacraft.motion_value.common.network;

import dev.celestiacraft.motion_value.MotionValue;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeApi;
import dev.celestiacraft.motion_value.api.hunting.HuntingModeEvent;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.client.HuntingClient;
import dev.celestiacraft.motion_value.common.curios.HuntingWeaponSlot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashSet;
import java.util.Set;

public class HuntingNetwork {
	private static final String VERSION = "2";
	private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(MotionValue.loadResource("hunting"), () -> {
		return VERSION;
	}, VERSION::equals, VERSION::equals);

	private HuntingNetwork() {
	}

	public static void register() {
		CHANNEL.messageBuilder(Toggle.class, 0, NetworkDirection.PLAY_TO_SERVER)
				.encoder((message, buffer) -> {
				}).decoder((buffer) -> {
					return new Toggle();
				}).consumerMainThread((message, context) -> {
					ServerPlayer player = context.get().getSender();
					if (player != null) {
						if (HuntingModeApi.isActive(player)) {
							HuntingModeApi.deactivate(player, HuntingModeEvent.Exit.MANUAL);
						} else {
							HuntingModeApi.tryActivate(player);
						}
					}
				}).add();
		CHANNEL.messageBuilder(Mode.class, 1, NetworkDirection.PLAY_TO_CLIENT)
				.encoder(Mode::write).decoder(Mode::new).consumerMainThread((message, context) -> {
					HuntingClient.mode(message.entityId, message.active);
				}).add();
		CHANNEL.messageBuilder(State.class, 2, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					buffer.writeNbt(message.data);
				}).decoder((buffer) -> {
					return new State(buffer.readNbt());
				}).consumerMainThread((message, context) -> {
					HuntingClient.state(message.data);
				}).add();
		CHANNEL.messageBuilder(Weapons.class, 3, NetworkDirection.PLAY_TO_CLIENT)
				.encoder((message, buffer) -> {
					buffer.writeCollection(message.ids, FriendlyByteBuf::writeResourceLocation);
				}).decoder((buffer) -> {
					return new Weapons(new HashSet<>(buffer.readList(FriendlyByteBuf::readResourceLocation)));
				}).consumerMainThread((message, context) -> {
					HuntingWeaponSlot.updateClient(message.ids);
				}).add();
		CHANNEL.messageBuilder(CombatInput.class, 4, NetworkDirection.PLAY_TO_SERVER)
				.encoder(CombatInput::write).decoder(CombatInput::read).consumerMainThread((message, context) -> {
					message.handle(context.get().getSender());
				}).add();
	}

	public static void input(CombatInput input) {
		CHANNEL.sendToServer(input);
	}

	public static void toggle() {
		CHANNEL.sendToServer(new Toggle());
	}

	public static void mode(ServerPlayer player, boolean active) {
		CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> {
			return player;
		}), new Mode(player.getId(), active));
	}

	public static void tracking(ServerPlayer viewer, ServerPlayer target) {
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> {
			return viewer;
		}), new Mode(target.getId(), HuntingModeApi.isActive(target)));
	}

	public static void state(ServerPlayer player, CompoundTag data) {
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> {
			return player;
		}), new State(data));
	}

	public static void weapons(ServerPlayer player) {
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> {
			return player;
		}), new Weapons(MoveRegistry.INSTANCE.snapshot().weaponIds()));
	}

	private static class Toggle {
	}

	private static class Mode {
		private final int entityId;
		private final boolean active;

		private Mode(int entityId, boolean active) {
			this.entityId = entityId;
			this.active = active;
		}

		private Mode(FriendlyByteBuf buffer) {
			this(buffer.readVarInt(), buffer.readBoolean());
		}

		private void write(FriendlyByteBuf buffer) {
			buffer.writeVarInt(entityId);
			buffer.writeBoolean(active);
		}
	}

	private static class State {
		private final CompoundTag data;

		private State(CompoundTag data) {
			this.data = data;
		}
	}

	private static class Weapons {
		private final Set<ResourceLocation> ids;

		private Weapons(Set<ResourceLocation> ids) {
			this.ids = ids;
		}
	}
}