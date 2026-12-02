package io.github.aj8gh.aoc.command.handler.create

import io.github.aj8gh.aoc.command.D1
import io.github.aj8gh.aoc.command.D10
import io.github.aj8gh.aoc.command.D11
import io.github.aj8gh.aoc.command.D12
import io.github.aj8gh.aoc.command.D13
import io.github.aj8gh.aoc.command.D14
import io.github.aj8gh.aoc.command.D15
import io.github.aj8gh.aoc.command.D16
import io.github.aj8gh.aoc.command.D2
import io.github.aj8gh.aoc.command.D3
import io.github.aj8gh.aoc.command.D4
import io.github.aj8gh.aoc.command.D5
import io.github.aj8gh.aoc.command.D6
import io.github.aj8gh.aoc.command.D7
import io.github.aj8gh.aoc.command.D8
import io.github.aj8gh.aoc.command.D9
import io.github.aj8gh.aoc.command.Y15
import io.github.aj8gh.aoc.command.Y21
import io.github.aj8gh.aoc.command.Y22
import io.github.aj8gh.aoc.command.Y23
import io.github.aj8gh.aoc.test.BaseTest
import io.github.aj8gh.aoc.test.EXAMPLE_DIR
import io.github.aj8gh.aoc.test.GO_PROFILE
import io.github.aj8gh.aoc.test.context.context
import io.github.aj8gh.aoc.test.context.props
import io.github.aj8gh.aoc.test.html
import io.github.aj8gh.aoc.test.steps.GIVEN
import io.github.aj8gh.aoc.test.steps.THEN
import io.github.aj8gh.aoc.test.steps.WHEN
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.io.File

class ExampleCreatorTest : BaseTest() {

  @ParameterizedTest
  @MethodSource("inputProvider")
  fun createExample(year: Int, day: Int) {
    GIVEN
      .currentYearDayAndLevelAre(year, day)
      .todaysReadmeIsCached(html())
      .noExampleExistsForToday()

    WHEN
      .createExampleIsCalled()

    THEN
      .todaysExampleIsCreatedAsExpected(expectedExamples())
  }

  @ParameterizedTest
  @MethodSource("inputProvider")
  fun createExampleGo(year: Int, day: Int) {
    GIVEN
      .activeProfileIs(GO_PROFILE)
      .currentYearDayAndLevelAre(year, day)
      .todaysReadmeIsCached(html())
      .noExampleExistsForToday()

    WHEN
      .createExampleIsCalled()

    THEN
      .todaysExampleIsCreatedAsExpected(expectedExamples())
  }

  private fun expectedExamples() = File("${EXAMPLE_DIR}y${props.year()}/d${props.day()}")
    .listFiles { _, name -> name.matches(Regex("""example(?:-\d+)?\.txt""")) }
    ?.sortedBy { it.name }
    ?: emptyList()

  companion object {
    @JvmStatic
    private fun inputProvider() = listOf(
      Arguments.of(Y15, D1),
      Arguments.of(Y15, D2),
      Arguments.of(Y15, D3),
      Arguments.of(Y15, D4),
      Arguments.of(Y15, D5),
      Arguments.of(Y15, D6),
      Arguments.of(Y15, D7),
      Arguments.of(Y15, D8),
      Arguments.of(Y15, D9),

      Arguments.of(Y21, D1),
      Arguments.of(Y21, D2),
      Arguments.of(Y21, D3),
      Arguments.of(Y21, D4),
      Arguments.of(Y21, D5),
      Arguments.of(Y21, D6),
      Arguments.of(Y21, D7),
      Arguments.of(Y21, D8),
      Arguments.of(Y21, D9),
      Arguments.of(Y21, D10),
      Arguments.of(Y21, D11),
      Arguments.of(Y21, D12),
      Arguments.of(Y21, D13),
      Arguments.of(Y21, D14),
      Arguments.of(Y21, D15),
      Arguments.of(Y21, D16),

      Arguments.of(Y22, D1),
      Arguments.of(Y22, D2),
      Arguments.of(Y22, D3),
      Arguments.of(Y22, D4),
      Arguments.of(Y22, D5),
      Arguments.of(Y22, D6),
      Arguments.of(Y22, D7),
      Arguments.of(Y22, D8),
      Arguments.of(Y22, D9),
      Arguments.of(Y22, D10),
      Arguments.of(Y22, D11),
      Arguments.of(Y22, D12),
      Arguments.of(Y22, D13),
      Arguments.of(Y22, D14),
      Arguments.of(Y22, D15),
      Arguments.of(Y22, D16),

      Arguments.of(Y23, D1),
      Arguments.of(Y23, D2),
      Arguments.of(Y23, D3),
      Arguments.of(Y23, D4),
      Arguments.of(Y23, D5),
      Arguments.of(Y23, D6),
    )
  }

