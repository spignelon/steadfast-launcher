package app.steadfast.launcher.safeweb

import android.content.Context
import app.steadfast.launcher.safeweb.dns.DomainFilter

/** The bundled adult-site list (assets/safeweb/porn.bin), read once and kept. */
object Blocklist {
    @Volatile private var cached: DomainFilter? = null

    fun get(context: Context): DomainFilter =
        cached ?: synchronized(this) {
            cached ?: context.applicationContext.assets.open("safeweb/porn.bin").use { DomainFilter.read(it) }.also { cached = it }
        }
}
