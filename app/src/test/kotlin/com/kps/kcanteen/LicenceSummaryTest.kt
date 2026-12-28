package com.kps.kcanteen

import com.kps.kcanteen.util.LicenceCheck
import com.kpsnextech.license.LicenseState
import com.kpsnextech.license.LicenseStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class LicenceSummaryTest {

    private fun line(status: LicenseStatus, days: Int = 0) =
        LicenceCheck.summary(LicenseState(status, daysLeft = days))

    @Test
    fun `settings line says what is left, or that the app is view only`() {
        assertEquals("Free trial  .  60 days left", line(LicenseStatus.TRIAL, 60))
        assertEquals("Free trial  .  1 day left", line(LicenseStatus.TRIAL, 1))
        assertEquals("Licence ended  .  view only", line(LicenseStatus.EXPIRED))
        assertEquals("Licence blocked  .  view only", line(LicenseStatus.BLOCKED))
    }
}
