package com.victor.ytdown

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val Claro = lightColorScheme(
    primary = Color(0xFF0B6E5F), onPrimary = Color.White,
    secondaryContainer = Color(0xFFBFE3DB), onSecondaryContainer = Color(0xFF07362F),
    background = Color(0xFFEEF2F1), onBackground = Color(0xFF14201E),
    surface = Color.White, onSurface = Color(0xFF14201E),
    onSurfaceVariant = Color(0xFF50605C), outline = Color(0xFF7C8C88), error = Color(0xFFB3261E),
)
private val Escuro = darkColorScheme(
    primary = Color(0xFF5FD3BD), onPrimary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF1E4F46), onSecondaryContainer = Color(0xFFD2F2EA),
    background = Color(0xFF0F1615), onBackground = Color(0xFFE6EEEC),
    surface = Color(0xFF1A2322), onSurface = Color(0xFFE6EEEC),
    onSurfaceVariant = Color(0xFFA3B5B0), outline = Color(0xFF6F827D), error = Color(0xFFFFB4AB),
)

class MainActivity : ComponentActivity() {
    private val link = mutableStateOf("")
    private val pedirAviso = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        link.value = savedInstanceState?.getString("link") ?: ""
        if (savedInstanceState == null) receber(intent)
        Motor.aoAbrir(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Escuro else Claro) {
                Tela(link.value, { link.value = it }, ::baixar)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("link", link.value)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receber(intent)
    }

    private fun receber(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) Opcoes.link(i.getStringExtra(Intent.EXTRA_TEXT))?.let { link.value = it }
    }

    private fun baixar(url: String, musica: Boolean, formato: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) pedirAviso.launch(Manifest.permission.POST_NOTIFICATIONS)
        Fila.adicionar(this, url, musica, formato)
        link.value = ""
    }
}

