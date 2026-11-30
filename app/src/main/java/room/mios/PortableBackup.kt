package room.mios

import android.content.Context
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume

@Serializable internal data class PrivateBackup(
    val secrets: Map<String, String>,
    val origins: Map<String, Map<String, String>>
)

internal object PortableBackup {
    private val local = Regex("https://(?:[a-z0-9]{1,48}\\.)?mio\\.local")
    private val random = SecureRandom()
    private fun cipher(password: String, salt: ByteArray, iv: ByteArray, mode: Int): Cipher {
        val spec = PBEKeySpec(password.toCharArray(), salt, 600000, 256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
        return try { Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        } } finally { key.fill(0) }
    }

    fun seal(value: PrivateBackup, password: String): ByteArray {
        require(password.length >= 8) { "备份密码至少 8 位" }
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        return salt + iv + cipher(password, salt, iv, Cipher.ENCRYPT_MODE).doFinal(codec.encodeToString(value).toByteArray())
    }
    fun open(bytes: ByteArray, password: String): PrivateBackup {
        require(bytes.size >= 44) { "加密备份损坏" }
        val plain = try { cipher(password, bytes.copyOfRange(0,16), bytes.copyOfRange(16,28), Cipher.DECRYPT_MODE)
            .doFinal(bytes,28,bytes.size-28) } catch (_: java.security.GeneralSecurityException) { error("备份密码不正确或文件已损坏") }
        return try { codec.decodeFromString<PrivateBackup>(plain.toString(Charsets.UTF_8)).also {
            require(it.origins.keys.all(local::matches)) { "角色卡存储来源无效" }
        } } finally { plain.fill(0) }
    }
    fun readerOrigin(id: String): String {
        val label = id.lowercase().filter { it.isLetterOrDigit() && it.code < 128 }.take(48).ifBlank { "preview" }
        return "https://$label.mio.local"
    }
    suspend fun snapshot(context: Context, known: Set<String> = emptySet()): Map<String, Map<String,String>> = withContext(Dispatchers.Main) {
        val origins = suspendCancellableCoroutine<List<String>> { c ->
            WebStorage.getInstance().getOrigins { values -> c.resume(values.keys.filterIsInstance<String>().filter(local::matches)) }
        }
        (origins + known + "https://mio.local").distinct().associateWith { access(context, it, null) }.filterValues { it.isNotEmpty() }
    }
    suspend fun restore(context: Context, values: Map<String,Map<String,String>>) = withContext(Dispatchers.Main) {
        for ((origin, entries) in values) access(context, origin, entries)
    }
    private suspend fun access(context: Context, origin: String, values: Map<String,String>?): Map<String,String> {
        require(local.matches(origin))
        val view = WebView(context)
        try {
            view.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; blockNetworkLoads = true }
            val script = if (values == null)
                "JSON.stringify(Object.fromEntries(Object.keys(localStorage).map(k=>[k,localStorage.getItem(k)])))"
            else {
                val literal = org.json.JSONObject.quote(codec.encodeToString(values))
                "(function(){const entries=Object.entries(JSON.parse($literal));localStorage.clear();for(const [k,v] of entries)localStorage.setItem(k,v);return true})()"
            }
            val raw = withTimeout(15000) { suspendCancellableCoroutine<String> { c ->
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView, url: String) {
                        v.evaluateJavascript(script) { if (c.isActive) c.resume(it ?: "null") }
                    }
                }
                view.loadDataWithBaseURL("$origin/backup","<!doctype html><title></title>","text/html","utf-8",null)
            } }
            if (values == null) return codec.decodeFromString(codec.decodeFromString<String>(raw))
            check(raw == "true") { "角色卡本地状态恢复失败" }
            return emptyMap()
        } finally { view.destroy() }
    }
}
