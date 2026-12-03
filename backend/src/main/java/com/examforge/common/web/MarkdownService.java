package com.examforge.common.web;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;

/**
 * Renders user-authored Markdown (question prompts, explanations, instructions) to HTML that is
 * safe to output unescaped from a Thymeleaf template ({@code th:utext}).
 *
 * <p>Pipeline: CommonMark parse/render, then Jsoup whitelist sanitising. Scripts, event handler
 * attributes ({@code onclick}, ...) and {@code javascript:} URLs are always removed.
 */
@Service
public class MarkdownService {

    private static final Parser PARSER = Parser.builder().build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().build();
    private static final Document.OutputSettings OUTPUT_SETTINGS = new Document.OutputSettings().prettyPrint(false);

    private static final Safelist SAFELIST = Safelist.relaxed()
            .addAttributes("pre", "class")
            .addAttributes("code", "class")
            .addAttributes("span", "class")
            .addEnforcedAttribute("a", "rel", "noopener noreferrer nofollow");

    /** Converts Markdown to sanitised HTML. Null or blank input yields an empty string. */
    public String render(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        Node document = PARSER.parse(markdown);
        String html = RENDERER.render(document);
        return Jsoup.clean(html, "", SAFELIST, OUTPUT_SETTINGS);
    }
}
