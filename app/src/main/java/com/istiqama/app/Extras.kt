package com.istiqama.app

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val KEY = "AIzaSyAglHcjuIHuyxkGPTPAYMpshCVJIP7pCSM"
private const val PROJECT = "istikama-9eeb7"

private fun http(url: String, body: JSONObject? = null, token: String? = null, method: String = "GET"): JSONObject {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 15000
    c.readTimeout = 15000
    c.requestMethod = method
    if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
    if (body != null) {
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
    }
    val ok = c.responseCode < 300
    val text = (if (ok) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
    if (!ok) error(JSONObject(text).getJSONObject("error").getString("message"))
    return JSONObject(text)
}

private fun explain(m: String?): String = when {
    m == null -> "неизвестная ошибка"
    "OPERATION_NOT_ALLOWED" in m || "CONFIGURATION_NOT_FOUND" in m -> "в Firebase не включён этот способ входа"
    "EMAIL_EXISTS" in m -> "такая почта уже есть, нажмите «Войти»"
    "INVALID_LOGIN_CREDENTIALS" in m -> "неверная почта или пароль"
    "WEAK_PASSWORD" in m -> "пароль должен быть не короче 6 символов"
    "INVALID_EMAIL" in m -> "проверьте адрес почты"
    "blocked" in m -> "ключ Firebase ограничен. $m"
    else -> m
}

private fun auth(action: String, body: JSONObject) =
    http("https://identitytoolkit.googleapis.com/v1/accounts:$action?key=$KEY", body, method = "POST")

private fun sync(context: Context, upload: Boolean) {
    val prefs = context.prefs()
    val session = http("https://securetoken.googleapis.com/v1/token?key=$KEY",
        JSONObject().put("grant_type", "refresh_token").put("refresh_token", prefs.getString("refresh", "")),
        method = "POST")
    val token = session.getString("id_token")
    val url = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents/users/" +
        session.getString("user_id")
    if (upload) {
        val data = JSONObject()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith("done_")) data.put(key, JSONArray(value as Set<*>))
            else if (key in listOf("azan", "method", "hanafi", "light")) data.put(key, value)
        }
        val field = JSONObject().put("stringValue", data.toString())
        http(url, JSONObject().put("fields", JSONObject().put("data", field)), token, "PATCH")
    } else {
        val data = JSONObject(http(url, token = token)
            .getJSONObject("fields").getJSONObject("data").getString("stringValue"))
        val edit = prefs.edit()
        data.keys().forEach { key ->
            when (val value = data.get(key)) {
                is JSONArray -> edit.putStringSet(key, List(value.length()) { value.getString(it) }.toSet())
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
            }
        }
        edit.apply()
    }
}

@Composable
fun AccountAndCity() {
    val context = LocalContext.current
    val prefs = context.prefs()
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var user by remember { mutableStateOf(prefs.getString("email", null)) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun run(work: () -> String, after: () -> Unit = {}) {
        busy = true
        status = "Подождите…"
        scope.launch {
            try {
                status = withContext(Dispatchers.IO) { work() }
                after()
            } catch (e: Exception) {
                status = "Не получилось: ${explain(e.message)}"
            }
            busy = false
        }
    }

    fun signIn(action: String) = run({
        val r = auth(action, JSONObject().put("email", email.trim()).put("password", password)
            .put("returnSecureToken", true))
        prefs.edit().putString("refresh", r.getString("refreshToken")).putString("email", r.getString("email")).apply()
        "Вы вошли"
    }) { user = prefs.getString("email", null) }

    fun google() {
        scope.launch {
            busy = true
            try {
                val option = GetSignInWithGoogleOption.Builder(context.getString(R.string.web_client_id).trim()).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = CredentialManager.create(context).getCredential(context, request).credential
                val idToken = GoogleIdTokenCredential.createFrom((credential as CustomCredential).data).idToken
                val r = withContext(Dispatchers.IO) {
                    auth("signInWithIdp", JSONObject().put("postBody", "id_token=$idToken&providerId=google.com")
                        .put("requestUri", "http://localhost").put("returnSecureToken", true))
                }
                prefs.edit().putString("refresh", r.getString("refreshToken"))
                    .putString("email", r.getString("email")).apply()
                user = r.getString("email")
                status = "Вы вошли"
            } catch (e: Exception) {
                status = "Google: ${explain(e.message)}"
            }
            busy = false
        }
    }

    val wide = Modifier.fillMaxWidth()
    Panel {
        Text("Город вручную", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(city, { city = it }, wide, label = { Text("Например: Грозный") }, singleLine = true)
        Button({
            run({
                val found = http("https://geocoding-api.open-meteo.com/v1/search?count=1&language=ru&name=" +
                    URLEncoder.encode(city.trim(), "UTF-8")).getJSONArray("results").getJSONObject(0)
                prefs.edit().putFloat("lat", found.getDouble("latitude").toFloat())
                    .putFloat("lon", found.getDouble("longitude").toFloat()).apply()
                "Выбран город: ${found.getString("name")}, ${found.optString("country")}"
            }) { scheduleNext(context) }
        }, enabled = !busy && city.isNotBlank()) { Text("Найти") }
    }
    Panel {
        Text("Аккаунт", style = MaterialTheme.typography.titleMedium)
        if (user == null) {
            Text("После входа трекер и настройки можно сохранить в облаке и вернуть на новом телефоне.")
            Button({ google() }, wide, enabled = !busy) { Text("Войти через Google") }
            OutlinedTextField(email, { email = it }, wide, label = { Text("Почта") }, singleLine = true)
            OutlinedTextField(password, { password = it }, wide, label = { Text("Пароль") },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ signIn("signInWithPassword") }, enabled = !busy) { Text("Войти") }
                OutlinedButton({ signIn("signUp") }, enabled = !busy) { Text("Создать") }
            }
            TextButton({
                run({
                    auth("sendOobCode", JSONObject().put("requestType", "PASSWORD_RESET").put("email", email.trim()))
                    "Письмо для сброса отправлено"
                })
            }, enabled = !busy) { Text("Забыли пароль?") }
        } else {
            Text(user!!)
            Button({ run({ sync(context, true); "Копия сохранена" }) }, wide, enabled = !busy) { Text("Сохранить в облако") }
            OutlinedButton({
                run({ sync(context, false); "Восстановлено" }) {
                    lightTheme.value = prefs.getBoolean("light", false)
                    scheduleNext(context)
                }
            }, wide, enabled = !busy) { Text("Восстановить из облака") }
            TextButton({
                prefs.edit().remove("refresh").remove("email").apply()
                user = null
            }) { Text("Выйти") }
        }
        Text(status)
    }
}
