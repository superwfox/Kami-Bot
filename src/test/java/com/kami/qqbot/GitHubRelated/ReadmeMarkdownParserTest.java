package com.kami.qqbot.GitHubRelated;

import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.Align;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.Block;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.BlockKind;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.InlineRun;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.RunKind;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReadmeMarkdownParserTest {

    @Test
    void extractsAndResolvesPictureAndFloatRightAssets() {
        String md = """
                <p align="right">
                  <strong>EN</strong>
                  &nbsp;/&nbsp;
                  <a href="./README.zh-CN.md">中文</a>
                </p>

                <img align="right" width="47%" src="./assets/titan.webp" alt="Titan" />

                <picture>
                  <source media="(prefers-color-scheme: dark)" srcset="./assets/wordmark-dark.svg" />
                  <source media="(prefers-color-scheme: light)" srcset="./assets/wordmark-light.svg" />
                  <img width="48%" src="./assets/wordmark-light.svg" alt="SUDARK" />
                </picture>

                `T-01 / CREATE`

                [**Repository →**](https://github.com/superwfox/minecraft-dev)

                <br clear="right" />
                """;

        List<String> urls = ReadmeMarkdownParser.extractMediaUrls(md, "superwfox", "superwfox", "main");
        assertEquals(List.of(
                "https://raw.githubusercontent.com/superwfox/superwfox/main/assets/titan.webp",
                "https://raw.githubusercontent.com/superwfox/superwfox/main/assets/wordmark-light.svg",
                "https://raw.githubusercontent.com/superwfox/superwfox/main/assets/wordmark-dark.svg"
        ), urls);

        List<Block> blocks = ReadmeMarkdownParser.parse(md, "superwfox", "superwfox", "main");
        assertTrue(blocks.stream().anyMatch(b -> b.kind == BlockKind.TEXT && b.align == Align.RIGHT));
        assertTrue(blocks.stream().anyMatch(b -> b.kind == BlockKind.FLOAT_RIGHT
                && "https://raw.githubusercontent.com/superwfox/superwfox/main/assets/titan.webp".equals(b.media.fallbackUrl)
                && Math.abs(b.media.widthPercent - 0.47f) < 0.01f));
        assertTrue(blocks.stream().anyMatch(b -> b.kind == BlockKind.IMAGE
                && b.media.darkUrl.endsWith("wordmark-dark.svg")
                && b.media.lightUrl.endsWith("wordmark-light.svg")));
        assertTrue(blocks.stream().anyMatch(b -> b.kind == BlockKind.CLEAR_FLOAT));
    }

    @Test
    void decodesSvgWithJsvg() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 80\">"
                + "<rect x=\"0\" y=\"0\" width=\"200\" height=\"80\" fill=\"#00cbd6\"/></svg>";
        ReadmeMedia media = ReadmeMedia.decode(svg.getBytes(StandardCharsets.UTF_8), "https://example.com/a.svg", "image/svg+xml");
        assertNotNull(media);
        assertTrue(media.isVector());
        assertEquals(200f, media.width(), 0.1f);
        assertEquals(80f, media.height(), 0.1f);
    }

    @Test
    void resolvesReferenceBadgesNestedBoldLinksCalloutsAndOrderedLists() {
        String md = """
                [![Node.js 18+](https://img.shields.io/badge/Node.js-18%2B-brightgreen)][node] [![npm]][npm-link]

                ![Demo](./demo.gif)

                > [!NOTE]
                > **Learn more in the [official documentation](https://code.claude.com/docs/en/overview).**

                1. Install Node.js 18+
                2. Run `npm install -g @anthropic-ai/claude-code`

                [node]: https://nodejs.org
                [npm]: https://img.shields.io/npm/v/@anthropic-ai/claude-code.svg
                [npm-link]: https://www.npmjs.com/package/@anthropic-ai/claude-code
                """;

        List<String> urls = ReadmeMarkdownParser.extractMediaUrls(md, "anthropics", "claude-code", "main");
        assertEquals(List.of(
                "https://img.shields.io/badge/Node.js-18%2B-brightgreen",
                "https://img.shields.io/npm/v/@anthropic-ai/claude-code.svg",
                "https://raw.githubusercontent.com/anthropics/claude-code/main/demo.gif"
        ), urls);

        List<Block> blocks = ReadmeMarkdownParser.parse(md, "anthropics", "claude-code", "main");
        Block badgeRow = blocks.stream().filter(b -> b.kind == BlockKind.IMAGE_ROW).findFirst().orElse(null);
        assertNotNull(badgeRow);
        assertEquals(2, badgeRow.mediaRow.size());

        Block demoImg = blocks.stream().filter(b -> b.kind == BlockKind.IMAGE).findFirst().orElse(null);
        assertNotNull(demoImg);
        assertEquals("https://raw.githubusercontent.com/anthropics/claude-code/main/demo.gif", demoImg.media.fallbackUrl);

        Block noteQuote = blocks.stream().filter(b -> b.kind == BlockKind.QUOTE).findFirst().orElse(null);
        assertNotNull(noteQuote);
        assertEquals("NOTE", noteQuote.calloutTag);
        assertTrue(noteQuote.runs.stream().anyMatch(r -> r.kind == RunKind.LINK && r.text.equals("official documentation")));
        assertTrue(noteQuote.runs.stream().noneMatch(r -> r.text.contains("[!NOTE]") || r.text.contains("](")));

        List<Block> listItems = blocks.stream().filter(b -> b.kind == BlockKind.LIST).toList();
        assertEquals(2, listItems.size());
        assertEquals("1.", listItems.get(0).listMarker);
        assertEquals("2.", listItems.get(1).listMarker);

        assertTrue(blocks.stream().noneMatch(b -> b.runs.stream().anyMatch(r -> r.text.contains("[npm-link]:"))));
    }
}
