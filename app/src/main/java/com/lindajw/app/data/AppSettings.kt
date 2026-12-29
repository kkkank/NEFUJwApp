package com.lindajw.app.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 主题色选项 key，与 Theme.kt 的 AppPalettes 对应。 */
object ThemeKeys {
    const val FOREST = "forest"
    const val OCEAN = "ocean"
    const val VIOLET = "violet"
    const val ORANGE = "orange"
    const val ROSE = "rose"
    const val TEAL = "teal"
}

/** 已保存账号；password 内存为明文，落盘前加密。 */
data class SavedAccount(
    val account: String,
    val password: String,
    val updatedAt: Long = 0L
)

/** 应用设置：持久化到独立 SharedPreferences，Compose 状态可订阅；账号密码用 Keystore 中的 AES-GCM 密钥加密保存。 */
object AppSettings {
    private const val PREF_NAME = "app_settings"
    private const val KEY_AUTO_LOGIN = "auto_login"
    private const val KEY_THEME = "theme_key"
    private const val KEY_ACCOUNTS = "saved_accounts_encrypted"
    private const val KEY_LAST_ACCOUNT = "last_account"
    private const val KEY_DISCLAIMER_AGREED = "disclaimer_agreed"
    private const val KEY_EXAMS_IN_TIMETABLE = "exams_in_timetable"
    private const val KEY_DEVELOPER_MODE = "developer_mode"
    private const val KEY_CAPTURE_LOG = "capture_log"
    private const val KEY_WEBVPN_ROUTE = "webvpn_route"

    // 旧版明文键，仅用于迁移后删除
    private const val LEGACY_ACCOUNT = "saved_account"
    private const val LEGACY_PASSWORD = "saved_password"

    private const val KEYSTORE_ALIAS = "com.lindajw.app.credentials.aes"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_LENGTH_BITS = 128

    private lateinit var prefs: SharedPreferences

    val autoLogin = mutableStateOf(true)
    val themeKey = mutableStateOf(ThemeKeys.FOREST)
    val accounts = mutableStateOf<List<SavedAccount>>(emptyList())
    val lastAccount = mutableStateOf("")
    /** 是否已同意首次启动免责声明。 */
    val disclaimerAgreed = mutableStateOf(false)
    /** 是否在课表中叠加显示考试安排。 */
    val examsInTimetable = mutableStateOf(false)
    /** 是否显示开发者调试入口。 */
    val developerMode = mutableStateOf(false)
    val captureLogEnabled = mutableStateOf(true)
    /** 是否使用 WebVPN 教务线路，默认关闭（直连）。 */
    val webVpnRoute = mutableStateOf(false)

    val savedAccount = mutableStateOf("")
    val savedPassword = mutableStateOf("")

    /** 须在 Application/Activity 创建时、setContent 之前调用。 */
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        autoLogin.value = prefs.getBoolean(KEY_AUTO_LOGIN, true)
        themeKey.value = prefs.getString(KEY_THEME, ThemeKeys.FOREST) ?: ThemeKeys.FOREST
        disclaimerAgreed.value = prefs.getBoolean(KEY_DISCLAIMER_AGREED, false)
        examsInTimetable.value = prefs.getBoolean(KEY_EXAMS_IN_TIMETABLE, false)
        developerMode.value = prefs.getBoolean(KEY_DEVELOPER_MODE, false)
        captureLogEnabled.value = prefs.getBoolean(KEY_CAPTURE_LOG, true)
        webVpnRoute.value = prefs.getBoolean(KEY_WEBVPN_ROUTE, false)
        WebLoader.applyRoute(webVpnRoute.value)

        val encrypted = prefs.getString(KEY_ACCOUNTS, "").orEmpty()
        val loaded = mutableListOf<SavedAccount>()
        var needLegacyCleanup = false

        if (encrypted.isNotBlank()) {
            val json = runCatching { decrypt(encrypted) }.getOrNull()
            if (json != null) {
                loaded.addAll(parseAccounts(json))
            } else {
                prefs.edit().remove(KEY_ACCOUNTS).apply()
            }
        }

        if (loaded.isEmpty()) {
            val legacyAccount = prefs.getString(LEGACY_ACCOUNT, "").orEmpty()
            val legacyPassword = prefs.getString(LEGACY_PASSWORD, "").orEmpty()
            if (legacyAccount.isNotBlank() && legacyPassword.isNotBlank()) {
                loaded.add(SavedAccount(legacyAccount, legacyPassword, System.currentTimeMillis()))
                needLegacyCleanup = true
            }
        }

        accounts.value = loaded.distinctBy { it.account }.sortedByDescending { it.updatedAt }
        lastAccount.value = prefs.getString(KEY_LAST_ACCOUNT, "").orEmpty()
        if (accounts.value.none { it.account == lastAccount.value }) {
            lastAccount.value = accounts.value.firstOrNull()?.account.orEmpty()
        }

