/*
 * Copyright 2025 Jason Monk
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Originally based on CodeMirror 6 by Marijn Haverbeke, licensed under MIT.
 * See NOTICE file for details.
 */
package com.monkopedia.kodemirror.lang.markdown

import com.monkopedia.kodemirror.autocomplete.Completion
import com.monkopedia.kodemirror.autocomplete.CompletionContext
import com.monkopedia.kodemirror.autocomplete.CompletionResult
import com.monkopedia.kodemirror.autocomplete.CompletionSource
import com.monkopedia.kodemirror.lang.html.html
import com.monkopedia.kodemirror.lang.html.htmlCompletionSource
import com.monkopedia.kodemirror.lang.html.htmlLanguage
import com.monkopedia.kodemirror.language.LRLanguage
import com.monkopedia.kodemirror.language.Language
import com.monkopedia.kodemirror.language.LanguageDescription
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.syntaxTree
import com.monkopedia.kodemirror.lezer.common.IterateSpec
import com.monkopedia.kodemirror.lezer.common.Parser
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.lezer.lr.LRParser
import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import com.monkopedia.kodemirror.lezer.markdown.MarkdownExtension
import com.monkopedia.kodemirror.lezer.markdown.MarkdownParser
import com.monkopedia.kodemirror.lezer.markdown.ParseCodeConfig
import com.monkopedia.kodemirror.lezer.markdown.markdownExtensionOf
import com.monkopedia.kodemirror.lezer.markdown.parseCode
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.Prec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.jsRegex
import com.monkopedia.kodemirror.state.languageData
import com.monkopedia.kodemirror.view.KeyBinding
import com.monkopedia.kodemirror.view.clipboardPaste
import com.monkopedia.kodemirror.view.keymap
import com.monkopedia.kodemirror.view.pasteHandlers

val markdownKeymap: List<KeyBinding> = listOf(
    KeyBinding(key = "Enter", run = insertNewlineContinueMarkup),
    KeyBinding(key = "Backspace", run = deleteMarkupBackward)
)

/**
 * Upstream's `htmlNoMatch`, `html({matchClosingTags: false})`: HTML whose close tags need not
 * match their open tags, since an HTML block or inline tag in Markdown is usually a fragment.
 */
private val htmlNoMatch: LanguageSupport by lazy {
    LanguageSupport(
        LRLanguage.define(
            (htmlLanguage.parser as LRParser).configure(ParserConfig(dialect = "noMatch")),
            name = "html"
        ),
        html().support
    )
}

/**
 * Options for [markdown], mirroring upstream `@codemirror/lang-markdown`'s `markdown(config)`.
 *
 * @param defaultCodeLanguage The language fenced code blocks without a recognised info string
 *   are parsed with.
 * @param codeLanguages Picks the language for a fenced code block from its info string (cut at
 *   its first whitespace). Takes precedence over [codeLanguageDescriptions].
 * @param htmlTagLanguage The language HTML blocks and inline tags are parsed with, and whose
 *   support extensions are included. Defaults to HTML without close-tag matching.
 * @param codeLanguageDescriptions Upstream's `codeLanguages` as a `LanguageDescription` list: an
 *   info string is matched with [LanguageDescription.matchLanguageName] (fuzzy), and the matched
 *   description is loaded the first time a code block needs it.
 * @param defaultCodeLanguageSupport Upstream's `defaultCodeLanguage` given as a
 *   [LanguageSupport]: its language is the default code language, and its support extensions are
 *   included. Takes precedence over [defaultCodeLanguage].
 * @param completeHTMLTags Whether to complete HTML tags (after `<`) in Markdown text, through the
 *   `autocomplete` language data. Defaults to true, as upstream.
 * @param pasteURLAsLink Whether to include [pasteURLAsLink]. Defaults to true, as upstream.
 */
