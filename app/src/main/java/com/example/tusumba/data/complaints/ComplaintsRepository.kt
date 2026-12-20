package com.example.tusumba.data.complaints

import com.example.tusumba.data.moderation.model.Complaint
import com.example.tusumba.data.moderation.model.ComplaintCreate
import com.example.tusumba.data.moderation.model.ComplaintPage
import java.io.IOException
import java.util.UUID

interface ComplaintsRepository {
    suspend fun submit(request: ComplaintCreate): Complaint
    suspend fun list(page: Int = 1): ComplaintPage
    suspend fun get(id: UUID): Complaint
}

class ComplaintApiException(
    val status: Int,
    val code: String?,
    override val message: String,
) : IOException(message)
