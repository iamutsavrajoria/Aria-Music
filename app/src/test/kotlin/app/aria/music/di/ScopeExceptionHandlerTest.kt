// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ScopeExceptionHandlerTest {
    @Test fun logsTheClassNameOnlyAndLeavesSiblingsRunning() = runTest {
        val logged = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler) + scopeExceptionHandler { logged += it })
        var siblingRan = false
        scope.launch { throw IllegalStateException("https://secret.example/?token=abc") }
        scope.launch { siblingRan = true }
        assertEquals(1, logged.size)
        assertTrue("IllegalStateException" in logged.single())
        assertTrue("secret" !in logged.single() && "token" !in logged.single())
        assertTrue(siblingRan)
    }
}
