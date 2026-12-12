package eu.kanade.tachiyomi.extension.all.nhentainet

import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val THUMBS_URL = "https://t.nhentai.net/galleries"
private const val IMAGES_URL = "https://i.nhentai.net/galleries"

@Serializable
class SearchDto(
    private val result: List<GalleryDto>,
    @SerialName("num_pages") private val numPages: Int,
) {
    fun toMangasPage(page: Int) = MangasPage(result.map { it.toSManga() }, page < numPages)
}

@Serializable
class GalleryDto(
    private val id: Int,
    @SerialName("media_id") private val mediaId: String,
    private val title: TitleDto,
    private val images: ImagesDto,
    private val tags: List<TagDto>,
    @SerialName("num_pages") private val numPages: Int,
    @SerialName("upload_date") private val uploadDate: Long,
) {
    fun toSManga() = SManga(
        url = id.toString(),
        title = title.pretty ?: title.english ?: title.japanese ?: "Gallery $id",
        thumbnailUrl = "$THUMBS_URL/$mediaId/cover.${images.cover.extension()}",
        status = SManga.Status.COMPLETED,
    )

    fun toSMangaDetails() = toSManga().apply {
        artist = tagNames("artist")
        author = artist
        genre = tagNames("tag")
        description = buildString {
            this@GalleryDto.title.japanese?.let { appendLine(it) }
            tagNames("parody")?.let { appendLine("Parodies: $it") }
            tagNames("character")?.let { appendLine("Characters: $it") }
            tagNames("language")?.let { appendLine("Languages: $it") }
            append("Pages: $numPages\nID: #$id")
        }
        initialized = true
    }

    fun toChapter() = SChapter(
        url = id.toString(),
        name = "Chapter",
        chapterNumber = 1f,
        dateUpload = uploadDate * 1000L,
    )

    fun toPages() = images.pages.mapIndexed { index, image ->
        Page(index, imageUrl = "$IMAGES_URL/$mediaId/${index + 1}.${image.extension()}")
    }

    private fun tagNames(type: String) = tags.filter { it.type == type }
        .joinToString { it.name }
        .ifEmpty { null }
}

@Serializable
class TitleDto(
    val english: String? = null,
    val japanese: String? = null,
    val pretty: String? = null,
)

@Serializable
class ImagesDto(
    val pages: List<ImageDto>,
    val cover: ImageDto,
)

@Serializable
class ImageDto(private val t: String) {
    fun extension() = when (t) {
        "p" -> "png"
        "g" -> "gif"
        "w" -> "webp"
        else -> "jpg"
    }
}

@Serializable
class TagDto(
    val type: String,
    val name: String,
)
