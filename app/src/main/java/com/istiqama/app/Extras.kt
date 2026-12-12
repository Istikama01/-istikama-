package com.istiqama.app

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.TimeZone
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
            if (key.startsWith("done_") || key == "fav") data.put(key, JSONArray(value as Set<*>))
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
    CitySearch()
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

fun autoSync(context: Context) {
    if (context.prefs().contains("refresh")) Thread { runCatching { sync(context, true) } }.start()
}

@Composable
fun CitySearch(onChosen: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = context.prefs()
    var query by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var city by remember { mutableStateOf(prefs.getString("city", null)) }
    LaunchedEffect(query) {
        if (query.trim().length < 2) { found = emptyList(); note = ""; return@LaunchedEffect }
        delay(450)
        note = "Ищу…"
        try {
            val r = withContext(Dispatchers.IO) {
                http("https://geocoding-api.open-meteo.com/v1/search?count=8&language=ru&name=" +
                    URLEncoder.encode(query.trim(), "UTF-8"))
            }
            val a = r.optJSONArray("results")
            found = if (a == null) emptyList() else List(a.length()) { a.getJSONObject(it) }
            note = if (found.isEmpty()) "Ничего не найдено. Попробуйте написать иначе" else ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            note = "Нет связи с поиском. Проверьте интернет"
        }
    }
    Panel {
        Text(if (city == null) "Введите ваш город" else "Город: $city", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
            shape = RoundedCornerShape(28.dp), singleLine = true, placeholder = { Text("Например: Грозный") })
        if (note.isNotEmpty()) Text(note, Modifier.padding(top = 8.dp))
        found.forEach { c ->
            val title = listOf(c.optString("name"), c.optString("admin1"), c.optString("country"))
                .filter { it.isNotBlank() }.joinToString(", ")
            TextButton({
                prefs.edit().putFloat("lat", c.getDouble("latitude").toFloat())
                    .putFloat("lon", c.getDouble("longitude").toFloat())
                    .putString("tz", c.optString("timezone", TimeZone.getDefault().id))
                    .putString("city", c.optString("name"))
                    .putInt("method", if (c.optString("name") == "Грозный") 4 else prefs.getInt("method", 0)).apply()
                city = c.optString("name")
                found = emptyList()
                query = ""
                scheduleNext(context)
                onChosen()
            }, Modifier.fillMaxWidth()) { Text(title, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
fun AdjustPanel() {
    val context = LocalContext.current
    val prefs = context.prefs()
    Panel {
        Text("Поправка времени, минут", style = MaterialTheme.typography.titleMedium)
        Text("Если мечеть показывает другое время, сдвиньте намаз здесь.", style = MaterialTheme.typography.bodySmall)
        listOf("Фаджр", "Зухр", "Аср", "Магриб", "Иша").forEachIndexed { i, name ->
            var v by remember { mutableIntStateOf(prefs.getInt("adj$i", 0)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f))
                TextButton({ v--; prefs.edit().putInt("adj$i", v).apply(); scheduleNext(context) }) { Text("−") }
                Text("$v")
                TextButton({ v++; prefs.edit().putInt("adj$i", v).apply(); scheduleNext(context) }) { Text("+") }
            }
        }
    }
}

@Composable
fun SuggestBrand() {
    val context = LocalContext.current
    val prefs = context.prefs()
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    Panel {
        Text("Предложить бренд или оставить отзыв", style = MaterialTheme.typography.titleMedium)
        if (!prefs.contains("refresh")) Text("Доступно после входа в аккаунт (Настройки).") else {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp))
            Button({
                scope.launch {
                    status = try {
                        withContext(Dispatchers.IO) {
                            val s = http("https://securetoken.googleapis.com/v1/token?key=$KEY",
                                JSONObject().put("grant_type", "refresh_token")
                                    .put("refresh_token", prefs.getString("refresh", "")), method = "POST")
                            fun field(v: String) = JSONObject().put("stringValue", v)
                            http("https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents/suggestions",
                                JSONObject().put("fields", JSONObject().put("text", field(text))
                                    .put("user", field(prefs.getString("email", "") ?: ""))),
                                s.getString("id_token"), "POST")
                        }
                        text = ""
                        "Спасибо, отправлено"
                    } catch (e: Exception) { "Не отправлено: ${explain(e.message)}" }
                }
            }, enabled = text.isNotBlank()) { Text("Отправить") }
            Text(status)
        }
    }
}
