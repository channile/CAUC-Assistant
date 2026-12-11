package com.cauc.campus.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import com.cauc.campus.ui.theme.ThemeMode
import com.cauc.campus.ui.theme.ThemePalette
import com.cauc.campus.ui.theme.defaultThemePalette
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.accountData by preferencesDataStore(name = "accounts")

data class SavedLogin(val studentId: String, val password: String?, val identities: Map<String, StudentType>)

class AccountStore(private val context: Context) {
    private val secrets = context.getSharedPreferences("login_secret", Context.MODE_PRIVATE)
    private val lastAccount = stringPreferencesKey("last_account")

    suspend fun login(): SavedLogin {
        val data = context.accountData.data.first()
        val sid = data[lastAccount].orEmpty()
        val identities = data.asMap().mapNotNull { (key, value) ->
            if (!key.name.startsWith("identity_")) return@mapNotNull null
            val type = runCatching { StudentType.valueOf(value.toString()) }.getOrNull() ?: return@mapNotNull null
            key.name.removePrefix("identity_") to type
        }.toMap()
        val password = if (sid.isNotEmpty() && secrets.getString("account", "") == sid) {
            runCatching { decrypt(secrets.getString("password", "").orEmpty()) }.getOrNull()
        } else null
        return SavedLogin(sid, password, identities)
    }

    suspend fun saveLogin(sid: String, type: StudentType, password: String, remember: Boolean) {
        context.accountData.edit {
            it[lastAccount] = sid
            it[stringPreferencesKey("identity_$sid")] = type.name
        }
        if (remember) {
            secrets.edit().putString("account", sid).putString("password", encrypt(password)).apply()
        } else clearPassword()
    }

    suspend fun room(sid: String): RoomSelection? {
        val value = context.accountData.data.first()[stringPreferencesKey("room_$sid")] ?: return null
        return runCatching { RoomSelection.fromJson(value) }.getOrNull()
    }

    suspend fun saveRoom(sid: String, room: RoomSelection) {
        context.accountData.edit { it[stringPreferencesKey("room_$sid")] = room.toJson() }
    }

    suspend fun homeLayout(): HomeLayout = HomeLayout.fromJson(context.accountData.data.first()[stringPreferencesKey("home_layout")].orEmpty())
    suspend fun saveHomeLayout(layout: HomeLayout) {
        context.accountData.edit { it[stringPreferencesKey("home_layout")] = layout.toJson() }
    }

    suspend fun themePalette(): ThemePalette = context.accountData.data.first()[stringPreferencesKey("theme_palette")]
        ?.let { value -> ThemePalette.entries.firstOrNull { it.name == value } } ?: defaultThemePalette()
    suspend fun themeMode(): ThemeMode = context.accountData.data.first()[stringPreferencesKey("theme_mode")]
        ?.let { value -> ThemeMode.entries.firstOrNull { it.name == value } } ?: ThemeMode.SYSTEM
    suspend fun saveThemePalette(palette: ThemePalette) {
        context.accountData.edit { it[stringPreferencesKey("theme_palette")] = palette.name }
    }
    suspend fun saveThemeMode(mode: ThemeMode) {
        context.accountData.edit { it[stringPreferencesKey("theme_mode")] = mode.name }
    }

    internal suspend fun academicStart(sid: String, term: AcademicTerm): String? =
        context.accountData.data.first()[stringPreferencesKey("academic_start_${sid}_${term.key}")]
    internal suspend fun saveAcademicStart(sid: String, term: AcademicTerm, date: String) {
        context.accountData.edit { it[stringPreferencesKey("academic_start_${sid}_${term.key}")] = date }
    }

    fun clearPassword() = secrets.edit().clear().apply()

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun encrypt(password: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = cipher.iv + cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }

    companion object { private const val KEY_ALIAS = "campus_login" }
}