  @Test
  fun auditCachedHtmlFiles() {
    val cacheDir = File($$"$HOME/.config/.aoc/cache/files") // point to your cached HTML directory
    val htmlFiles = cacheDir.walkTopDown().filter { it.isFile && it.extension == "html" }.sorted().toList()

    val failures = mutableListOf<String>()
    for (file in htmlFiles) {
      val html = file.readText()
      val partOne = Regex("""<article class="day-desc">(.*?)</article>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1) ?: html
      val examples = context.creator.example.extractExamples(partOne)
      if (examples.isEmpty()) {
        val idx = partOne.lowercase().indexOf("example").coerceAtLeast(0)
        val snippet = partOne.substring(idx, (idx + 350).coerceAtMost(partOne.length)).replace("\n", " ")
        failures.add("${file.parentFile.name}/${file.name} -> $snippet")
      }
    }
    val summary = buildString {
      appendLine("Extracted successfully: ${htmlFiles.size - failures.size} / ${htmlFiles.size}")
      failures.forEach { appendLine(it) }
    }
    if (failures.size > 11) {
      fail(summary)
    } else {
      println("Extracted successfully: ${htmlFiles.size - failures.size} / ${htmlFiles.size}")
      failures.forEach(::println)
    }
  }

  @Test
  fun auditExtractedExamplesAgainstRealInputs() {
    val cacheDir = File($$"$HOME/.config/.aoc/cache/files")
    val htmlFiles = cacheDir.walkTopDown()
      .filter { it.isFile && it.name == "README.html" }
      .sorted()
      .toList()

    val suspicious = mutableListOf<String>()
    for (htmlFile in htmlFiles) {
      val inputFile = File(htmlFile.parentFile, "input.txt") // adjust filename to match your cache
      if (!inputFile.exists()) continue

      val html = htmlFile.readText()
      val partOne = Regex("""<article class="day-desc">(.*?)</article>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1) ?: html

      val examples = context.creator.example.extractExamples(partOne)
      if (examples.isEmpty()) continue

      val realFirstLine = inputFile.readLines().firstOrNull { it.isNotBlank() } ?: continue
      val exampleFirstLine = examples.first().lines().firstOrNull { it.isNotBlank() } ?: ""

      // Flag if example starts with prose/labels not present in real input (e.g., "Initial state:", "After", "==", "Congratulations")
      val looksLikeProse = exampleFirstLine.endsWith(":") ||
          exampleFirstLine.startsWith("==") ||
          exampleFirstLine.startsWith("Congratulations") ||
          (realFirstLine.all { it.isDigit() || it == ',' || it == '-' } && exampleFirstLine.any { it.isLetter() })

      if (looksLikeProse) {
        val dayPath = "${htmlFile.parentFile.parentFile.name}/${htmlFile.parentFile.name}"
        suspicious.add("$dayPath | real[0]='${realFirstLine.take(40)}' | extracted[0]='${exampleFirstLine.take(40)}'")
      }
    }

    println(
      "Suspicious extractions (${suspicious.size}):\n" + suspicious.joinToString("\n")
    )
  }

}
