package com.victor.ytdown

/** Parte pura: opções do yt-dlp e leitura da saída. */
object Opcoes {
    val VIDEO = listOf("Melhor", "1080p", "720p", "480p")
    val MUSICA = listOf("MP3", "M4A")
    val MIDIA = setOf("mp4", "mkv", "webm", "mov", "mp3", "m4a", "opus", "ogg", "flac", "wav", "aac")

    fun montar(musica: Boolean, formato: String, pasta: String, cache: String): List<Pair<String, String?>> = buildList {
        add("--no-playlist" to null)
        add("--newline" to null)
        add("--no-mtime" to null)
        add("--retries" to "5")
        add("--fragment-retries" to "5")
        add("--socket-timeout" to "20")
        add("--concurrent-fragments" to "4")
        add("--cache-dir" to cache)
        // reserva: baixa o solucionador de JavaScript do YouTube se a versão instalada não trouxer o certo
        add("--remote-components" to "ejs:github")
        add("-o" to "$pasta/%(title).120B.%(ext)s")
        add("--embed-metadata" to null)
        if (musica) {
            add("-f" to "bestaudio/best")
            add("-x" to null)
            add("--audio-format" to formato.lowercase())
            add("--audio-quality" to "0")
            add("--embed-thumbnail" to null)
            add("--convert-thumbnails" to "jpg")
        } else {
            val altura = formato.removeSuffix("p").toIntOrNull()
            // prefere H.264 + AAC, que abre em qualquer player e na galeria
            val res = if (altura != null) "res:$altura" else "res"
            add("-S" to "$res,vcodec:h264,acodec:aac")
            add("--merge-output-format" to "mp4/mkv")
        }
    }

    private val DESTINO = Regex("""^\[(?:download|ExtractAudio)] Destination: (.+)$""")
    private val SUFIXO = Regex("""(\.f[\w-]+)?\.\w{2,5}$""")

    fun titulo(linha: String): String? =
        DESTINO.find(linha.trim())?.groupValues?.get(1)?.substringAfterLast('/')?.replace(SUFIXO, "")?.ifBlank { null }

    fun etapa(linha: String): String = when {
        linha.startsWith("[download]") -> "Baixando"
        linha.startsWith("[Merger]") -> "Juntando vídeo e áudio"
        linha.startsWith("[ExtractAudio]") -> "Convertendo a música"
        linha.startsWith("[EmbedThumbnail]") || linha.startsWith("[Metadata]") || linha.startsWith("[ThumbnailsConvertor]") -> "Finalizando"
        else -> ""
    }

    private val LINK = Regex("""https?://[^\s<>"]+""")
    fun link(texto: String?): String? = texto?.let { LINK.find(it)?.value?.trimEnd('.', ',', ')') }

    fun explicar(erro: String): String {
        val e = erro.lowercase()
        return when {
            "confirm you" in e && "not a bot" in e -> "O YouTube pediu confirmação de que você não é um robô. Troque entre Wi-Fi e dados móveis e tente de novo."
            "confirm your age" in e -> "Este vídeo tem restrição de idade e exige login."
            "private video" in e -> "Este vídeo é privado."
            "403" in e -> "O site recusou o download. Troque entre Wi-Fi e dados móveis e tente de novo."
            "unsupported url" in e -> "Este site ou link não é aceito pelo yt-dlp."
            "unavailable" in e || "not available" in e -> "Este vídeo não está disponível."
            "drm" in e -> "Este conteúdo é protegido e não pode ser baixado."
            "no space left" in e || "enospc" in e -> "Falta espaço no celular."
            "resolve" in e || "timed out" in e || "network is unreachable" in e -> "Sem conexão com o site. Confira a internet e tente de novo."
            else -> "O download falhou. Toque em Ver erro para saber o motivo."
        }
    }

    /** Só as linhas de erro; os avisos do yt-dlp atrapalham a leitura. */
    fun limparErro(erro: String): String =
        erro.lines().filter { it.startsWith("ERROR") }.joinToString("\n").ifBlank { erro.trim() }.take(1500)
}
