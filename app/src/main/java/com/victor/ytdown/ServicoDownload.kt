package com.victor.ytdown

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Fila.carregar(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("downloads", "Downloads", NotificationManager.IMPORTANCE_LOW))
    }
}

/** Mantém os downloads rodando com a tela apagada ou o app em segundo plano. */
class ServicoDownload : Service() {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var trabalho: Job? = null
    private var ultimoId = 0
    private var ultimoAviso = 0L
    private lateinit var energia: PowerManager.WakeLock

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytdown:download")
        energia.setReferenceCounted(false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ultimoId = startId
        startForeground(1, aviso("Preparando…", -1f), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (trabalho == null) trabalho = escopo.launch { processar() }
        return START_NOT_STICKY
    }

    private suspend fun processar() {
        energia.acquire(6 * 60 * 60 * 1000L)
        while (true) {
            val item = Fila.proximo() ?: break
            withContext(Dispatchers.IO) { baixar(item) }
        }
        energia.release()
        trabalho = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(ultimoId)
    }

    private suspend fun baixar(item: Item) {
        val pasta = File(filesDir, "baixando/${item.id}")
        Fila.mudar(item.id) { it.copy(situacao = Situacao.BAIXANDO, etapa = "Preparando") }
        try {
            val arquivo = Motor.baixar(this, item, pasta) { p, etapa ->
                Fila.mudar(item.id) {
                    it.copy(progresso = if (p >= 0f) p / 100f else 0f, etapa = etapa.ifBlank { it.etapa })
                }
                notificar(item.id, p)
            }
            if (Fila.cancelado(item.id)) return
            Fila.mudar(item.id) { it.copy(progresso = 1f, etapa = "Salvando no celular") }
            val mime = mime(arquivo)
            val uri = salvar(arquivo, mime)
            Fila.mudar(item.id) {
                it.copy(situacao = Situacao.PRONTO, titulo = arquivo.nameWithoutExtension, etapa = "", uri = uri.toString(), mime = mime)
            }
        } catch (_: YoutubeDL.CanceledException) {
            Fila.mudar(item.id) { it.copy(situacao = Situacao.CANCELADO, etapa = "") }
        } catch (e: Exception) {
            if (Fila.cancelado(item.id)) return
            val erro = Opcoes.limparErro(e.message ?: e.toString())
            Fila.mudar(item.id) { it.copy(situacao = Situacao.ERRO, etapa = "", erro = erro) }
        } finally {
            pasta.deleteRecursively()
        }
    }

    private fun mime(f: File) = when (f.extension.lowercase()) {
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        else -> "audio/aac"
    }

    /** Salva pela MediaStore: aparece na hora na galeria ou no player, sem pedir permissão. */
    private fun salvar(f: File, mime: String): Uri {
        val video = mime.startsWith("video")
        val colecao = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val pasta = (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC) + "/ytDown"
        val dados = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, pasta)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(colecao, dados) ?: error("Não consegui criar o arquivo em $pasta.")
        try {
            contentResolver.openOutputStream(uri)!!.use { saida -> f.inputStream().use { it.copyTo(saida) } }
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun notificar(id: String, p: Float) {
        val agora = System.currentTimeMillis()
        if (agora - ultimoAviso < 800) return
        ultimoAviso = agora
        val item = Fila.itens.value.firstOrNull { it.id == id } ?: return
        getSystemService(NotificationManager::class.java).notify(1, aviso(item.titulo, p))
    }

    private fun aviso(texto: String, p: Float): Notification {
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "downloads")
            .setSmallIcon(R.drawable.ic_baixar)
            .setContentTitle("Baixando")
            .setContentText(texto)
            .setProgress(100, p.toInt().coerceIn(0, 100), p < 0f)
            .setContentIntent(abrir)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    /** O Android 15+ limita o tempo deste tipo de serviço por dia. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Fila.itens.value.filter { it.situacao == Situacao.BAIXANDO || it.situacao == Situacao.FILA }.forEach { Fila.cancelar(it.id) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        escopo.cancel()
        if (energia.isHeld) energia.release()
        super.onDestroy()
    }
}
