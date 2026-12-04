package com.mhs.phononmhs

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Confere se um arquivo e mesmo uma voz que este motor aceita. Um .safetensors e so dados (nunca codigo), mas o motor
 * e nativo: uma voz com forma errada poderia derrubar o app. Por isso a conferencia e rigida na FORMA: tem de ter a
 * estrutura das vozes do Gradium (um unico bloco speaker_wavs, F32, 1 x 512 x 125) e so numeros normais. A assinatura
 * do modelo que gravou a voz nao e exigida (veja o comentario mais abaixo).
 */
object ValidadorVoz {
    /** A assinatura das vozes que vem no app (so informativa: vozes de outras versoes do modelo tambem funcionam). */
    const val ASSINATURA = "ba7a5a45"
    const val BYTES_DADOS = 1 * 512 * 125 * 4
    const val MAX_ARQUIVO = 1 shl 20

    /** Mensagem para o usuario se [b] nao serve como voz, ou null se serve. */
    fun validar(b: ByteArray): String? {
        if (b.size < 16) return "O arquivo é pequeno demais para ser uma voz."
        if (b.size > MAX_ARQUIVO) return "O arquivo é grande demais para ser uma voz."
        val n = ByteBuffer.wrap(b, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
        if (n < 2 || n > 65536 || 8 + n + BYTES_DADOS != b.size.toLong()) return "O arquivo não tem o formato de uma voz deste motor."
        val cabecalho = try {
            JSONObject(String(b, 8, n.toInt(), Charsets.UTF_8))
        } catch (_: Exception) {
            return "O arquivo não tem o formato de uma voz deste motor."
        }
        val nomes = cabecalho.keys().asSequence().filter { it != "__metadata__" }.toList()
        if (nomes != listOf("speaker_wavs")) return "O arquivo não tem o formato de uma voz deste motor."
        val t = cabecalho.optJSONObject("speaker_wavs") ?: return "O arquivo não tem o formato de uma voz deste motor."
        if (t.optString("dtype") != "F32" || !igual(t.optJSONArray("shape"), 1, 512, 125) ||
            !igual(t.optJSONArray("data_offsets"), 0, BYTES_DADOS)
        ) return "A voz tem um tamanho que este motor não aceita."
        // A assinatura (sig) e a epoca (epoch) em __metadata__ dizem de qual versao do modelo a voz saiu; elas NAO
        // impedem o motor de falar: uma voz do AccessGPVoice (sig 70d2e649, epoch 200) fala certo neste modelo (sig ba7a5a45,
        // epoch 300). O que protege o motor nativo e a forma do bloco, conferida acima.
        val dados = ByteBuffer.wrap(b, 8 + n.toInt(), BYTES_DADOS).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        for (i in 0 until dados.limit()) {
            val v = dados.get(i)
            if (v.isNaN() || v.isInfinite() || Math.abs(v) > 1.0e4f) return "A voz tem números inválidos e não pode ser usada."
        }
        return null
    }

    private fun igual(a: JSONArray?, vararg v: Int): Boolean {
        if (a == null || a.length() != v.size) return false
        return v.indices.all { a.optLong(it, -1) == v[it].toLong() }
    }

    /**
     * O nome da voz a partir do nome do arquivo ("Maria Silva.safetensors" vira "Maria Silva"): so letras, numeros,
     * espaco, hifen e sublinhado (o nome vira nome de arquivo e aparece na lista de vozes), no maximo 30 caracteres.
     */
    fun nomeDoArquivo(arquivo: String?): String {
        var n = (arquivo ?: "").substringAfterLast('/').substringAfterLast('\\').trim()
        if (n.endsWith(Vozes.EXTENSAO, ignoreCase = true)) n = n.dropLast(Vozes.EXTENSAO.length)
        return limparNome(n).ifEmpty { "Voz importada" }
    }

    fun limparNome(n: String): String {
        val sb = StringBuilder()
        // acentos como letra + sinal (o WhatsApp e alguns gerenciadores mandam assim) viram a letra acentuada de uma vez
        for (c in java.text.Normalizer.normalize(n, java.text.Normalizer.Form.NFC)) sb.append(if (c.isLetterOrDigit() || c == '-' || c == '_') c else ' ')
        return sb.toString().replace(Regex(" +"), " ").trim().take(30).trim()
    }
}

/** Lista de pronuncias para levar de um celular a outro: texto simples, uma palavra por linha, palavra=como falar. */
object FormatoDicionario {
    const val CABECALHO = "#phonondic 1"
    const val EXTENSAO = ".phonondic"
    const val NOME_ARQUIVO = "Dicionario Phonon MHS" + EXTENSAO
    const val MAX_PALAVRAS = 3000