data class MarkdownSupportConfig(
    val defaultCodeLanguage: Language? = null,
    val codeLanguages: ((info: String) -> Language?)? = null,
    val addKeymap: Boolean = true,
    val base: Language = commonmarkLanguage,
    val extensions: MarkdownExtension? = null,
    val htmlTagLanguage: LanguageSupport? = null,
    val codeLanguageDescriptions: List<LanguageDescription>? = null,
    val defaultCodeLanguageSupport: LanguageSupport? = null,
    val completeHTMLTags: Boolean = true,
    val pasteURLAsLink: Boolean = true
) {
    /** The 0.3.x constructor, kept for binary compatibility. */
    @Deprecated("Binary compatibility with 0.3.x", level = DeprecationLevel.HIDDEN)
    constructor(
        defaultCodeLanguage: Language? = null,
        codeLanguages: ((info: String) -> Language?)? = null,
        addKeymap: Boolean = true,
        base: Language = commonmarkLanguage,
        extensions: MarkdownExtension? = null
    ) : this(defaultCodeLanguage, codeLanguages, addKeymap, base, extensions, null)

    /** The 0.3.x `copy`, kept for binary compatibility. It keeps the newer fields. */
    @Deprecated("Binary compatibility with 0.3.x", level = DeprecationLevel.HIDDEN)
    fun copy(
        defaultCodeLanguage: Language? = this.defaultCodeLanguage,
        codeLanguages: ((info: String) -> Language?)? = this.codeLanguages,
        addKeymap: Boolean = this.addKeymap,
        base: Language = this.base,
        extensions: MarkdownExtension? = this.extensions
    ): MarkdownSupportConfig = copy(
        defaultCodeLanguage = defaultCodeLanguage,
        codeLanguages = codeLanguages,
        addKeymap = addKeymap,
        base = base,
        extensions = extensions,
        htmlTagLanguage = htmlTagLanguage
    )
}

private val leadingNonSpace = Regex("""^\S*""")

/**
 * Upstream's `getCodeParser`: the info string is cut at its first whitespace before
 * [languages] (or else [descriptions]) is asked, and anything not found falls back to
 * [defaultLanguage]. Upstream returns a skipping parser for a description that is not loaded yet
 * and reparses once it loads; the port's [LanguageDescription.load] is synchronous, so the
 * description is loaded (once) and its parser used directly, which is upstream's result after
 * the reparse.
 */
private fun getCodeParser(
    languages: ((String) -> Language?)?,
    descriptions: List<LanguageDescription>?,
    defaultLanguage: Language?
): (String) -> Parser? {
    val loaded = mutableMapOf<LanguageDescription, LanguageSupport?>()
    return { info ->
        var found: Parser? = null
        if (info.isNotEmpty()) {
            val name = leadingNonSpace.find(info)?.value ?: ""
            if (languages != null) {
                found = languages(name)?.parser
            } else if (descriptions != null) {
                val desc = LanguageDescription.matchLanguageName(descriptions, name, fuzzy = true)
                if (desc != null) {
                    found = loaded.getOrPut(desc) { desc.load?.invoke() }?.language?.parser
                }
            }
        }
        found ?: defaultLanguage?.parser
    }
}

/**
 * Upstream's `htmlTagCompletion`: after `<` and tag-name characters in Markdown text (not in
 * code, HTML comments, processing instructions, links or images), offer HTML's tag completions.
 */
private val htmlTagCompletion: CompletionSource = { context ->
    val state = context.state
    val pos = context.pos.value
    val m = htmlTagBefore.find(state.sliceDoc(DocPos(maxOf(0, pos - 25)), DocPos(pos)))
    if (m == null) {
        null
    } else {
        var tree: SyntaxNode? = syntaxTree(state).resolveInner(pos, -1)
        var blocked = false
        while (tree != null && !tree.type.isTop) {
            if (tree.name in htmlTagCompletionBlockers) {
                blocked = true
                break
            }
            tree = tree.parent
        }
        if (blocked) {
            null
        } else {
            CompletionResult(
                from = DocPos(pos - m.value.length),
                to = DocPos(pos),
                options = htmlTagCompletions,
                validFor = htmlTagValidFor
            )
        }
    }
}

private val htmlTagCompletionBlockers = setOf(
    "CodeBlock",
    "FencedCode",
    "ProcessingInstructionBlock",
    "CommentBlock",
    "Link",
    "Image"
)

private val htmlTagBefore = jsRegex("<[:\\-\\.\\w\\u00b7-\\uffff]*$")
private val htmlTagValidFor = jsRegex("^<[:\\-\\.\\w\\u00b7-\\uffff]*$")

/** Upstream's `htmlTagCompletions`: HTML's completions for an empty document at 0, explicit. */
private val htmlTagCompletions: List<Completion> by lazy {
    htmlCompletionSource(
        CompletionContext(
            EditorState.create(EditorStateConfig(extensions = htmlNoMatch.extension)),
            DocPos(0),
            true
        )
    )?.options ?: emptyList()
}

