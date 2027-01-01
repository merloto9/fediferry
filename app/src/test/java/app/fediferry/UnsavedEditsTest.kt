/*
 * FediFerry — share a meme screenshot straight to Mastodon.
 * Copyright (C) 2026 Jasper Ramthun
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package app.fediferry

import app.fediferry.api.LockDto
import app.fediferry.api.PostDto
import app.fediferry.api.PostPatch
import app.fediferry.backend.PostBackend
import app.fediferry.client.ServerException
import app.fediferry.drafts.UnsavedEdits
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.Proxy

/** Going back from a draft never waits for the server; what was typed arrives all the same. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class UnsavedEditsTest {

    @get:Rule val folder = TemporaryFolder()

    private val post = PostDto(id = "p", stage = "DRAFT", version = 3, body = "old", createdAt = 0, updatedAt = 0)
    private val typed = post.copy(body = "new")
    private val scope = CoroutineScope(UnconfinedTestDispatcher())
    private val backend = FakeBackend(post)

    private fun edits() = UnsavedEdits(folder.root.resolve("edits.json"), scope)
    private fun UnsavedEdits.leave(from: PostDto? = post, to: PostDto? = typed) = leave(backend, "p", from, to) { from?.let { f -> to?.let { f to it } } }

    @Test
    fun `an edit is saved and the draft let go of`() {
        val edits = edits().apply { leave() }
        assertEquals("new", backend.stored.body)
        assertEquals(listOf("lock", "patch", "unlock"), backend.calls)
        assertTrue(edits.all.value.isEmpty())
    }

    @Test
    fun `without an edit only the lock goes`() {
        edits().leave(post, post)
        edits().leave(null, null)
        assertEquals(listOf("unlock", "unlock"), backend.calls)
    }

    @Test
    fun `without a connection the edit waits, also over a restart, and is saved later`() {
        backend.failure = ServerException(0, "client.unreachable")
        edits().leave()
        val later = edits()
        assertEquals("new", later.of("k", "p")?.edited?.body)
        assertTrue(later.all.value.single().failed)

        later.retry(backend)
        assertEquals("old", backend.stored.body)
        backend.failure = null
        later.retry(backend)
        assertEquals("new", backend.stored.body)
        assertTrue(edits().all.value.isEmpty())
    }

    @Test
    fun `another phone's change is not written over, and said`() = runBlocking {
        backend.stored = post.copy(version = 4, body = "theirs")
        val edits = edits()
        var lost: String? = null
        scope.launch { lost = edits.lost.first() }
        edits.leave()
        assertEquals("theirs", backend.stored.body)
        assertEquals(UnsavedEdits.LOST, lost)
        assertTrue(edits.all.value.isEmpty())
    }

    @Test
    fun `a save whose answer got lost is not taken for a conflict`() {
        backend.stored = typed.copy(version = 4)
        val edits = edits()
        var lost: String? = null
        scope.launch { lost = edits.lost.first() }
        edits.leave()
        assertNull(lost)
        assertTrue(edits.all.value.isEmpty())
    }

    @Test
    fun `while another phone edits, the edit is kept`() {
        backend.failure = ServerException(423, "post.locked")
        val edits = edits().apply { leave() }
        assertEquals("new", edits.of("k", "p")?.edited?.body)
    }

    @Test
    fun `opening the draft again waits for the save`() = runBlocking {
        backend.gate = CompletableDeferred()
        val edits = edits().apply { leave() }
        var opened = false
        scope.launch { edits.settle("p"); opened = true }
        assertEquals(false, opened)
        backend.gate?.complete(Unit)
        assertTrue(opened)
        assertEquals("new", backend.stored.body)
    }

    private class FakeBackend(var stored: PostDto) : PostBackend by unused {
        val calls = mutableListOf<String>()
        var failure: ServerException? = null
        var gate: CompletableDeferred<Unit>? = null
        override val key = "k"
        override suspend fun post(id: String) = stored
        override suspend fun lockPost(id: String, force: Boolean): LockDto {
            failure?.let { throw it }
            gate?.await()
            calls += "lock"
            return LockDto("d", "", 0)
        }
        override suspend fun unlockPost(id: String) { calls += "unlock" }
        override suspend fun patchPost(id: String, version: Long, patch: PostPatch): PostDto {
            if (version != stored.version) throw ServerException(409, "post.version_conflict")
            calls += "patch"
            stored = stored.copy(version = version + 1, body = patch.body ?: stored.body)
            return stored
        }
    }

    private companion object {
        val unused = Proxy.newProxyInstance(PostBackend::class.java.classLoader, arrayOf(PostBackend::class.java)) { _, method, _ ->
            error("not expected: ${method.name}")
        } as PostBackend
    }
}
