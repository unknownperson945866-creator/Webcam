package com.minecraftvtuber.studio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTokenPolicyTest {
    @Test fun acceptsExactToken() {
        assertTrue(PairingTokenPolicy.accepts("private-token", "private-token"))
    }

    @Test fun rejectsMissingOrDifferentToken() {
        assertFalse(PairingTokenPolicy.accepts("private-token", null))
        assertFalse(PairingTokenPolicy.accepts("private-token", ""))
        assertFalse(PairingTokenPolicy.accepts("private-token", "wrong-token"))
        assertFalse(PairingTokenPolicy.accepts("", "private-token"))
    }
}