        if (needLegacyCleanup) {
            if (persistAccounts(accounts.value)) {
                prefs.edit().remove(LEGACY_ACCOUNT).remove(LEGACY_PASSWORD).apply()
            }
        } else {
            prefs.edit().putString(KEY_LAST_ACCOUNT, lastAccount.value).apply()
        }
        refreshDerived()

        prefs.edit().putBoolean(KEY_AUTO_LOGIN, autoLogin.value).apply()
    }

    fun canAutoLogin(): Boolean = autoLogin.value && accounts.value.isNotEmpty()

    fun setAutoLogin(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_LOGIN, enabled).apply()
        autoLogin.value = enabled
    }

    fun setThemeKey(key: String) {
        prefs.edit().putString(KEY_THEME, key).apply()
        themeKey.value = key
    }

    /** 小组件更新时应用设置可能尚未初始化，直接读取已保存主题。 */
    fun currentThemeKey(context: Context): String {
        if (::prefs.isInitialized) return themeKey.value
        return context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, ThemeKeys.FOREST) ?: ThemeKeys.FOREST
    }

    fun setExamsInTimetable(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EXAMS_IN_TIMETABLE, enabled).apply()
        examsInTimetable.value = enabled
    }

    fun setDeveloperMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEVELOPER_MODE, enabled).apply()
        developerMode.value = enabled
    }

    fun setCaptureLogEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CAPTURE_LOG, enabled).apply()
        captureLogEnabled.value = enabled
        AppLog.setEnabled(enabled)
    }

    /** 切换教务线路并同步 WebLoader。 */
    fun setWebVpnRoute(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEBVPN_ROUTE, enabled).apply()
        webVpnRoute.value = enabled
        WebLoader.applyRoute(enabled)
    }

    /** 同意免责声明后调用，永久记录。 */
    fun agreeDisclaimer() {
        prefs.edit().putBoolean(KEY_DISCLAIMER_AGREED, true).apply()
        disclaimerAgreed.value = true
    }

    /** 登录成功后调用，同账号重复登录覆盖旧密码。 */
    fun saveCredentials(account: String, password: String) {
        val name = account.trim()
        if (name.isBlank() || password.isBlank()) return
        val updated = accounts.value.filterNot { it.account == name } +
            SavedAccount(name, password, System.currentTimeMillis())
        lastAccount.value = name
        persistAccounts(updated)
    }

    fun setLastAccount(account: String) {
        if (accounts.value.none { it.account == account }) return
        lastAccount.value = account
        prefs.edit().putString(KEY_LAST_ACCOUNT, account).apply()
        refreshDerived()
    }

    fun removeAccount(account: String) {
        val rest = accounts.value.filterNot { it.account == account }
        if (rest.size == accounts.value.size) return
        if (lastAccount.value == account) lastAccount.value = rest.firstOrNull()?.account.orEmpty()
        persistAccounts(rest)
    }

    fun clearCredentials() {
        prefs.edit()
            .remove(KEY_ACCOUNTS)
            .remove(KEY_LAST_ACCOUNT)
            .remove(LEGACY_ACCOUNT)
            .remove(LEGACY_PASSWORD)
            .apply()
        accounts.value = emptyList()
        lastAccount.value = ""
        refreshDerived()
    }

    private fun refreshDerived() {
        val selected = accounts.value.firstOrNull { it.account == lastAccount.value }
            ?: accounts.value.firstOrNull()
        savedAccount.value = selected?.account.orEmpty()
        savedPassword.value = selected?.password.orEmpty()
    }

    /** 返回是否成功加密落盘，失败时不写入明文。 */
    private fun persistAccounts(list: List<SavedAccount>): Boolean {
        val sorted = list.distinctBy { it.account }.sortedByDescending { it.updatedAt }
        val array = JSONArray()
        sorted.forEach { item ->
            array.put(
                JSONObject()
                    .put("account", item.account)
                    .put("password", item.password)
                    .put("updatedAt", item.updatedAt)
            )
        }
        val encrypted = runCatching { encrypt(array.toString()) }.getOrNull() ?: return false
        prefs.edit()
            .putString(KEY_ACCOUNTS, encrypted)
            .putString(KEY_LAST_ACCOUNT, lastAccount.value)
            .apply()
        accounts.value = sorted
        refreshDerived()
        return true
    }

    private fun parseAccounts(json: String): List<SavedAccount> {
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val account = obj.optString("account")
            val password = obj.optString("password")
            if (account.isBlank() || password.isBlank()) {
                null
            } else {
                SavedAccount(account, password, obj.optLong("updatedAt"))
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.DEFAULT)
    }

    private fun decrypt(encoded: String): String? {
        val combined = Base64.decode(encoded, Base64.DEFAULT)
        if (combined.size <= IV_LENGTH) return null
        val iv = combined.copyOfRange(0, IV_LENGTH)
        val encrypted = combined.copyOfRange(IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }
}
