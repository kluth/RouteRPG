package app.kiloquest.car

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarSessionAccessTest {
    @Test fun restrictedSessionNeverPromotesWhenAdultOptsIn() {
        var networkAllowed = false
        val current = CarSessionAccess { networkAllowed }
        current.begin()
        assertFalse(current.isOnline)
        networkAllowed = true
        current.begin()
        assertFalse(current.isOnline)
        assertTrue(CarSessionAccess { networkAllowed }.also { it.begin() }.isOnline)
    }

    @Test fun callbackIsDeniedBeforeRoleObserverAndRevocationIsPermanent() {
        var networkAllowed = true
        val current = CarSessionAccess { networkAllowed }
        assertFalse(current.isOnline)
        current.begin()
        assertTrue(current.isOnline)
        networkAllowed = false
        assertFalse(current.isOnline)
        assertTrue(current.revoke())
        assertFalse(current.revoke())
        networkAllowed = true
        current.begin()
        assertFalse(current.isOnline)
    }
}
