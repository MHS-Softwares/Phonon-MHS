package com.mhs.phononmhs

import java.io.File
import java.util.Locale

/**
 * As vozes do app. A voz Michel vem dentro do APK; as outras sao importadas pelo usuario (arquivos .safetensors) e ficam
 * na pasta [pastaImportadas]. Cada voz e um arquivo voices/Nome.safetensors do modelo.
 */
object Vozes {
    /** As vozes que vem dentro do app. O nome e o do arquivo, sem o .safetensors. */
    val EMBUTIDAS = listOf("Michel")
    const val PADRAO = "Michel"

    /** Nome de arquivo que o motor reserva para a voz padrao do modelo: nao pode ser importado. */
    const val RESERVADO = "default"

    @Volatile
    private var importadas: List<String> = emptyList()

    /** As vozes importadas pelo usuario, em ordem alfabetica. */
    val IMPORTADAS: List<String> get() = importadas

    /** Todas as vozes, na ordem em que aparecem na tela: a do app primeiro, depois as importadas. */
    val LISTA: List<String> get() = EMBUTIDAS + importadas

    fun pastaImportadas(filesDir: File) = File(filesDir, "vozes_importadas")

    /** Define a lista das vozes importadas (sem repetir nem usar o nome de uma voz do app). */
    fun definirImportadas(nomes: List<String>) {
        importadas = nomes.map { it.trim() }
            .filter { it.isNotEmpty() && ehNomeLivre(it, emptyList()) }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedBy { it.lowercase(Locale.ROOT) }
    }

    /** Le a pasta das vozes importadas e atualiza a lista. Chamado quando o app inicia e depois de importar ou remover. */
    fun recarregar(filesDir: File) {
        val pasta = pastaImportadas(filesDir)
        val nomes = pasta.listFiles { f -> f.isFile && f.name.endsWith(EXTENSAO, ignoreCase = true) }
            ?.map { it.name.dropLast(EXTENSAO.length) } ?: emptyList()
        definirImportadas(nomes)
    }

    const val EXTENSAO = ".safetensors"

    /** O nome nao e o de uma voz do app, nem o reservado, nem o de uma das vozes de [outras]? */
    fun ehNomeLivre(nome: String, outras: List<String>): Boolean {
        val n = nome.trim()
        if (n.isEmpty()) return false
        if (n.equals(RESERVADO, ignoreCase = true)) return false
        if (EMBUTIDAS.any { it.equals(n, ignoreCase = true) }) return false
        return outras.none { it.equals(n, ignoreCase = true) }
    }

    /** Devolve o nome certo da voz (sem diferenca de maiusculas) ou a voz padrao se nao existir. */
    fun valida(nome: String?): String {
        val n = nome?.trim()
        return LISTA.firstOrNull { it.equals(n, ignoreCase = true) } ?: PADRAO
    }

    /**
     * A voz de uma PESSOA pedida por um app pela lista de vozes do Android (Voice.getName), ou null se o nome nao for de nenhuma
     * voz (por exemplo, o das vozes de idioma): ai vale a voz escolhida na tela do app, como sempre.
     */
    fun dePedido(nomeNoAndroid: String?): String? {
        val n = nomeNoAndroid?.trim() ?: return null
        return LISTA.firstOrNull { it.equals(n, ignoreCase = true) }
    }

    /** Os nomes que o motor mostra aos apps: uma voz por pessoa primeiro, depois as vozes de idioma. Nunca repete um nome. */
    fun nomesNoAndroid(vozesDeIdioma: List<String>): List<String> = (LISTA + vozesDeIdioma).distinct()

    /** Apaga as pastas de cache que nao pertencem a nenhuma voz atual (por exemplo, a de uma voz importada e depois removida). */
    fun limparCachesAntigos(cacheDir: File) {
        val validas = LISTA.map { pastaDoCache(cacheDir, it).name }.toSet()
        cacheDir.listFiles { f -> f.isDirectory && f.name.startsWith("fala-") && f.name !in validas }
            ?.forEach { it.deleteRecursively() }
    }

    /** Cada voz tem a sua pasta de cache: o audio de uma nunca toca com a voz da outra. */
    fun pastaDoCache(cacheDir: File, voz: String): File = File(cacheDir, "fala-" + valida(voz).lowercase(Locale.ROOT))

    /** A pasta de cache de uma voz pelo nome, mesmo que ela ja tenha sido removida (nao cai na voz padrao). */
    fun pastaDoCachePeloNome(cacheDir: File, nome: String): File = File(cacheDir, "fala-" + nome.trim().lowercase(Locale.ROOT))

    /** O nome da voz do app e masculino ou feminino na frase de apresentacao ("Eu sou o Michel"). */
    private fun artigo(voz: String) = if (voz == "Michel") "o" else ""

    /** Frase com que a voz se apresenta (teste, amostra do Android e troca de voz). */
    fun apresentacao(idioma3: String, voz: String): String {
        val v = valida(voz)
        val pessoa = v in EMBUTIDAS
        return when (idioma3) {
            "eng" -> if (pessoa) "Hello! I am $v. This is my voice on your phone." else "Hello! This is the voice $v on your phone."
            "spa" -> if (pessoa) "¡Hola! Soy $v. Esta es mi voz en tu teléfono." else "¡Hola! Esta es la voz $v en tu teléfono."
            "fra" -> if (pessoa) "Bonjour ! Je suis $v. Voici ma voix sur votre téléphone." else "Bonjour ! Voici la voix $v sur votre téléphone."
            "deu" -> if (pessoa) "Hallo! Ich bin $v. Das ist meine Stimme auf deinem Telefon." else "Hallo! Das ist die Stimme $v auf deinem Telefon."
            else -> if (pessoa) "Olá! Eu sou ${artigo(v)} $v. Esta é a minha voz no seu celular."
            else "Olá! Esta é a voz $v no seu celular."
        }
    }
}

/**
 * Guarda qual voz o motor esta usando agora e so manda trocar quando o pedido e de outra voz.
 * Se a troca falhar, continua marcada a voz de antes (e a proxima fala tenta de novo).
 */
class VozAtiva {
    @Volatile
    var atual: String? = null
        private set

    /** Marca a voz que ja foi aplicada (por exemplo, ao carregar o motor). */
    fun definir(voz: String) {
        atual = voz
    }

    /** O motor foi liberado: na proxima vez a voz precisa ser aplicada de novo. */
    fun definirDesconhecida() {
        atual = null
    }

    /** Chama [aplicar] so se [desejada] for diferente da atual. Devolve true se ao final a voz certa esta em uso. */
    fun trocarSePreciso(desejada: String, aplicar: (String) -> Boolean): Boolean {
        if (atual == desejada) return true
        val ok = aplicar(desejada)
        if (ok) atual = desejada
        return ok
    }
}
