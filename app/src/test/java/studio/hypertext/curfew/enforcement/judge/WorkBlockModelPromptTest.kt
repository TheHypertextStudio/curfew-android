package studio.hypertext.curfew.enforcement.judge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests the shared prompt's size limits and the one-word answer parser. */
class WorkBlockModelPromptTest {
    private val input =
        WorkBlockJudgeInput(
            blockKey = "b",
            contexts = listOf(WorkBlockContext("Write the launch post", "word ".repeat(400))),
            profileAllowList = emptySet(),
        )

    private val request =
        WorkBlockJudgeRequest(
            change = WorkBlockJudgeInputs.appActivated("com.google.android.youtube", "YouTube", 0),
            categoryTitle = "Movies & Video",
        )

    @Test
    fun `the prompt names the block, the app, its package and its category`() {
        val prompt = WorkBlockModelPrompt.build(request, input)
        assertTrue(prompt.contains("Work block: Write the launch post"))
        assertTrue(prompt.contains("App: YouTube"))
        assertTrue(prompt.contains("Package: com.google.android.youtube"))
        assertTrue(prompt.contains("Category: Movies & Video"))
    }

    @Test
    fun `details are cut to about six hundred characters`() {
        val prompt = WorkBlockModelPrompt.build(request, input)
        val details = prompt.lines().single { it.startsWith("Details: ") }.removePrefix("Details: ")
        assertTrue(details.length <= WorkBlockModelPrompt.DETAILS_LIMIT + 1)
        assertTrue(details.endsWith("…"))
    }

    @Test
    fun `a block without details leaves the line out`() {
        val bare = input.copy(contexts = listOf(WorkBlockContext("Inbox zero")))
        assertFalse(WorkBlockModelPrompt.build(request, bare).contains("Details:"))
    }

    @Test
    fun `the first word decides`() {
        assertEquals(WorkBlockDecision.ALLOW, WorkBlockModelPrompt.parse(" Allow.", input).decision)
        val block = WorkBlockModelPrompt.parse("block\n", input)
        assertEquals(WorkBlockDecision.BLOCK, block.decision)
        assertEquals("This doesn't look like part of \u201cWrite the launch post\u201d.", block.reason)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `any other answer throws so the judge fails closed`() {
        WorkBlockModelPrompt.parse("maybe", input)
    }

    @Test
    fun `the grammar allows only the two words`() {
        assertEquals("root ::= \"allow\" | \"block\"", WorkBlockModelPrompt.GRAMMAR)
    }
}
