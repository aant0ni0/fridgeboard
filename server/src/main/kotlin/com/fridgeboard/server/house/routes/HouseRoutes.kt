package com.fridgeboard.server.house.routes

import com.fridgeboard.server.house.data.Member
import com.fridgeboard.server.house.service.HouseMembership
import com.fridgeboard.server.house.service.MembershipResult
import com.fridgeboard.shared.protocol.CreateHouseRequest
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.ErrorCode
import com.fridgeboard.shared.protocol.ErrorResponse
import com.fridgeboard.shared.protocol.JoinHouseRequest
import com.fridgeboard.shared.protocol.JoinHouseResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

fun Route.houseRoutes(houseMembership: HouseMembership) {
    rateLimit(CREATE_HOUSE_RATE_LIMIT) {
        createHouseRoute(houseMembership)
    }
    rateLimit(JOIN_HOUSE_RATE_LIMIT) {
        joinHouseRoute(houseMembership)
    }
    authenticate(DEVICE_TOKEN_AUTHENTICATION) {
        leaveHouseRoute(houseMembership)
    }
}

private fun Route.createHouseRoute(houseMembership: HouseMembership) {
    post("/houses") {
        val request = call.receive<CreateHouseRequest>()
        val result = houseMembership.createHouse(request.houseName, request.displayName)
        val membership = when (result) {
            is MembershipResult.Joined -> result.membership
            is MembershipResult.Failure -> return@post call.respondFailure(result)
        }

        val response = CreateHouseResponse(
            houseId = membership.houseId,
            houseName = membership.houseName,
            memberId = membership.memberId,
            inviteCode = membership.inviteCode,
            token = membership.token,
        )
        call.respond(HttpStatusCode.Created, response)
    }
}

private fun Route.joinHouseRoute(houseMembership: HouseMembership) {
    post("/houses/join") {
        val request = call.receive<JoinHouseRequest>()
        val result = houseMembership.joinHouse(request.inviteCode, request.displayName)
        val membership = when (result) {
            is MembershipResult.Joined -> result.membership
            is MembershipResult.Failure -> return@post call.respondFailure(result)
        }

        val response = JoinHouseResponse(
            houseId = membership.houseId,
            houseName = membership.houseName,
            memberId = membership.memberId,
            inviteCode = membership.inviteCode,
            token = membership.token,
        )
        call.respond(HttpStatusCode.OK, response)
    }
}

private fun Route.leaveHouseRoute(houseMembership: HouseMembership) {
    post("/houses/leave") {
        val member = call.principal<Member>() ?: return@post
        houseMembership.leaveHouse(member)
        call.respond(HttpStatusCode.NoContent)
    }
}

private suspend fun ApplicationCall.respondFailure(failure: MembershipResult.Failure) {
    when (failure) {
        MembershipResult.InvalidName -> respond(
            HttpStatusCode.BadRequest,
            ErrorResponse(ErrorCode.INVALID_REQUEST, "Names must be 1 to 40 characters long."),
        )

        MembershipResult.InviteCodeNotFound -> respond(
            HttpStatusCode.NotFound,
            ErrorResponse(ErrorCode.INVITE_CODE_NOT_FOUND, "No house uses this invite code."),
        )
    }
}
