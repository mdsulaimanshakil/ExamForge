package com.examforge.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MarkdownServiceTest {

    private final MarkdownService service = new MarkdownService();

    @Test
    void rendersBoldAndInlineCode() {
        String html = service.render("**bold** and `code`");

        assertThat(html).contains("<strong>bold</strong>").contains("<code>code</code>");
    }

    @Test
    void rendersFencedCodeBlock() {
        String html = service.render("```java\nint x = 1;\n```");

        assertThat(html).contains("<pre>").contains("<code").contains("int x = 1;");
    }

    @Test
    void stripsScriptTagsCompletely() {
        String html = service.render("Hello <script>alert(1)</script> world");

        assertThat(html).doesNotContain("<script").doesNotContain("alert(1)").contains("Hello");
    }

    @Test
    void stripsEventHandlerAttributes() {
        String html = service.render("<p onclick=\"steal()\">click</p>");

        assertThat(html).doesNotContain("onclick").doesNotContain("steal").contains("click");
    }

    @Test
    void stripsJavascriptUrls() {
        String html = service.render("[x](javascript:alert(1))");

        assertThat(html).doesNotContain("javascript:");
    }

    @Test
    void addsSafeRelToLinks() {
        String html = service.render("[docs](https://example.com)");

        assertThat(html).contains("href=\"https://example.com\"").contains("rel=\"noopener noreferrer nofollow\"");
    }

    @Test
    void nullAndBlankRenderEmpty() {
        assertThat(service.render(null)).isEmpty();
        assertThat(service.render("   ")).isEmpty();
    }
}
