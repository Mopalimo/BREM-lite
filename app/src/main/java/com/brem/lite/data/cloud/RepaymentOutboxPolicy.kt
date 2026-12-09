package com.brem.lite.data.cloud

/** Only a confirmed lender role or a verified lender profile may run lender-only cache reconciliation. */
internal fun shouldReconcileLenderRepaymentCache(
    role: String,
    hasLenderProfile: Boolean = false
): Boolean = when (role) {
    "lender" -> true
    "customer" -> false
    else -> role.isBlank() && hasLenderProfile
}
