package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.NetworkSource
import com.example.model.SenderNode
import com.example.model.SenderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app_name and firestore_database_id resolve properly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    val dbId = context.getString(R.string.firestore_database_id)
    assertEquals("AM Freenet", appName)
    assertNotNull(dbId)
    assert(dbId.isNotBlank())
  }

  @Test
  fun `sender node calculates remaining quota and full status accurately`() {
    val node =
      SenderNode(
        id = "s1",
        ownerUid = "u1",
        displayName = "Mr AM Internet",
        status = SenderStatus.ONLINE.name,
        networkSource = NetworkSource.MOBILE_DATA.name,
        quotaBytes = 1000L,
        usedBytes = 400L,
        activeReceivers = 3L,
        maxReceivers = 3L,
      )
    assertEquals(600L, node.remainingBytes)
    assertEquals(SenderStatus.FULL, node.effectiveStatus)
    assertEquals(NetworkSource.MOBILE_DATA, node.parsedSource)
  }
}
