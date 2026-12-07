package com.accbot.dca.presentation.plan

import com.accbot.dca.domain.model.PlanType
import com.accbot.dca.presentation.components.ManualEntryFormState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanFormStateTest {
    private val sellOnly = PlanFormState(planType = PlanType.SELL_ONLY, amount = "")

    @Test fun sellOnlyWithoutOpeningPositionIsInvalid() {
        assertFalse(sellOnly.isFormValid)
    }

    @Test fun sellOnlyWithPriceAmountAndDateIsValidWithEmptyAmount() {
        val s = sellOnly.copy(manualEntry = ManualEntryFormState(price = "2000000", cryptoAmount = "0.5", acquiredAtMillis = 1_700_000_000_000L))
        assertTrue(s.isFormValid)
    }

    @Test fun sellOnlyWithoutDateIsInvalid() {
        val s = sellOnly.copy(manualEntry = ManualEntryFormState(price = "2000000", cryptoAmount = "0.5"))
        assertFalse(s.isFormValid)
    }

    @Test fun sellOnlyWithInvalidTargetProfitIsInvalid() {
        val s = sellOnly.copy(
            manualEntry = ManualEntryFormState(price = "2000000", cryptoAmount = "0.5", acquiredAtMillis = 1L),
            targetProfitAmountError = "x"
        )
        assertFalse(s.isFormValid)
    }

    @Test fun dcaStillNeedsAmount() {
        assertFalse(PlanFormState(amount = "").isFormValid)
        assertTrue(PlanFormState(amount = "100").isFormValid)
    }
}
