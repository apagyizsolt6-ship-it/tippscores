package com.example.tippscores.data.remote

import com.example.tippscores.push.PushPrefs
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Ha a családi szerver be van állítva, a StatPal adatlekéréseket (GET, /api/v2/soccer/...)
 * a szerver közös gyorsítótárán keresztül küldi: a szerver adja hozzá az API-kulcsot, és ugyanazt
 * a választ adja ki az összes családi telefonnak, így sokkal kevesebb StatPal-hívás fogy.
 *
 * Ha a szerver nem érhető el, vagy nem proxy-választ ad (régi szerver, hibás cím, 5xx),
 * a kérés automatikusan közvetlenül megy a StatPal-hoz. A képek és a hívásszámláló mindig közvetlenek.
 */
class ProxyInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val context = NetworkModule.appContext
        val url = request.url
        val path = url.encodedPath

        if (context == null ||
            request.method != "GET" ||
            !url.host.endsWith("statpal.io") ||
            !path.startsWith(PREFIX) ||
            path.contains("/images") ||
            path.length <= PREFIX.length
        ) return chain.proceed(request)

        val prefs = PushPrefs(context)
        if (!prefs.ready || !prefs.useProxy) return chain.proceed(request)

        val target = "${prefs.baseUrl()}/statpal/${path.removePrefix(PREFIX)}"
            .toHttpUrlOrNull()
            ?: return chain.proceed(request)

        val builder = target.newBuilder()
        for (i in 0 until url.querySize) {
            val name = url.queryParameterName(i)
            if (name == "access_key") continue
            builder.addQueryParameter(name, url.queryParameterValue(i))
        }

        val proxied = request.newBuilder()
            .url(builder.build())
            .header("X-Family-Code", prefs.familyCode)
            .build()

        // Rövid időkorlát: a leállt vagy alvó szerver ne tartsa fel az adatlekérést
        val response = try {
            chain.withConnectTimeout(4, TimeUnit.SECONDS)
                .withReadTimeout(20, TimeUnit.SECONDS)
                .proceed(proxied)
        } catch (e: IOException) {
            prefs.markDown()
            return chain.proceed(request)
        }

        // Csak a valódi proxy-válasz (X-Cache fejléc) fogadható el; minden más -> közvetlen hívás.
        val viaProxy = response.header("X-Cache") != null
        if (viaProxy && response.code < 500) {
            return response.newBuilder().header("X-Proxy", "1").build()
        }
        response.close()
        // Nem proxy-válasz vagy 5xx: a szerver most nem használható, pár percig nem próbálkozunk vele
        prefs.markDown()
        return chain.proceed(request)
    }

    private companion object {
        const val PREFIX = "/api/v2/soccer/"
    }
}
