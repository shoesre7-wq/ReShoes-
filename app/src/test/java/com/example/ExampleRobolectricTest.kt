package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.friendlyFirestoreErrorMessage
import com.example.data.remote.isSessionExpiredError
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("ReShoes Technician", appName)
  }

  @Test
  fun `session expired and offline Firestore errors map to user-friendly Indonesian messages`() {
    val unauth = FirebaseFirestoreException(
      "Token expired",
      FirebaseFirestoreException.Code.UNAUTHENTICATED
    )
    val offline = FirebaseFirestoreException(
      "Network down",
      FirebaseFirestoreException.Code.UNAVAILABLE
    )
    val conflict = FirebaseFirestoreException(
      "Concurrent update",
      FirebaseFirestoreException.Code.ABORTED
    )

    assertTrue(isSessionExpiredError(unauth))
    assertFalse(isSessionExpiredError(offline))
    assertTrue(friendlyFirestoreErrorMessage(unauth).contains("Sesi login"))
    assertTrue(friendlyFirestoreErrorMessage(offline).contains("terputus"))
    assertTrue(friendlyFirestoreErrorMessage(conflict).contains("Konflik data"))
  }
}
