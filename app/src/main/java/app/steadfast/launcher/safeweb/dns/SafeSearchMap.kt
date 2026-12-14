package app.steadfast.launcher.safeweb.dns

/**
 * Safe search and YouTube Restricted Mode, enforced the way the providers document for network administrators: the search
 * and video hosts are answered as an alias (CNAME) of a host that always filters.
 *
 *  - Google: www.google.<country> -> forcesafesearch.google.com (https://support.google.com/websearch/answer/186669; the country
 *    list is https://www.google.com/supported_domains)
 *  - YouTube: www.youtube.com, m.youtube.com, youtubei.googleapis.com, youtube.googleapis.com, www.youtube-nocookie.com ->
 *    restrict.youtube.com (strict; Google's page also names restrictmoderate.youtube.com for moderate)
 *  - Bing: www.bing.com -> strict.bing.com
 *  - DuckDuckGo: duckduckgo.com -> safe.duckduckgo.com (https://duckduckgo.com/duckduckgo-help-pages/features/safe-search/)
 */
object SafeSearchMap {
    private const val GOOGLE = "forcesafesearch.google.com."
    private const val YOUTUBE = "restrict.youtube.com."

    private val googleDomains: Set<String> = """
        google.ad google.ae google.al google.am google.as google.at google.az google.ba google.be google.bf google.bg
        google.bi google.bj google.bs google.bt google.by google.ca google.cat google.cd google.cf google.cg google.ch
        google.ci google.cl google.cm google.cn google.co.ao google.co.bw google.co.ck google.co.cr google.co.id
        google.co.il google.co.in google.co.jp google.co.ke google.co.kr google.co.ls google.co.ma google.co.mz
        google.co.nz google.co.th google.co.tz google.co.ug google.co.uk google.co.uz google.co.ve google.co.vi
        google.co.za google.co.zm google.co.zw google.com google.com.af google.com.ag google.com.ar google.com.au
        google.com.bd google.com.bh google.com.bn google.com.bo google.com.br google.com.bz google.com.co
        google.com.cu google.com.cy google.com.do google.com.ec google.com.eg google.com.et google.com.fj
        google.com.gh google.com.gi google.com.gt google.com.hk google.com.jm google.com.kh google.com.kw
        google.com.lb google.com.ly google.com.mm google.com.mt google.com.mx google.com.my google.com.na
        google.com.ng google.com.ni google.com.np google.com.om google.com.pa google.com.pe google.com.pg
        google.com.ph google.com.pk google.com.pr google.com.py google.com.qa google.com.sa google.com.sb
        google.com.sg google.com.sl google.com.sv google.com.tj google.com.tr google.com.tw google.com.ua
        google.com.uy google.com.vc google.com.vn google.cv google.cz google.de google.dj google.dk google.dm
        google.dz google.ee google.es google.fi google.fm google.fr google.ga google.ge google.gg google.gl google.gm
        google.gr google.gy google.hn google.hr google.ht google.hu google.ie google.im google.iq google.is google.it
        google.je google.jo google.kg google.ki google.kz google.la google.li google.lk google.lt google.lu google.lv
        google.md google.me google.mg google.mk google.ml google.mn google.mu google.mv google.mw google.ne google.nl
        google.no google.nr google.nu google.pl google.pn google.ps google.pt google.ro google.rs google.ru google.rw
        google.sc google.se google.sh google.si google.sk google.sm google.sn google.so google.sr google.st google.td
        google.tg google.tl google.tm google.tn google.to google.tt google.vu google.ws
    """.trim().split(Regex("\\s+")).toSet()

    private val fixed = mapOf(
        "www.youtube.com" to YOUTUBE,
        "m.youtube.com" to YOUTUBE,
        "youtubei.googleapis.com" to YOUTUBE,
        "youtube.googleapis.com" to YOUTUBE,
        "www.youtube-nocookie.com" to YOUTUBE,
        "www.bing.com" to "strict.bing.com.",
        "duckduckgo.com" to "safe.duckduckgo.com.",
    )

    /** The host that [name] must be an alias of, with a trailing dot, or null when the name is not one of those. [name] is lowercase without the trailing dot. */
    fun target(name: String): String? {
        fixed[name]?.let { return it }
        if (name.startsWith("www.") && name.substring(4) in googleDomains) return GOOGLE
        return null
    }

    /** All names that are mapped, for tests. */
    internal fun googleCount() = googleDomains.size
}
