package com.accbot.dca.presentation.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ManualEntryFieldsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent() {
        composeRule.setContent {
            var state by remember { mutableStateOf(ManualEntryFormState()) }
            ManualEntryFields(
                state = state,
                onPriceChange = { state = state.copy(price = it) },
                onCryptoChange = { state = state.copy(cryptoAmount = it) },
                onFiatChange = { state = state.copy(fiatAmount = it) },
                onDateChange = { state = state.copy(acquiredAtMillis = it) },
                crypto = "BTC",
                fiat = "CZK"
            )
        }
    }

    private fun tag(tag: String): SemanticsNodeInteraction = composeRule.onNodeWithTag(tag)

    private fun SemanticsNodeInteraction.assertReadOnly() =
        assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetText))

    private fun SemanticsNodeInteraction.assertEditable() =
        assert(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))

    private fun SemanticsNodeInteraction.text(): String =
        fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun `price and crypto derive fiat, clearing crypto lets fiat be typed and derives crypto`() {
        setContent()

        tag(ManualEntryTags.PRICE).performTextInput("2000000")
        tag(ManualEntryTags.CRYPTO).performTextInput("0.5")

        tag(ManualEntryTags.FIAT).assertReadOnly()
        assertEquals(0, BigDecimal(tag(ManualEntryTags.FIAT).text()).compareTo(BigDecimal("1000000")))
        assertEquals("1000000", tag(ManualEntryTags.FIAT).text())

        tag(ManualEntryTags.CRYPTO).performTextClearance()
        tag(ManualEntryTags.FIAT).assertEditable()
        tag(ManualEntryTags.FIAT).performTextInput("1000")

        tag(ManualEntryTags.CRYPTO).assertReadOnly()
        assertEquals(0, BigDecimal(tag(ManualEntryTags.CRYPTO).text()).compareTo(BigDecimal("0.0005")))
    }

    @Test
    fun `derivedField is null unless exactly one field is empty and the other two are positive`() {
        assertNull(ManualEntryFormState(price = "1", cryptoAmount = "").derivedField())
        assertNull(ManualEntryFormState(price = "1", cryptoAmount = "2", fiatAmount = "2").derivedField())
        assertNull(ManualEntryFormState(price = "0", cryptoAmount = "2").derivedField())
        assertEquals(
            ManualEntryFormState.Field.FIAT,
            ManualEntryFormState(price = "1,5", cryptoAmount = "2").derivedField()
        )
    }
}
