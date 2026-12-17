package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.update.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `parseLatestReleaseJson detects newer APK release and ignores same or draft`() {
    val newerJson = """
      {
        "tag_name": "v1.4.2",
        "name": "زېرەك يىغىن v1.4.2",
        "body": "ئاۋاز سۈپىتى يۇقىرى كۆتۈرۈلدى.",
        "html_url": "https://github.com/raxid1228-ux/meet/releases/tag/v1.4.2",
        "draft": false,
        "assets": [
          {
            "name": "zerek-yighin-v1.4.2-release.apk",
            "browser_download_url": "https://github.com/raxid1228-ux/meet/releases/download/v1.4.2/zerek-yighin-v1.4.2-release.apk"
          },
          {
            "name": "zerek-yighin-v1.4.2.apk",
            "browser_download_url": "https://github.com/raxid1228-ux/meet/releases/download/v1.4.2/zerek-yighin-v1.4.2.apk"
          }
        ]
      }
    """.trimIndent()

    val update = AppUpdateChecker.parseLatestReleaseJson(newerJson, "1.4.1")
    assertNotNull(update)
    assertEquals("v1.4.2", update!!.versionTag)
    assertEquals("1.4.2", update.versionName)
    assertEquals(
      "https://github.com/raxid1228-ux/meet/releases/download/v1.4.2/zerek-yighin-v1.4.2.apk",
      update.apkDownloadUrl
    )

    val sameVersion = AppUpdateChecker.parseLatestReleaseJson(newerJson, "1.4.2")
    assertNull(sameVersion)

    val draftJson = newerJson.replace("\"draft\": false", "\"draft\": true")
    assertNull(AppUpdateChecker.parseLatestReleaseJson(draftJson, "1.4.1"))
  }
}

