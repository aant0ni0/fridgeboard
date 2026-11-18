package com.fridgeboard.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.dataStoreFile
import androidx.datastore.tink.AeadSerializer
import com.fridgeboard.house.data.MEMBERSHIP_FILE_NAME
import com.fridgeboard.house.data.Membership
import com.fridgeboard.house.data.MembershipSerializer
import com.fridgeboard.house.data.createMembershipDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private const val KEYSET_NAME = "membership_keyset"
private const val KEYSET_PREFERENCES_FILE = "membership_keyset_preferences"
private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val MASTER_KEY_ALIAS = "membership_master_key"
private const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides
    @Singleton
    fun provideMembershipDataStore(@ApplicationContext context: Context): DataStore<Membership?> {
        val encryptedSerializer = AeadSerializer(
            aead = membershipAead(context),
            wrappedSerializer = MembershipSerializer,
            associatedData = MEMBERSHIP_FILE_NAME.encodeToByteArray(),
        )
        val file = context.dataStoreFile(MEMBERSHIP_FILE_NAME)
        val coroutineContext = Dispatchers.IO + SupervisorJob()
        return createMembershipDataStore(encryptedSerializer, file, coroutineContext)
    }

    private fun membershipAead(context: Context): Aead {
        AeadConfig.register()
        val keysetHandle = try {
            loadKeyset(context)
        } catch (exception: GeneralSecurityException) {
            startOverWithNewKey(context)
        } catch (exception: IOException) {
            startOverWithNewKey(context)
        }
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun loadKeyset(context: Context): KeysetHandle {
        val keyTemplate = KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM)
        return AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFERENCES_FILE)
            .withKeyTemplate(keyTemplate)
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
    }

    // A key the Android Keystore can no longer use makes the saved membership unreadable,
    // so it is deleted with the key and the user joins the house again
    private fun startOverWithNewKey(context: Context): KeysetHandle {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)
        keyStore.deleteEntry(MASTER_KEY_ALIAS)
        context.deleteSharedPreferences(KEYSET_PREFERENCES_FILE)
        context.dataStoreFile(MEMBERSHIP_FILE_NAME).delete()
        return loadKeyset(context)
    }
}
