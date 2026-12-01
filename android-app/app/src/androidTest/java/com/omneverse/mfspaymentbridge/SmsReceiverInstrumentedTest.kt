package com.omneverse.mfspaymentbridge

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Placeholder instrumented test — real receiver tests need a device or
 * emulator (./gradlew connectedDebugAndroidTest). The parser logic itself
 * is covered by JVM unit tests in app/src/test (no device needed).
 */
@RunWith(AndroidJUnit4::class)
class SmsReceiverInstrumentedTest {
    @Test fun appContextHasExpectedPackage() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.omneverse.mfspaymentbridge", ctx.packageName)
    }
}
