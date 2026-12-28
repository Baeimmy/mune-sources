package sources

import com.example.core.source.Source
import com.example.core.source.SourceChapter
import com.example.core.source.SourcePage
import com.example.core.source.SourceSeries
import com.example.core.source.SourceSeriesPage

class FakeSource : Source {
    override val id = "fake"
    override val name = "Fake source"

    private val sample = SourceSeries(url = "/sample", title = "Sample series")

    override suspend fun search(query: String, page: Int) =
        SourceSeriesPage(listOf(sample), hasNextPage = false)

    override suspend fun details(series: SourceSeries) = series

    override suspend fun chapters(series: SourceSeries) =
        listOf(SourceChapter(url = "/sample/1", name = "Chapter 1", number = 1f))

    override suspend fun pages(chapter: SourceChapter) = emptyList<SourcePage>()
}
