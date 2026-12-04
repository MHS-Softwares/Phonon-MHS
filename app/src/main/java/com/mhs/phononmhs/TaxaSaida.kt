package com.mhs.phononmhs

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A taxa de amostragem do audio que o app entrega ao Android. A voz e gerada a 24 kHz (a taxa nativa do modelo); se o
 * usuario escolher outra, o app converte (sem mudar a velocidade nem o tom). Subir a taxa nao melhora a voz, mas alguns
 * celulares tocam melhor, ou com menos atraso, na taxa em que o mixer de audio do Android trabalha (em geral 48000).
 */
object TaxaSaida {
    const val NATIVA = 24000
    val OPCOES = intArrayOf(16000, 22050, 24000, 32000, 44100, 48000)

    /** A taxa pedida se for uma das opcoes; senao, a nativa. */
    fun valida(hz: Int): Int = if (hz in OPCOES) hz else NATIVA

    fun rotulo(hz: Int): String = when (hz) {
        NATIVA -> "$hz Hz (a da voz, padrão)"
        else -> "$hz Hz"
    }
}

/**
 * Converte de [origem] para [destino] Hz, em fluxo, com sinc em janela (Blackman): mantem a voz limpa ao subir a taxa e filtra
 * o que passaria da nova metade da taxa ao descer. Mono, float. O atraso de grupo e zero (o filtro e simetrico).
 */
internal class ReamostradorSinc(private val origem: Int, private val destino: Int) {
    private val passo = origem.toDouble() / destino          // amostras de entrada por amostra de saida
    private val corte = min(1.0, destino.toDouble() / origem) * 0.96
    private val meia = ZEROS / corte                           // meia largura do filtro, em amostras de entrada
    private val tabela = FloatArray((meia * RESOLUCAO).toInt() + 2) { k ->
        val t = k.toDouble() / RESOLUCAO
        val x = t / meia
        if (x >= 1.0) 0f else {
            val sinc = if (t == 0.0) 1.0 else sin(PI * corte * t) / (PI * corte * t)
            val janela = 0.42 + 0.5 * cos(PI * x) + 0.08 * cos(2.0 * PI * x)
            (corte * sinc * janela).toFloat()
        }
    }

    private var buf = FloatArray(8192)
    private var len = 0
    private var base = -ceil(meia).toLong() - 1                // posicao absoluta de buf[0]: o comeco tem silencio
    private var pos = 0.0                                      // posicao absoluta da proxima amostra de saida
    private var total = 0L                                     // amostras reais recebidas
    private val tmp = FloatArray(4096)

    init {
        val zeros = (-base).toInt()
        ensure(zeros)
        len = zeros
    }

    private fun ensure(cap: Int) {
        if (cap > buf.size) buf = buf.copyOf(max(cap, buf.size * 2))
    }

    fun push(src: FloatArray, count: Int, sink: FloatSink) {
        ensure(len + count)
        System.arraycopy(src, 0, buf, len, count)
        len += count
        total += count
        gerar(false, sink)
    }

    /** Solta o que falta (as ultimas amostras precisam de silencio depois delas). */
    fun finish(sink: FloatSink) {
        val extra = ceil(meia).toInt() + 2
        ensure(len + extra)
        java.util.Arrays.fill(buf, len, len + extra, 0f)
        len += extra
        gerar(true, sink)
    }

    private fun gerar(fim: Boolean, sink: FloatSink) {
        var n = 0
        while (true) {
            if (fim && pos >= total) break
            val ultima = floor(pos + meia).toLong()
            if (ultima >= base + len) break          // ainda nao chegou tudo o que esta amostra precisa
            val primeira = ceil(pos - meia).toLong()
            var soma = 0.0
            var i = primeira
            while (i <= ultima) {
                val d = abs(i - pos)
                val k = (d * RESOLUCAO + 0.5).toInt()
                if (k < tabela.size) soma += buf[(i - base).toInt()] * tabela[k]
                i++
            }
            tmp[n++] = soma.toFloat()
            if (n == tmp.size) {
                sink(tmp, n)
                n = 0
            }
            pos += passo
        }
        if (n > 0) sink(tmp, n)
        // descarta o que nao serve mais (o que ficou antes da janela da proxima amostra)
        val drop = (floor(pos - meia).toLong() - 1 - base).toInt()
        if (drop > 16384) {
            System.arraycopy(buf, drop, buf, 0, len - drop)
            len -= drop
            base += drop
        }
    }

    private companion object {
        const val ZEROS = 12.0       // passagens por zero de cada lado
        const val RESOLUCAO = 1024   // pontos da tabela por amostra de entrada
    }
}
