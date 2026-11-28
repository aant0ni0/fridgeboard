package com.fridgeboard.house.data

import com.fridgeboard.shared.protocol.CreateHouseRequest
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.JoinHouseRequest
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import java.io.IOException
import javax.inject.Inject

class HouseRemoteDataSource @Inject constructor(private val httpClient: HttpClient) {
    suspend fun createHouse(houseName: String, displayName: String): HouseResult<CreateHouseResponse> {
        val request = CreateHouseRequest(houseName, displayName)
        return post("/api/houses", request)
    }

    suspend fun joinHouse(inviteCode: String, displayName: String): HouseResult<JoinHouseResponse> {
        val request = JoinHouseRequest(inviteCode, displayName)
        return post("/api/houses/join", request)
    }

    suspend fun leaveHouse(token: String): HouseResult<Unit> {
        val response = try {
            httpClient.post("/api/houses/leave") { bearerAuth(token) }
        } catch (exception: IOException) {
            return HouseResult.Failure(HouseFailure.NO_CONNECTION)
        }

        // 401 means the token is no longer valid, so this phone has already left (D58).
        val hasLeft = response.status.isSuccess() || response.status == HttpStatusCode.Unauthorized
        if (!hasLeft) return HouseResult.Failure(HouseFailure.SERVER_ERROR)
        return HouseResult.Success(Unit)
    }

    private suspend inline fun <reified Request, reified Response> post(
        path: String,
        request: Request,
    ): HouseResult<Response> {
        val response = try {
            httpClient.post(path) {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        } catch (exception: IOException) {
            return HouseResult.Failure(HouseFailure.NO_CONNECTION)
        }

        if (!response.status.isSuccess()) return HouseResult.Failure(failureOf(response.status))

        return try {
            HouseResult.Success(response.body())
        } catch (exception: NoTransformationFoundException) {
            HouseResult.Failure(HouseFailure.SERVER_ERROR)
        } catch (exception: ContentConvertException) {
            HouseResult.Failure(HouseFailure.SERVER_ERROR)
        }
    }

    private fun failureOf(status: HttpStatusCode): HouseFailure = when (status) {
        HttpStatusCode.BadRequest -> HouseFailure.INVALID_NAME
        HttpStatusCode.NotFound -> HouseFailure.INVITE_CODE_NOT_FOUND
        HttpStatusCode.TooManyRequests -> HouseFailure.TOO_MANY_ATTEMPTS
        else -> HouseFailure.SERVER_ERROR
    }
}
