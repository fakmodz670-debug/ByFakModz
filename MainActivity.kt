
package com.byfak.bot

import android.content.Context
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Bg = Color(0xFF090909)
private val Panel = Color(0xFF171717)
private val Accent = Color(0xFF9B59FF)
private val White = Color(0xFFF4F4F4)

private data class Note(
    val id: Int,
    val title: String,
    val body: String,
    val pinned: Boolean,
    val favorite: Boolean,
    val folder: String
)

private data class Reminder(
    val id: Int,
    val title: String,
    val dateTime: String
)

private data class VaultItem(
    val id: Int,
    val service: String,
    val email: String,
    val secret: String
)

private data class ChatLine(
    val text: String,
    val mine: Boolean = false
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    background = Bg,
                    surface = Panel
                )
            ) {
                ByFakApp(this)
            }
        }
    }
}

@Composable
private fun ByFakApp(ctx: Context) {
    val prefs = remember {
        ctx.getSharedPreferences("byfak_complete", Context.MODE_PRIVATE)
    }

    var logged by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf("FakModz") }
    var password by remember { mutableStateOf("") }
    var loginError by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }

    var font by remember {
        mutableStateOf(prefs.getString("font", "sans") ?: "sans")
    }

    var notes by remember { mutableStateOf(loadNotes(prefs)) }
    var reminders by remember { mutableStateOf(loadReminders(prefs)) }
    var vault by remember { mutableStateOf(loadVault(ctx)) }
    var history by remember { mutableStateOf(loadHistory(prefs)) }

    var chat by remember {
        mutableStateOf(
            listOf(
                ChatLine("Olá! Sou o ByFak Bot. Digite .ajuda para ver os comandos.")
            )
        )
    }

    var pending by remember { mutableStateOf("") }
    var pendingTitle by remember { mutableStateOf("") }
    var pendingFolder by remember { mutableStateOf("Geral") }
    var showVault by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    val family = when (font) {
        "serif" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        "cursive" -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    }

    fun saveAll() {
        saveNotes(prefs, notes)
        saveReminders(prefs, reminders)
        saveHistory(prefs, history)
    }

    fun reply(raw: String) {
        if (raw.isBlank()) return

        chat = chat + ChatLine(raw, true)
        history = (history + raw).takeLast(500)

        var answer = ""

        if (pending.isNotEmpty()) {
            when (pending) {
                "note_title" -> {
                    pendingTitle = raw
                    pending = "note_body"
                    answer = "Agora envie a descrição da nota."
                }

                "note_body" -> {
                    val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
                    notes = notes + Note(
                        id, pendingTitle, raw, false, false, pendingFolder
                    )
                    pending = ""
                    answer = "Nota #$id salva na pasta $pendingFolder."
                }

                "vault_service" -> {
                    pendingTitle = raw
                    pending = "vault_email"
                    answer = "Informe o e-mail/usuário (ou digite - se não houver)."
                }

                "vault_email" -> {
                    pendingFolder = raw
                    pending = "vault_secret"
                    answer = "Informe a senha/segredo. Ela será guardada criptografada neste aparelho."
                }

                "vault_secret" -> {
                    val id = (vault.maxOfOrNull { it.id } ?: 0) + 1
                    val item = VaultItem(
                        id,
                        pendingTitle,
                        if (pendingFolder == "-") "" else pendingFolder,
                        raw
                    )
                    vault = vault + item
                    saveVault(ctx, vault)
                    pending = ""
                    answer = "Credencial #$id guardada no cofre criptografado."
                }

                else -> {
                    pending = ""
                    answer = "Etapa cancelada."
                }
            }
        } else {
            val p = raw.split(" ", limit = 3)
            val cmd = p[0].lowercase()

            answer = when (cmd) {
                ".ajuda" -> HELP

                ".sobre" ->
                    "ByFak Bot v2.0 — notas, pastas, favoritos, lembretes, histórico, fontes e cofre criptografado local."

                ".addnota" -> {
                    val data = raw.removePrefix(p[0]).trim()

                    if (data.isNotEmpty() && data.contains("|")) {
                        val title = data.substringBefore("|").trim()
                        val body = data.substringAfter("|").trim()

                        if (title.isBlank() || body.isBlank()) {
                            "Formato: .addnota título | descrição"
                        } else {
                            val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
                            notes = notes + Note(
                                id, title, body, false, false, "Geral"
                            )
                            "Nota #$id salva."
                        }
                    } else {
                        pending = "note_title"
                        "Qual será o título da nota?"
                    }
                }

                ".notas" ->
                    notes.joinToString("\n") {
                        "#${it.id} ${it.title} [${it.folder}]" +
                            if (it.pinned) " 📌" else "" +
                            if (it.favorite) " ★" else "" +
                            ": ${it.body}"
                    }.ifEmpty { "Você ainda não tem notas." }

                ".fixadas" ->
                    notes.filter { it.pinned }
                        .joinToString("\n") {
                            "#${it.id} ${it.title}: ${it.body}"
                        }.ifEmpty { "Nenhuma nota fixada." }

                ".favoritos" ->
                    notes.filter { it.favorite }
                        .joinToString("\n") {
                            "#${it.id} ${it.title}: ${it.body}"
                        }.ifEmpty { "Nenhum favorito." }

                ".pesquisar" -> {
                    val q = raw.substringAfter(" ", "").trim()
                    notes.filter {
                        it.title.contains(q, true) ||
                            it.body.contains(q, true) ||
                            it.folder.contains(q, true)
                    }.joinToString("\n") {
                        "#${it.id} ${it.title}: ${it.body}"
                    }.ifEmpty { "Nenhum resultado." }
                }

                ".editar" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null || p.size < 3) {
                        "Formato: .editar ID novo título | nova descrição"
                    } else {
                        val rest = p[2]
                        val t = rest.substringBefore("|").trim()
                        val b = rest.substringAfter("|", "").trim()

                        if (t.isBlank() || b.isBlank()) {
                            "Formato: .editar ID novo título | nova descrição"
                        } else {
                            notes = notes.map {
                                if (it.id == id) it.copy(title = t, body = b)
                                else it
                            }
                            "Nota #$id atualizada, se existia."
                        }
                    }
                }

                ".excluir" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null) {
                        "Use .excluir ID."
                    } else {
                        notes = notes.filterNot { it.id == id }
                        "Nota #$id excluída, se existia."
                    }
                }

                ".fixar" ->
                    toggleNote(notes, p.getOrNull(1), { notes = it }, true)

                ".desafixar" ->
                    toggleNote(notes, p.getOrNull(1), { notes = it }, false)

                ".favoritar" ->
                    toggleFavorite(notes, p.getOrNull(1), { notes = it })

                ".pasta" -> {
                    val folder = raw.substringAfter(" ", "").trim()

                    if (folder.isBlank()) {
                        "Use .pasta nome. Para listar, use .pastas."
                    } else {
                        pendingFolder = folder
                        "Pasta atual definida como $folder. Use .addnota para criar uma nota nela."
                    }
                }

                ".pastas" ->
                    notes.map { it.folder }.distinct()
                        .joinToString("\n")
                        .ifEmpty { "Ainda não há pastas." }

                ".mover" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()
                    val folder = p.getOrNull(2)

                    if (id == null || folder.isNullOrBlank()) {
                        "Use .mover ID nome-da-pasta."
                    } else {
                        notes = notes.map {
                            if (it.id == id) it.copy(folder = folder) else it
                        }
                        "Nota movida para $folder, se o ID existir."
                    }
                }

                ".lembrete" -> {
                    val data = raw.substringAfter(" ", "")

                    if (data.contains("|")) {
                        val title = data.substringBefore("|").trim()
                        val whenText = data.substringAfter("|").trim()
                        val id = (reminders.maxOfOrNull { it.id } ?: 0) + 1

                        reminders = reminders + Reminder(id, title, whenText)

                        "Lembrete #$id salvo: $title — $whenText. Esta versão mostra lembretes dentro do app; não envia notificação automática."
                    } else {
                        pending = ""
                        "Formato: .lembrete título | data e hora (ex.: amanhã 18:00)."
                    }
                }

                ".lembretes" ->
                    reminders.joinToString("\n") {
                        "#${it.id} ${it.title} — ${it.dateTime}"
                    }.ifEmpty { "Nenhum lembrete." }

                ".excluirlembrete" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null) {
                        "Use .excluirlembrete ID."
                    } else {
                        reminders = reminders.filterNot { it.id == id }
                        "Lembrete excluído, se existia."
                    }
                }

                ".historico" ->
                    history.takeLast(30).joinToString("\n")
                        .ifEmpty { "Histórico vazio." }

                ".limparhistorico" -> {
                    history = emptyList()
                    "Histórico limpo."
                }

                ".fonte" -> {
                    val f = p.getOrNull(1)?.lowercase() ?: ""

                    if (f in listOf("sans", "serif", "mono", "cursive")) {
                        font = f
                        prefs.edit().putString("font", f).apply()
                        "Fonte do chat alterada para $f."
                    } else {
                        "Use .fonte sans, serif, mono ou cursive."
                    }
                }

                ".addemail", ".addsenha", ".addcred" -> {
                    pending = "vault_service"
                    "Qual é o nome do serviço/conta? (O cofre é local e criptografado.)"
                }

                ".cofre" -> {
                    showVault = true
                    "Abrindo o cofre. Use a janela do cofre para consultar ou excluir itens."
                }

                ".excluircred" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null) {
                        "Use .excluircred ID."
                    } else {
                        vault = vault.filterNot { it.id == id }
                        saveVault(ctx, vault)
                        "Credencial excluída, se existia."
                    }
                }

                ".backup" ->
                    backupJson(notes, reminders, history)

                ".restaurar" -> {
                    val json = raw.substringAfter(" ", "")

                    try {
                        val obj = JSONObject(json)
                        notes = parseNotes(
                            obj.optJSONArray("notes") ?: JSONArray()
                        )
                        reminders = parseReminders(
                            obj.optJSONArray("reminders") ?: JSONArray()
                        )
                        saveAll()
                        "Backup restaurado. O cofre criptografado não é incluído no backup."
                    } catch (_: Exception) {
                        "JSON inválido. Cole o conteúdo gerado por .backup depois do comando .restaurar."
                    }
                }

                ".cancelar" -> {
                    pending = ""
                    "Operação cancelada."
                }

                else -> "Não reconheci esse comando. Digite .ajuda."
            }
        }

        chat = chat + ChatLine(answer)
        saveAll()
    }

    if (!logged) {
        Column(
            Modifier.fillMaxSize().background(Bg).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("BYFAK BOT", color = Accent, fontSize = 30.sp, fontFamily = family)
            Text("Entre para continuar", color = White)
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                login,
                { login = it },
                label = { Text("Login") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                password,
                { password = it },
                label = { Text("Senha") },
                modifier = Modifier.fillMaxWidth()
            )

            if (loginError.isNotEmpty()) {
                Text(loginError, color = Color(0xFFFF6B6B))
            }

            Button(
                onClick = {
                    if (login == "FakModz" && password == "123") {
                        logged = true
                        loginError = ""
                    } else {
                        loginError = "Login ou senha incorretos."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("ENTRAR")
            }

            Text(
                "Acesso demonstrativo: FakModz / 123",
                color = Color.Gray,
                fontSize = 12.sp
            )
        }
    } else {
        Column(Modifier.fillMaxSize().background(Bg)) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).background(Accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("B", color = White)
                }

                Spacer(Modifier.width(9.dp))

                Column(Modifier.weight(1f)) {
                    Text("ByFak Bot", color = White, fontSize = 18.sp)
                    Text("Assistente pessoal", color = Color.Gray, fontSize = 11.sp)
                }

                TextButton(onClick = { showAbout = true }) {
                    Text("Sobre")
                }

                TextButton(onClick = { showVault = true }) {
                    Text("Cofre")
                }
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chat) { line ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top
                    ) {
                        if (!line.mine) Avatar("B", Accent)

                        Column(
                            Modifier.padding(horizontal = 6.dp)
                                .background(
                                    if (line.mine) Color(0xFF33234A) else Panel,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(11.dp)
                                .widthIn(max = 310.dp)
                        ) {
                            Text(
                                line.text,
                                color = White,
                                fontFamily = family,
                                fontSize = 14.sp
                            )
                        }

                        if (line.mine) Avatar("U", Color.DarkGray)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    input,
                    { input = it },
                    modifier = Modifier.weight(1f)
                        .background(Panel, RoundedCornerShape(24.dp))
                        .padding(14.dp),
                    textStyle = TextStyle(color = White, fontSize = 14.sp),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            Text("Digite uma mensagem ou comando...", color = Color.Gray)
                        }
                        inner()
                    }
                )

                Spacer(Modifier.width(7.dp))

                Button(
                    onClick = {
                        val x = input
                        input = ""
                        reply(x)
                    }
                ) {
                    Text("Enviar")
                }
            }
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("Sobre o ByFak Bot") },
            text = {
                Text(
                    "Versão 2.0\nNotas, pastas, favoritos, lembretes, histórico, fontes e cofre local criptografado."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showVault) {
        AlertDialog(
            onDismissRequest = { showVault = false },
            title = { Text("Cofre criptografado") },
            text = {
                Column {
                    if (vault.isEmpty()) {
                        Text("Cofre vazio.")
                    } else {
                        vault.forEach { item ->
                            Text("#${item.id} ${item.service}", color = White)
                            Text("Usuário: ${item.email}", color = Color.LightGray)
                            Text("Segredo: ${item.secret}", color = Color.LightGray)
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    Text(
                        "Use .excluircred ID para remover um item.",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showVault = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

@Composable
private fun Avatar(letter: String, color: Color) {
    Box(
        Modifier.padding(top = 2.dp).size(27.dp).background(color, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, color = White, fontSize = 11.sp)
    }
}

private fun toggleNote(
    list: List<Note>,
    idText: String?,
    update: (List<Note>) -> Unit,
    pin: Boolean
): String {
    val id = idText?.toIntOrNull() ?: return "Use o comando seguido do ID."
    update(list.map { if (it.id == id) it.copy(pinned = pin) else it })
    return "Nota atualizada, se o ID existir."
}

private fun toggleFavorite(
    list: List<Note>,
    idText: String?,
    update: (List<Note>) -> Unit
): String {
    val id = idText?.toIntOrNull() ?: return "Use .favoritar ID."
    update(list.map {
        if (it.id == id) it.copy(favorite = !it.favorite) else it
    })
    return "Favorito atualizado, se o ID existir."
}

private const val HELP = """Comandos disponíveis:
.addnota título | descrição (ou .addnota e responda às perguntas)
.notas — listar notas
.editar ID novo título | nova descrição
.excluir ID — apagar nota
.fixar ID / .desafixar ID
.favoritar ID / .favoritos
.pasta nome — escolher pasta para novas notas
.pastas — listar pastas
.mover ID nome-da-pasta
.pesquisar palavra
.lembrete título | data e hora
.lembretes / .excluirlembrete ID
.historico / .limparhistorico
.addemail ou .addsenha — adicionar ao cofre criptografado
.cofre / .excluircred ID
.backup — gerar JSON das notas, lembretes e histórico
.restaurar JSON — restaurar backup
.fonte sans / serif / mono / cursive
.sobre / .cancelar"""

private fun loadNotes(p: android.content.SharedPreferences): List<Note> =
    try {
        parseNotes(JSONArray(p.getString("notes", "[]")))
    } catch (_: Exception) {
        emptyList()
    }

private fun saveNotes(
    p: android.content.SharedPreferences,
    l: List<Note>
) {
    val a = JSONArray()
    l.forEach {
        a.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("body", it.body)
                .put("pinned", it.pinned)
                .put("favorite", it.favorite)
                .put("folder", it.folder)
        )
    }
    p.edit().putString("notes", a.toString()).apply()
}

private fun parseNotes(a: JSONArray): List<Note> =
    (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Note(
            o.optInt("id"),
            o.optString("title"),
            o.optString("body"),
            o.optBoolean("pinned"),
            o.optBoolean("favorite"),
            o.optString("folder", "Geral")
        )
    }

private fun loadReminders(p: android.content.SharedPreferences): List<Reminder> =
    try {
        parseReminders(JSONArray(p.getString("reminders", "[]")))
    } catch (_: Exception) {
        emptyList()
    }

private fun saveReminders(
    p: android.content.SharedPreferences,
    l: List<Reminder>
) {
    val a = JSONArray()
    l.forEach {
        a.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("when", it.dateTime)
        )
    }
    p.edit().putString("reminders", a.toString()).apply()
}

private fun parseReminders(a: JSONArray): List<Reminder> =
    (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Reminder(
            o.optInt("id"),
            o.optString("title"),
            o.optString("when")
        )
    }

private fun loadHistory(p: android.content.SharedPreferences): List<String> =
    try {
        val a = JSONArray(p.getString("history", "[]"))
        (0 until a.length()).map { a.getString(it) }
    } catch (_: Exception) {
        emptyList()
    }

private fun saveHistory(
    p: android.content.SharedPreferences,
    l: List<String>
) {
    val a = JSONArray()
    l.forEach { a.put(it) }
    p.edit().putString("history", a.toString()).apply()
}

private fun backupJson(
    n: List<Note>,
    r: List<Reminder>,
    h: List<String>
): String {
    val ns = JSONArray()

    n.forEach {
        ns.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("body", it.body)
                .put("pinned", it.pinned)
                .put("favorite", it.favorite)
                .put("folder", it.folder)
        )
    }

    val rs = JSONArray()

    r.forEach {
        rs.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("when", it.dateTime)
        )
    }

    val hs = JSONArray()
    h.forEach { hs.put(it) }

    return JSONObject()
        .put("notes", ns)
        .put("reminders", rs)
        .put("history", hs)
        .toString()
}

/* Cofre protegido com AES-GCM e chave guardada no Android Keystore. */

private fun vaultKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    (ks.getKey("ByFakVaultKey", null) as? SecretKey)?.let {
        return it
    }

    val gen = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        "AndroidKeyStore"
    )

    gen.init(
        KeyGenParameterSpec.Builder(
            "ByFakVaultKey",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
    )

    return gen.generateKey()
}

private fun encryptVault(s: String): String {
    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE, vaultKey())

    val iv = c.iv
    val data = c.doFinal(s.toByteArray(Charsets.UTF_8))

    return Base64.encodeToString(iv + data, Base64.NO_WRAP)
}

private fun decryptVault(s: String): String {
    val all = Base64.decode(s, Base64.NO_WRAP)
    val iv = all.copyOfRange(0, 12)
    val data = all.copyOfRange(12, all.size)

    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(
        Cipher.DECRYPT_MODE,
        vaultKey(),
        GCMParameterSpec(128, iv)
    )

    return String(c.doFinal(data), Charsets.UTF_8)
}

private fun loadVault(ctx: Context): List<VaultItem> =
    try {
        val enc = ctx.getSharedPreferences(
            "byfak_secure",
            Context.MODE_PRIVATE
        ).getString("vault", "") ?: ""

        if (enc.isBlank()) {
            emptyList()
        } else {
            val a = JSONArray(decryptVault(enc))

            (0 until a.length()).map {
                val o = a.getJSONObject(it)

                VaultItem(
                    o.getInt("id"),
                    o.getString("service"),
                    o.getString("email"),
                    o.getString("secret")
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

private fun saveVault(ctx: Context, l: List<VaultItem>) {
    val a = JSONArray()

    l.forEach {
        a.put(
            JSONObject()
                .put("id", it.id)
                .put("service", it.service)
                .put("email", it.email)
                .put("secret", it.secret)
        )
    }

    ctx.getSharedPreferences(
        "byfak_secure",
        Context.MODE_PRIVATE
    ).edit()
        .putString("vault", encryptVault(a.toString()))
        .apply()
}
package com.byfak.bot

import android.content.Context
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Bg = Color(0xFF090909)
private val Panel = Color(0xFF171717)
private val Accent = Color(0xFF9B59FF)
private val White = Color(0xFFF4F4F4)

private data class Note(
    val id: Int,
    val title: String,
    val body: String,
    val pinned: Boolean,
    val favorite: Boolean,
    val folder: String
)

private data class Reminder(
    val id: Int,
    val title: String,
    val dateTime: String
)

private data class VaultItem(
    val id: Int,
    val service: String,
    val email: String,
    val secret: String
)

private data class ChatLine(
    val text: String,
    val mine: Boolean = false
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    background = Bg,
                    surface = Panel
                )
            ) {
                ByFakApp(this)
            }
        }
    }
}

@Composable
private fun ByFakApp(ctx: Context) {
    val prefs = remember {
        ctx.getSharedPreferences("byfak_complete", Context.MODE_PRIVATE)
    }

    var logged by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf("FakModz") }
    var password by remember { mutableStateOf("") }
    var loginError by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }

    var font by remember {
        mutableStateOf(prefs.getString("font", "sans") ?: "sans")
    }

    var notes by remember { mutableStateOf(loadNotes(prefs)) }
    var reminders by remember { mutableStateOf(loadReminders(prefs)) }
    var vault by remember { mutableStateOf(loadVault(ctx)) }
    var history by remember { mutableStateOf(loadHistory(prefs)) }

    var chat by remember {
        mutableStateOf(
            listOf(
                ChatLine("Olá! Sou o ByFak Bot. Digite .ajuda para ver os comandos.")
            )
        )
    }

    var pending by remember { mutableStateOf("") }
    var pendingTitle by remember { mutableStateOf("") }
    var pendingFolder by remember { mutableStateOf("Geral") }
    var showVault by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    val family = when (font) {
        "serif" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        "cursive" -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    }

    fun saveAll() {
        saveNotes(prefs, notes)
        saveReminders(prefs, reminders)
        saveHistory(prefs, history)
    }

    fun reply(raw: String) {
        if (raw.isBlank()) return

        chat = chat + ChatLine(raw, true)
        history = (history + raw).takeLast(500)

        var answer = ""

        if (pending.isNotEmpty()) {
            when (pending) {
                "note_title" -> {
                    pendingTitle = raw
                    pending = "note_body"
                    answer = "Agora envie a descrição da nota."
                }

                "note_body" -> {
                    val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
                    notes = notes + Note(
                        id, pendingTitle, raw, false, false, pendingFolder
                    )
                    pending = ""
                    answer = "Nota #$id salva na pasta $pendingFolder."
                }

                "vault_service" -> {
                    pendingTitle = raw
                    pending = "vault_email"
                    answer = "Informe o e-mail/usuário (ou digite - se não houver)."
                }

                "vault_email" -> {
                    pendingFolder = raw
                    pending = "vault_secret"
                    answer = "Informe a senha/segredo. Ela será guardada criptografada neste aparelho."
                }

                "vault_secret" -> {
                    val id = (vault.maxOfOrNull { it.id } ?: 0) + 1
                    val item = VaultItem(
                        id,
                        pendingTitle,
                        if (pendingFolder == "-") "" else pendingFolder,
                        raw
                    )
                    vault = vault + item
                    saveVault(ctx, vault)
                    pending = ""
                    answer = "Credencial #$id guardada no cofre criptografado."
                }

                else -> {
                    pending = ""
                    answer = "Etapa cancelada."
                }
            }
        } else {
            val p = raw.split(" ", limit = 3)
            val cmd = p[0].lowercase()

            answer = when (cmd) {
                ".ajuda" -> HELP

                ".sobre" ->
                    "ByFak Bot v2.0 — notas, pastas, favoritos, lembretes, histórico, fontes e cofre criptografado local."

                ".addnota" -> {
                    val data = raw.removePrefix(p[0]).trim()

                    if (data.isNotEmpty() && data.contains("|")) {
                        val title = data.substringBefore("|").trim()
                        val body = data.substringAfter("|").trim()

                        if (title.isBlank() || body.isBlank()) {
                            "Formato: .addnota título | descrição"
                        } else {
                            val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
                            notes = notes + Note(
                                id, title, body, false, false, "Geral"
                            )
                            "Nota #$id salva."
                        }
                    } else {
                        pending = "note_title"
                        "Qual será o título da nota?"
                    }
                }

                ".notas" ->
                    notes.joinToString("\n") {
                        "#${it.id} ${it.title} [${it.folder}]" +
                            if (it.pinned) " 📌" else "" +
                            if (it.favorite) " ★" else "" +
                            ": ${it.body}"
                    }.ifEmpty { "Você ainda não tem notas." }

                ".fixadas" ->
                    notes.filter { it.pinned }
                        .joinToString("\n") {
                            "#${it.id} ${it.title}: ${it.body}"
                        }.ifEmpty { "Nenhuma nota fixada." }

                ".favoritos" ->
                    notes.filter { it.favorite }
                        .joinToString("\n") {
                            "#${it.id} ${it.title}: ${it.body}"
                        }.ifEmpty { "Nenhum favorito." }

                ".pesquisar" -> {
                    val q = raw.substringAfter(" ", "").trim()
                    notes.filter {
                        it.title.contains(q, true) ||
                            it.body.contains(q, true) ||
                            it.folder.contains(q, true)
                    }.joinToString("\n") {
                        "#${it.id} ${it.title}: ${it.body}"
                    }.ifEmpty { "Nenhum resultado." }
                }

                ".editar" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null || p.size < 3) {
                        "Formato: .editar ID novo título | nova descrição"
                    } else {
                        val rest = p[2]
                        val t = rest.substringBefore("|").trim()
                        val b = rest.substringAfter("|", "").trim()

                        if (t.isBlank() || b.isBlank()) {
                            "Formato: .editar ID novo título | nova descrição"
                        } else {
                            notes = notes.map {
                                if (it.id == id) it.copy(title = t, body = b)
                                else it
                            }
                            "Nota #$id atualizada, se existia."
                        }
                    }
                }

                ".excluir" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null) {
                        "Use .excluir ID."
                    } else {
                        notes = notes.filterNot { it.id == id }
                        "Nota #$id excluída, se existia."
                    }
                }

                ".fixar" ->
                    toggleNote(notes, p.getOrNull(1), { notes = it }, true)

                ".desafixar" ->
                    toggleNote(notes, p.getOrNull(1), { notes = it }, false)

                ".favoritar" ->
                    toggleFavorite(notes, p.getOrNull(1), { notes = it })

                ".pasta" -> {
                    val folder = raw.substringAfter(" ", "").trim()

                    if (folder.isBlank()) {
                        "Use .pasta nome. Para listar, use .pastas."
                    } else {
                        pendingFolder = folder
                        "Pasta atual definida como $folder. Use .addnota para criar uma nota nela."
                    }
                }

                ".pastas" ->
                    notes.map { it.folder }.distinct()
                        .joinToString("\n")
                        .ifEmpty { "Ainda não há pastas." }

                ".mover" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()
                    val folder = p.getOrNull(2)

                    if (id == null || folder.isNullOrBlank()) {
                        "Use .mover ID nome-da-pasta."
                    } else {
                        notes = notes.map {
                            if (it.id == id) it.copy(folder = folder) else it
                        }
                        "Nota movida para $folder, se o ID existir."
                    }
                }

                ".lembrete" -> {
                    val data = raw.substringAfter(" ", "")

                    if (data.contains("|")) {
                        val title = data.substringBefore("|").trim()
                        val whenText = data.substringAfter("|").trim()
                        val id = (reminders.maxOfOrNull { it.id } ?: 0) + 1

                        reminders = reminders + Reminder(id, title, whenText)

                        "Lembrete #$id salvo: $title — $whenText. Esta versão mostra lembretes dentro do app; não envia notificação automática."
                    } else {
                        pending = ""
                        "Formato: .lembrete título | data e hora (ex.: amanhã 18:00)."
                    }
                }

                ".lembretes" ->
                    reminders.joinToString("\n") {
                        "#${it.id} ${it.title} — ${it.dateTime}"
                    }.ifEmpty { "Nenhum lembrete." }

                ".excluirlembrete" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null) {
                        "Use .excluirlembrete ID."
                    } else {
                        reminders = reminders.filterNot { it.id == id }
                        "Lembrete excluído, se existia."
                    }
                }

                ".historico" ->
                    history.takeLast(30).joinToString("\n")
                        .ifEmpty { "Histórico vazio." }

                ".limparhistorico" -> {
                    history = emptyList()
                    "Histórico limpo."
                }

                ".fonte" -> {
                    val f = p.getOrNull(1)?.lowercase() ?: ""

                    if (f in listOf("sans", "serif", "mono", "cursive")) {
                        font = f
                        prefs.edit().putString("font", f).apply()
                        "Fonte do chat alterada para $f."
                    } else {
                        "Use .fonte sans, serif, mono ou cursive."
                    }
                }

                ".addemail", ".addsenha", ".addcred" -> {
                    pending = "vault_service"
                    "Qual é o nome do serviço/conta? (O cofre é local e criptografado.)"
                }

                ".cofre" -> {
                    showVault = true
                    "Abrindo o cofre. Use a janela do cofre para consultar ou excluir itens."
                }

                ".excluircred" -> {
                    val id = p.getOrNull(1)?.toIntOrNull()

                    if (id == null) {
                        "Use .excluircred ID."
                    } else {
                        vault = vault.filterNot { it.id == id }
                        saveVault(ctx, vault)
                        "Credencial excluída, se existia."
                    }
                }

                ".backup" ->
                    backupJson(notes, reminders, history)

                ".restaurar" -> {
                    val json = raw.substringAfter(" ", "")

                    try {
                        val obj = JSONObject(json)
                        notes = parseNotes(
                            obj.optJSONArray("notes") ?: JSONArray()
                        )
                        reminders = parseReminders(
                            obj.optJSONArray("reminders") ?: JSONArray()
                        )
                        saveAll()
                        "Backup restaurado. O cofre criptografado não é incluído no backup."
                    } catch (_: Exception) {
                        "JSON inválido. Cole o conteúdo gerado por .backup depois do comando .restaurar."
                    }
                }

                ".cancelar" -> {
                    pending = ""
                    "Operação cancelada."
                }

                else -> "Não reconheci esse comando. Digite .ajuda."
            }
        }

        chat = chat + ChatLine(answer)
        saveAll()
    }

    if (!logged) {
        Column(
            Modifier.fillMaxSize().background(Bg).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("BYFAK BOT", color = Accent, fontSize = 30.sp, fontFamily = family)
            Text("Entre para continuar", color = White)
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                login,
                { login = it },
                label = { Text("Login") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                password,
                { password = it },
                label = { Text("Senha") },
                modifier = Modifier.fillMaxWidth()
            )

            if (loginError.isNotEmpty()) {
                Text(loginError, color = Color(0xFFFF6B6B))
            }

            Button(
                onClick = {
                    if (login == "FakModz" && password == "123") {
                        logged = true
                        loginError = ""
                    } else {
                        loginError = "Login ou senha incorretos."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("ENTRAR")
            }

            Text(
                "Acesso demonstrativo: FakModz / 123",
                color = Color.Gray,
                fontSize = 12.sp
            )
        }
    } else {
        Column(Modifier.fillMaxSize().background(Bg)) {
            Row(
                Modifier.fillMaxWidth().background(Panel).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).background(Accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("B", color = White)
                }

                Spacer(Modifier.width(9.dp))

                Column(Modifier.weight(1f)) {
                    Text("ByFak Bot", color = White, fontSize = 18.sp)
                    Text("Assistente pessoal", color = Color.Gray, fontSize = 11.sp)
                }

                TextButton(onClick = { showAbout = true }) {
                    Text("Sobre")
                }

                TextButton(onClick = { showVault = true }) {
                    Text("Cofre")
                }
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chat) { line ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top
                    ) {
                        if (!line.mine) Avatar("B", Accent)

                        Column(
                            Modifier.padding(horizontal = 6.dp)
                                .background(
                                    if (line.mine) Color(0xFF33234A) else Panel,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(11.dp)
                                .widthIn(max = 310.dp)
                        ) {
                            Text(
                                line.text,
                                color = White,
                                fontFamily = family,
                                fontSize = 14.sp
                            )
                        }

                        if (line.mine) Avatar("U", Color.DarkGray)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    input,
                    { input = it },
                    modifier = Modifier.weight(1f)
                        .background(Panel, RoundedCornerShape(24.dp))
                        .padding(14.dp),
                    textStyle = TextStyle(color = White, fontSize = 14.sp),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            Text("Digite uma mensagem ou comando...", color = Color.Gray)
                        }
                        inner()
                    }
                )

                Spacer(Modifier.width(7.dp))

                Button(
                    onClick = {
                        val x = input
                        input = ""
                        reply(x)
                    }
                ) {
                    Text("Enviar")
                }
            }
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("Sobre o ByFak Bot") },
            text = {
                Text(
                    "Versão 2.0\nNotas, pastas, favoritos, lembretes, histórico, fontes e cofre local criptografado."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showVault) {
        AlertDialog(
            onDismissRequest = { showVault = false },
            title = { Text("Cofre criptografado") },
            text = {
                Column {
                    if (vault.isEmpty()) {
                        Text("Cofre vazio.")
                    } else {
                        vault.forEach { item ->
                            Text("#${item.id} ${item.service}", color = White)
                            Text("Usuário: ${item.email}", color = Color.LightGray)
                            Text("Segredo: ${item.secret}", color = Color.LightGray)
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    Text(
                        "Use .excluircred ID para remover um item.",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showVault = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

@Composable
private fun Avatar(letter: String, color: Color) {
    Box(
        Modifier.padding(top = 2.dp).size(27.dp).background(color, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, color = White, fontSize = 11.sp)
    }
}

private fun toggleNote(
    list: List<Note>,
    idText: String?,
    update: (List<Note>) -> Unit,
    pin: Boolean
): String {
    val id = idText?.toIntOrNull() ?: return "Use o comando seguido do ID."
    update(list.map { if (it.id == id) it.copy(pinned = pin) else it })
    return "Nota atualizada, se o ID existir."
}

private fun toggleFavorite(
    list: List<Note>,
    idText: String?,
    update: (List<Note>) -> Unit
): String {
    val id = idText?.toIntOrNull() ?: return "Use .favoritar ID."
    update(list.map {
        if (it.id == id) it.copy(favorite = !it.favorite) else it
    })
    return "Favorito atualizado, se o ID existir."
}

private const val HELP = """Comandos disponíveis:
.addnota título | descrição (ou .addnota e responda às perguntas)
.notas — listar notas
.editar ID novo título | nova descrição
.excluir ID — apagar nota
.fixar ID / .desafixar ID
.favoritar ID / .favoritos
.pasta nome — escolher pasta para novas notas
.pastas — listar pastas
.mover ID nome-da-pasta
.pesquisar palavra
.lembrete título | data e hora
.lembretes / .excluirlembrete ID
.historico / .limparhistorico
.addemail ou .addsenha — adicionar ao cofre criptografado
.cofre / .excluircred ID
.backup — gerar JSON das notas, lembretes e histórico
.restaurar JSON — restaurar backup
.fonte sans / serif / mono / cursive
.sobre / .cancelar"""

private fun loadNotes(p: android.content.SharedPreferences): List<Note> =
    try {
        parseNotes(JSONArray(p.getString("notes", "[]")))
    } catch (_: Exception) {
        emptyList()
    }

private fun saveNotes(
    p: android.content.SharedPreferences,
    l: List<Note>
) {
    val a = JSONArray()
    l.forEach {
        a.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("body", it.body)
                .put("pinned", it.pinned)
                .put("favorite", it.favorite)
                .put("folder", it.folder)
        )
    }
    p.edit().putString("notes", a.toString()).apply()
}

private fun parseNotes(a: JSONArray): List<Note> =
    (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Note(
            o.optInt("id"),
            o.optString("title"),
            o.optString("body"),
            o.optBoolean("pinned"),
            o.optBoolean("favorite"),
            o.optString("folder", "Geral")
        )
    }

private fun loadReminders(p: android.content.SharedPreferences): List<Reminder> =
    try {
        parseReminders(JSONArray(p.getString("reminders", "[]")))
    } catch (_: Exception) {
        emptyList()
    }

private fun saveReminders(
    p: android.content.SharedPreferences,
    l: List<Reminder>
) {
    val a = JSONArray()
    l.forEach {
        a.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("when", it.dateTime)
        )
    }
    p.edit().putString("reminders", a.toString()).apply()
}

private fun parseReminders(a: JSONArray): List<Reminder> =
    (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Reminder(
            o.optInt("id"),
            o.optString("title"),
            o.optString("when")
        )
    }

private fun loadHistory(p: android.content.SharedPreferences): List<String> =
    try {
        val a = JSONArray(p.getString("history", "[]"))
        (0 until a.length()).map { a.getString(it) }
    } catch (_: Exception) {
        emptyList()
    }

private fun saveHistory(
    p: android.content.SharedPreferences,
    l: List<String>
) {
    val a = JSONArray()
    l.forEach { a.put(it) }
    p.edit().putString("history", a.toString()).apply()
}

private fun backupJson(
    n: List<Note>,
    r: List<Reminder>,
    h: List<String>
): String {
    val ns = JSONArray()

    n.forEach {
        ns.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("body", it.body)
                .put("pinned", it.pinned)
                .put("favorite", it.favorite)
                .put("folder", it.folder)
        )
    }

    val rs = JSONArray()

    r.forEach {
        rs.put(
            JSONObject()
                .put("id", it.id)
                .put("title", it.title)
                .put("when", it.dateTime)
        )
    }

    val hs = JSONArray()
    h.forEach { hs.put(it) }

    return JSONObject()
        .put("notes", ns)
        .put("reminders", rs)
        .put("history", hs)
        .toString()
}

/* Cofre protegido com AES-GCM e chave guardada no Android Keystore. */

private fun vaultKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    (ks.getKey("ByFakVaultKey", null) as? SecretKey)?.let {
        return it
    }

    val gen = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        "AndroidKeyStore"
    )

    gen.init(
        KeyGenParameterSpec.Builder(
            "ByFakVaultKey",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
    )

    return gen.generateKey()
}

private fun encryptVault(s: String): String {
    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE, vaultKey())

    val iv = c.iv
    val data = c.doFinal(s.toByteArray(Charsets.UTF_8))

    return Base64.encodeToString(iv + data, Base64.NO_WRAP)
}

private fun decryptVault(s: String): String {
    val all = Base64.decode(s, Base64.NO_WRAP)
    val iv = all.copyOfRange(0, 12)
    val data = all.copyOfRange(12, all.size)

    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(
        Cipher.DECRYPT_MODE,
        vaultKey(),
        GCMParameterSpec(128, iv)
    )

    return String(c.doFinal(data), Charsets.UTF_8)
}

private fun loadVault(ctx: Context): List<VaultItem> =
    try {
        val enc = ctx.getSharedPreferences(
            "byfak_secure",
            Context.MODE_PRIVATE
        ).getString("vault", "") ?: ""

        if (enc.isBlank()) {
            emptyList()
        } else {
            val a = JSONArray(decryptVault(enc))

            (0 until a.length()).map {
                val o = a.getJSONObject(it)

                VaultItem(
                    o.getInt("id"),
                    o.getString("service"),
                    o.getString("email"),
                    o.getString("secret")
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

private fun saveVault(ctx: Context, l: List<VaultItem>) {
    val a = JSONArray()

    l.forEach {
        a.put(
            JSONObject()
                .put("id", it.id)
                .put("service", it.service)
                .put("email", it.email)
                .put("secret", it.secret)
        )
    }

    ctx.getSharedPreferences(
        "byfak_secure",
        Context.MODE_PRIVATE
    ).edit()
        .putString("vault", encryptVault(a.toString()))
        .apply()
}
