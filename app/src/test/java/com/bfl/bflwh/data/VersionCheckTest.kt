package com.bfl.bflwh.data

import com.bfl.bflwh.data.VersionCheck.Result
import org.junit.Assert.assertEquals
import org.junit.Test

class VersionCheckTest {

    @Test fun noRowAllows() = assertEquals(Result.Allowed, VersionCheck.evaluate("1.00", null, null))

    @Test fun inactiveAllows() = assertEquals(Result.Allowed, VersionCheck.evaluate("1.00", "N", "99.0"))

    @Test fun activeIsCaseAndSpaceInsensitive() =
        assertEquals(Result.UpdateRequired("1.00", "2.0"), VersionCheck.evaluate("1.00", " y ", "2.0"))

    @Test fun sameVersionAllows() = assertEquals(Result.Allowed, VersionCheck.evaluate("1.00", "Y", "1.00"))

    @Test fun newerInstalledAllows() = assertEquals(Result.Allowed, VersionCheck.evaluate("1.10", "Y", "1.9"))

    @Test fun olderInstalledIsBlocked() =
        assertEquals(Result.UpdateRequired("1.9", "1.10"), VersionCheck.evaluate("1.9", "Y", "1.10"))

    @Test fun missingPartsCountAsZero() {
        assertEquals(Result.Allowed, VersionCheck.evaluate("1.2", "Y", "1.2.0"))
        assertEquals(Result.UpdateRequired("1.2", "1.2.1"), VersionCheck.evaluate("1.2", "Y", "1.2.1"))
    }

    @Test fun badTableVersionIsReported() {
        assertEquals(Result.InvalidSetup("v1.0"), VersionCheck.evaluate("1.00", "Y", "v1.0"))
        assertEquals(Result.InvalidSetup(""), VersionCheck.evaluate("1.00", "Y", null))
    }
}
