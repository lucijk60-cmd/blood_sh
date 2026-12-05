package com.example

import com.example.util.BanglaUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BanglaUtilsTest {
  @Test
  fun normalizesBanglaAndEnglishDigits() {
    assertEquals("01712345678", BanglaUtils.sanitizePhone("০১৭১২-৩৪৫৬৭৮"))
    assertEquals(3, BanglaUtils.parsePositiveInt("৩"))
    assertEquals(2, BanglaUtils.parsePositiveInt("2"))
    assertEquals("১২", BanglaUtils.toBanglaDigits(12))
  }

  @Test
  fun validatesBangladeshPhoneNumbers() {
    assertTrue(BanglaUtils.isValidBangladeshPhone("০১৭১২৩৪৫৬৭৮"))
    assertTrue(BanglaUtils.isValidBangladeshPhone("+8801812345678"))
    assertFalse(BanglaUtils.isValidBangladeshPhone("123"))
  }

  @Test
  fun masksPhoneAndFiltersCompatibleBloodGroups() {
    assertEquals("017•••••678", BanglaUtils.maskPhone("01712345678"))
    val oNegDonors = BanglaUtils.compatibleDonorGroupsForSearch("O-")
    assertEquals(listOf("O-"), oNegDonors)
    val abPosDonors = BanglaUtils.compatibleDonorGroupsForSearch("AB+")
    assertEquals(8, abPosDonors.size)
  }
}