    /** O texto do arquivo exportado: so as palavras (comentarios e linhas soltas do dicionario ficam de fora). */
    fun exportar(dicionario: String): String {
        val linhas = mutableListOf(CABECALHO, "# Dicionário de pronúncias do Phonon MHS. Uma palavra por linha: palavra=como falar.")
        for (e in DicionarioUsuario.listar(dicionario)) linhas += e.palavra + "=" + e.pronuncia
        return linhas.joinToString("\n") + "\n"
    }

    class Leitura(val entradas: List<Pair<String, String>>, val ignoradas: Int, val temCabecalho: Boolean)

    fun ler(texto: String): Leitura {
        val limpo = texto.removePrefix("﻿")
        val primeira = limpo.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        val cabecalho = primeira.startsWith("#phonondic")
        val entradas = DicionarioUsuario.listar(limpo).map { it.palavra to it.pronuncia }
        val candidatas = limpo.lines().count { val l = it.trim(); l.isNotEmpty() && !l.startsWith("#") }
        return Leitura(entradas.take(MAX_PALAVRAS), (candidatas - entradas.size).coerceAtLeast(0) + (entradas.size - MAX_PALAVRAS).coerceAtLeast(0), cabecalho)
    }
}

/** O que e um arquivo recebido pelo "Importar para Phonon MHS". */
sealed class Arquivo {
    class Voz(val nome: String, val bytes: ByteArray) : Arquivo()
    class Dicionario(val entradas: List<Pair<String, String>>, val ignoradas: Int) : Arquivo()
    class Invalido(val motivo: String) : Arquivo()
}

object Importacao {
    /** Maior arquivo lido (uma voz tem 250 KB; um dicionario grande, bem menos de 1 MB). */
    const val MAX_BYTES = ValidadorVoz.MAX_ARQUIVO

    /**
     * Descobre o que o arquivo e pelo CONTEUDO (o WhatsApp e outros apps mudam o nome e o tipo). Uma voz e confirmada pela
     * estrutura; um dicionario, pelo cabecalho #phonondic. Se [aceitarTextoSemCabecalho], um texto qualquer com linhas
     * palavra=como falar tambem vale (importar pelo botao do dicionario).
     */
    fun classificar(nomeArquivo: String?, bytes: ByteArray, aceitarTextoSemCabecalho: Boolean = false): Arquivo {
        if (bytes.isEmpty()) return Arquivo.Invalido("O arquivo está vazio.")
        if (bytes.size > MAX_BYTES) return Arquivo.Invalido("O arquivo é grande demais: não é uma voz nem um dicionário.")
        if (pareceSafetensors(bytes)) {
            val erro = ValidadorVoz.validar(bytes)
            return if (erro == null) Arquivo.Voz(ValidadorVoz.nomeDoArquivo(nomeArquivo), bytes) else Arquivo.Invalido(erro)
        }
        val texto = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            return Arquivo.Invalido("Este arquivo não é uma voz nem um dicionário de pronúncias.")
        }
        val leitura = FormatoDicionario.ler(texto)
        val peloNome = nomeArquivo?.endsWith(FormatoDicionario.EXTENSAO, ignoreCase = true) == true
        if (!leitura.temCabecalho && !peloNome && !aceitarTextoSemCabecalho) {
            return Arquivo.Invalido("Este arquivo não é uma voz nem um dicionário de pronúncias.")
        }
        if (leitura.entradas.isEmpty()) return Arquivo.Invalido("Não achei nenhuma palavra neste dicionário.")
        return Arquivo.Dicionario(leitura.entradas, leitura.ignoradas)
    }

