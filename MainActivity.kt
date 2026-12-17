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

        val answer: String

        if (pending.isNotEmpty()) {
            answer = when (pending) {
                "note_title" -> {
                    pendingTitle = raw
                    pending = "note_body"
                    "Agora envie a descrição da nota."
                }

                "note_body" -> {
                    val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
                    notes = notes + Note(
                        id = id,
                        title = pendingTitle,
                        body = raw,
                        pinned = false,
                        favorite = false,
                        folder = pendingFolder
                    )
                    pending = ""
                    "Nota #$id salva na pasta $pendingFolder."
                }

                "vault_service" -> {
                    pendingTitle = raw
                    pending = "vault_email"
                    "Informe o e-mail/usuário (ou digite - se não houver)."
                }

                "vault_email" -> {
                    pendingFolder = raw
                    pending = "vault_secret"
                    "Informe a senha/segredo. Ela será guardada criptografada neste aparelho."
                }

                "vault_secret" -> {
                    val id = (vault.maxOfOrNull { it.id } ?: 0) + 1
                    val item = VaultItem(
                        id = id,
                        service = pendingTitle,
                        email = if (pendingFolder == "-") "" else pendingFolder,
                        secret = raw
                    )
                    vault = vault + item
                    saveVault(ctx, vault)
                    pending = ""
                    "Credencial #$id guardada no cofre criptografado."
                }

                else -> {
                    pending = ""
                    "Etapa cancelada."
                }
            }
        } else {
            val parts = raw.trim().split(Regex("\\s+"), limit = 3)
            val command = parts[0].lowercase()

            answer = when (command) {
                ".ajuda" -> HELP

                ".sobre" ->
                    "ByFak Bot v2.0 — notas, pastas, favoritos, lembretes, histórico, fontes e cofre criptografado local."

                ".addnota" -> {
                    val data = raw.substringAfter(command, "").trim()

                    if (data.isNotEmpty() && data.contains("|")) {
                        val title = data.substringBefore("|").trim()
                        val body = data.substringAfter("|").trim()

                        if (title.isBlank() || body.isBlank()) {
                            "Formato: .addnota título | descrição"
                        } else {
                            val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
                            notes = notes + Note(
                                id = id,
                                title = title,
                                body = body,
                                pinned = false,
                                favorite = false,
                                folder = pendingFolder
                            )
                            "Nota #$id salva na pasta $pendingFolder."
                        }
                    } else {
                        pending = "note_title"
                        "Qual será o título da nota?"
                    }
                }

                ".notas" -> notes.joinToString("\n") {
                    "#${it.id} ${it.title} [${it.folder}]" +
                        (if (it.pinned) " 📌" else "") +
                        (if (it.favorite) " ★" else "") +
                        ": ${it.body}"
                }.ifEmpty { "Você ainda não tem notas." }

                ".fixadas" -> notes.filter { it.pinned }
                    .joinToString("\n") { "#${it.id} ${it.title}: ${it.body}" }
                    .ifEmpty { "Nenhuma nota fixada." }

                ".favoritos" -> notes.filter { it.favorite }
                    .joinToString("\n") { "#${it.id} ${it.title}: ${it.body}" }
                    .ifEmpty { "Nenhum favorito." }

                ".pesquisar" -> {
                    val query = raw.substringAfter(" ", "").trim()
                    if (query.isBlank()) {
                        "Use .pesquisar palavra."
                    } else {
                        notes.filter {
                            it.title.contains(query, true) ||
                                it.body.contains(query, true) ||
                                it.folder.contains(query, true)
                        }.joinToString("\n") {
                            "#${it.id} ${it.title}: ${it.body}"
                        }.ifEmpty { "Nenhum resultado." }
                    }
                }

                ".editar" -> {
                    val id = parts.getOrNull(1)?.toIntOrNull()

                    if (id == null || parts.size < 3) {
                        "Formato: .editar ID novo título | nova descrição"
                    } else {
                        val rest = parts[2]
                        val title = rest.substringBefore("|").trim()
                        val body = rest.substringAfter("|", "").trim()

                        if (title.isBlank() || body.isBlank()) {
                            "Formato: .editar ID novo título | nova descrição"
                        } else if (notes.none { it.id == id }) {
                            "Não encontrei a nota #$id."
                        } else {
                            notes = notes.map {
                                if (it.id == id) it.copy(title = title, body = body) else it
                            }
                            "Nota #$id atualizada."
                        }
                    }
                }

                ".excluir" -> {
                    val id = parts.getOrNull(1)?.toIntOrNull()
                    if (id == null) {
                        "Use .excluir ID."
                    } else if (notes.none { it.id == id }) {
                        "Não encontrei a nota #$id."
                    } else {
                        notes = notes.filterNot { it.id == id }
                        "Nota #$id excluída."
                    }
                }

                ".fixar" -> toggleNote(notes, parts.getOrNull(1), { notes = it }, true)

                ".desafixar" -> toggleNote(notes, parts.getOrNull(1), { notes = it }, false)

                ".favoritar" -> toggleFavorite(notes, parts.getOrNull(1), { notes = it })

                ".pasta" -> {
                    val folder = raw.substringAfter(" ", "").trim()
                    if (folder.isBlank()) {
                        "Use .pasta nome. Para listar, use .pastas."
                    } else {
                        pendingFolder = folder
                        "Pasta atual definida como $folder. As próximas notas serão salvas nela."
                    }
                }

                ".pastas" -> notes.map { it.folder }.distinct()
                    .joinToString("\n")
                    .ifEmpty { "Ainda não há pastas." }

                ".mover" -> {
                    val id = parts.getOrNull(1)?.toIntOrNull()
                    val folder = parts.getOrNull(2)

                    if (id == null || folder.isNullOrBlank()) {
                        "Use .mover ID nome-da-pasta."
                    } else if (notes.none { it.id == id }) {
                        "Não encontrei a nota #$id."
                    } else {
                        notes = notes.map {
                            if (it.id == id) it.copy(folder = folder) else it
                        }
                        "Nota #$id movida para $folder."
                    }
                }

                ".lembrete" -> {
                    val data = raw.substringAfter(" ", "").trim()

                    if (!data.contains("|")) {
                        "Formato: .lembrete título | data e hora (ex.: amanhã 18:00)."
                    } else {
                        val title = data.substringBefore("|").trim()
                        val dateTime = data.substringAfter("|").trim()

                        if (title.isBlank() || dateTime.isBlank()) {
                            "Formato: .lembrete título | data e hora."
                        } else {
                            val id = (reminders.maxOfOrNull { it.id } ?: 0) + 1
                            reminders = reminders + Reminder(id, title, dateTime)
                            "Lembrete #$id salvo: $title — $dateTime. Esta versão mostra lembretes dentro do app; não envia notificação automática."
                        }
                    }
                }

                ".lembretes" -> reminders.joinToString("\n") {
                    "#${it.id} ${it.title} — ${it.dateTime}"
                }.ifEmpty { "Nenhum lembrete." }

                ".excluirlembrete" -> {
                    val id = parts.getOrNull(1)?.toIntOrNull()
                    if (id == null) {
                        "Use .excluirlembrete ID."
                    } else if (reminders.none { it.id == id }) {
                        "Não encontrei o lembrete #$id."
                    } else {
                        reminders = reminders.filterNot { it.id == id }
                        "Lembrete #$id excluído."
                    }
                }

                ".historico" -> history.takeLast(30)
                    .joinToString("\n")
                    .ifEmpty { "Histórico vazio." }

                ".limparhistorico" -> {
                    history = emptyList()
                    "Histórico limpo."
                }

                ".fonte" -> {
                    val selectedFont = parts.getOrNull(1)?.lowercase() ?: ""
                    if (selectedFont in listOf("sans", "serif", "mono", "cursive")) {
                        font = selectedFont
                        prefs.edit().putString("font", selectedFont).apply()
                        "Fonte do chat alterada para $selectedFont."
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
                    "Abrindo o cofre. Use a janela do cofre para consultar os itens."
                }

                ".excluircred" -> {
                    val id = parts.getOrNull(1)?.toIntOrNull()
                    if (id == null) {
                        "Use .excluircred ID."
                    } else if (vault.none { it.id == id }) {
                        "Não encontrei a credencial #$id."
                    } else {
                        vault = vault.filterNot { it.id == id }
                        saveVault(ctx, vault)
                        "Credencial #$id excluída."
                    }
                }

                ".backup" -> backupJson(notes, reminders, history)

                ".restaurar" -> {
                    val json = raw.substringAfter(" ", "").trim()
                    try {
                        val obj = JSONObject(json)
                        notes = parseNotes(obj.optJSONArray("notes") ?: JSONArray())
                        reminders = parseReminders(obj.optJSONArray("reminders") ?: JSONArray())

                        val historyArray = obj.optJSONArray("history") ?: JSONArray()
                        history = (0 until historyArray.length()).map { index ->
                            historyArray.optString(index)
                        }.takeLast(500)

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
            modifier = Modifier
                .fillMaxSize()
                .background(Bg)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "BYFAK BOT",
                color = Accent,
                fontSize = 30.sp,
                fontFamily = family
            )
            Text("Entre para continuar", color = White)
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = login,
                onValueChange = { login = it },
                label = { Text("Login") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Senha") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Bg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(Accent, CircleShape),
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
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chat) { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top
                    ) {
                        if (!line.mine) {
                            Avatar("B", Accent)
                        }

                        Column(
                            modifier = Modifier
                                .padding(horizontal = 6.dp)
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

                        if (line.mine) {
                            Avatar("U", Color.DarkGray)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .weight(1f)
                        .background(Panel, RoundedCornerShape(24.dp))
                        .padding(14.dp),
                    textStyle = TextStyle(color = White, fontSize = 14.sp),
                    decorationBox = { innerTextField ->
                        if (input.isEmpty()) {
                            Text(
                                "Digite uma mensagem ou comando...",
                                color = Color.Gray
                            )
                        }
                        innerTextField()
                    }
                )

                Spacer(Modifier.width(7.dp))

                Button(
                    onClick = {
                        val message = input
                        input = ""
                        reply(message)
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
        modifier = Modifier
            .padding(top = 2.dp)
            .size(27.dp)
            .background(color, CircleShape),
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
    val id = idText?.toIntOrNull()
        ?: return "Use o comando seguido do ID."

    if (list.none { it.id == id }) {
        return "Não encontrei a nota #$id."
    }

    update(list.map {
        if (it.id == id) it.copy(pinned = pin) else it
    })

    return "Nota #$id atualizada."
}

private fun toggleFavorite(
    list: List<Note>,
    idText: String?,
    update: (List<Note>) -> Unit
): String {
    val id = idText?.toIntOrNull()
        ?: return "Use .favoritar ID."

    if (list.none { it.id == id }) {
        return "Não encontrei a nota #$id."
    }

    update(list.map {
        if (it.id == id) it.copy(favorite = !it.favorite) else it
    })

    return "Favorito da nota #$id atualizado."
}

private const val HELP = """Comandos disponíveis:
.addnota título | descrição (ou .addnota e responda às perguntas)
.notas — listar notas
.editar ID novo título | nova descrição
.excluir ID — apagar nota
.fixar ID / .desafixar ID
.favoritar ID / .favoritos
.fixadas — listar notas fixadas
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

private fun loadNotes(p: android.content.SharedPreferences): List<Note> {
    return try {
        parseNotes(JSONArray(p.getString("notes", "[]")))
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveNotes(
    p: android.content.SharedPreferences,
    list: List<Note>
) {
    val array = JSONArray()

    list.forEach { note ->
        array.put(
            JSONObject()
                .put("id", note.id)
                .put("title", note.title)
                .put("body", note.body)
                .put("pinned", note.pinned)
                .put("favorite", note.favorite)
                .put("folder", note.folder)
        )
    }

    p.edit().putString("notes", array.toString()).apply()
}

private fun parseNotes(array: JSONArray): List<Note> {
    val result = mutableListOf<Note>()

    for (index in 0 until array.length()) {
        val obj = array.getJSONObject(index)

        result.add(
            Note(
                id = obj.optInt("id"),
                title = obj.optString("title"),
                body = obj.optString("body"),
                pinned = obj.optBoolean("pinned"),
                favorite = obj.optBoolean("favorite"),
                folder = obj.optString("folder", "Geral")
            )
        )
    }

    return result
}

private fun loadReminders(p: android.content.SharedPreferences): List<Reminder> {
    return try {
        parseReminders(JSONArray(p.getString("reminders", "[]")))
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveReminders(
    p: android.content.SharedPreferences,
    list: List<Reminder>
) {
    val array = JSONArray()

    list.forEach { reminder ->
        array.put(
            JSONObject()
                .put("id", reminder.id)
                .put("title", reminder.title)
                .put("when", reminder.dateTime)
        )
    }

    p.edit().putString("reminders", array.toString()).apply()
}

private fun parseReminders(array: JSONArray): List<Reminder> {
    val result = mutableListOf<Reminder>()

    for (index in 0 until array.length()) {
        val obj = array.getJSONObject(index)

        result.add(
            Reminder(
                id = obj.optInt("id"),
                title = obj.optString("title"),
                dateTime = obj.optString("when")
            )
        )
    }

    return result
}

private fun loadHistory(p: android.content.SharedPreferences): List<String> {
    return try {
        val array = JSONArray(p.getString("history", "[]"))
        (0 until array.length()).map { index ->
            array.getString(index)
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveHistory(
    p: android.content.SharedPreferences,
    list: List<String>
) {
    val array = JSONArray()
    list.forEach { array.put(it) }
    p.edit().putString("history", array.toString()).apply()
}

private fun backupJson(
    notes: List<Note>,
    reminders: List<Reminder>,
    history: List<String>
): String {
    val notesArray = JSONArray()

    notes.forEach { note ->
        notesArray.put(
            JSONObject()
                .put("id", note.id)
                .put("title", note.title)
                .put("body", note.body)
                .put("pinned", note.pinned)
                .put("favorite", note.favorite)
                .put("folder", note.folder)
        )
    }

    val remindersArray = JSONArray()

    reminders.forEach { reminder ->
        remindersArray.put(
            JSONObject()
                .put("id", reminder.id)
                .put("title", reminder.title)
                .put("when", reminder.dateTime)
        )
    }

    val historyArray = JSONArray()
    history.forEach { historyArray.put(it) }

    return JSONObject()
        .put("notes", notesArray)
        .put("reminders", remindersArray)
        .put("history", historyArray)
        .toString()
}

/* Cofre protegido com AES-GCM e chave guardada no Android Keystore. */
private fun vaultKey(): SecretKey {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply {
        load(null)
    }

    (keyStore.getKey("ByFakVaultKey", null) as? SecretKey)?.let {
        return it
    }

    val generator = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES,
        "AndroidKeyStore"
    )

    generator.init(
        KeyGenParameterSpec.Builder(
            "ByFakVaultKey",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
    )

    return generator.generateKey()
}

private fun encryptVault(value: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, vaultKey())

    val iv = cipher.iv
    val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))

    return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
}

private fun decryptVault(value: String): String {
    val allBytes = Base64.decode(value, Base64.NO_WRAP)

    require(allBytes.size > 12) {
        "Dados criptografados inválidos."
    }

    val iv = allBytes.copyOfRange(0, 12)
    val encrypted = allBytes.copyOfRange(12, allBytes.size)

    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        Cipher.DECRYPT_MODE,
        vaultKey(),
        GCMParameterSpec(128, iv)
    )

    return String(cipher.doFinal(encrypted), Charsets.UTF_8)
}

private fun loadVault(ctx: Context): List<VaultItem> {
    return try {
        val encrypted = ctx
            .getSharedPreferences("byfak_secure", Context.MODE_PRIVATE)
            .getString("vault", "") ?: ""

        if (encrypted.isBlank()) {
            emptyList()
        } else {
            val array = JSONArray(decryptVault(encrypted))

            (0 until array.length()).map { index ->
                val obj = array.getJSONObject(index)

                VaultItem(
                    id = obj.getInt("id"),
                    service = obj.getString("service"),
                    email = obj.getString("email"),
                    secret = obj.getString("secret")
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveVault(
    ctx: Context,
    list: List<VaultItem>
) {
    val array = JSONArray()

    list.forEach { item ->
        array.put(
            JSONObject()
                .put("id", item.id)
                .put("service", item.service)
                .put("email", item.email)
                .put("secret", item.secret)
        )
    }

    val encrypted = encryptVault(array.toString())

    ctx.getSharedPreferences("byfak_secure", Context.MODE_PRIVATE)
        .edit()
        .putString("vault", encrypted)
        .apply()
}
