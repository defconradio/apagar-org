@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.apagar.shared.domain.service.ChatTurn
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.js.js
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PROBE_TIMEOUT_MS = 5_000L

private external interface NanoProbe : JsAny {
    val opening: Promise<JsAny?>
    val streaming: Promise<JsAny?>
    val aborted: Boolean
    val cancelled: Boolean
    val destroyed: Int
    fun finishOpening(): Promise<JsAny?>
    fun restore()
}

// Deliberately ignore abort during creation: Chrome may deliver an already queued result.
private fun installProbe(): NanoProbe = js(
    """(() => {
        const original = Object.getOwnPropertyDescriptor(globalThis, 'LanguageModel');
        let opening, streaming, finish, signal, cancelled = false, destroyed = 0;
        const probe = {
            opening: new Promise(resolve => { opening = resolve; }),
            streaming: new Promise(resolve => { streaming = resolve; }),
            get aborted() { return signal.aborted; },
            get cancelled() { return cancelled; },
            get destroyed() { return destroyed; },
            finishOpening() { finish(); return Promise.resolve(); },
            restore() {
                if (original) Object.defineProperty(globalThis, 'LanguageModel', original);
                else delete globalThis.LanguageModel;
            }
        };
        Object.defineProperty(globalThis, 'LanguageModel', { configurable: true, value: {
            availability: async () => 'available',
            create(options) {
                signal = options.signal;
                opening();
                return new Promise(resolve => {
                    finish = () => resolve({
                        destroy() { destroyed++; },
                        promptStreaming() {
                            return new ReadableStream({
                                start() { streaming(); },
                                cancel() { cancelled = true; }
                            });
                        }
                    });
                });
            }
        }});
        return probe;
    })()"""
)

class ChromePromptLifecycleTest {
    @Test
    fun switchDuringStartupDestroysLateResult() = runTest {
        withProbe { engine, probe ->
            launch { engine.warmUp() }
            probe.opening.await()
            engine.releaseForSwitch()
            assertTrue(probe.aborted)
            probe.finishOpening().await()
            assertEquals(1, probe.destroyed)
        }
    }

    @Test
    fun switchWaitsForActiveStreamCleanup() = runTest {
        withProbe { engine, probe ->
            launch { engine.generateTurn(ChatTurn("Test")).collect() }
            probe.opening.await()
            probe.finishOpening().await()
            probe.streaming.await()
            engine.releaseForSwitch()
            assertTrue(probe.cancelled)
            assertTrue(probe.aborted)
            assertEquals(1, probe.destroyed)
        }
    }

    private suspend fun withProbe(
        test: suspend CoroutineScope.(ChromePromptLlmEngine, NanoProbe) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val engine = ChromePromptLlmEngine()
        val probe = installProbe()
        try {
            withTimeout(PROBE_TIMEOUT_MS) { test(engine, probe) }
        } finally {
            engine.close()
            probe.restore()
        }
    }
}
