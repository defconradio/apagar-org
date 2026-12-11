package org.apagar.shared

import org.apagar.shared.presentation.ui.accountInitials
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountInitialsTest {

    @Test
    fun usesFirstLettersOfMultiSegmentLocalPart() {
        assertEquals("JP", accountInitials("juan.perez@example.com"))
    }

    @Test
    fun usesFirstTwoCharactersForSingleSegment() {
        assertEquals("AN", accountInitials("ana@example.com"))
    }

    @Test
    fun supportsCommonSeparators() {
        assertEquals("JD", accountInitials("john-doe@example.com"))
        assertEquals("AS", accountInitials("a_s@example.com"))
        assertEquals("BT", accountInitials("b+t@example.com"))
    }

    @Test
    fun uppercaseResultRegardlessOfInputCase() {
        assertEquals("JP", accountInitials("JUAN.PEREZ@example.com"))
    }

    @Test
    fun fallsBackWhenNothingToShow() {
        assertEquals("?", accountInitials(""))
        assertEquals("?", accountInitials("@example.com"))
    }
}
