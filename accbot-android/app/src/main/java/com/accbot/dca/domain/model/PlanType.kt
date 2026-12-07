package com.accbot.dca.domain.model

/**
 * Kind of plan. DCA plans buy on a schedule; SELL_ONLY plans never place a buy
 * (they only track holdings and place sell orders).
 */
enum class PlanType { DCA, SELL_ONLY }

/** Only DCA plans may place a buy; SELL_ONLY plans never do. */
fun PlanType.canBuy(): Boolean = this == PlanType.DCA

fun com.accbot.dca.data.local.DcaPlanEntity.canBuy(): Boolean = planType.canBuy()

fun DcaPlan.canBuy(): Boolean = planType.canBuy()
