package com.accbot.dca.domain.model

/**
 * What initiated a purchase. SCHEDULED buys come from the DCA worker and count toward the
 * safety breaker; MANUAL buys are user-confirmed one-off purchases.
 */
enum class PurchaseTrigger { SCHEDULED, MANUAL }
