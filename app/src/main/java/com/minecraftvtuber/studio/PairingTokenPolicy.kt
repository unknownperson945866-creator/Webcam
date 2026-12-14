package com.minecraftvtuber.studio

import java.security.MessageDigest

object PairingTokenPolicy {
    fun accepts(expected: String, supplied: String?): Boolean {
        if (expected.isBlank() || supplied.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            supplied.toByteArray(Charsets.UTF_8)
        )
    }
}
