package eu.kanade.tachiyomi.extension.all.nhentainet

import keiyoushi.utils.runWebViewBlocking
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration.Companion.seconds

class NHentaiNetInterceptor(private val baseUrl: String) : Interceptor {

    private val lock = ReentrantLock()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 403) return response

        val contentType = response.header("Content-Type").orEmpty()
        if (!contentType.startsWith("text/html")) return response

        response.close()

        lock.withLock {
            runWebViewBlocking(chain.call(), timeout = 30.seconds) {
                userAgent = request.header("User-Agent").orEmpty()
                onPageFinished { url ->
                    evaluateJs(
                        """document.documentElement.innerText.toLowerCase()""",
                    ) { text ->
                        if (
                            url.startsWith(baseUrl) &&
                            !text.contains("just a moment") &&
                            !text.contains("checking your browser")
                        ) {
                            resolve(Unit)
                        }
                    }
                }
                loadUrl(baseUrl)
            }
        }

        return chain.proceed(request)
    }
}
