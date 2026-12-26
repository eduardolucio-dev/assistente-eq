package portalmaranata

import android.app.Application
import portalmaranata.arquivos.Documentos
import portalmaranata.web.limparNavegador

class PortalApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Sobras de uma execução anterior (fechada à força, por exemplo) não ficam no aparelho.
        Documentos(this).apagarTudo()
        limparNavegador(this)
    }
}