/**
 * Upstream's `lang.data.of({autocomplete: htmlTagCompletion})`: offered only where the Markdown
 * language is the innermost one, so nested code and HTML regions do not get it.
 */
private fun htmlTagCompletionData(parser: MarkdownParser): Extension =
    languageData.of { state, pos, side ->
        var node: SyntaxNode? = syntaxTree(state).resolveInner(pos.value, side)
        while (node != null && !node.type.isTop) node = node.parent
        val top = node?.type
        if (top != null && parser.nodeSet.types.getOrNull(top.id) === top) {
            listOf(mapOf("autocomplete" to htmlTagCompletion))
        } else {
            emptyList()
        }
    }

fun markdown(config: MarkdownSupportConfig = MarkdownSupportConfig()): LanguageSupport {
    val parser = config.base.parser
    require(parser is MarkdownParser) {
        "Base parser provided to `markdown` should be a Markdown parser"
    }

    val extensions = mutableListOf<MarkdownExtension>()
    if (config.extensions != null) extensions.add(config.extensions)

    val htmlTagLanguage = config.htmlTagLanguage ?: htmlNoMatch
    val support = mutableListOf<Extension>()
    htmlTagLanguage.support?.let { support.add(it) }
    support.add(headerIndent)
    if (config.pasteURLAsLink) support.add(pasteURLAsLink)

    val defaultCode = config.defaultCodeLanguageSupport?.let { sup ->
        sup.support?.let { support.add(it) }
        sup.language
    } ?: config.defaultCodeLanguage
    val languages = config.codeLanguages
    val descriptions = config.codeLanguageDescriptions
    val codeParser: ((String) -> Parser?)? =
        if (languages != null || descriptions != null || defaultCode != null) {
            getCodeParser(languages, descriptions, defaultCode)
        } else {
            null
        }

    extensions.add(
        parseCode(
            ParseCodeConfig(codeParser = codeParser, htmlParser = htmlTagLanguage.language.parser)
        )
    )

    if (config.addKeymap) {
        support.add(Prec.high(keymap.of(markdownKeymap)))
    }

    val allExtensions = if (extensions.size == 1) {
        extensions[0]
    } else {
        markdownExtensionOf(*extensions.toTypedArray())
    }

    val configured = parser.configure(allExtensions)
    val lang = mkLang(configured)
    if (config.completeHTMLTags) support.add(htmlTagCompletionData(configured))
    return LanguageSupport(lang, ExtensionList(support))
}

private val pastedURL = jsRegex("^(https?://|mailto:|xmpp:|www\\.)")
private val nonPlainText =
    jsRegex(
        "code|horizontalrule|html|link|comment|processing|escape|entity|image|mark|url",
        RegexOption.IGNORE_CASE
    )

/**
 * Upstream's `pasteURLAsLink`: pasting a URL (`http(s)://`, `mailto:`, `xmpp:` or `www.`) over a
 * non-empty selection of plain Markdown text wraps the selection as `[selection](url)`, with
 * `https://` added before a `www.` URL. The selection must not start or end inside a syntax node
 * and must not be inside code, HTML, links, images, comments and similar constructs.
 *
 * Installed through the :view [pasteHandlers] facet, so it applies to pastes that go through
 * [clipboardPaste].
 */
val pasteURLAsLink: Extension = pasteHandlers.of { view, pasted ->
    val main = view.state.selection.main
    var link = pasted
    if (main.empty || !pastedURL.containsMatchIn(link)) return@of false
    if (link.startsWith("www.")) link = "https://$link"
    if (!markdownActiveAt(view.state, main.from.value, 1)) return@of false
    var crossesNode = false
    syntaxTree(view.state).iterate(
        IterateSpec(
            from = main.from.value,
            to = main.to.value,
            enter = { node ->
                if (node.from > main.from.value ||
                    nonPlainText.containsMatchIn(node.name)
                ) {
                    crossesNode = true
                }
                null
            },
            leave = { node -> if (node.to < main.to.value) crossesNode = true }
        )
    )
    if (crossesNode) return@of false
    view.dispatch(
        TransactionSpec(
            changes = ChangeSpec.Multi(
                listOf(
                    ChangeSpec.Single(main.from, insert = InsertContent.StringContent("[")),
                    ChangeSpec.Single(main.to, insert = InsertContent.StringContent("]($link)"))
                )
            ),
            userEvent = "input.paste",
            scrollIntoView = true
        )
    )
    true
}
