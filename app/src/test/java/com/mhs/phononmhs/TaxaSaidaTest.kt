package com.mhs.phononmhs

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaxaSaidaTest {
    private fun seno(hz: Double, taxa: Int, segundos: Double, amp: Double = 0.5): FloatArray =
        FloatArray((taxa * segundos).toInt()) { (amp * sin(2.0 * PI * hz * it / taxa)).toFloat() }

    private fun converter(x: FloatArray, de: Int, para: Int, bloco: Int = 1000): FloatArray {
        val r = ReamostradorSinc(de, para)
        val saida = ArrayList<Float>()
        val sink: FloatSink = { a, n -> for (i in 0 until n) saida.add(a[i]) }
        var i = 0
        while (i < x.size) {
            val n = minOf(bloco, x.size - i)
            r.push(x.copyOfRange(i, i + n), n, sink)
            i += n
        }
        r.finish(sink)
        return saida.toFloatArray()
    }

    private fun rms(x: FloatArray, de: Int = 0, ate: Int = x.size): Double {
        var s = 0.0
        for (i in de until ate) s += x[i] * x[i].toDouble()
        return sqrt(s / (ate - de))
    }

    @Test
    fun asOpcoesTemANativaEValidaVoltaParaElaSeForOutra() {
        assertTrue(TaxaSaida.NATIVA in TaxaSaida.OPCOES)
        assertTrue(48000 in TaxaSaida.OPCOES && 44100 in TaxaSaida.OPCOES && 16000 in TaxaSaida.OPCOES)
        assertEquals(48000, TaxaSaida.valida(48000))
        assertEquals(TaxaSaida.NATIVA, TaxaSaida.valida(12345))
        assertEquals(TaxaSaida.NATIVA, TaxaSaida.valida(0))
        assertTrue(TaxaSaida.rotulo(24000).contains("padrão"))
        assertEquals("48000 Hz", TaxaSaida.rotulo(48000))
    }

    @Test
    fun subirParaOTriploDeAmostrasMantemOTomOVolumeEADuracao() {
        for (destino in intArrayOf(32000, 44100, 48000)) {
            val x = seno(1000.0, 24000, 1.0)
            val y = converter(x, 24000, destino)
            // mesma duracao (+- 2 ms)
            assertEquals(destino.toDouble(), y.size.toDouble(), destino * 0.002)
            // mesma altura: o seno de 1 kHz continua com 1000 passagens por zero (subindo) por segundo
            var cruzes = 0
            for (i in 1 until y.size) if (y[i - 1] < 0 && y[i] >= 0) cruzes++
            assertEquals("destino $destino", 1000.0, cruzes.toDouble(), 3.0)
            // mesmo volume no miolo (amplitude 0,5 => rms 0,3536)
            assertEquals(0.3536, rms(y, destino / 10, destino * 9 / 10), 0.01)
        }
    }

    @Test
    fun descerMantemOTomEFiltraOQuePassariaDaNovaMetade() {
        val x = seno(1000.0, 24000, 1.0)
        val y = converter(x, 24000, 16000)
        assertEquals(16000.0, y.size.toDouble(), 32.0)
        assertEquals(0.3536, rms(y, 1600, 14400), 0.01)
        // 10 kHz esta acima de metade de 16 kHz (8 kHz): tem de ser bem atenuado em vez de virar um apito falso
        val alto = converter(seno(10000.0, 24000, 1.0), 24000, 16000)
        assertTrue("rms do tom filtrado = ${rms(alto, 1600, 14400)}", rms(alto, 1600, 14400) < 0.005)
    }

    @Test
    fun oResultadoNaoDependeDoTamanhoDosBlocosQueChegam() {
        val x = seno(440.0, 24000, 0.5) + seno(3000.0, 24000, 0.5, 0.2)
        val a = converter(x, 24000, 48000, bloco = 4096)
        val b = converter(x, 24000, 48000, bloco = 37)
        assertEquals(a.size, b.size)
        var maior = 0f
        for (i in a.indices) maior = maxOf(maior, abs(a[i] - b[i]))
        assertTrue("diferenca maxima $maior", maior < 1e-4f)
    }

    @Test
    fun silencioContinuaSilencioENaoSobraRuido() {
        val y = converter(FloatArray(24000), 24000, 44100)
        assertEquals(0.0, rms(y), 1e-9)
    }

    @Test
    fun umTrechoCurtoSoltaTodasAsAmostrasNoFim() {
        // uma frase de 0,25 s tem de sair inteira (a cauda nao pode ficar presa no filtro)
        val x = seno(500.0, 24000, 0.25)
        val y = converter(x, 24000, 48000)
        assertEquals(12000.0, y.size.toDouble(), 5.0)
        assertTrue(rms(y, y.size - 600, y.size - 200) > 0.2)   // o fim do tom chegou
    }

    @Test
    fun oProcessadorComTaxaDeSaidaMaiorEntregaProporcionalmenteMaisAmostras() {
        val x = seno(300.0, 24000, 1.0)
        fun gera(taxa: Int): Pair<Int, Double> {
            var n = 0
            var pico = 0
            val p = AudioProcessor(1f, 1f, 1f, taxa) { s, k ->
                n += k
                for (i in 0 until k) pico = maxOf(pico, abs(s[i].toInt()))
            }
            var i = 0
            while (i < x.size) {
                val k = minOf(960, x.size - i)
                p.push(x.copyOfRange(i, i + k), k)
                i += k
            }
            p.finish()
            return n to pico / 32767.0
        }
        val (n24, p24) = gera(24000)
        val (n48, p48) = gera(48000)
        val (n16, _) = gera(16000)
        assertEquals(24000.0, n24.toDouble(), 5.0)
        assertEquals(48000.0, n48.toDouble(), 10.0)
        assertEquals(16000.0, n16.toDouble(), 10.0)
        assertEquals(p24, p48, 0.02)   // o pico (volume) nao muda com a taxa
    }

    @Test
    fun velocidadeETomContinuamValendoComOutraTaxaDeSaida() {
        val x = seno(300.0, 24000, 1.0)
        var n = 0
        val p = AudioProcessor(2f, 1f, 1f, 48000) { _, k -> n += k }
        var i = 0
        while (i < x.size) {
            val k = minOf(960, x.size - i)
            p.push(x.copyOfRange(i, i + k), k)
            i += k
        }
        p.finish()
        // 1 s de fala a 2x dura ~0,5 s; a 48 kHz sao ~24000 amostras
        assertEquals(24000.0, n.toDouble(), 2500.0)
    }
}
