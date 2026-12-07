package com.accbot.dca.domain.model

/**
 * Kind of plan. DCA plans buy on a schedule; SELL_ONLY plans never place a buy
 * (they only track holdings and place sell orders).
 */
enum class PlanType { DCA, SELL_ONLY }