    /** Um .safetensors comeca com o tamanho do cabecalho (8 bytes) e o cabecalho e um JSON, que comeca com chave. */
    fun pareceSafetensors(b: ByteArray): Boolean {
        if (b.size < 9) return false
        val n = ByteBuffer.wrap(b, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
        return n in 2..65536 && b[8] == '{'.code.toByte()
    }
}

/** Guarda as vozes importadas e as poe na pasta de vozes do modelo, de onde o motor as le pelo nome. */
object GerenciadorVozes {
    fun pastaDoModelo(filesDir: File) = File(filesDir, "model/voices")

    private fun modeloPronto(filesDir: File) = File(filesDir, "model/.pronto").exists()

    /** Guarda a voz [nome]. Se ja houver uma importada com esse nome (sem diferenca de maiusculas), troca. Devolve o erro ou null. */
    fun importar(filesDir: File, nome: String, bytes: ByteArray): String? {
        val limpo = ValidadorVoz.limparNome(nome)
        if (limpo.isEmpty()) return "Escreva um nome para a voz."
        if (!Vozes.ehNomeLivre(limpo, emptyList())) return "O nome $limpo já é de uma voz do app. Escolha outro nome."
        ValidadorVoz.validar(bytes)?.let { return it }
        val pasta = Vozes.pastaImportadas(filesDir)
        pasta.mkdirs()
        // se ja existe uma voz com o mesmo nome (de outro tamanho de letra), ela sai
        Vozes.IMPORTADAS.firstOrNull { it.equals(limpo, ignoreCase = true) }?.let { apagarArquivos(filesDir, it) }
        val destino = File(pasta, limpo + Vozes.EXTENSAO)
        val tmp = File(pasta, ".novo.tmp")
        tmp.writeBytes(bytes)
        Files.move(tmp.toPath(), destino.toPath(), StandardCopyOption.REPLACE_EXISTING)
        if (modeloPronto(filesDir)) copiarParaModelo(filesDir, destino)
        Vozes.recarregar(filesDir)
        return null
    }

    fun remover(filesDir: File, nome: String): Boolean {
        val existe = Vozes.IMPORTADAS.firstOrNull { it.equals(nome, ignoreCase = true) } ?: return false
        apagarArquivos(filesDir, existe)
        Vozes.recarregar(filesDir)
        return true
    }

    private fun apagarArquivos(filesDir: File, nome: String) {
        File(Vozes.pastaImportadas(filesDir), nome + Vozes.EXTENSAO).delete()
        File(pastaDoModelo(filesDir), nome + Vozes.EXTENSAO).delete()
    }

    private fun copiarParaModelo(filesDir: File, origem: File) {
        val pasta = pastaDoModelo(filesDir)
        pasta.mkdirs()
        val alvo = File(pasta, origem.name)
        val tmp = File(pasta, ".novo.tmp")
        origem.copyTo(tmp, overwrite = true)
        Files.move(tmp.toPath(), alvo.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** Depois de o modelo ser (re)copiado do APK, poe de volta as vozes importadas na pasta de vozes dele. */
    fun sincronizar(filesDir: File) {
        val pasta = Vozes.pastaImportadas(filesDir)
        val arquivos = pasta.listFiles { f -> f.isFile && f.name.endsWith(Vozes.EXTENSAO, ignoreCase = true) } ?: return
        for (a in arquivos) {
            val alvo = File(pastaDoModelo(filesDir), a.name)
            if (!alvo.exists() || alvo.length() != a.length()) copiarParaModelo(filesDir, a)
        }
    }
}
