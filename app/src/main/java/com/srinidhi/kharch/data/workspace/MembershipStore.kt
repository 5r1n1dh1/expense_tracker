package com.srinidhi.kharch.data.workspace

import com.srinidhi.kharch.data.remote.dto.WorkspaceDto

/**
 * The transactional half of workspace membership (plan §6.2, decision D1).
 *
 * Implemented by [com.srinidhi.kharch.data.remote.FirestoreRemoteDataSource].
 */
interface MembershipStore {

    /** The workspace document, or `null` when no ledger exists yet. */
    suspend fun readWorkspace(workspaceId: String): WorkspaceDto?

    /** Discovers all cloud workspaces that already include [uid] in `memberUids`. */
    suspend fun findWorkspacesForMember(uid: String): List<WorkspaceDto>

    /** Creates the document, or updates it if it already exists (an idempotent upsert). */
    suspend fun createWorkspace(document: WorkspaceDto)

    /** Appends [uid] to the member list atomically. */
    suspend fun addMember(workspaceId: String, uid: String)

    /** Joins an existing shared workspace by [workspaceId] and returns the updated document. */
    suspend fun joinWorkspace(workspaceId: String, uid: String): WorkspaceDto

    /** Removes [uid] from the member list atomically. Throws when it would empty the ledger. */
    suspend fun removeMember(workspaceId: String, uid: String)
}
