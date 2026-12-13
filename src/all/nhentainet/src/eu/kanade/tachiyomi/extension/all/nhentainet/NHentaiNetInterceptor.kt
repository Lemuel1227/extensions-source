package eu.kanade.tachiyomi.extension.all.nhentainet

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

@Suppress("unused")
class NHentaiNetInterceptor(private val baseUrl: String) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 403) return response

        val body = runCatching { response.peekBody(400).string() }
            .getOrDefault("")
            .replace(Regex("\\s+"), " ")
        throw IOException(
            "403 on ${request.url.encodedPath} | server=${response.header("Server")} | " +
                "cf-mitigated=${response.header("cf-mitigated")} | " +
                "type=${response.header("Content-Type")} | ${body.take(300)}",
        )
    }
}
