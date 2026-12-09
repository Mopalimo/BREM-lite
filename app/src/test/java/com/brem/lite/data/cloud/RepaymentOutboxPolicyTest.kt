package com.brem.lite.data.cloud

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepaymentOutboxPolicyTest {
    @Test
    fun explicitLenderRoleReconcilesLenderRoomCache() {
        assertTrue(shouldReconcileLenderRepaymentCache("lender"))
    }

    @Test
    fun customerRoleNeverRunsLenderOnlyReconciliation() {
        assertFalse(shouldReconcileLenderRepaymentCache("customer", hasLenderProfile = true))
    }

    @Test
    fun metadataLessLenderMustHaveVerifiedLenderProfile() {
        assertTrue(shouldReconcileLenderRepaymentCache("", hasLenderProfile = true))
        assertFalse(shouldReconcileLenderRepaymentCache(""))
    }

    @Test
    fun unknownRoleCannotUseLenderProfileAsFallback() {
        assertFalse(shouldReconcileLenderRepaymentCache("admin", hasLenderProfile = true))
    }
}
