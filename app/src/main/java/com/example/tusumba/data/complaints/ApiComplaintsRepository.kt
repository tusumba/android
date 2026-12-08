package com.example.tusumba.data.complaints

import com.example.tusumba.data.moderation.api.ComplaintsApi
import com.example.tusumba.data.moderation.model.Complaint
import com.example.tusumba.data.moderation.model.ComplaintCreate
import com.example.tusumba.data.moderation.model.ComplaintPage
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.Response

private enum class ComplaintOperation(val fallback: String) {
    SUBMIT("Не удалось отправить жалобу. Попробуйте позже."),
    LIST("Не удалось загрузить жалобы. Попробуйте позже."),
    DETAIL("Не удалось загрузить статус жалобы. Попробуйте позже."),
}

class ApiComplaintsRepository(private val api: ComplaintsApi, private val json: Json) : ComplaintsRepository {
    override suspend fun submit(request: ComplaintCreate): Complaint =
        execute(ComplaintOperation.SUBMIT, { api.createComplaint(request) }) { result ->
            require(result.targetType == request.targetType && result.targetId == request.targetId) {
                "Unexpected complaint target"
            }
        }

    override suspend fun list(page: Int): ComplaintPage =
        execute(ComplaintOperation.LIST, { api.listMyComplaints(page = page, size = 20) }) { result ->
            require(result.page == page && result.page >= 1 && result.propertySize in 1..100 &&
                result.total >= 0 && result.items.size <= result.propertySize) { "Invalid complaints pagination" }
        }

    override suspend fun get(id: UUID): Complaint =
        execute(ComplaintOperation.DETAIL, { api.getMyComplaint(id) }) { result ->
            require(result.id == id) { "Unexpected complaint id" }
        }

    private suspend fun <T> execute(
        operation: ComplaintOperation,
        call: suspend () -> Response<T>,
        validate: (T) -> Unit,
    ): T = try {
        val response = call()
        if (!response.isSuccessful) throw response.failure(operation)
        val body = response.body() ?: throw IOException("Empty Moderation response")
        validate(body)
        body
    } catch (error: ComplaintApiException) {
        throw error
    } catch (error: IOException) {
        throw IOException(operation.fallback, error)
    } catch (error: IllegalArgumentException) {
        throw IOException(operation.fallback, error)
    } catch (error: DateTimeException) {
        throw IOException(operation.fallback, error)
    }

    private fun <T> Response<T>.failure(operation: ComplaintOperation): ComplaintApiException {
        val raw = try { errorBody()?.use { it.string() } } catch (_: IOException) { null }
        val error = try {
            (raw?.let { json.parseToJsonElement(it) } as? JsonObject)?.get("error") as? JsonObject
        } catch (_: IllegalArgumentException) { null }
        val machineCode = error.string("code")
        val serverMessage = error.string("message")?.takeIf { it.isNotBlank() }
        val reasonError = serverMessage == "Выберите причину жалобы." ||
            (error?.get("details") as? JsonArray)?.any { (it as? JsonObject).string("field") == "reason" } == true
        val message = when {
            code() >= 500 -> operation.fallback
            code() == 401 -> "Войдите, чтобы продолжить."
            code() == 404 && operation == ComplaintOperation.SUBMIT -> "Объект жалобы недоступен."
            code() == 404 && operation == ComplaintOperation.DETAIL -> "Жалоба не найдена."
            code() == 409 && operation == ComplaintOperation.SUBMIT -> "Жалоба уже отправлена."
            machineCode == "complaint_target_unavailable" -> "Объект жалобы недоступен."
            machineCode == "complaint_not_found" -> "Жалоба не найдена."
            machineCode == "complaint_duplicate" -> "Жалоба уже отправлена."
            code() == 422 && reasonError -> "Выберите причину жалобы."
            else -> serverMessage ?: operation.fallback
        }
        return ComplaintApiException(code(), machineCode, message)
    }

    private fun JsonObject?.string(key: String) = (this?.get(key) as? JsonPrimitive)?.contentOrNull
}
