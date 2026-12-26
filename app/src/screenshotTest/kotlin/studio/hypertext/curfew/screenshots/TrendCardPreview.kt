package studio.hypertext.curfew.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import studio.hypertext.curfew.checkpoint.CheckpointTrend
import studio.hypertext.curfew.checkpoint.TrendDay
import studio.hypertext.curfew.ui.checkpoints.QuestionTrend
import studio.hypertext.curfew.ui.checkpoints.TrendCard
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.time.LocalDate

private val ratings =
    listOf(3.0, 4.0, null, 4.0, 5.0, 3.5, null, 2.0, 3.0, 4.0, 4.5, null, null, 5.0, 4.0, 3.0, null, 2.5, 3.0, 4.0)

@Composable
private fun Sample(dark: Boolean) {
    val start = LocalDate.of(2026, 11, 27)
    val days = (0 until 30).map { TrendDay(start.plusDays(it.toLong()), ratings[it % ratings.size], 0) }
    val trend = CheckpointTrend(days, 3.6, days[4].date)
    CurfewTheme(darkTheme = dark, dynamicColor = false) {
        Surface {
            Column { TrendCard(QuestionTrend("a", "Evening check", "b", "How focused did you feel today?", 5, trend)) }
        }
    }
}

@PreviewTest
@Preview(widthDp = 411)
@Composable
fun TrendPhoneLight() = Sample(dark = false)

@PreviewTest
@Preview(widthDp = 411)
@Composable
fun TrendPhoneDark() = Sample(dark = true)

@PreviewTest
@Preview(widthDp = 840)
@Composable
fun TrendWide() = Sample(dark = false)

@PreviewTest
@Preview(widthDp = 411, fontScale = 2f)
@Composable
fun TrendLargeText() = Sample(dark = false)
