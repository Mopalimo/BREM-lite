package com.brem.lite.data.cloud

/** True only for a lender session that owns the Room repayment cache. */
internal fun shouldReconcileLenderRepaymentCache(role: String): Boolean = role == "lender"
