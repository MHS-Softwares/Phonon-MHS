package com.mhs.phononmhs

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VozesTest {
    @After
    fun limpar() {
        Vozes.definirImportadas(emptyList())
    }

    @Test
    fun soAVozMichelVemNoApp() {
        assertEquals(listOf("Michel"), Vozes.EMBUTIDAS)
        assertEquals("Michel", Vozes.PADRAO)
        assertEquals(listOf("Michel"), Vozes.LISTA)
    }

    @Test
    fun validaAchaAVozSemDiferencaDeMaiusculasEVoltaParaAPadrao() {
        assertEquals("Michel", Vozes.valida("michel"))
        assertEquals("Michel", Vozes.valida("  MICHEL "))
        assertEquals("Michel", Vozes.valida("Outra"))
        assertEquals("Michel", Vozes.valida(null))
        assertEquals("Michel", Vozes.valida(""))
    }

    @Test
    fun asVozesImportadasEntramNaListaDepoisDaDoApp() {
        Vozes.definirImportadas(listOf("Zeca", "ana maria"))
        assertEquals(listOf("Michel", "ana maria", "Zeca"), Vozes.LISTA)
        assertEquals("ana maria", Vozes.valida("ANA MARIA"))
        assertEquals("Zeca", Vozes.dePedido(" zeca "))
        assertEquals("Michel", Vozes.valida("Maria"))   // nao importada
    }

    @Test
    fun umaVozImportadaNaoPodeTerONomeDeUmaDoAppNemDefault() {
        Vozes.definirImportadas(listOf("Michel", "michel", "default", "Default", "Ana", "ana"))
        assertEquals(listOf("Michel", "Ana"), Vozes.LISTA)
        assertFalse(Vozes.ehNomeLivre("Michel", emptyList()))
        assertFalse(Vozes.ehNomeLivre("MICHEL", emptyList()))
        assertFalse(Vozes.ehNomeLivre("default", emptyList()))
        assertFalse(Vozes.ehNomeLivre("  ", emptyList()))
        assertFalse(Vozes.ehNomeLivre("Ana", listOf("ana")))
        assertTrue(Vozes.ehNomeLivre("Ana", emptyList()))
    }

    @Test
    fun recarregarLeAPastaDasVozesImportadas() {
        val base = java.nio.file.Files.createTempDirectory("vozes-pasta").toFile()
        try {
            val pasta = Vozes.pastaImportadas(base)
            pasta.mkdirs()
            File(pasta, "Maria Silva.safetensors").writeBytes(byteArrayOf(1))
            File(pasta, "Joao.SAFETENSORS").writeBytes(byteArrayOf(1))
            File(pasta, "texto.txt").writeBytes(byteArrayOf(1))
            File(pasta, ".novo.tmp").writeBytes(byteArrayOf(1))
            Vozes.recarregar(base)
            assertEquals(listOf("Joao", "Maria Silva"), Vozes.IMPORTADAS)
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun limpaSoOsCachesQueNaoSaoDeNenhumaVozAtual() {
        val base = java.nio.file.Files.createTempDirectory("vozes-limpeza").toFile()
        try {
            Vozes.definirImportadas(listOf("Ana"))
            for (nome in listOf("fala-michel", "fala-ana", "fala-removida", "fala-meriellen", "outra-coisa")) File(base, nome).mkdirs()
            Vozes.limparCachesAntigos(base)
            assertEquals(listOf("fala-ana", "fala-michel", "outra-coisa"), base.list()!!.sorted())
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun aVozDoAppTemUmArquivoDeVozNoPacote() {
        // o motor acha a voz pelo NOME DO ARQUIVO em voices/: sem o arquivo a troca de voz falha
        val pasta = File("src/main/assets/model/voices")
        for (nome in Vozes.EMBUTIDAS) assertTrue("falta voices/$nome.safetensors", File(pasta, "$nome.safetensors").isFile)
        assertTrue(File(pasta, "default.safetensors").isFile)
        // as vozes de outras pessoas nao vem no APK
        assertEquals(setOf("Michel.safetensors", "default.safetensors"), pasta.list()!!.toSet())
    }

    @Test
    fun aListaDoAndroidTemAsVozesPrimeiroEDepoisOsIdiomasSemRepetirNome() {
        Vozes.definirImportadas(listOf("Ana"))
        val idiomas = listOf("phonon-mhs-pt-BR", "phonon-mhs-pt-PT", "phonon-mhs-en-US")
        val nomes = Vozes.nomesNoAndroid(idiomas)
        assertEquals(Vozes.LISTA + idiomas, nomes)
        assertEquals(nomes.size, nomes.toSet().size)
        assertEquals(Vozes.LISTA, nomes.take(Vozes.LISTA.size))
        assertEquals(Vozes.LISTA + idiomas, Vozes.nomesNoAndroid(idiomas + Vozes.LISTA))   // um nome repetido entra uma vez so
    }

    @Test
    fun osNomesDeVozDoAndroidQueNaoSaoDePessoaSaoDeIdioma() {
        assertNull(Vozes.dePedido("phonon-mhs-pt-BR"))          // as vozes de idioma seguem a voz da tela
        assertNull(Vozes.dePedido("phonon-mhs-en-US"))
        assertNull(Vozes.dePedido(null))
        assertEquals("Michel", Vozes.dePedido("Michel"))
    }

    @Test
    fun cadaVozTemASuaPastaDeCache() {
        Vozes.definirImportadas(listOf("Ana"))
        val base = File("cache")
        val a = Vozes.pastaDoCache(base, "Michel")
        val b = Vozes.pastaDoCache(base, "Ana")
        assertNotEquals(a, b)
        assertEquals(a, Vozes.pastaDoCache(base, "michel"))
        assertEquals(File(base, "fala-ana"), b)
        // uma voz que ja foi removida tem a pasta dela pelo nome (nao cai na voz padrao, para nao apagar o cache da Michel)
        assertEquals(File(base, "fala-removida"), Vozes.pastaDoCachePeloNome(base, "Removida"))
    }

    @Test
    fun cachesDeVozesDiferentesNaoSeMisturam() {
        Vozes.definirImportadas(listOf("Ana"))
        val base = java.nio.file.Files.createTempDirectory("vozes-cache").toFile()
        try {
            val michel = CacheFala(Vozes.pastaDoCache(base, "Michel"), "v1")
            val ana = CacheFala(Vozes.pastaDoCache(base, "Ana"), "v1")
            val chave = Dicionario.chave("pt", "Botão")
            michel.put(chave, shortArrayOf(1, 2, 3))
            michel.esperarDisco()
            assertTrue(michel.contem(chave))
            assertFalse(ana.contem(chave))
            assertNull(ana.get(chave))
            // um cache novo da mesma voz (depois de reiniciar o servico) ainda acha o audio no disco
            val michelDeNovo = CacheFala(Vozes.pastaDoCache(base, "Michel"), "v1")
            assertEquals(listOf<Short>(1, 2, 3), michelDeNovo.get(chave)?.toList())
            assertTrue(michelDeNovo.contem(chave))
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun apresentacaoDizOnomeCertoEDeUmaVozImportadaSemGenero() {
        Vozes.definirImportadas(listOf("Ana"))
        assertEquals("Olá! Eu sou o Michel. Esta é a minha voz no seu celular.", Vozes.apresentacao("por", "Michel"))
        assertTrue(Vozes.apresentacao("eng", "Michel").contains("Michel"))
        assertEquals("Olá! Esta é a voz Ana no seu celular.", Vozes.apresentacao("por", "Ana"))
        assertTrue(Vozes.apresentacao("eng", "Ana").contains("Ana"))
        assertTrue(Vozes.apresentacao("xyz", "Michel").startsWith("Olá!"))
    }

    // ---- troca de voz em tempo real: so manda trocar quando a voz pedida e outra ----

    @Test
    fun naoTrocaSeJaEstaNaVozPedida() {
        val v = VozAtiva()
        v.definir("Michel")
        var chamadas = 0
        assertTrue(v.trocarSePreciso("Michel") { chamadas++; true })
        assertEquals(0, chamadas)
    }

    @Test
    fun trocaUmaVezEDepoisReconheceAVozNova() {
        val v = VozAtiva()
        v.definir("Michel")
        val aplicadas = mutableListOf<String>()
        assertTrue(v.trocarSePreciso("Ana") { aplicadas += it; true })
        assertTrue(v.trocarSePreciso("Ana") { aplicadas += it; true })
        assertEquals(listOf("Ana"), aplicadas)
        assertEquals("Ana", v.atual)
        assertTrue(v.trocarSePreciso("Michel") { aplicadas += it; true })
        assertEquals(listOf("Ana", "Michel"), aplicadas)
    }

    @Test
    fun seATrocaFalharContinuaNaVozDeAntesETentaDeNovoNaProxima() {
        val v = VozAtiva()
        v.definir("Michel")
        var tentativas = 0
        assertFalse(v.trocarSePreciso("Ana") { tentativas++; false })
        assertEquals("Michel", v.atual)
        assertTrue(v.trocarSePreciso("Ana") { tentativas++; true })
        assertEquals(2, tentativas)
        assertEquals("Ana", v.atual)
    }

    @Test
    fun depoisDeLiberarOMotorAVozPrecisaSerAplicadaDeNovo() {
        val v = VozAtiva()
        v.definir("Ana")
        v.definirDesconhecida()
        var chamadas = 0
        assertTrue(v.trocarSePreciso("Ana") { chamadas++; true })
        assertEquals(1, chamadas)
    }
}
