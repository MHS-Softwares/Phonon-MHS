package com.mhs.phononmhs

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportacaoTest {
    /** A voz Michel de verdade, a mesma que vai no APK: o que o validador aceita tem de ser igual a ela. */
    private val michel: ByteArray = File("src/main/assets/model/voices/Michel.safetensors").readBytes()

    @After
    fun limpar() {
        Vozes.definirImportadas(emptyList())
    }

    private fun cabecalhoDe(b: ByteArray): String {
        val n = ByteBuffer.wrap(b, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long.toInt()
        return String(b, 8, n, Charsets.UTF_8)
    }

    /** Troca um trecho do cabecalho mantendo o tamanho dele (o arquivo continua com o mesmo tamanho). */
    private fun comCabecalho(de: String, para: String): ByteArray {
        require(de.length == para.length)
        val b = michel.copyOf()
        val novo = cabecalhoDe(b).replace(de, para)
        novo.toByteArray(Charsets.UTF_8).copyInto(b, 8)
        return b
    }

    // ---- validador de voz ----

    @Test
    fun aVozMichelDeVerdadePassaNoValidador() {
        assertNull(ValidadorVoz.validar(michel))
    }

    @Test
    fun umaVozDeOutraVersaoDoModeloEhAceitaPorqueFalaCerto() {
        // Emiliana TTS 2 (AccessGPVoice): sig 70d2e649, epoch 200. No motor do PC com este mesmo modelo ela fala
        // inteligivel (o Whisper transcreveu igual a Michel) e com a altura de uma voz feminina.
        assertNull(ValidadorVoz.validar(comCabecalho("ba7a5a45", "70d2e649")))
        assertNull(ValidadorVoz.validar(comCabecalho("\"epoch\":\"300\"", "\"epoch\":\"200\"")))
        assertNull(ValidadorVoz.validar(comCabecalho("ba7a5a45", "00000000")))
    }

    @Test
    fun aVozEmilianaDeVerdadePassaSeEstiverNoPc() {
        val f = File("E:/Documentos/AccessGPVoice/voices/Emiliana TTS 2.safetensors")
        if (!f.isFile) return   // so existe no PC do Michel
        assertNull(ValidadorVoz.validar(f.readBytes()))
    }

    @Test
    fun umaVozComFormaDiferenteEhRecusada() {
        assertNotNull(ValidadorVoz.validar(comCabecalho("[1,512,125]", "[1,512,124]")))
        assertNotNull(ValidadorVoz.validar(comCabecalho("\"F32\"", "\"F16\"")))
        assertNotNull(ValidadorVoz.validar(comCabecalho("speaker_wavs", "speaker_wavz")))
    }

    @Test
    fun arquivoCortadoOuComSobraEhRecusado() {
        assertNotNull(ValidadorVoz.validar(michel.copyOf(michel.size - 1)))
        assertNotNull(ValidadorVoz.validar(michel + byteArrayOf(0)))
        assertNotNull(ValidadorVoz.validar(ByteArray(0)))
        assertNotNull(ValidadorVoz.validar(ByteArray(10)))
    }

    @Test
    fun numerosInvalidosNaVozSaoRecusados() {
        val n = ByteBuffer.wrap(michel, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long.toInt()
        val comNaN = michel.copyOf()
        ByteBuffer.wrap(comNaN, 8 + n, 4).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.NaN)
        assertNotNull(ValidadorVoz.validar(comNaN))
        val comInfinito = michel.copyOf()
        ByteBuffer.wrap(comInfinito, 8 + n + 400, 4).order(ByteOrder.LITTLE_ENDIAN).putFloat(Float.POSITIVE_INFINITY)
        assertNotNull(ValidadorVoz.validar(comInfinito))
    }

    @Test
    fun cabecalhoQueNaoEJsonEhRecusado() {
        val b = michel.copyOf()
        b[8] = 'x'.code.toByte()
        assertNotNull(ValidadorVoz.validar(b))
    }

    @Test
    fun omesmoCabecalhoComUmTamanhoAbsurdoEhRecusadoSemLerMuito() {
        val b = michel.copyOf()
        ByteBuffer.wrap(b, 0, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(Long.MAX_VALUE)
        assertNotNull(ValidadorVoz.validar(b))
        ByteBuffer.wrap(b, 0, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(-5)
        assertNotNull(ValidadorVoz.validar(b))
    }

    // ---- nomes ----

    @Test
    fun onomeDaVozVemDoNomeDoArquivo() {
        assertEquals("Maria Silva", ValidadorVoz.nomeDoArquivo("Maria Silva.safetensors"))
        assertEquals("Maria", ValidadorVoz.nomeDoArquivo("Maria.SafeTensors"))
        assertEquals("Joao", ValidadorVoz.nomeDoArquivo("/storage/emulated/0/Download/Joao.safetensors"))
        assertEquals("voz 1", ValidadorVoz.nomeDoArquivo("voz (1).safetensors"))
        assertEquals("Josué-2_b", ValidadorVoz.nomeDoArquivo("Josué-2_b.safetensors"))
        // "Vitória" escrito com o acento separado da letra (NFD) tem de dar o mesmo nome que o escrito inteiro (NFC)
        assertEquals("Rafaela Vitória", ValidadorVoz.nomeDoArquivo("Rafaela Vitória.safetensors"))
        assertEquals("Voz importada", ValidadorVoz.nomeDoArquivo(null))
        assertEquals("Voz importada", ValidadorVoz.nomeDoArquivo("...safetensors"))
        assertEquals(30, ValidadorVoz.nomeDoArquivo("a".repeat(80) + ".safetensors").length)
    }

    @Test
    fun onomeNuncaTemBarraNemPontoQuePossaSairDaPasta() {
        val n = ValidadorVoz.nomeDoArquivo("..\\..\\etc\\passwd.safetensors")
        assertEquals("passwd", n)
        assertEquals("a b", ValidadorVoz.limparNome("a/../b"))
    }

    // ---- classificar ----

    @Test
    fun umaVozValidaViraVozComONomeDoArquivo() {
        val a = Importacao.classificar("Ana Paula.safetensors", michel)
        assertTrue(a is Arquivo.Voz)
        assertEquals("Ana Paula", (a as Arquivo.Voz).nome)
    }

    @Test
    fun umaVozComFormaDiferenteDizPorqueNaoServe() {
        val a = Importacao.classificar("x.safetensors", comCabecalho("[1,512,125]", "[1,512,126]"))
        assertTrue(a is Arquivo.Invalido)
        assertTrue((a as Arquivo.Invalido).motivo.contains("tamanho"))
    }

    private val dicionario = "#phonondic 1\n# comentario\nRHVoice=erre agá voice\nImagens=imájens\n"

    @Test
    fun umDicionarioExportadoEReconhecidoPeloCabecalhoMesmoComOutroNome() {
        val a = Importacao.classificar("documento.bin", dicionario.toByteArray())
        assertTrue(a is Arquivo.Dicionario)
        assertEquals(listOf("RHVoice" to "erre agá voice", "Imagens" to "imájens"), (a as Arquivo.Dicionario).entradas)
    }

    @Test
    fun umDicionarioComBomEFimDeLinhaDoWindowsFunciona() {
        val texto = "﻿#phonondic 1\r\nRHVoice=erre agá voice\r\n"
        val a = Importacao.classificar("x", texto.toByteArray())
        assertTrue(a is Arquivo.Dicionario)
        assertEquals(1, (a as Arquivo.Dicionario).entradas.size)
    }

    @Test
    fun textoQualquerSemCabecalhoNaoEImportadoPeloCompartilhar() {
        val a = Importacao.classificar("notas.txt", "oi=tchau\nbom=dia\n".toByteArray())
        assertTrue(a is Arquivo.Invalido)
        val b = Importacao.classificar("notas.txt", "oi=tchau\nbom=dia\n".toByteArray(), aceitarTextoSemCabecalho = true)
        assertTrue(b is Arquivo.Dicionario)
        assertEquals(2, (b as Arquivo.Dicionario).entradas.size)
    }

    @Test
    fun aExtensaoPhonondicBastaMesmoSemCabecalho() {
        val a = Importacao.classificar("meu.phonondic", "oi=tchau\n".toByteArray())
        assertTrue(a is Arquivo.Dicionario)
    }

    @Test
    fun dicionarioSemNenhumaPalavraEhRecusado() {
        val a = Importacao.classificar("x.phonondic", "#phonondic 1\n# nada\n".toByteArray())
        assertTrue(a is Arquivo.Invalido)
    }

    @Test
    fun arquivosQueNaoSaoVozNemDicionarioSaoRecusados() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0x10, 'J'.code.toByte(), 'F'.code.toByte())
        assertTrue(Importacao.classificar("foto.jpg", jpeg) is Arquivo.Invalido)
        assertTrue(Importacao.classificar("x", ByteArray(0)) is Arquivo.Invalido)
        assertTrue(Importacao.classificar("x", ByteArray(Importacao.MAX_BYTES + 1)) is Arquivo.Invalido)
        assertTrue(Importacao.classificar("x.apk", byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 0xFF.toByte())) is Arquivo.Invalido)
    }

    // ---- formato do dicionario ----

    @Test
    fun exportarEImportarDevolveAsMesmasPalavras() {
        val meu = "# minhas\nRHVoice=erre agá voice\n\nImagens=imájens\nsolta sem igual\n"
        val arquivo = FormatoDicionario.exportar(meu)
        assertTrue(arquivo.startsWith(FormatoDicionario.CABECALHO))
        val l = FormatoDicionario.ler(arquivo)
        assertTrue(l.temCabecalho)
        assertEquals(listOf("RHVoice" to "erre agá voice", "Imagens" to "imájens"), l.entradas)
    }

    @Test
    fun palavrasComAcentoEEmojiSobrevivemAoVaiEVem() {
        val meu = "Pão de queijo=pãozinho\nCafé=cafézinho"
        val bytes = FormatoDicionario.exportar(meu).toByteArray(Charsets.UTF_8)
        val a = Importacao.classificar("x.phonondic", bytes) as Arquivo.Dicionario
        assertEquals(listOf("Pão de queijo" to "pãozinho", "Café" to "cafézinho"), a.entradas)
    }

    @Test
    fun juntarAcrescentaTrocaEContaCadaCoisa() {
        val meu = "Mega=méga\nImagens=imaguens"
        val r = DicionarioUsuario.juntar(meu, listOf("imagens" to "imájens", "Mega" to "méga", "RHVoice" to "erre agá voice"))
        assertEquals(1, r.novas)
        assertEquals(1, r.alteradas)
        assertEquals(1, r.iguais)
        val palavras = DicionarioUsuario.listar(r.texto).associate { it.palavra.lowercase() to it.pronuncia }
        assertEquals(mapOf("mega" to "méga", "imagens" to "imájens", "rhvoice" to "erre agá voice"), palavras)
    }

    @Test
    fun substituirDeixaSoAsPalavrasDoArquivo() {
        val r = DicionarioUsuario.substituir(listOf("a" to "b", "c" to "d", "A" to "e"))
        val palavras = DicionarioUsuario.listar(r.texto).map { it.palavra to it.pronuncia }
        assertEquals(listOf("A" to "e", "c" to "d"), palavras.sortedBy { it.first })
        assertEquals(2, r.novas)
        assertEquals(1, r.alteradas)
    }

    // ---- guardar as vozes importadas ----

    private fun modeloFalso(): File {
        val base = java.nio.file.Files.createTempDirectory("phonon-voz").toFile()
        File(base, "model/voices").mkdirs()
        File(base, "model/voices/Michel.safetensors").writeBytes(michel)
        File(base, "model/.pronto").writeText("x")
        return base
    }

    @Test
    fun importarGuardaNasDuasPastasEAparecenaLista() {
        val base = modeloFalso()
        try {
            assertNull(GerenciadorVozes.importar(base, "Ana Paula", michel))
            assertTrue(File(base, "vozes_importadas/Ana Paula.safetensors").isFile)
            assertTrue(File(base, "model/voices/Ana Paula.safetensors").isFile)
            assertEquals(listOf("Michel", "Ana Paula"), Vozes.LISTA)
            assertEquals(michel.size.toLong(), File(base, "model/voices/Ana Paula.safetensors").length())
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun importarDeNovoComOMesmoNomeSubstitui() {
        val base = modeloFalso()
        try {
            assertNull(GerenciadorVozes.importar(base, "Ana", michel))
            assertNull(GerenciadorVozes.importar(base, "ANA", michel))
            assertEquals(listOf("Michel", "ANA"), Vozes.LISTA)
            val nomes = File(base, "vozes_importadas").list()!!.toList()
            assertEquals(listOf("ANA.safetensors"), nomes)
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun naoImportaNomeReservadoNemArquivoQueNaoEVoz() {
        val base = modeloFalso()
        try {
            assertNotNull(GerenciadorVozes.importar(base, "Michel", michel))
            assertNotNull(GerenciadorVozes.importar(base, "default", michel))
            assertNotNull(GerenciadorVozes.importar(base, "///", michel))
            assertNotNull(GerenciadorVozes.importar(base, "Ana", ByteArray(100)))
            assertEquals(listOf("Michel"), Vozes.LISTA)
            // a voz Michel do app continua como estava
            assertTrue(File(base, "model/voices/Michel.safetensors").readBytes().contentEquals(michel))
            assertTrue(!File(base, "vozes_importadas").exists() || File(base, "vozes_importadas").list()!!.isEmpty())
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun removerApagaDasDuasPastas() {
        val base = modeloFalso()
        try {
            GerenciadorVozes.importar(base, "Ana", michel)
            assertTrue(GerenciadorVozes.remover(base, "ana"))
            assertEquals(listOf("Michel"), Vozes.LISTA)
            assertTrue(!File(base, "model/voices/Ana.safetensors").exists())
            assertTrue(!File(base, "vozes_importadas/Ana.safetensors").exists())
            assertTrue(!GerenciadorVozes.remover(base, "Michel"))   // a voz do app nao sai
            assertTrue(File(base, "model/voices/Michel.safetensors").exists())
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun seOModeloForCopiadoDeNovoAsVozesImportadasVoltam() {
        val base = modeloFalso()
        try {
            GerenciadorVozes.importar(base, "Ana", michel)
            File(base, "model").deleteRecursively()          // atualizacao do app: o modelo e copiado de novo do APK
            File(base, "model/voices").mkdirs()
            GerenciadorVozes.sincronizar(base)
            assertTrue(File(base, "model/voices/Ana.safetensors").isFile)
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun importarAntesDoModeloEstarProntoSoGuardaEDepoisSincroniza() {
        val base = java.nio.file.Files.createTempDirectory("phonon-voz2").toFile()
        try {
            assertNull(GerenciadorVozes.importar(base, "Ana", michel))
            assertTrue(!File(base, "model").exists())
            File(base, "model/voices").mkdirs()
            GerenciadorVozes.sincronizar(base)
            assertTrue(File(base, "model/voices/Ana.safetensors").isFile)
        } finally {
            base.deleteRecursively()
        }
    }
}
