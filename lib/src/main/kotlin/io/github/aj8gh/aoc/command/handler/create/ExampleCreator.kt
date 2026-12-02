package io.github.aj8gh.aoc.command.handler.create

import io.github.aj8gh.aoc.io.*
import java.io.File

private val ARTICLE_REGEX = Regex("""<article class="day-desc">(.*?)</article>""", RegexOption.DOT_MATCHES_ALL)
private val PRE_CODE_REGEX = Regex("""<pre><code>(.*?)</code></pre>""", RegexOption.DOT_MATCHES_ALL)
private val P_TAG_REGEX = Regex("""<p>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
private val TRAILING_COLON_CODE_REGEX = Regex(""":\s*<code>(.*?)</code>\s*\.?\s*$""")
private val INLINE_STRING_CODE_REGEX = Regex("""hexadecimal string <code>(.*?)</code>""")
private val UL_LIST_REGEX = Regex("""<ul>(.*?)</ul>""", RegexOption.DOT_MATCHES_ALL)
private val LI_TAG_REGEX = Regex("""<li>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
private val CODE_TAG_REGEX = Regex("""<code>(.*?)</code>""", RegexOption.DOT_MATCHES_ALL)
private val MULTI_CODE_LI_REGEX = Regex("""^\s*<code>(.*?)</code>\s*(?:and|,)\s*<code>(.*?)</code>""")
private val EMPHASISED_CODE_REGEX = Regex("""<code><em>(.*?)</em></code>|<em><code>(.*?)</code></em>""")
private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

private val LEADING_LABEL_PREFIX = Regex(
  """^(?:Before any steps|Initial state|Initial arrangement|Input signal):\h*\r?\n?""",
  RegexOption.IGNORE_CASE,
)
private val AFTER_STEP_SPLIT = Regex(
  """\n\s*After (?:\s*\d+\s+(?:days?|steps?|blinks?)|step\s*\d+)""",
  RegexOption.IGNORE_CASE,
)

private val PRIMARY_IDENTIFIERS = listOf(
  "for example",
  "here is an example",
  "following input",
)

private val FALLBACK_IDENTIFIERS = listOf(
  "suppose",
  "consider",
  "example",
)

private val EXTRA_EXAMPLE_IDENTIFIERS = listOf(
  "larger example",
  "second example",
  "another example",
  "more examples",
)

class ExampleCreator(
  private val files: FileManager,
  private val dirCreator: DirCreator,
  private val writer: Writer,
  private val console: Console,
  private val log: Logger,
) {

  private data class LocatedExample(
    val position: Int,
    val content: String,
  )

  fun create() {
    console.echo("Creating example file...")
    if (!files.readmeCacheFile().exists()) return

    val html = files.readmeCacheFile().readText()
    val articles = ARTICLE_REGEX.findAll(html).map { it.groupValues.get(1) }.toList()
      .ifEmpty { listOf(html) }
    val realInput = files.inputFile().takeIf { it.exists() }?.readText()

    val examples = extractAllExamples(articles, realInput)
    if (examples.isEmpty()) {
      log.warn("Could not extract example input from README")
      console.echo("Example not found")
      return
    }

    val primaryFile = files.exampleFile()
    dirCreator.mkdirs(primaryFile)

    examples.forEachIndexed { index, example ->
      val targetFile = if (index == 0) primaryFile else numberedExampleFile(primaryFile, index)
      log.info("Writing to example file ${targetFile.absolutePath}...")
      writer.write(targetFile, example)
    }

    extractPartOneAnswer(articles.first())?.let { answer ->
      log.info("Detected Part 1 example answer: $answer")
    }
  }

  internal fun extractAllExamples(articles: List<String>, realInput: String? = null): List<String> {
    val partOneHadPreBlock = PRE_CODE_REGEX.containsMatchIn(articles.first())
    val partOneExamples = extractExamples(articles.first(), realInput, isPartOne = true)
    val partOneWasCombinedUl = !partOneHadPreBlock &&
        partOneExamples.size == 1 &&
        partOneExamples.first().trim().lines().size > 1

    val partTwoExamples = articles.drop(1).flatMap { articleHtml ->
      if (partOneHadPreBlock || partOneWasCombinedUl) {
        // Only extract explicit new <pre><code> blocks in Part 2, never walkthrough <ul> lists
        extractExamples(articleHtml, realInput, isPartOne = false, allowUlFallback = false)
      } else {
        extractExamples(articleHtml, realInput, isPartOne = false, allowUlFallback = true)
      }
    }

    return (partOneExamples + partTwoExamples).distinct()
  }

  internal fun extractExamples(
    articleHtml: String,
    realInput: String? = null,
    isPartOne: Boolean = true,
    allowUlFallback: Boolean = true,
  ): List<String> {    val lowerHtml = articleHtml.lowercase()
    val preBlocks = PRE_CODE_REGEX.findAll(articleHtml).toList()

    val firstIdentifierPos = PRIMARY_IDENTIFIERS
      .mapNotNull { id -> lowerHtml.indexOf(id).takeIf { it >= 0 } }
      .minOrNull()

    val collected = mutableListOf<LocatedExample>()

    if (firstIdentifierPos != null) {
      val explicitInlineParagraphs = P_TAG_REGEX.findAll(articleHtml).mapNotNull { pMatch ->
        val pRange = pMatch.groups.get(0)!!.range
        if (pRange.last <= firstIdentifierPos) return@mapNotNull null
        val inner = pMatch.groupValues.get(1)
        val plainLower = HTML_TAG_REGEX.replace(inner, "").lowercase()
        val hasExampleCue = PRIMARY_IDENTIFIERS.any { plainLower.contains(it) } ||
            EXTRA_EXAMPLE_IDENTIFIERS.any { plainLower.contains(it) }
        if (!hasExampleCue) return@mapNotNull null

        val codeValue = TRAILING_COLON_CODE_REGEX.find(inner)?.groupValues?.get(1)
          ?: INLINE_STRING_CODE_REGEX.find(inner)?.groupValues?.get(1)
          ?: return@mapNotNull null

        LocatedExample(pRange.first, sanitise(codeValue))
      }.toList()

      collected.addAll(explicitInlineParagraphs)

      val inlineClaimedParagraphs = explicitInlineParagraphs.map { it.position }.toSet()

      val firstPre = preBlocks.firstOrNull { it.groups.get(0)!!.range.first > firstIdentifierPos }
      val firstInline = explicitInlineParagraphs.firstOrNull()

      if (firstPre != null && (firstInline == null || firstPre.groups.get(0)!!.range.first < firstInline.position)) {
        collected.add(LocatedExample(firstPre.groups.get(0)!!.range.first, sanitisePreBlock(firstPre.groupValues.get(1))))
      }

      for (block in preBlocks) {
        if (block == firstPre) continue
        val blockStart = block.groups.get(0)!!.range.first
        if (blockStart <= firstIdentifierPos) continue
        val precedingPMatch = P_TAG_REGEX.findAll(articleHtml.substring(0, blockStart)).lastOrNull() ?: continue
        if (precedingPMatch.groups.get(0)!!.range.first in inlineClaimedParagraphs) continue
        val precedingP = HTML_TAG_REGEX.replace(precedingPMatch.groupValues.get(1), "").lowercase().trim()
        if (EXTRA_EXAMPLE_IDENTIFIERS.any { precedingP.contains(it) }) {
          collected.add(LocatedExample(blockStart, sanitisePreBlock(block.groupValues.get(1))))
        }
      }

      for (ulMatch in UL_LIST_REGEX.findAll(articleHtml)) {
        val ulStart = ulMatch.groups.get(0)!!.range.first
        if (ulStart <= firstIdentifierPos) continue
        val precedingP = findImmediatePrecedingParagraph(articleHtml, ulStart) ?: continue
        if (EXTRA_EXAMPLE_IDENTIFIERS.any { precedingP.contains(it) }) {
          collectUlExamples(ulMatch, articleHtml, realInput, collected)
        }
      }
    }

    if (collected.isEmpty() && isPartOne && preBlocks.isNotEmpty()) {
      val fallbackPos = FALLBACK_IDENTIFIERS
        .mapNotNull { id -> lowerHtml.indexOf(id).takeIf { it >= 0 } }
        .minOrNull()

      val fallbackPre = fallbackPos?.let { pos ->
        preBlocks.firstOrNull { it.groups.get(0)!!.range.first > pos }
      } ?: preBlocks.singleOrNull()

      if (fallbackPre != null) {
        collected.add(LocatedExample(fallbackPre.groups.get(0)!!.range.first, sanitisePreBlock(fallbackPre.groupValues.get(1))))
      }
    }

    if (collected.isEmpty() && allowUlFallback) {
      val allowedIdentifiers = if (isPartOne) FALLBACK_IDENTIFIERS else PRIMARY_IDENTIFIERS
      for (ulMatch in UL_LIST_REGEX.findAll(articleHtml)) {
        val ulStart = ulMatch.groups.get(0)!!.range.first
        val precedingP = findImmediatePrecedingParagraph(articleHtml, ulStart) ?: continue
        if (allowedIdentifiers.any { precedingP.contains(it) }) {
          collectUlExamples(ulMatch, articleHtml, realInput, collected)
          if (collected.isNotEmpty()) break
        }
      }
    }

    return collected
      .sortedBy { it.position }
      .map { it.content }
      .filter { isCompatibleWithRealInput(it, realInput) }
      .distinct()
  }

  internal fun extractPartOneAnswer(partOneHtml: String): String? {
    val matches = EMPHASISED_CODE_REGEX.findAll(partOneHtml).toList()
    val lastMatch = matches.lastOrNull() ?: return null
    val rawAnswer = lastMatch.groupValues.get(1).ifEmpty { lastMatch.groupValues.get(2) }
    return sanitise(rawAnswer).trim()
  }

  private fun collectUlExamples(
    ulMatch: MatchResult,
    articleHtml: String,
    realInput: String?,
    collected: MutableList<LocatedExample>,
  ) {
    val ulStart = ulMatch.groups.get(0)!!.range.first
    val ulEnd = ulMatch.groups.get(0)!!.range.last
    val ulContent = ulMatch.groupValues.get(1)

    val items = LI_TAG_REGEX.findAll(ulContent).flatMap { liMatch ->
      val liInner = liMatch.groupValues.get(1)
      val multiMatch = MULTI_CODE_LI_REGEX.find(liInner)
      if (multiMatch != null) {
        listOf(
          sanitise(multiMatch.groupValues.get(1)).trimEnd('\n', '\r'),
          sanitise(multiMatch.groupValues.get(2)).trimEnd('\n', '\r'),
        )
      } else {
        CODE_TAG_REGEX.find(liInner)
          ?.let { listOf(sanitise(it.groupValues.get(1)).trimEnd('\n', '\r')) }
          ?: emptyList()
      }
    }.toList()

    if (items.isEmpty()) return

    val realLineCount = realInput?.trim()?.lines()?.count { it.isNotBlank() } ?: 1
    val afterUlText = HTML_TAG_REGEX.replace(articleHtml.substring(ulEnd), "").lowercase()
    val combinesLines = afterUlText.contains("above") ||
        afterUlText.contains("following the instructions") ||
        afterUlText.contains("total")

    if (realLineCount > 1 || combinesLines) {
      collected.add(LocatedExample(ulStart, items.joinToString("\n") + "\n"))
    } else {
      for ((idx, item) in items.withIndex()) {
        collected.add(LocatedExample(ulStart + idx, "$item\n"))
      }
    }
  }

  private fun isCompatibleWithRealInput(candidate: String, realInput: String?): Boolean {
    if (realInput.isNullOrBlank()) return true
    val realLines = realInput.trim().lines().filter { it.isNotBlank() }
    val candLines = candidate.trim().lines().filter { it.isNotBlank() }
    if (realLines.isEmpty() || candLines.isEmpty()) return false

    val realIsPureNumbers = realLines.all { line -> line.trim().all { it.isDigit() || it in " ,-+" } }
    if (realIsPureNumbers) {
      val candHasWords = candLines.any { line -> Regex("""[a-zA-Z]{3,}""").containsMatchIn(line) }
      if (candHasWords) return false
    }
    return true
  }

  private fun numberedExampleFile(primaryFile: File, index: Int): File {
    val baseName = primaryFile.nameWithoutExtension
    val ext = primaryFile.extension
    val numberedName = if (ext.isNotEmpty()) "$baseName-$index.$ext" else "$baseName-$index"
    return File(primaryFile.parentFile, numberedName)
  }

  private fun findImmediatePrecedingParagraph(html: String, blockStartIndex: Int): String? {
    val beforeBlock = html.substring(0, blockStartIndex)
    val lastPMatch = P_TAG_REGEX.findAll(beforeBlock).lastOrNull() ?: return null
    val between = html.substring(lastPMatch.groups.get(0)!!.range.last + 1, blockStartIndex)
    if (between.contains("<pre>") || between.contains("<ul>") || between.contains("</article>")) {
      return null
    }
    return HTML_TAG_REGEX.replace(lastPMatch.groupValues.get(1), "").lowercase().trim()
  }

  private fun sanitisePreBlock(raw: String): String {
    val cleaned = sanitise(raw)
    val withoutHeader = LEADING_LABEL_PREFIX.replaceFirst(cleaned, "")
    return AFTER_STEP_SPLIT.split(withoutHeader).first().trimEnd('\n', '\r') + "\n"
  }

  private fun sanitise(raw: String): String = HTML_TAG_REGEX.replace(raw, "")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&nbsp;", " ")
    .trimEnd('\n', '\r') + "\n"
}
