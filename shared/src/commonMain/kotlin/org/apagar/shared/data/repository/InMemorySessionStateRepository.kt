package org.apagar.shared.data.repository

import org.apagar.shared.domain.model.SessionState
import org.apagar.shared.domain.repository.SessionStateRepository

/**
 * In-memory [SessionStateRepository] used for single-process resume and tests.
 *
 * It deliberately does not persist across processes: durable handoff for humans and other agents
 * belongs in GitHub artifacts (PRs, issues, workflow artifacts), not in hidden session context.
 */
class InMemorySessionStateRepository : SessionStateRepository {

    private val states = mutableMapOf<String, SessionState>()

    override suspend fun load(sessionId: String): SessionState? = states[sessionId]

    override suspend fun save(state: SessionState) {
        states[state.sessionId] = state
    }

    override suspend fun delete(sessionId: String) {
        states.remove(sessionId)
    }
}
