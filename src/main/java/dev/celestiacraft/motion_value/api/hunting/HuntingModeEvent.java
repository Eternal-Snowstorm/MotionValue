package dev.celestiacraft.motion_value.api.hunting;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Cancelable;

public abstract class HuntingModeEvent extends PlayerEvent {
	protected HuntingModeEvent(ServerPlayer player) {
		super(player);
	}

	public enum Failure {
		ALREADY_ACTIVE, NOT_ALIVE, NO_WEAPON, CANCELED, WEAPON_CHANGED
	}

	public enum Exit {
		MANUAL, WEAPON_CHANGED, INVALID_WEAPON, DEATH, RESPAWN, DIMENSION, LOGOUT
	}

	@Cancelable
	public static class Request extends HuntingModeEvent {
		public Request(ServerPlayer player) {
			super(player);
		}
	}

	public static class Activated extends HuntingModeEvent {
		public Activated(ServerPlayer player) {
			super(player);
		}
	}

	public static class Failed extends HuntingModeEvent {
		private final Failure reason;

		public Failed(ServerPlayer player, Failure reason) {
			super(player);
			this.reason = reason;
		}

		public Failure getReason() {
			return reason;
		}
	}

	public static class Deactivated extends HuntingModeEvent {
		private final Exit reason;

		public Deactivated(ServerPlayer player, Exit reason) {
			super(player);
			this.reason = reason;
		}

		public Exit getReason() {
			return reason;
		}
	}
}
