package com.mhs.phononmhs

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayOutputStream

/**
 * "Importar para Phonon MHS": recebe um arquivo de voz (.safetensors) ou de dicionario (.phonondic) pelo "Abrir com", pelo
 * "Compartilhar" (Arquivos, WhatsApp, Telegram...) ou pelos botoes do proprio app, descobre o que e pelo conteudo e pergunta
 * o que fazer. Nada e importado sem o usuario confirmar, e nada do arquivo e executado: voz e dicionario sao so dados.
 */
class ImportarActivity : Activity() {
    companion object {
        /** Os botoes do app mandam isto: um texto com linhas palavra=como falar tambem vale como dicionario. */
        const val EXTRA_ACEITAR_TEXTO = "aceitar_texto"
        private const val MAX_ARQUIVOS = 20
    }

    private val fila = ArrayDeque<Uri>()
    private var aceitarTexto = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        aceitarTexto = intent?.getBooleanExtra(EXTRA_ACEITAR_TEXTO, false) == true
        fila.addAll(coletarUris(intent).take(MAX_ARQUIVOS))
        if (fila.isEmpty()) {
            aviso("Importar para Phonon MHS", "Não recebi nenhum arquivo para importar.")
            return
        }
        proximo()
    }

    @Suppress("DEPRECATION")
    private fun coletarUris(i: Intent?): List<Uri> {
        if (i == null) return emptyList()
        val lista = mutableListOf<Uri>()
        when (i.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (u != null) lista += u
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val l = if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (l != null) lista += l
            }
            else -> i.data?.let { lista += it }
        }
        if (lista.isEmpty()) {
            val c = i.clipData
            if (c != null) for (k in 0 until c.itemCount) c.getItemAt(k).uri?.let { lista += it }
        }
        return lista
    }

    private fun proximo() {
        val uri = fila.removeFirstOrNull()
        if (uri == null) {
            finish()
            return
        }
        Thread {
            val resultado: Pair<String?, Arquivo> = try {
                val nome = nomeDe(uri)
                val bytes = lerLimitado(uri)
                nome to (if (bytes == null) Arquivo.Invalido("O arquivo é grande demais: não é uma voz nem um dicionário.")
                else Importacao.classificar(nome, bytes, aceitarTexto))
            } catch (t: Throwable) {
                null to Arquivo.Invalido("Não consegui abrir o arquivo.")
            }
            runOnUiThread { if (!isFinishing) mostrar(resultado.first, resultado.second) }
        }.start()
    }

    private fun nomeDe(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment
    } catch (_: Exception) {
        uri.lastPathSegment
    }

    /** Le o arquivo ate [Importacao.MAX_BYTES]; devolve null se for maior (nao le o resto). */
    private fun lerLimitado(uri: Uri): ByteArray? {
        val entrada = contentResolver.openInputStream(uri) ?: throw java.io.IOException("sem fluxo")
        entrada.use { i ->
            val saida = ByteArrayOutputStream()
            val buf = ByteArray(1 shl 14)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                saida.write(buf, 0, n)
                if (saida.size() > Importacao.MAX_BYTES) return null
            }
            return saida.toByteArray()
        }
    }

    private fun mostrar(nomeArquivo: String?, a: Arquivo) {
        when (a) {
            is Arquivo.Invalido -> aviso("Não deu para importar", a.motivo)
            is Arquivo.Voz -> perguntarVoz(a)
            is Arquivo.Dicionario -> perguntarDicionario(a)
        }
    }

    /** Um aviso simples com OK; depois segue para o proximo arquivo. */
    private fun aviso(titulo: String, texto: String, extra: Pair<String, () -> Unit>? = null) {
        val b = AlertDialog.Builder(this)
            .setTitle(titulo)
            .setMessage(texto)
            .setPositiveButton("OK") { _, _ -> proximo() }
            .setOnCancelListener { proximo() }
        if (extra != null) b.setNeutralButton(extra.first) { _, _ -> extra.second(); proximo() }
        b.show()
    }

    // ---- voz ----

    private fun perguntarVoz(v: Arquivo.Voz) {
        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        coluna.addView(TextView(this).apply {
            text = "Este arquivo é uma voz. Use só vozes que você pode usar: a sua ou a de alguém que deixou. " +
                "Ela vai aparecer na lista de vozes do app. Escolha o nome dela:"
            textSize = 14f
        })
        val campo = EditText(this).apply {
            setText(v.nome)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
            contentDescription = "Nome da voz"
        }
        coluna.addView(campo)
        val dialogo = AlertDialog.Builder(this)
            .setTitle("Importar voz")
            .setView(coluna)
            .setNegativeButton("Cancelar") { _, _ -> proximo() }
            .setPositiveButton("Importar", null)
            .setOnCancelListener { proximo() }
            .create()
        dialogo.setOnShowListener {
            dialogo.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val nome = ValidadorVoz.limparNome(campo.text.toString())
                if (nome.isEmpty() || !Vozes.ehNomeLivre(nome, emptyList())) {
                    val erro = if (nome.isEmpty()) "Escreva um nome para a voz."
                    else "O nome $nome já é de uma voz do app. Escolha outro nome."
                    campo.error = erro
                    campo.requestFocus()
                    campo.announceForAccessibility(erro)
                    return@setOnClickListener
                }
                val existente = Vozes.IMPORTADAS.firstOrNull { it.equals(nome, ignoreCase = true) }
                dialogo.setOnCancelListener(null)
                dialogo.dismiss()
                if (existente != null) confirmarSubstituirVoz(v, existente) else gravarVoz(v, nome, false)
            }
            campo.requestFocus()
        }
        dialogo.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialogo.show()
    }

    private fun confirmarSubstituirVoz(v: Arquivo.Voz, existente: String) {
        AlertDialog.Builder(this)
            .setTitle("Substituir a voz $existente?")
            .setMessage("Já existe uma voz importada com este nome. A nova voz toma o lugar dela.")
            .setPositiveButton("Substituir") { _, _ -> gravarVoz(v, existente, true) }
            .setNegativeButton("Cancelar") { _, _ -> proximo() }
            .setOnCancelListener { proximo() }
            .show()
    }

    private fun gravarVoz(v: Arquivo.Voz, nome: String, substituiu: Boolean) {
        val erro = try {
            GerenciadorVozes.importar(filesDir, nome, v.bytes)
        } catch (t: Throwable) {
            "Não consegui guardar a voz: ${t.message}"
        }
        if (erro != null) {
            aviso("Não deu para importar", erro)
            return
        }
        val engine = PhononEngine.get(this)
        engine.vozAlterada(nome)   // o motor so ve a voz nova depois de recarregar
        val usar = {
            val prefs = Prefs(this)
            prefs.voz = nome
            engine.aplicarVozAgora(nome)
        }
        aviso(
            "Voz importada",
            "A voz $nome está na lista de vozes do app.",
            "Usar esta voz agora" to usar,
        )
    }

    // ---- dicionario ----

    private fun perguntarDicionario(d: Arquivo.Dicionario) {
        val prefs = Prefs(this)
        val meu = DicionarioUsuario.listar(prefs.dicionario).size
        val ignoradas = if (d.ignoradas > 0) " ${d.ignoradas} linhas do arquivo não serviam e serão ignoradas." else ""
        AlertDialog.Builder(this)
            .setTitle("Importar dicionário de pronúncias")
            .setMessage(
                "Este arquivo tem ${palavras(d.entradas.size)}. O seu dicionário tem ${palavras(meu)}.$ignoradas\n\n" +
                    "Juntar: as palavras do arquivo entram no seu dicionário; se uma palavra já existe, vale a pronúncia do arquivo.\n" +
                    "Substituir: o seu dicionário passa a ter só as palavras do arquivo.",
            )
            .setPositiveButton("Juntar ao meu") { _, _ -> aplicarDicionario(d, false) }
            .setNeutralButton("Substituir o meu") { _, _ ->
                if (meu == 0) aplicarDicionario(d, true) else confirmarSubstituirDicionario(d, meu)
            }
            .setNegativeButton("Cancelar") { _, _ -> proximo() }
            .setOnCancelListener { proximo() }
            .show()
    }

    private fun confirmarSubstituirDicionario(d: Arquivo.Dicionario, meu: Int) {
        AlertDialog.Builder(this)
            .setTitle("Substituir o seu dicionário?")
            .setMessage("As ${palavras(meu)} do seu dicionário serão apagadas e trocadas pelas do arquivo. Isso não dá para desfazer.")
            .setPositiveButton("Substituir") { _, _ -> aplicarDicionario(d, true) }
            .setNegativeButton("Cancelar") { _, _ -> proximo() }
            .setOnCancelListener { proximo() }
            .show()
    }

    private fun aplicarDicionario(d: Arquivo.Dicionario, substituir: Boolean) {
        val prefs = Prefs(this)
        val r = if (substituir) DicionarioUsuario.substituir(d.entradas) else DicionarioUsuario.juntar(prefs.dicionario, d.entradas)
        prefs.dicionario = r.texto
        val partes = mutableListOf<String>()
        if (r.novas > 0) partes += (if (r.novas == 1) "1 palavra nova" else "${r.novas} palavras novas")
        if (r.alteradas > 0) partes += (if (r.alteradas == 1) "1 mudou de pronúncia" else "${r.alteradas} mudaram de pronúncia")
        if (r.iguais > 0) partes += (if (r.iguais == 1) "1 já era igual" else "${r.iguais} já eram iguais")
        val resumo = if (partes.isEmpty()) "Nada mudou." else partes.joinToString(", ") + "."
        aviso("Dicionário importado", "$resumo O seu dicionário agora tem ${palavras(DicionarioUsuario.listar(r.texto).size)}.")
    }

    private fun palavras(n: Int) = if (n == 1) "1 palavra" else "$n palavras"
}
