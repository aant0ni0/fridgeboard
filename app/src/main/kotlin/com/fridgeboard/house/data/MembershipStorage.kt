package com.fridgeboard.house.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.FileStorage
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

const val MEMBERSHIP_FILE_NAME = "membership"

object MembershipSerializer : Serializer<Membership?> {
    override val defaultValue: Membership? = null

    override suspend fun readFrom(input: InputStream): Membership? {
        val text = input.readBytes().decodeToString()
        if (text.isEmpty()) return null

        return try {
            Json.decodeFromString<Membership?>(text)
        } catch (exception: SerializationException) {
            throw CorruptionException("The saved membership cannot be read.", exception)
        }
    }

    override suspend fun writeTo(t: Membership?, output: OutputStream) {
        val text = Json.encodeToString<Membership?>(t)
        output.write(text.encodeToByteArray())
    }
}

fun createMembershipDataStore(
    serializer: Serializer<Membership?>,
    file: File,
    coroutineContext: CoroutineContext,
): DataStore<Membership?> {
    val storage = FileStorage(serializer) { file }
    return DataStore.Builder(storage, coroutineContext)
        .setCorruptionHandler(ReplaceFileCorruptionHandler { null })
        .build()
}
