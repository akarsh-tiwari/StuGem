package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SecureTokenStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app metadata matches StuGem v0_1_0`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("StuGem", context.getString(R.string.app_name))
        assertEquals("v0.1.0", context.getString(R.string.app_version))
        assertEquals("0.1.0", BuildConfig.VERSION_NAME)
        assertEquals(1, BuildConfig.VERSION_CODE)
    }

    @Test
    fun `secure token store persists and clears GitHub credentials`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureTokenStore(context)
        store.clearGitHubCredentials()
        assertNull(store.getGitHubToken())

        store.saveGitHubToken("test_token_value", "octocat")
        assertEquals("test_token_value", store.getGitHubToken())
        assertEquals("octocat", store.getGitHubUsername())

        store.clearGitHubCredentials()
        assertNull(store.getGitHubToken())
        assertNull(store.getGitHubUsername())
    }
}
