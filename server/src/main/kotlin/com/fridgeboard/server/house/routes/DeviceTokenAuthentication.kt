package com.fridgeboard.server.house.routes

import com.fridgeboard.server.house.service.HouseMembership
import io.ktor.server.auth.AuthenticationConfig
import io.ktor.server.auth.bearer

const val DEVICE_TOKEN_AUTHENTICATION = "device-token"

fun AuthenticationConfig.registerDeviceTokenAuthentication(houseMembership: HouseMembership) {
    bearer(DEVICE_TOKEN_AUTHENTICATION) {
        authenticate { tokenCredential ->
            houseMembership.findMemberByToken(tokenCredential.token)
        }
    }
}