@Composable
private fun Tela(link: String, mudarLink: (String) -> Unit, baixar: (String, Boolean, String) -> Unit) {
    val c = LocalContext.current
    val itens by Fila.itens.collectAsState()
    val motor by Motor.estado.collectAsState()
    var musica by rememberSaveable { mutableStateOf(false) }
    var video by rememberSaveable { mutableStateOf("1080p") }
    var audio by rememberSaveable { mutableStateOf("MP3") }
    var ajustes by rememberSaveable { mutableStateOf(false) }
    val url = Opcoes.link(link)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "topo") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("ytDown", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                TextButton(onClick = { ajustes = !ajustes }) { Text(if (ajustes) "Fechar ajustes" else "Ajustes") }
            }
        }
        if (ajustes) item(key = "ajustes") { Ajustes(motor) }
        motor.appNovo?.let { novo ->
            item(key = "appnovo") {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Há uma versão nova do app.", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSecondaryContainer)
                        TextButton(onClick = { abrir(c, Intent(Intent.ACTION_VIEW, Uri.parse(novo))) }) { Text("Baixar APK") }
                    }
                }
            }
        }
        item(key = "entrada") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = link, onValueChange = mudarLink, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Link do vídeo ou da música") },
                    isError = link.isNotBlank() && url == null,
                    supportingText = if (link.isNotBlank() && url == null) ({ Text("Cole um link que comece com http.") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = {
                        if (link.isBlank()) TextButton(onClick = { colar(c)?.let(mudarLink) }) { Text("Colar") }
                        else TextButton(onClick = { mudarLink("") }) { Text("Limpar") }
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Opcao("Vídeo", !musica) { musica = false }
                    Opcao("Música", musica) { musica = true }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (musica) Opcoes.MUSICA.forEach { f -> Opcao(f, audio == f) { audio = f } }
                    else Opcoes.VIDEO.forEach { f -> Opcao(f, video == f) { video = f } }
                }
                Button(
                    onClick = { url?.let { baixar(it, musica, if (musica) audio else video) } },
                    enabled = url != null, shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(if (musica) "Baixar música" else "Baixar vídeo") }
                if (!motor.pronto) Text(
                    motor.aviso.ifBlank { "Preparando o yt-dlp. Na primeira vez pode levar um minuto." },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (itens.isEmpty()) item(key = "vazio") {
            Text(
                "Cole um link acima ou toque em Compartilhar no YouTube e escolha ytDown. Os vídeos vão para Movies/ytDown e as músicas para Music/ytDown.",
                modifier = Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(itens, key = { it.id }) { Linha(it) }
    }
}

@Composable
private fun Opcao(texto: String, marcada: Boolean, aoTocar: () -> Unit) =
    FilterChip(selected = marcada, onClick = aoTocar, label = { Text(texto) }, modifier = Modifier.heightIn(min = 44.dp))

/** O próprio cartão se enche conforme o download anda. */
@Composable
private fun Linha(item: Item) {
    val c = LocalContext.current
    var detalhes by remember { mutableStateOf(false) }
    val ativo = item.situacao == Situacao.BAIXANDO
    val cheio by animateFloatAsState(if (ativo) item.progresso.coerceIn(0f, 1f) else 0f, label = "progresso")
    val cor = MaterialTheme.colorScheme.secondaryContainer
    val formato = (if (item.musica) "Música" else "Vídeo") + " · " + item.formato
    val estado = when (item.situacao) {
        Situacao.FILA -> "$formato · na fila"
        Situacao.BAIXANDO -> item.etapa + if (item.etapa == "Baixando") " · ${(item.progresso * 100).toInt()}%" else ""
        Situacao.PRONTO -> "$formato · salvo em " + if (item.musica) "Music/ytDown" else "Movies/ytDown"
        Situacao.CANCELADO -> "$formato · cancelado"
        Situacao.ERRO -> Opcoes.explicar(item.erro)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
            .drawBehind { drawRect(cor, size = Size(size.width * cheio, size.height)) }
            .clickable(enabled = item.situacao == Situacao.PRONTO) { tocar(c, item) }
            .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp),
    ) {
        Text(item.titulo, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 8.dp))
        Text(estado, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp, end = 8.dp),
            color = if (item.situacao == Situacao.ERRO) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        if (detalhes) SelectionContainer {
            Text(item.erro, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, end = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            when (item.situacao) {
                Situacao.FILA, Situacao.BAIXANDO -> TextButton(onClick = { Fila.cancelar(item.id) }) { Text("Cancelar") }
                Situacao.PRONTO -> {
                    TextButton(onClick = { Fila.remover(item.id) }) { Text("Tirar da lista") }
                    TextButton(onClick = { compartilhar(c, item) }) { Text("Compartilhar") }
                    TextButton(onClick = { tocar(c, item) }) { Text("Abrir") }
                }
                Situacao.ERRO, Situacao.CANCELADO -> {
                    TextButton(onClick = { Fila.remover(item.id) }) { Text("Tirar da lista") }
                    if (item.erro.isNotBlank()) TextButton(onClick = { detalhes = !detalhes }) { Text(if (detalhes) "Ocultar erro" else "Ver erro") }
                    TextButton(onClick = { Fila.tentarDeNovo(c, item.id) }) { Text("Tentar de novo") }
                }
            }
        }
    }
}

@Composable
private fun Ajustes(motor: Motor.Estado) {
    val c = LocalContext.current
    var auto by remember { mutableStateOf(Motor.automatico(c)) }
    var nightly by remember { mutableStateOf(Motor.nightly(c)) }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chave("Atualizar o yt-dlp sozinho", "Ao abrir o app e quando um download falhar.", auto) { auto = it; Motor.definirAutomatico(c, it) }
            Chave("Usar a versão diária", "Recebe consertos do YouTube antes da versão estável.", nightly) { nightly = it; Motor.definirNightly(c, it) }
            Text("yt-dlp ${motor.versao.ifBlank { "carregando…" }}  ·  app ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (motor.aviso.isNotBlank()) Text(motor.aviso, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { Motor.escopo.launch { Motor.atualizar(c) } }, enabled = motor.pronto && !motor.atualizando,
                shape = RoundedCornerShape(12.dp)) { Text(if (motor.atualizando) "Atualizando…" else "Atualizar yt-dlp agora") }
        }
    }
}

@Composable
private fun Chave(titulo: String, texto: String, ligada: Boolean, mudar: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(titulo)
            Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = ligada, onCheckedChange = mudar)
    }
}

private fun colar(c: Context): String? {
    val t = c.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()
    return Opcoes.link(t) ?: t?.take(300)
}

private fun tocar(c: Context, i: Item) = abrir(
    c, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(i.uri), i.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
)

private fun compartilhar(c: Context, i: Item) = abrir(
    c,
    Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType(i.mime).putExtra(Intent.EXTRA_STREAM, Uri.parse(i.uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null,
    ),
)

private fun abrir(c: Context, i: Intent) {
    try {
        c.startActivity(i)
    } catch (_: Exception) {
        Toast.makeText(c, "Nenhum app do celular consegue abrir isso.", Toast.LENGTH_LONG).show()
    }
}
