package studio.hypertext.curfew.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import studio.hypertext.curfew.enforcement.AppCategory
import studio.hypertext.curfew.enforcement.AppSelection
import studio.hypertext.curfew.enforcement.PickableApp

class AppPickerModelTest {
    private val apps =
        listOf(
            PickableApp("tiktok", "TikTok", AppCategory.SOCIAL),
            PickableApp("youtube", "YouTube", AppCategory.VIDEO),
            PickableApp("x", "X", AppCategory.SOCIAL),
            PickableApp("reddit", "Reddit", AppCategory.SOCIAL),
            PickableApp("docs", "Docs"),
            PickableApp("phone", "Phone"),
            PickableApp("chess", "Chess", AppCategory.GAMES),
        )

    @Test
    fun chosenFirstThenMostUsedThenAlphabetical() {
        val sections =
            AppPickerModel.sections(
                apps,
                selection = setOf("youtube"),
                usageMinutes = mapOf("reddit" to 90L, "docs" to 300L, "youtube" to 999L),
                query = "",
                hidden = setOf("phone"),
            )
        assertEquals(listOf("YouTube"), sections.chosen.map { it.name })
        assertEquals(listOf("Docs", "Reddit"), sections.mostUsed.map { it.name })
        assertEquals(listOf("Chess", "TikTok", "X"), sections.rest.map { it.name })
    }

    @Test
    fun searchFiltersEveryGroupAndHiddenAppsNeverShow() {
        val sections = AppPickerModel.sections(apps, setOf("tiktok"), emptyMap(), "t", hidden = setOf("phone"))
        assertEquals(listOf("TikTok"), sections.chosen.map { it.name })
        assertEquals(emptyList<String>(), sections.mostUsed.map { it.name })
        assertEquals(listOf("Reddit", "YouTube"), sections.rest.map { it.name })
    }

    @Test
    fun aChosenCategoryCoversItsAppsIncludingFutureInstalls() {
        val selection = setOf(AppCategory.VIDEO.token)
        val sections = AppPickerModel.sections(apps, selection, emptyMap(), "", emptySet())
        assertEquals(listOf("YouTube"), sections.chosen.map { it.name })
        assertEquals(true, AppSelection.matches(selection, "com.new.video", AppCategory.VIDEO))
        assertEquals(false, AppSelection.matches(selection, "com.new.social", AppCategory.SOCIAL))
    }

    @Test
    fun summaryNamesThreeAppsThenCountsTheRest() {
        assertEquals(
            "Interrupting 4 apps · Reddit, TikTok, X and 1 more",
            AppPickerModel.summary("Interrupting", setOf("tiktok", "youtube", "x", "reddit"), apps),
        )
        assertEquals(
            "Allowing 2 apps · Chess and Docs",
            AppPickerModel.summary("Allowing", setOf("docs", "chess"), apps),
        )
        assertEquals(
            "Interrupting all streaming apps (YouTube) and 1 app · TikTok",
            AppPickerModel.summary("Interrupting", setOf(AppCategory.VIDEO.token, "tiktok"), apps),
        )
        assertEquals(
            "Interrupting all games (Chess)",
            AppPickerModel.summary("Interrupting", setOf(AppCategory.GAMES.token), apps),
        )
        assertEquals("No apps chosen yet", AppPickerModel.summary("Allowing", emptySet(), apps))
    }

    @Test
    fun categoriesListOnlyInstalledMembersAndHideEmptyOnes() {
        val options =
            AppPickerModel.categoryOptions(
                apps + PickableApp("secret", "Hidden game", AppCategory.GAMES),
                usageMinutes = mapOf("reddit" to 90L),
                hidden = setOf("secret"),
            )
        assertEquals(listOf(AppCategory.VIDEO, AppCategory.SOCIAL, AppCategory.GAMES), options.map { it.category })
        assertEquals(listOf("Reddit", "TikTok", "X"), options[1].members.map { it.name })
        assertEquals(listOf("Chess"), options[2].members.map { it.name })

        val noGames =
            AppPickerModel.categoryOptions(apps.filter { it.category != AppCategory.GAMES }, emptyMap(), emptySet())
        assertEquals(listOf(AppCategory.VIDEO, AppCategory.SOCIAL), noGames.map { it.category })
    }

    @Test
    fun memberLineNamesThreeThenCounts() {
        val social = apps.filter { it.category == AppCategory.SOCIAL }
        assertEquals("TikTok, X, Reddit", AppPickerModel.memberLine(social))
        assertEquals("TikTok +2", AppPickerModel.memberLine(social, limit = 1))
    }

    @Test
    fun bedtimeInterceptsAWholeCategoryAndWorkBlocksAllowOne() {
        val bedtime = setOf(AppCategory.VIDEO.token)
        assertEquals(true, AppSelection.matches(bedtime, "com.new.video", AppCategory.VIDEO))
        assertEquals(false, AppSelection.matches(bedtime, "com.notes", null))
    }

    @Test
    fun usageLineShowsThisWeeksScreenTime() {
        assertEquals("45 min this week", AppPickerModel.usageLine(45))
        assertEquals("2 h this week", AppPickerModel.usageLine(120))
        assertEquals("3 h 12 min this week", AppPickerModel.usageLine(192))
        assertEquals(null, AppPickerModel.usageLine(0))
        assertEquals(null, AppPickerModel.usageLine(null))
    }
}
