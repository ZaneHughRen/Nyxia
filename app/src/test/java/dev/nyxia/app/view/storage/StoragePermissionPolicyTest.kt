package dev.nyxia.app.view.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoragePermissionPolicyTest {

    private class FakeStore(explained: Boolean = false) {
        var explained: Boolean = explained
        val prompt = StoragePermissionPrompt(
            alreadyExplained = { this.explained },
            markExplained = { this.explained = true }
        )
    }

    @Test
    fun explainsOnceWhenPermissionMissing() {
        val store = FakeStore()
        assertTrue(store.prompt.shouldAutoExplain(false))
        store.prompt.onAutoExplanationShown()
        assertFalse(store.prompt.shouldAutoExplain(false))
    }

    @Test
    fun doesNotConsumeExplanationWhenPermissionAlreadyGranted() {
        val store = FakeStore()
        assertFalse(store.prompt.shouldAutoExplain(true))
        assertFalse(store.explained)
        assertTrue(store.prompt.shouldAutoExplain(false))
    }

    @Test
    fun cancelDenyReturnWithoutGrantAndGrantAllCountAsExplained() {
        val outcomes = listOf("cancel", "deny", "return-without-grant", "grant")
        for (outcome in outcomes) {
            val store = FakeStore()
            assertTrue(outcome, store.prompt.shouldAutoExplain(false))
            store.prompt.onAutoExplanationShown()
            val grantedAfterwards = outcome == "grant"
            assertFalse(outcome, store.prompt.shouldAutoExplain(grantedAfterwards))
            assertTrue(outcome, store.explained)
        }
    }

    @Test
    fun recreationAndProcessRestartKeepExplanationConsumed() {
        val store = FakeStore()
        store.prompt.onAutoExplanationShown()
        val recreated = StoragePermissionPrompt(
            alreadyExplained = { store.explained },
            markExplained = { store.explained = true }
        )
        assertFalse(recreated.shouldAutoExplain(false))
        val restarted = FakeStore(store.explained)
        assertFalse(restarted.prompt.shouldAutoExplain(false))
    }

    @Test
    fun markedBeforeDialogOutcomeSoRepeatedChecksDuringDisplayDoNotReopen() {
        val store = FakeStore()
        assertTrue(store.prompt.shouldAutoExplain(false))
        store.prompt.onAutoExplanationShown()
        assertFalse(store.prompt.shouldAutoExplain(false))
    }

    @Test
    fun gateBlocksDuplicateAndOverlappingRequestsUntilEnded() {
        val gate = StoragePermissionGate()
        assertFalse(gate.tryBegin(blockedByOther = true))
        assertFalse(gate.pending)
        assertTrue(gate.tryBegin())
        assertTrue(gate.pending)
        assertFalse(gate.tryBegin())
        gate.end()
        assertFalse(gate.pending)
        assertTrue(gate.tryBegin())
    }
}
