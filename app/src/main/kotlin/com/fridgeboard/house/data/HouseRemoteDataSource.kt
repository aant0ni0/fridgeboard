package com.fridgeboard.house.data

import com.fridgeboard.shared.protocol.CreateHouseRequest
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.JoinHouseRequest
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.ContentConvertException
import java.io.IOException
import javax.inject.Inject

sealed interface HouseRemoteResult<out Response> {
    data class Success<Response>(val response: Response) : HouseRemoteResult<Response>

    data class Failure(val reason: HouseFailure) : HouseRemoteResult<Nothing>
}

enum class HouseFailure {
    INVALID_NAME,
    INVITE_CODE_NOT_FOUND,
    TOO_MANY_ATTEMPTS,
    NO_CONNECTION,
    SERVER_ERROR,
}

class HouseRemoteDataSource @Inject constructor(private val httpClient: HttpClient) {
    suspend fun createHouse(houseName: String, displayName: String): HouseRemoteResult<CreateHouseResponse> {
        val request = CreateHouseRequest(houseName, displayName)
        return post("/api/houses", request)
    }

    suspend fun joinHouse(inviteCode: String, displayName: String): HouseRemoteResult<JoinHouseResponse> {
        val request = JoinHouseRequest(inviteCode, displayName)
        return post("/api/houses/join", request)
    }

    private suspend inline fun <reified Request, reified Response> post(
        path: String,
        request: Request,
    ): HouseRemoteResult<Response> {
        val response = try {
            httpClient.post(path) {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        } catch (exception: IOException) {
            return HouseRemoteResult.Failure(HouseFailure.NO_CONNECTION)
        }

        if (!response.status.isSuccess()) return HouseRemoteResult.Failure(failureOf(response.status))

        return try {
            HouseRemoteResult.Success(response.body())
        } catch (exception: NoTransformationFoundException) {
            HouseRemoteResult.Failure(HouseFailure.SERVER_ERROR)
        } catch (exception: ContentConvertException) {
            HouseRemoteResult.Failure(HouseFailure.SERVER_ERROR)
        }
    }

    private fun failureOf(status: HttpStatusCode): HouseFailure = when (status) {
        HttpStatusCode.BadRequest -> HouseFailure.INVALID_NAME
        HttpStatusCode.NotFound -> HouseFailure.INVITE_CODE_NOT_FOUND
        HttpStatusCode.TooManyRequests -> HouseFailure.TOO_MANY_ATTEMPTS
        else -> HouseFailure.SERVER_ERROR
    }
}
