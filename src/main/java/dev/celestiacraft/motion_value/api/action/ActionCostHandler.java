package dev.celestiacraft.motion_value.api.action;

import org.jetbrains.annotations.Nullable;

public interface ActionCostHandler {
	// 预留本次消耗, 不可支付时返回空
	@Nullable
	Payment prepare(ActionContext context, double amount);

	interface Payment {
		// 正式扣除; 返回失败时由调用方回滚
		boolean commit();

		// 回滚已提交或未提交的预留
		void rollback();
	}
}