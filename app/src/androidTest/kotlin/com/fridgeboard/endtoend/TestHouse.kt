package com.fridgeboard.endtoend

import com.fridgeboard.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

// A house made through the server's API, so the tests can join it in the app with its invite code.
class TestHouse(val name: String, val inviteCode: String) {
    companion object {
        fun create(name: String): TestHouse {
            val requestBody = JSONObject()
                .put("houseName", name)
                .put("displayName", "Test host")
                .toString()

            val connection = URL("${BuildConfig.SERVER_URL}/api/houses").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { output -> output.write(requestBody.toByteArray()) }
            val responseBody = connection.inputStream.bufferedReader().use { reader -> reader.readText() }
            connection.disconnect()

            val inviteCode = JSONObject(responseBody).getString("inviteCode")
            return TestHouse(name, inviteCode)
        }
    }
}
