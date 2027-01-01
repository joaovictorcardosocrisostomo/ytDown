package com.victor.ytdown

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Situacao { FILA, BAIXANDO, PRONTO, ERRO, CANCELADO }

data class Item(
    val id: String,
    val url: String,
    val musica: Boolean,
    val formato: String,
    val titulo: String = url,
    val situacao: Situacao = Situacao.FILA,
    val progresso: Float = 0f,
    val etapa: String = "",
    val erro: String = "",
    val uri: String = "",
    val mime: String = "",
)

object Fila {
    val itens = MutableStateFlow<List<Item>>(emptyList())
    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("fila", Context.MODE_PRIVATE)

    fun carregar(c: Context) {
        app = c.applicationContext
        val lista = try {
            val a = JSONArray(prefs.getString("itens", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val s = Situacao.valueOf(o.getString("situacao"))
                val parado = s == Situacao.FILA || s == Situacao.BAIXANDO
                Item(
                    o.getString("id"), o.getString("url"), o.getBoolean("musica"), o.getString("formato"), o.getString("titulo"),
                    if (parado) Situacao.ERRO else s,
                    erro = if (parado) "O app foi fechado durante o download." else o.getString("erro"),
                    uri = o.getString("uri"), mime = o.getString("mime"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
        itens.value = lista
    }

    @Synchronized
    private fun trocar(nova: List<Item>, salvar: Boolean = true) {
        itens.value = nova
        if (!salvar) return
        val a = JSONArray()
        nova.take(100).forEach {
            a.put(
                JSONObject().put("id", it.id).put("url", it.url).put("musica", it.musica).put("formato", it.formato)
                    .put("titulo", it.titulo).put("situacao", it.situacao.name).put("erro", it.erro)
                    .put("uri", it.uri).put("mime", it.mime)
            )
        }
        prefs.edit().putString("itens", a.toString()).apply()
    }

    @Synchronized
    fun mudar(id: String, f: (Item) -> Item) {
        val antes = itens.value
        val depois = antes.map { if (it.id == id) f(it) else it }
        // o progresso muda o tempo todo; só grava quando muda a situação
        val salvar = antes.zip(depois).any { (a, b) -> a.situacao != b.situacao }
        trocar(depois, salvar)
    }

    fun adicionar(c: Context, url: String, musica: Boolean, formato: String) {
        synchronized(this) { trocar(listOf(Item(UUID.randomUUID().toString(), url, musica, formato)) + itens.value) }
        iniciar(c)
    }

    fun tentarDeNovo(c: Context, id: String) {
        mudar(id) { it.copy(situacao = Situacao.FILA, progresso = 0f, etapa = "", erro = "") }
        iniciar(c)
    }

    fun cancelar(id: String) {
        mudar(id) { it.copy(situacao = Situacao.CANCELADO, etapa = "") }
        Motor.cancelar(id)
    }

    /** Tira da lista; o arquivo salvo continua no celular. */
    @Synchronized
    fun remover(id: String) = trocar(itens.value.filter { it.id != id })

    fun cancelado(id: String) = itens.value.none { it.id == id && it.situacao != Situacao.CANCELADO }

    /** O mais antigo primeiro. */
    fun proximo(): Item? = itens.value.lastOrNull { it.situacao == Situacao.FILA }

    private fun iniciar(c: Context) = c.startForegroundService(Intent(c, ServicoDownload::class.java))
}
