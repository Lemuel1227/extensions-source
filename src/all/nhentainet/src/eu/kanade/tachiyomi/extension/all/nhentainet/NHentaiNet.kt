package eu.kanade.tachiyomi.extension.all.nhentainet

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

@Source
abstract class NHentaiNet : KeiSource() {

    private val idRegex = Regex("""\d{1,7}""")
    private val cdnConfigMutex = Mutex()

    @Volatile
    private var cdnConfig: CdnConfigDto? = null

    override fun OkHttpClient.Builder.configureClient(): OkHttpClient.Builder = addInterceptor(NHentaiNetInterceptor(baseUrl) { client.cookieJar })

    override suspend fun getPopularMangaList(page: Int): MangasPage = search("pages:>0", page, "popular")

    override suspend fun getLatestMangaList(page: Int): MangasPage = client.get("$baseUrl/api/v2/galleries?page=$page", Fetch.XHR.from(baseUrl))
        .parseAs<SearchDto>()
        .toMangasPage(page, getCdnConfig())

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val text = query.trim()
        if (idRegex.matches(text)) {
            return MangasPage(listOf(fetchGallery(text).toSManga(getCdnConfig())), false)
        }
        val sort = filters.firstInstanceOrNull<SortFilter>()?.value ?: "date"
        return search(text.ifEmpty { "pages:>0" }, page, sort)
    }

    private suspend fun search(query: String, page: Int, sort: String): MangasPage {
        val url = "$baseUrl/api/v2/search".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("page", page.toString())
            .addQueryParameter("sort", sort)
            .build()
        return client.get(url, Fetch.XHR.from(baseUrl))
            .parseAs<SearchDto>()
            .toMangasPage(page, getCdnConfig())
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val host = url.host
        if (host != "nhentai.net" && host != "www.nhentai.net") return null
        val segments = url.pathSegments
        if (segments.firstOrNull() != "g") return null
        val id = segments.getOrNull(1)?.takeIf { idRegex.matches(it) } ?: return null
        return fetchGallery(id).toSManga(getCdnConfig())
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val gallery = fetchGallery(manga.url)
        return SMangaUpdate(gallery.toSMangaDetails(getCdnConfig()), listOf(gallery.toChapter()))
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> =
        fetchGallery(chapter.url).toPages(getCdnConfig())

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/g/${manga.url}/"

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl/g/${chapter.url}/"

    private suspend fun fetchGallery(id: String) =
        client.get("$baseUrl/api/v2/galleries/$id", Fetch.XHR.from("$baseUrl/g/$id")).parseAs<GalleryDto>()

    private suspend fun getCdnConfig(): CdnConfigDto =
        cdnConfig ?: cdnConfigMutex.withLock {
            cdnConfig ?: client.get("$baseUrl/api/v2/cdn", Fetch.XHR.from(baseUrl))
                .parseAs<CdnConfigDto>()
                .also { cdnConfig = it }
        }

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(SortFilter())

    private class SortFilter :
        Filter.Select<String>(
            "Sort by",
            arrayOf("Recent", "Popular: all time", "Popular: month", "Popular: week", "Popular: today"),
        ) {
        val value: String
            get() = SORT_VALUES[state]
    }

    private companion object {
        val SORT_VALUES = arrayOf("date", "popular", "popular-month", "popular-week", "popular-today")
    }
}
