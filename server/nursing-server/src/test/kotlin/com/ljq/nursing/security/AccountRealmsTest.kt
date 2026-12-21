package com.ljq.nursing.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AccountRealmsTest {
	@Test
	fun `channels map to expected realms`() {
		assertEquals(AccountRealms.CLINICAL, AccountRealms.requiredForChannel("APP"))
		assertEquals(AccountRealms.CLINICAL, AccountRealms.requiredForChannel("WEB"))
		assertEquals(AccountRealms.QC, AccountRealms.requiredForChannel("QC"))
		assertEquals(AccountRealms.QC, AccountRealms.requiredForChannel("QC_APP"))
		assertEquals(AccountRealms.PLAT, AccountRealms.requiredForChannel("PLAT"))
		assertNull(AccountRealms.requiredForChannel("UNKNOWN"))
	}
}
