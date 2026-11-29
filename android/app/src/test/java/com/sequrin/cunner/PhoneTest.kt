package com.sequrin.cunner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneTest {
    @Test fun southAfricanAndInternationalForms() {
        assertEquals("+27821234567", Phone.normalise("082 123 4567"))
        assertEquals("+27821234567", Phone.normalise("+27 82 123-4567"))
        assertEquals("+27821234567", Phone.normalise("0027821234567"))
        assertEquals("+447700900123", Phone.normalise("+44 7700 900123"))
        assertNull(Phone.normalise("82 123 4567"))
        assertNull(Phone.normalise("0821234"))
        assertNull(Phone.normalise("hello"))
        assertEquals("082 123 4567", Phone.pretty("+27821234567"))
    }
}
