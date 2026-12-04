package com.mhs.phononmhs

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.DialogInterface
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.ViewCompat
import java.util.Locale

/**
 * Tela "Dicionario de pronuncias": botao para adicionar palavra e a lista de todas as palavras.
 * Tocar numa palavra abre as opcoes Editar e Remover. As mudancas valem na proxima fala.
 */
class DicionarioActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var vazio: TextView
    private lateinit var adaptador: ArrayAdapter<String>
    private var entradas: List<EntradaDicionario> = emptyList()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        title = "Dicionário de pronúncias"

        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(8))
        }
        coluna.addView(TextView(this).apply {
            text = "Dicionário de pronúncias"
            textSize = 24f
            ViewCompat.setAccessibilityHeading(this, true)
        })
        coluna.addView(TextView(this).apply {
            text = "Escreva a palavra do jeito certo e, ao lado, como a voz deve falar. " +
                "Vale para a palavra inteira, sem diferença de maiúsculas, e a mudança vale na próxima fala."
            textSize = 14f
            setPadding(0, dp(6), 0, dp(6))
        })
        coluna.addView(Button(this).apply {
            text = "Adicionar palavra"
            isAllCaps = false
            setOnClickListener { dialogoPalavra(null) }
        })
        coluna.addView(Button(this).apply {
            text = "Exportar dicionário (compartilhar)"
            isAllCaps = false
            setOnClickListener { exportar() }
        })
        coluna.addView(Button(this).apply {
            text = "Salvar dicionário em um arquivo"
            isAllCaps = false
            setOnClickListener { salvarEmArquivo() }
        })
        coluna.addView(Button(this).apply {
            text = "Importar dicionário de um arquivo"
            isAllCaps = false
            setOnClickListener { escolherArquivo() }
        })
        coluna.addView(TextView(this).apply {
            text = "O arquivo do dicionário (.phonondic) também pode ser aberto pelo gerenciador de arquivos, WhatsApp ou " +
                "Telegram, com a opção Importar para Phonon MHS."
            textSize = 13f
            setPadding(0, dp(4), 0, dp(4))
        })
        vazio = TextView(this).apply {
            text = "Nenhuma palavra adicionada ainda."
            textSize = 16f
            setPadding(0, dp(12), 0, dp(12))
        }
        coluna.addView(vazio)
        adaptador = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
        coluna.addView(ListView(this).apply {
            adapter = adaptador
            setOnItemClickListener { _, _, posicao, _ -> opcoes(entradas[posicao]) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(coluna)
    }

    override fun onResume() {
        super.onResume()
        atualizar()
    }

    private companion object {
        const val PEDIDO_IMPORTAR = 51
        const val PEDIDO_SALVAR = 52
    }

    private fun aviso(titulo: String, texto: String) {
        AlertDialog.Builder(this).setTitle(titulo).setMessage(texto).setPositiveButton("OK", null).show()
    }

    /** Escreve o arquivo .phonondic na pasta temporaria do app e abre o menu de compartilhar do Android. */
    private fun exportar() {
        val texto = prefs.dicionario
        if (DicionarioUsuario.listar(texto).isEmpty()) {
            aviso("Dicionário vazio", "Você ainda não adicionou nenhuma palavra. Não há nada para exportar.")
            return
        }
        try {
            val pasta = File(cacheDir, "exportados").apply { mkdirs() }
            val arquivo = File(pasta, FormatoDicionario.NOME_ARQUIVO)
            arquivo.writeText(FormatoDicionario.exportar(texto), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.arquivos", arquivo)
            val envio = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, "Dicionário de pronúncias do Phonon MHS")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            envio.clipData = ClipData.newRawUri("", uri)
            startActivity(Intent.createChooser(envio, "Exportar dicionário"))
        } catch (t: Throwable) {
            aviso("Não deu para exportar", "Não consegui preparar o arquivo: ${t.message}")
        }
    }

    /** Pede ao Android onde guardar o arquivo (Downloads, Documentos, nuvem...). */
    private fun salvarEmArquivo() {
        if (DicionarioUsuario.listar(prefs.dicionario).isEmpty()) {
            aviso("Dicionário vazio", "Você ainda não adicionou nenhuma palavra. Não há nada para salvar.")
            return
        }
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, FormatoDicionario.NOME_ARQUIVO)
        try {
            startActivityForResult(i, PEDIDO_SALVAR)
        } catch (_: Exception) {
            aviso("Não deu para salvar", "Não achei um seletor de arquivos neste celular.")
        }
    }

    private fun escolherArquivo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(i, PEDIDO_IMPORTAR)
        } catch (_: Exception) {
            aviso("Não deu para importar", "Não achei um seletor de arquivos neste celular.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            PEDIDO_IMPORTAR -> startActivity(
                Intent(this, ImportarActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri)
                    .putExtra(ImportarActivity.EXTRA_ACEITAR_TEXTO, true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            PEDIDO_SALVAR -> try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(FormatoDicionario.exportar(prefs.dicionario).toByteArray(Charsets.UTF_8)) }
                aviso("Dicionário salvo", "O arquivo ${FormatoDicionario.NOME_ARQUIVO} foi salvo no local que você escolheu.")
            } catch (t: Throwable) {
                aviso("Não deu para salvar", "Não consegui gravar o arquivo: ${t.message}")
            }
        }
    }

    private fun atualizar() {
        entradas = DicionarioUsuario.listar(prefs.dicionario)
            .sortedBy { it.palavra.lowercase(Locale("pt", "BR")) }
        adaptador.clear()
        adaptador.addAll(entradas.map { "${it.palavra}, fala como: ${it.pronuncia}" })
        vazio.visibility = if (entradas.isEmpty()) View.VISIBLE else View.GONE
    }

    /** Ao tocar numa palavra da lista: Editar ou Remover. */
    private fun opcoes(e: EntradaDicionario) {
        AlertDialog.Builder(this)
            .setTitle(e.palavra)
            .setItems(arrayOf("Editar", "Remover")) { _, qual ->
                if (qual == 0) dialogoPalavra(e) else remover(e)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun remover(e: EntradaDicionario) {
        // A lista mostrada pode estar atras do texto salvo; confere que a linha ainda e a mesma palavra.
        val atual = DicionarioUsuario.listar(prefs.dicionario).firstOrNull { it.linha == e.linha && it.palavra == e.palavra }
        if (atual != null) prefs.dicionario = DicionarioUsuario.remover(prefs.dicionario, atual.linha)
        atualizar()
        window.decorView.announceForAccessibility("Palavra ${e.palavra} removida.")
    }

    /** Adicionar (editando == null) ou editar uma palavra: dois campos e os botoes Cancelar e OK. */
    private fun dialogoPalavra(editando: EntradaDicionario?) {
        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }

        fun campo(rotulo: String, valor: String): EditText {
            coluna.addView(TextView(this).apply {
                text = rotulo
                textSize = 14f
                setPadding(0, dp(8), 0, 0)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            val c = EditText(this).apply {
                setText(valor)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setSingleLine()
                contentDescription = rotulo
            }
            coluna.addView(c)
            return c
        }

        val campoPalavra = campo("Palavra correta", editando?.palavra ?: "")
        val campoPronuncia = campo("Como a voz deve falar", editando?.pronuncia ?: "")

        val dialogo = AlertDialog.Builder(this)
            .setTitle(if (editando == null) "Adicionar palavra" else "Editar palavra")
            .setView(coluna)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("OK", null)
            .create()
        dialogo.setOnShowListener {
            // OK so fecha o dialogo se os dois campos estiverem certos (senao mostra o motivo e fica aberto).
            dialogo.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val palavra = campoPalavra.text.toString()
                val pronuncia = campoPronuncia.text.toString()
                val erro = DicionarioUsuario.validar(palavra, pronuncia)
                if (erro != null) {
                    val alvo = if (palavra.isBlank() || palavra.contains('=') || palavra.trim().startsWith("#")) campoPalavra else campoPronuncia
                    alvo.error = erro
                    alvo.requestFocus()
                    alvo.announceForAccessibility(erro)
                    return@setOnClickListener
                }
                val texto = prefs.dicionario
                val salvo = if (editando == null) {
                    DicionarioUsuario.adicionar(texto, palavra, pronuncia)
                } else {
                    // a lista pode ter mudado desde que o dialogo abriu; edita a linha so se ainda e a mesma palavra
                    val atual = DicionarioUsuario.listar(texto).firstOrNull { it.linha == editando.linha && it.palavra == editando.palavra }
                    if (atual != null) DicionarioUsuario.editar(texto, atual.linha, palavra, pronuncia)
                    else DicionarioUsuario.adicionar(texto, palavra, pronuncia)
                }
                prefs.dicionario = salvo
                dialogo.dismiss()
                atualizar()
                window.decorView.announceForAccessibility(
                    if (editando == null) "Palavra ${palavra.trim()} adicionada." else "Palavra ${palavra.trim()} salva.",
                )
            }
            campoPalavra.requestFocus()
        }
        dialogo.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialogo.show()
    }
}
