package com.example.tusumba.data.complaints

import com.example.tusumba.data.moderation.api.ComplaintsApi
import com.example.tusumba.data.moderation.model.ComplaintCreate
import com.example.tusumba.data.moderation.model.ComplaintReason
import com.example.tusumba.data.moderation.model.ComplaintStatus
import com.example.tusumba.data.moderation.model.ComplaintTargetType
import com.example.tusumba.di.NetworkModule
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class ApiComplaintsRepositoryTest {
    private val server = MockWebServer()
    private val json = NetworkModule.provideJson()
    private lateinit var repository: ComplaintsRepository
    private val complaintId = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val targetId = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val versionId = UUID.fromString("00000000-0000-0000-0000-000000000003")
    private val otherId = UUID.fromString("00000000-0000-0000-0000-000000000004")
    private val create = ComplaintCreate(ComplaintTargetType.event, targetId, ComplaintReason.misleading_info,
        "Расписание не соответствует описанию")

    @Before fun setup() {
        server.start()
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer local-test").build())
            }.build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(ComplaintsApi::class.java)
        repository = ApiComplaintsRepository(api, json)
    }

    @After fun cleanup() { server.shutdown() }

    private fun response(body: String, status: Int = 200) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody(body)

    private fun complaint(
        status: String = "new",
        type: String = "event",
        id: UUID = complaintId,
        target: UUID = targetId,
    ) = """{"id":"$id","target_type":"$type","target_id":"$target","target_version_id":"$versionId","reason":"misleading_info","comment":"Расписание не соответствует описанию","status":"$status","created_at":"2026-12-09T01:00:00Z","moderator_comment":${if (status in setOf("true", "false")) "\"Результат проверки\"" else "null"},"processed_at":${if (status in setOf("true", "false")) "\"2026-12-09T02:30:00Z\"" else "null"}}"""

    @Test fun eventAndClubSubmissionPreserveExactTargetAndUseOnlyPublicCreateFields() = runTest {
        for (type in listOf(ComplaintTargetType.event, ComplaintTargetType.club)) {
            server.enqueue(response(complaint(type = type.value), 201))
            val result = repository.submit(create.copy(targetType = type))
            val sent = server.takeRequest()
            assertEquals("POST", sent.method)
            assertEquals("/v1/complaints", sent.path)
            assertEquals("Bearer local-test", sent.getHeader("Authorization"))
            val body = json.parseToJsonElement(sent.body.readUtf8()).jsonObject
            assertEquals(type.value, body.getValue("target_type").jsonPrimitive.content)
            assertEquals(targetId.toString(), body.getValue("target_id").jsonPrimitive.content)
            assertEquals("misleading_info", body.getValue("reason").jsonPrimitive.content)
            assertEquals(create.comment, body.getValue("comment").jsonPrimitive.content)
            assertFalse(body.containsKey("target_version_id"))
            assertFalse(body.containsKey("author_user_id"))
            assertEquals(versionId, result.targetVersionId)
        }
    }

    @Test fun submittedComplaintAppearsInListAndDetailReflectsModeratorResolution() = runTest {
        server.enqueue(response(complaint(), 201))
        val submitted = repository.submit(create)
        assertEquals(ComplaintStatus.new, submitted.status)
        server.takeRequest()
        server.enqueue(response("""{"items":[${complaint()}],"total":1,"page":1,"size":20}"""))
        val listed = repository.list().items.single()
        assertEquals(submitted, listed)
        assertEquals("/v1/me/complaints?page=1&size=20", server.takeRequest().path)
        server.enqueue(response(complaint(status = "extra_check")))
        assertEquals(ComplaintStatus.extra_check, repository.get(submitted.id).status)
        assertEquals("/v1/me/complaints/$complaintId", server.takeRequest().path)
        server.enqueue(response(complaint(status = "true")))
        val resolved = repository.get(submitted.id)
        assertEquals(ComplaintStatus.`true`, resolved.status)
        assertEquals("Результат проверки", resolved.moderatorComment)
        assertEquals(OffsetDateTime.parse("2026-12-09T02:30:00Z"), resolved.processedAt)
        assertEquals(versionId, resolved.targetVersionId)
        assertEquals(4, server.requestCount)
    }

    @Test fun listKeepsServerOrderPaginationAndRejectedResult() = runTest {
        server.enqueue(response("""{"items":[${complaint(id = otherId)},${complaint(status = "false")}],"total":22,"page":2,"size":20}"""))
        val page = repository.list(2)
        assertEquals("/v1/me/complaints?page=2&size=20", server.takeRequest().path)
        assertEquals(listOf(otherId, complaintId), page.items.map { it.id })
        assertEquals(ComplaintStatus.`false`, page.items.last().status)
        assertEquals("Результат проверки", page.items.last().moderatorComment)
        assertEquals(22, page.total)
    }

    @Test fun notFoundErrorsDistinguishTargetFromPrivateComplaint() = runTest {
        server.enqueue(response("""{"error":{"code":"complaint_target_unavailable","message":"server text"}}""", 404))
        val submitError = apiError { repository.submit(create) }
        assertEquals("Объект жалобы недоступен.", submitError.message)
        assertEquals("complaint_target_unavailable", submitError.code)
        server.enqueue(response("""{"error":{"code":"complaint_not_found","message":"server text"}}""", 404))
        val detailError = apiError { repository.get(complaintId) }
        assertEquals(404, detailError.status)
        assertEquals("Жалоба не найдена.", detailError.message)
    }

    @Test fun duplicateAndReasonValidationUseExactRequirementMessages() = runTest {
        server.enqueue(response("""{"error":{"code":"complaint_duplicate","message":"duplicate"}}""", 409))
        assertEquals("Жалоба уже отправлена.", apiError { repository.submit(create) }.message)
        server.enqueue(response("""{"error":{"code":"validation_error","message":"Проверьте поля","details":[{"field":"reason","message":"required"}]}}""", 422))
        assertEquals("Выберите причину жалобы.", apiError { repository.submit(create) }.message)
        server.enqueue(response("""{"error":{"code":"validation_error","message":"Комментарий слишком длинный.","details":[{"field":"comment","message":"too long"}]}}""", 422))
        assertEquals("Комментарий слишком длинный.", apiError { repository.submit(create) }.message)
    }

    @Test fun unauthorizedDoesNotRetryWithoutCredentials() = runTest {
        server.enqueue(response("""{"error":{"code":"token_expired","message":"expired"}}""", 401))
        val error = apiError { repository.list() }
        assertEquals(401, error.status)
        assertEquals("token_expired", error.code)
        assertEquals("Войдите, чтобы продолжить.", error.message)
        assertEquals(1, server.requestCount)
    }

    @Test fun serviceAndNetworkFailuresUseOperationSpecificRetryMessages() = runTest {
        server.enqueue(response("<html>upstream unavailable</html>", 503))
        assertEquals("Не удалось отправить жалобу. Попробуйте позже.", apiError { repository.submit(create) }.message)
        server.enqueue(response("{}", 502))
        assertEquals("Не удалось загрузить жалобы. Попробуйте позже.", apiError { repository.list() }.message)
        server.enqueue(response("{}", 500))
        assertEquals("Не удалось загрузить статус жалобы. Попробуйте позже.", apiError { repository.get(complaintId) }.message)
        val api = mockk<ComplaintsApi>()
        coEvery { api.createComplaint(any()) } throws IOException("Socket unavailable")
        coEvery { api.getMyComplaint(any()) } throws IOException("Socket unavailable")
        val offline = ApiComplaintsRepository(api, json)
        ioError("Не удалось отправить жалобу. Попробуйте позже.") { offline.submit(create) }
        ioError("Не удалось загрузить статус жалобы. Попробуйте позже.") { offline.get(complaintId) }
    }

    @Test fun wrongTargetOrComplaintIdCannotBeTreatedAsSuccessfulResponse() = runTest {
        server.enqueue(response(complaint(target = otherId), 201))
        ioError("Не удалось отправить жалобу. Попробуйте позже.") { repository.submit(create) }
        server.enqueue(response(complaint(type = "club"), 201))
        ioError("Не удалось отправить жалобу. Попробуйте позже.") { repository.submit(create) }
        server.enqueue(response(complaint(id = otherId)))
        ioError("Не удалось загрузить статус жалобы. Попробуйте позже.") { repository.get(complaintId) }
    }

    @Test fun malformedOrEmptyDetailCannotCrashTheScreen() = runTest {
        for (body in listOf("{}", complaint().replace("2026-12-09T01:00:00Z", "invalid-date"),
            complaint().replace(complaintId.toString(), "invalid-id"), complaint().replace("\"status\":\"new\"", "\"status\":\"unknown\""))) {
            server.enqueue(response(body))
            ioError("Не удалось загрузить статус жалобы. Попробуйте позже.") { repository.get(complaintId) }
        }
        server.enqueue(MockResponse().setResponseCode(204))
        ioError("Не удалось загрузить статус жалобы. Попробуйте позже.") { repository.get(complaintId) }
    }

    @Test fun invalidPaginationIsRetryableRatherThanOpeningAnIncorrectPage() = runTest {
        for (metadata in listOf("\"total\":0,\"page\":0,\"size\":20", "\"total\":0,\"page\":2,\"size\":20",
            "\"total\":-1,\"page\":1,\"size\":20", "\"total\":0,\"page\":1,\"size\":0")) {
            server.enqueue(response("""{"items":[],$metadata}"""))
            ioError("Не удалось загрузить жалобы. Попробуйте позже.") { repository.list() }
        }
    }

    @Test fun cancellationRemainsCancellation() = runTest {
        val api = mockk<ComplaintsApi>()
        coEvery { api.createComplaint(any()) } throws CancellationException("Screen closed")
        try { ApiComplaintsRepository(api, json).submit(create); fail() }
        catch (error: CancellationException) { assertEquals("Screen closed", error.message) }
    }

    private suspend fun apiError(call: suspend () -> Any): ComplaintApiException = try {
        call(); throw AssertionError("Expected complaint API failure")
    } catch (error: ComplaintApiException) { error }

    private suspend fun ioError(message: String, call: suspend () -> Any) {
        try { call(); fail("Expected retryable failure") } catch (error: IOException) { assertEquals(message, error.message) }
    }
}
