package dev.celestiacraft.motion_value.api.rule;

import dev.celestiacraft.motion_value.api.attack.AttackContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class RuleContext {
	private final @Nullable LivingEntity caster;
	private final @Nullable Entity source;
	private final @Nullable LivingEntity target;
	private final @Nullable AttackContext attack;
	private final int skillLevel;
	private final RuleValues values;

	// 来源可为投射物，效果目标可与原攻击目标不同
	public RuleContext(@Nullable LivingEntity caster, @Nullable Entity source, @Nullable LivingEntity target,
			@Nullable AttackContext attack, int skillLevel, RuleValues values) {
		if (skillLevel < 0) {
			throw new IllegalArgumentException("skillLevel must be non-negative");
		}
		this.caster = caster;
		this.source = source;
		this.target = target;
		this.attack = attack;
		this.skillLevel = skillLevel;
		this.values = Objects.requireNonNull(values, "values");
	}

	@Nullable
	public LivingEntity getCaster() {
		return caster;
	}

	@Nullable
	public Entity getSource() {
		return source;
	}

	@Nullable
	public LivingEntity getTarget() {
		return target;
	}

	@Nullable
	public AttackContext getAttack() {
		return attack;
	}

	public int getSkillLevel() {
		return skillLevel;
	}

	public RuleValues getValues() {
		return values;
	}

	// 条件和触发入口共用逻辑端校验，不在子节点逐次查询
	void requireServer() {
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null || !server.isSameThread()) {
			throw new IllegalStateException("Rules must execute on the logical server thread");
		}
		checkEntity(server, caster);
		checkEntity(server, source);
		checkEntity(server, target);
		if (attack != null) {
			checkEntity(server, attack.getTarget());
		}
	}

	private static void checkEntity(MinecraftServer server, @Nullable Entity entity) {
		if (entity != null && entity.getServer() != server) {
			throw new IllegalArgumentException("Rule entity is not on the current server");
		}
	}
}