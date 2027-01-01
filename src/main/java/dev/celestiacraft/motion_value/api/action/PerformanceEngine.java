package dev.celestiacraft.motion_value.api.action;

import dev.celestiacraft.motion_value.api.resource.SequenceDefinition;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class PerformanceEngine<P> {
	enum Button {
		PRIMARY,
		SECONDARY,
		COMBINED
	}

	interface PerformanceSequence {
		SequenceDefinition.PerformanceMode getMode();

		List<ResourceLocation> getMatchedMelodies();

		boolean hasNote(ResourceLocation noteId);

		boolean playNote(ResourceLocation noteId);

		boolean insertNote(ResourceLocation noteId);

		List<ResourceLocation> activateMatched();
	}

	interface Host<P> {
		UUID id(P player);

		boolean available(P player);

		@Nullable
		ResourceLocation weaponId(P player);

		@Nullable
		PerformanceSequence sequence(P player, ResourceLocation resourceId);

		ActionStartResult start(P player, ResourceLocation moveId);

		long currentInstanceId(P player);

		boolean currentAction(P player, ResourceLocation moveId, long instanceId);

		boolean cancel(P player);

		@Nullable
		ResourceLocation attackMove(P player, ResourceLocation weaponId);
	}

	private static class Session {
		private final ResourceLocation weaponId;
		private final ResourceLocation resourceId;
		private final ResourceLocation moveId;
		private final SequenceDefinition.PerformanceMode mode;
		private long instanceId;
		private boolean active;

		// 固化一次演奏动作使用的武器, 资源与招式
		private Session(ResourceLocation weaponId, ResourceLocation resourceId, ResourceLocation moveId,
				SequenceDefinition.PerformanceMode mode) {
			this.weaponId = weaponId;
			this.resourceId = resourceId;
			this.moveId = moveId;
			this.mode = mode;
		}
	}

	private final Host<P> host;
	private final Map<UUID, Session> sessions = new HashMap<>();

	// 绑定玩家宿主与动作资源接口
	PerformanceEngine(Host<P> host) {
		this.host = host;
	}

	// 处理特殊键, 已绑定的武器一律返回接管
	boolean perform(P player) {
		if (player == null || !host.available(player)) {
			return false;
		}
		ResourceLocation weaponId = host.weaponId(player);
		if (weaponId == null || !PerformanceRegistry.isBound(weaponId)) {
			return false;
		}
		UUID id = host.id(player);
		Session existing = sessions.get(id);
		if (existing != null) {
			if (existing.mode == SequenceDefinition.PerformanceMode.TWO_DOS) {
				boolean current = host.currentAction(player, existing.moveId, existing.instanceId);
				sessions.remove(id);
				if (current) {
					host.cancel(player);
				}
			} else if (!host.currentAction(player, existing.moveId, existing.instanceId)) {
				sessions.remove(id);
			}
			return true;
		}
		ResourceLocation resourceId = PerformanceRegistry.getResource(weaponId);
		ResourceLocation moveId = PerformanceRegistry.getPerformMove(weaponId);
		if (resourceId == null || moveId == null) {
			return true;
		}
		PerformanceSequence sequence = host.sequence(player, resourceId);
		if (sequence == null) {
			return true;
		}
		SequenceDefinition.PerformanceMode mode = sequence.getMode();
		if (mode == null) {
			return true;
		}
		if (mode == SequenceDefinition.PerformanceMode.WORLD && sequence.getMatchedMelodies().isEmpty()) {
			return true;
		}
		Session session = new Session(weaponId, resourceId, moveId, mode);
		sessions.put(id, session);
		ActionStartResult result;
		try {
			result = host.start(player, moveId);
		} catch (RuntimeException exception) {
			sessions.remove(id);
			throw exception;
		}
		if (result == null || !result.isSuccess()) {
			sessions.remove(id);
			return true;
		}
		long instance = host.currentInstanceId(player);
		if (instance <= 0 || !host.currentAction(player, moveId, instance)) {
			sessions.remove(id);
			return true;
		}
		session.instanceId = instance;
		session.active = true;
		if (mode == SequenceDefinition.PerformanceMode.WORLD) {
			sequence.activateMatched();
		}
		return true;
	}

	// 演奏期间接管左键或右键并尝试插入对应音符
	boolean attack(P player, boolean secondary) {
		return attack(player, secondary ? Button.SECONDARY : Button.PRIMARY);
	}

	// 演奏期间接管左右键同按并只插入一次组合音符
	boolean attackCombined(P player) {
		return attack(player, Button.COMBINED);
	}

	// 按按键类型接管攻击并插入对应音符
	private boolean attack(P player, Button button) {
		if (player == null) {
			return false;
		}
		UUID id = host.id(player);
		Session session = sessions.get(id);
		if (session == null) {
			return false;
		}
		if (!session.active) {
			return true;
		}
		if (!host.available(player)) {
			sessions.remove(id);
			return false;
		}
		ResourceLocation weaponId = host.weaponId(player);
		if (weaponId == null || !weaponId.equals(session.weaponId)) {
			sessions.remove(id);
			return false;
		}
		if (!host.currentAction(player, session.moveId, session.instanceId)) {
			sessions.remove(id);
			return false;
		}
		PerformanceSequence sequence = host.sequence(player, session.resourceId);
		if (sequence == null) {
			return true;
		}
		ResourceLocation note = resolveNote(player, session.weaponId, button);
		if (note == null || !sequence.hasNote(note)) {
			return true;
		}
		List<ResourceLocation> before = sequence.getMatchedMelodies();
		if (!sequence.insertNote(note)) {
			return true;
		}
		List<ResourceLocation> after = sequence.getMatchedMelodies();
		boolean fresh = false;
		for (ResourceLocation melodyId : after) {
			if (!before.contains(melodyId)) {
				fresh = true;
				break;
			}
		}
		if (!after.isEmpty() && (fresh || session.mode == SequenceDefinition.PerformanceMode.TWO_DOS)) {
			sequence.activateMatched();
			if (session.mode == SequenceDefinition.PerformanceMode.TWO_DOS) {
				sessions.remove(id);
				host.cancel(player);
			}
		}
		return true;
	}

	// 记录世界模式普通攻击成功时绑定的音符
	void actionStarted(P player, ResourceLocation moveId, long instanceId) {
		actionStarted(player, moveId, instanceId, null);
	}

	// 以动作输入 id 解析世界模式普通攻击的音符
	void actionStarted(P player, ResourceLocation moveId, long instanceId, @Nullable ResourceLocation inputId) {
		if (player == null || moveId == null) {
			return;
		}
		Session session = sessions.get(host.id(player));
		if (session != null) {
			return;
		}
		if (!host.available(player)) {
			return;
		}
		ResourceLocation weaponId = host.weaponId(player);
		if (weaponId == null) {
			return;
		}
		ResourceLocation performMove = PerformanceRegistry.getPerformMove(weaponId);
		if (moveId.equals(performMove)) {
			return;
		}
		ResourceLocation resourceId = PerformanceRegistry.getResource(weaponId);
		if (resourceId == null) {
			return;
		}
		PerformanceSequence sequence = host.sequence(player, resourceId);
		if (sequence == null || sequence.getMode() != SequenceDefinition.PerformanceMode.WORLD) {
			return;
		}
		ResourceLocation note = PerformanceRegistry.getInputNote(weaponId, inputId);
		if (note == null) {
			note = PerformanceRegistry.getMoveNote(moveId);
		}
		if (note == null || !sequence.hasNote(note)) {
			return;
		}
		sequence.playNote(note);
	}

	// 动作正常结束时清除对应演奏会话
	void actionEnded(P player, ResourceLocation moveId, long instanceId) {
		finish(player, moveId, instanceId);
	}

	// 动作被打断时清除对应演奏会话
	void actionInterrupted(P player, ResourceLocation moveId, long instanceId) {
		finish(player, moveId, instanceId);
	}

	// 清理玩家演奏会话
	void clear(P player) {
		if (player == null) {
			return;
		}
		sessions.remove(host.id(player));
	}

	// 查询玩家当前是否仍有演奏动作
	boolean performing(P player) {
		if (player == null) {
			return false;
		}
		Session session = sessions.get(host.id(player));
		return session != null && session.active;
	}

	// 按按键配置解析当前应打出的音符
	@Nullable
	private ResourceLocation resolveNote(P player, ResourceLocation weaponId, Button button) {
		ResourceLocation note;
		if (button == Button.COMBINED) {
			note = PerformanceRegistry.getCombinedNote(weaponId);
		} else if (button == Button.SECONDARY) {
			note = PerformanceRegistry.getButtonNote(weaponId, true);
		} else {
			note = PerformanceRegistry.getButtonNote(weaponId, false);
		}
		if (note == null && button != Button.PRIMARY) {
			note = PerformanceRegistry.getButtonNote(weaponId, false);
		}
		if (note == null) {
			ResourceLocation moveId = host.attackMove(player, weaponId);
			if (moveId != null) {
				note = PerformanceRegistry.getMoveNote(moveId);
			}
		}
		return note;
	}

	// 仅在动作实例匹配时结束演奏会话
	private void finish(P player, ResourceLocation moveId, long instanceId) {
		if (player == null || moveId == null) {
			return;
		}
		UUID id = host.id(player);
		Session session = sessions.get(id);
		if (session == null || !session.moveId.equals(moveId)) {
			return;
		}
		if (session.instanceId != 0 && instanceId != 0 && session.instanceId != instanceId) {
			return;
		}
		sessions.remove(id);
	}
}