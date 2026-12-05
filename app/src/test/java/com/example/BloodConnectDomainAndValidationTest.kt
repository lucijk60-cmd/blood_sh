package com.example

import com.example.model.OrganizationInfo
import com.example.model.PrivateContact
import com.example.model.StatusLabelsBn
import com.example.model.UserRole
import com.example.util.BanglaUtils
import com.example.util.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BloodConnectDomainAndValidationTest {

  @Test
  fun rejectsNonNumericStringsAndAcceptsValidBangladeshPhones() {
    assertFalse(BanglaUtils.isValidBangladeshPhone("abcdefg"))
    assertFalse(BanglaUtils.isValidBangladeshPhone("12345678901"))
    assertFalse(BanglaUtils.isValidBangladeshPhone("01212345678"))
    assertTrue(BanglaUtils.isValidBangladeshPhone("01712345678"))
    assertTrue(BanglaUtils.isValidBangladeshPhone("০১৮১২-৩৪৫৬৭৮"))
    assertTrue(BanglaUtils.isValidBangladeshPhone("+8801912345678"))
    assertTrue(BanglaUtils.isValidBangladeshPhone("8801612345678"))
  }

  @Test
  fun validatesBloodGroupsAndHttpsBannerUrls() {
    assertTrue(BanglaUtils.isValidBloodGroup("O+"))
    assertTrue(BanglaUtils.isValidBloodGroup("ab-"))
    assertFalse(BanglaUtils.isValidBloodGroup("X+"))
    assertFalse(BanglaUtils.isValidBloodGroup(""))

    assertTrue(BanglaUtils.isValidHttpsUrl("https://example.com/banner.jpg"))
    assertFalse(BanglaUtils.isValidHttpsUrl("http://example.com/banner.jpg"))
    assertFalse(BanglaUtils.isValidHttpsUrl("javascript:alert(1)"))
    assertFalse(BanglaUtils.isValidHttpsUrl("https://bad url.com"))
  }

  @Test
  fun resolvesRequiredAtMillisAndDetectsExpiredRequests() {
    val fixedNow = 1_750_000_000_000L
    val urgentMillis = BanglaUtils.resolveRequiredAtMillis("এখনই জরুরি প্রয়োজন", null, fixedNow)
    assertEquals(fixedNow + 6L * 3600_000L, urgentMillis)

    val pickedMidnightUtc = 1_750_032_000_000L
    val pickedResolved = BanglaUtils.resolveRequiredAtMillis("ignored", pickedMidnightUtc, fixedNow)
    assertEquals(pickedMidnightUtc + (23L * 3600_000L + 59L * 60_000L), pickedResolved)

    // Active request older than 72 hours past requiredAtMillis is marked expired
    val fourDaysAgo = fixedNow - 96L * 3600_000L
    assertTrue(BanglaUtils.isExpiredRequest(fourDaysAgo, "ACTIVE", fixedNow))
    // Terminal states are never marked expired
    assertFalse(BanglaUtils.isExpiredRequest(fourDaysAgo, "FULFILLED", fixedNow))
    assertFalse(BanglaUtils.isExpiredRequest(fourDaysAgo, "CANCELLED", fixedNow))
    // Future or within grace window is not expired
    assertFalse(BanglaUtils.isExpiredRequest(fixedNow - 12L * 3600_000L, "URGENT", fixedNow))
  }

  @Test
  fun providesConsistentBengaliLabelsAndRoleHierarchy() {
    assertEquals("অনুমোদিত", StatusLabelsBn.volunteerStatus("APPROVED"))
    assertEquals("বাতিল", StatusLabelsBn.volunteerStatus("REJECTED"))
    assertEquals("পর্যালোচনার অপেক্ষায়", StatusLabelsBn.volunteerStatus("PENDING"))

    assertEquals("সমাধান হয়েছে", StatusLabelsBn.reportStatus("RESOLVED"))
    assertEquals("স্থগিত", StatusLabelsBn.accountStatus("SUSPENDED"))
    assertEquals("পঠিত", StatusLabelsBn.notificationDelivery("SENT", true))
    assertEquals("ব্যর্থ", StatusLabelsBn.notificationDelivery("FAILED", false))

    assertTrue(UserRole.SUPER_ADMIN.hasAdminAccess())
    assertTrue(UserRole.ADMIN.hasAdminAccess())
    assertTrue(UserRole.MODERATOR.hasAdminAccess())
    assertFalse(UserRole.USER.hasAdminAccess())
    assertFalse(UserRole.VERIFIED_VOLUNTEER.hasAdminAccess())
    assertNotNull(UiState.Success("ok"))

    assertEquals("", OrganizationInfo().contactEmail)
    val privateContact = PrivateContact(userId = "u1", phoneNumber = "01711000000", medicalNotes = "Ward 2")
    assertEquals("Ward 2", privateContact.medicalNotes)
  }
}
