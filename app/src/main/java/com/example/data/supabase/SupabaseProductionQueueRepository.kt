package com.example.data.supabase

import com.example.data.Technician
import java.util.UUID

class SupabaseProductionQueueRepository(
    private val gateway: SupabaseRepositoryGateway,
    private val workshopId: String = "reshoes_main"
) {
    suspend fun linkCurrentMembership(): SupabaseApiResult<Any?> =
        gateway.restClient.callRpc(
            functionName = "link_firebase_workshop_membership",
            arguments = mapOf("p_workshop_id" to workshopId),
            moduleName = "MEMBERSHIP_LINK"
        )

    suspend fun fetchActiveAssignments(
        userRole: String
    ): SupabaseApiResult<List<Map<String, Any?>>> = gateway.restClient.selectRows(
        table = "work_assignments",
        filters = mapOf(
            "archived" to "eq.false",
            "status" to "in.(WAITING,CLAIMED,IN_PROGRESS,PENDING_QC,REWORK,HOLD,BLOCKED)"
        ),
        order = "queue_eligible_at.asc,stage_queue_number.asc",
        limit = 1000,
        moduleName = "PRODUCTION_QUEUE_SNAPSHOT",
        userRole = userRole
    )

    suspend fun claim(
        assignmentId: String,
        technician: Technician,
        requestId: String = UUID.randomUUID().toString()
    ): SupabaseApiResult<Any?> = gateway.restClient.callRpc(
        functionName = "claim_work_assignment",
        arguments = mapOf(
            "p_assignment_legacy_id" to assignmentId,
            "p_technician_legacy_id" to technician.id,
            "p_idempotency_key" to requestId
        )
    )

    suspend fun reassign(
        assignmentId: String,
        technician: Technician,
        reason: String,
        requestId: String = UUID.randomUUID().toString()
    ): SupabaseApiResult<Any?> = gateway.restClient.callRpc(
        functionName = "reassign_work_assignment",
        arguments = mapOf(
            "p_assignment_legacy_id" to assignmentId,
            "p_technician_legacy_id" to technician.id,
            "p_reason" to reason,
            "p_idempotency_key" to requestId
        )
    )

    suspend fun start(
        assignmentId: String,
        requestId: String = UUID.randomUUID().toString()
    ): SupabaseApiResult<Any?> = gateway.restClient.callRpc(
        functionName = "start_work_assignment",
        arguments = mapOf(
            "p_assignment_legacy_id" to assignmentId,
            "p_idempotency_key" to requestId
        )
    )

    suspend fun submit(
        assignmentId: String,
        workResult: String,
        workNotes: String,
        requestId: String = UUID.randomUUID().toString()
    ): SupabaseApiResult<Any?> = gateway.restClient.callRpc(
        functionName = "submit_work_assignment",
        arguments = mapOf(
            "p_assignment_legacy_id" to assignmentId,
            "p_work_result" to workResult,
            "p_work_notes" to workNotes,
            "p_idempotency_key" to requestId
        )
    )

    suspend fun review(
        assignmentId: String,
        approved: Boolean,
        notes: String,
        rejectionReason: String,
        evidencePhotoId: String?,
        requestId: String = UUID.randomUUID().toString()
    ): SupabaseApiResult<Any?> = gateway.restClient.callRpc(
        functionName = "review_work_assignment",
        arguments = mapOf(
            "p_assignment_legacy_id" to assignmentId,
            "p_approved" to approved,
            "p_notes" to notes,
            "p_rejection_reason" to rejectionReason,
            "p_idempotency_key" to requestId,
            "p_evidence_photo_id" to evidencePhotoId
        )
    )
}
