package com.victor.ytdown

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Cuida do yt-dlp: inicia, atualiza e executa. Download e atualização nunca rodam ao mesmo tempo. */
object Motor {
    data class Estado(
        val pronto: Boolean = false,
        val atualizando: Boolean = false,
        val versao: String = "",
        val aviso: String = "",
        val appNovo: String? = null,
    )

    val estado = MutableStateFlow(Estado())
    val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val trava = Mutex()
    private const val INTERVALO = 12 * 60 * 60 * 1000L

    private fun prefs(c: Context) = c.getSharedPreferences("motor", Context.MODE_PRIVATE)
    fun nightly(c: Context) = prefs(c).getBoolean("nightly", true)
    fun automatico(c: Context) = prefs(c).getBoolean("auto", true)
    fun definirNightly(c: Context, v: Boolean) = prefs(c).edit().putBoolean("nightly", v).apply()
    fun definirAutomatico(c: Context, v: Boolean) = prefs(c).edit().putBoolean("auto", v).apply()

    private fun mudar(f: (Estado) -> Estado) {
        synchronized(this) { estado.value = f(estado.value) }
    }

    /** Extrai Python e FFmpeg na primeira vez. Chamar só com a trava. */
    private fun garantirInicio(c: Context) {
        if (estado.value.pronto) return
        YoutubeDL.init(c)
        FFmpeg.init(c)
        mudar { it.copy(pronto = true, versao = lerVersao()) }
    }

    private fun lerVersao(): String {
        val r = YoutubeDLRequest(emptyList<String>()).addOption("--version")
        return YoutubeDL.execute(request = r, processId = null, callback = null).out.trim()
    }

    /** Ao abrir o app: prepara tudo e procura versões novas se já passou o intervalo. */
    fun aoAbrir(c: Context) {
        val app = c.applicationContext
        escopo.launch {
            try {
                trava.withLock { garantirInicio(app) }
            } catch (e: Exception) {
                mudar { it.copy(aviso = "Não consegui preparar o yt-dlp: ${e.message}") }
                return@launch
            }
            val passou = System.currentTimeMillis() - prefs(app).getLong("checado", 0) > INTERVALO
            if (automatico(app) && passou) atualizar(app)
            procurarApp()
        }
    }

    /** Devolve true se instalou uma versão diferente do yt-dlp. */
    suspend fun atualizar(c: Context): Boolean = trava.withLock { atualizarComTrava(c.applicationContext) }

    private fun atualizarComTrava(c: Context): Boolean {
        val antes = estado.value.versao
        mudar { it.copy(atualizando = true, aviso = "") }
        return try {
            garantirInicio(c)
            val canal = if (nightly(c)) YoutubeDL.UpdateChannel.NIGHTLY else YoutubeDL.UpdateChannel.STABLE
            YoutubeDL.updateYoutubeDL(c, canal)
            val nova = try {
                lerVersao()
            } catch (e: Exception) {
                // a versão baixada não roda neste aparelho: volta para a que veio no app
                val pasta = File(File(c.noBackupFilesDir, YoutubeDL.baseName), YoutubeDL.ytdlpDirName)
                pasta.deleteRecursively()
                YoutubeDL.init_ytdlp(c, pasta)
                val volta = lerVersao()
                mudar { it.copy(versao = volta, aviso = "A versão nova não funcionou. Voltei para a que veio no app.") }
                return false
            }
            prefs(c).edit().putLong("checado", System.currentTimeMillis()).apply()
            val mudou = nova != antes
            mudar { it.copy(versao = nova, aviso = if (mudou) "yt-dlp atualizado." else "O yt-dlp já está atualizado.") }
            mudou
        } catch (e: Exception) {
            mudar { it.copy(aviso = "Não consegui atualizar agora. Confira a internet e tente de novo.") }
            false
        } finally {
            mudar { it.copy(atualizando = false) }
        }
    }

    /** Baixa um item. Se falhar, atualiza o yt-dlp e tenta mais uma vez. */
    suspend fun baixar(c: Context, item: Item, pasta: File, aoAndar: (Float, String) -> Unit): File = trava.withLock {
        garantirInicio(c)
        try {
            executar(c, item, pasta, aoAndar)
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: Exception) {
            if (Fila.cancelado(item.id) || !automatico(c)) throw e
            aoAndar(-1f, "Falhou. Procurando atualização do yt-dlp…")
            if (!atualizarComTrava(c)) throw e
            if (Fila.cancelado(item.id)) throw YoutubeDL.CanceledException()
            executar(c, item, pasta, aoAndar)
        }
    }

    private fun executar(c: Context, item: Item, pasta: File, aoAndar: (Float, String) -> Unit): File {
        pasta.deleteRecursively()
        pasta.mkdirs()
        val r = YoutubeDLRequest(item.url)
        Opcoes.montar(item.musica, item.formato, pasta.absolutePath, File(c.cacheDir, "ytdlp").absolutePath)
            .forEach { (nome, valor) -> if (valor == null) r.addOption(nome) else r.addOption(nome, valor) }
        YoutubeDL.execute(request = r, processId = item.id, callback = { p, _, linha ->
            Opcoes.titulo(linha)?.let { t -> Fila.mudar(item.id) { it.copy(titulo = t) } }
            aoAndar(p, Opcoes.etapa(linha))
        })
        return pasta.listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in Opcoes.MIDIA }
            .maxByOrNull { it.length() }
            ?: throw IllegalStateException("O yt-dlp terminou sem gerar arquivo.")
    }

    fun cancelar(id: String) {
        escopo.launch { YoutubeDL.destroyProcessById(id) }
    }

    /** Vê se há um build mais novo do app nas Releases do GitHub. */
    private fun procurarApp() {
        try {
            val con = URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest").openConnection() as HttpURLConnection
            con.connectTimeout = 8000
            con.readTimeout = 8000
            val j = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
            val n = j.getString("tag_name").removePrefix("build-").toIntOrNull() ?: return
            val arquivos = j.getJSONArray("assets")
            if (n > BuildConfig.VERSION_CODE && arquivos.length() > 0) {
                val link = arquivos.getJSONObject(0).getString("browser_download_url")
                mudar { it.copy(appNovo = link) }
            }
        } catch (_: Exception) {
            // sem internet: tenta na próxima abertura
        }
    }
}
