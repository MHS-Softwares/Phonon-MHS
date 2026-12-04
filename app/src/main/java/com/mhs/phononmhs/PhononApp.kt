package com.mhs.phononmhs

import android.app.Application

/** Le a lista das vozes importadas assim que o processo comeca (o servico de voz e a tela usam o mesmo processo). */
class PhononApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { Vozes.recarregar(filesDir) }
    }
}
