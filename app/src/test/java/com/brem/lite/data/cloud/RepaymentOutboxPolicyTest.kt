package com.brem.lite.data.cloud

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepaymentOutboxPolicyTest {
    @Test
    fun lenderSessionReconcilesLenderRoomCache() {
        assertTrue(shouldReconcileLenderRepaymentCache("lender"))
    }

    @Test
    fun customerSessionDoesNotCallLenderOnlyReconciliation() {
        assertFalse(shouldReconcileLenderRepaymentCache("customer"))
    }

    @Test
    fun unknownOrMissingRoleDoesNotReconcileLenderCache() {
        assertFalse(shouldReconcileLenderRepaymentCache(""))
        assertFalse(shouldReconcileLenderRepaymentCache("admin"))
    }
}
