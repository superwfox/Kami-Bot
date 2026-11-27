package com.kami.qqbot.GitHubRelated;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析 GitHub README 中的 Markdown 与排版 HTML（含 picture 主题图、右浮动图、徽章行、引用定义、Callout 块与嵌套行内样式）。 */
public final class ReadmeMarkdownParser {

    public enum BlockKind {
        H1, H2, H3, CODE, QUOTE, LIST, RULE, TEXT, IMAGE, IMAGE_ROW, FLOAT_RIGHT, CLEAR_FLOAT
    }

    public enum Align {
        LEFT, CENTER, RIGHT
    }

    public enum RunKind {
        TEXT, BOLD, CODE_CHIP, LINK
    }

    public static final class InlineRun {
        public final RunKind kind;
        public final String text;

        public InlineRun(RunKind kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    public static final class MediaSpec {
        public final String lightUrl;
        public final String darkUrl;
        public final String fallbackUrl;
        public final String alt;
        public final Float widthPercent;
        public final Integer widthPx;

        public MediaSpec(String lightUrl, String darkUrl, String fallbackUrl, String alt,
                         Float widthPercent, Integer widthPx) {
            this.lightUrl = lightUrl;
            this.darkUrl = darkUrl;
            this.fallbackUrl = fallbackUrl;
            this.alt = alt;
            this.widthPercent = widthPercent;
            this.widthPx = widthPx;
        }

        public String urlForTheme(boolean dark) {
            if (dark && darkUrl != null && !darkUrl.isBlank()) return darkUrl;
            if (!dark && lightUrl != null && !lightUrl.isBlank()) return lightUrl;
            return fallbackUrl != null && !fallbackUrl.isBlank() ? fallbackUrl : (darkUrl != null ? darkUrl : lightUrl);
        }
    }

    public static final class Block {
        public final BlockKind kind;
        public final Align align;
        public final List<InlineRun> runs;
        public final List<String> codeLines;
        public final MediaSpec media;
        public final List<MediaSpec> mediaRow;
        public final String listMarker;
        public final String calloutTag;

        public Block(BlockKind kind, Align align, List<InlineRun> runs, List<String> codeLines, MediaSpec media) {
            this(kind, align, runs, codeLines, media, List.of(), null, null);
        }

        public Block(BlockKind kind, Align align, List<InlineRun> runs, List<String> codeLines,
                     MediaSpec media, List<MediaSpec> mediaRow, String listMarker, String calloutTag) {
            this.kind = kind;
            this.align = align;
            this.runs = runs;
            this.codeLines = codeLines;
            this.media = media;
            this.mediaRow = mediaRow;
            this.listMarker = listMarker;
            this.calloutTag = calloutTag;
        }
    }

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern PICTURE_TAG = Pattern.compile("<picture\\b[^>]*>(.*?)</picture>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern SOURCE_TAG = Pattern.compile("<source\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern IMG_TAG = Pattern.compile("<img\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALIGN_BLOCK_TAG = Pattern.compile(
            "<(p|div)\\b([^>]*\\balign\\s*=\\s*[\"']?(left|center|right)[\"']?[^>]*)>(.*?)</\\1>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern BR_CLEAR_TAG = Pattern.compile(
            "<br\\b[^>]*\\bclear\\s*=\\s*[\"']?(?:right|left|all|both)[\"']?[^>]*/?>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REF_DEF_LINE = Pattern.compile(
            "^\\[([^\\]]+)\\]:\\s*<?([^\\s>]+)>?(?:\\s+(?:\"[^\"]*\"|'[^']*'|\\([^)]*\\)))?\\s*$");
    private static final Pattern LINKED_INLINE_IMG = Pattern.compile(
            "\\[\\s*!\\[([^\\]]*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)\\s*\\](?:\\([^)]*\\)|\\s*\\[[^\\]]*\\])");
    private static final Pattern LINKED_REF_IMG_FULL = Pattern.compile(
            "\\[\\s*!\\[([^\\]]*)\\]\\[([^\\]]*)\\]\\s*\\](?:\\([^)]*\\)|\\[[^\\]]*\\])?");
    private static final Pattern LINKED_SHORTCUT_IMG = Pattern.compile(
            "\\[\\s*!\\[([^\\]]+)\\]\\s*\\](?:\\([^)]*\\)|\\[[^\\]]*\\])");
    private static final Pattern MD_REF_IMG = Pattern.compile("!\\[([^\\]]*)\\]\\[([^\\]]*)\\]");
    private static final Pattern MD_IMAGE = Pattern.compile("!\\[([^\\]]*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)");
    private static final Pattern MD_REF_LINK = Pattern.compile("\\[([^\\]]+)\\]\\[([^\\]]*)\\]");
    private static final Pattern HTML_HEADING = Pattern.compile("<h([1-6])\\b[^>]*>(.*?)</h\\1>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_LIST_ITEM = Pattern.compile("<li\\b[^>]*>(.*?)</li>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_BR = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_HR = Pattern.compile("<hr\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_CELL_END = Pattern.compile("</t[hd]\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_BLOCK_END = Pattern.compile("</?(?:p|div|tr|blockquote|section|header|footer|pre|ul|ol|table|thead|tbody)\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_LINK = Pattern.compile("<a\\b[^>]*>(.*?)</a>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_STRONG = Pattern.compile("<(?:strong|b)\\b[^>]*>(.*?)</(?:strong|b)>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_CODE = Pattern.compile("<code\\b[^>]*>(.*?)</code>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_ANY_TAG = Pattern.compile(
            "</?(?:a|abbr|b|big|blockquote|br|caption|center|code|dd|del|details|div|dl|dt|em|"
                    + "figcaption|figure|font|footer|h[1-6]|head|header|hr|i|img|ins|kbd|li|main|"
                    + "mark|nav|ol|p|picture|pre|q|rp|rt|ruby|s|samp|section|small|source|span|"
                    + "strike|strong|sub|summary|sup|table|tbody|td|tfoot|th|thead|tr|tt|u|ul|var|video)"
                    + "(?:\\s+[^>]*)?/?>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ORDERED_LIST = Pattern.compile("^(\\d+\\.)\\s+(.*)$");
    private static final Pattern TABLE_SEP = Pattern.compile("^\\|?(?:\\s*:?-+:?\\s*\\|)+\\s*:?-+:?\\s*\\|?$");
    private static final Pattern CALLOUT_MARKER = Pattern.compile("^\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern INLINE_TOKEN = Pattern.compile(
            "`([^`]+)`|\\[([^\\]]+)\\]\\(([^)]+)\\)|\\*\\*(.+?)\\*\\*");
    private static final Pattern ATTR_PATTERN = Pattern.compile(
            "([a-zA-Z_:][a-zA-Z0-9_.:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>/]+))");

    private static final String TOKEN_PREFIX = "@@KAMI_TOK_";
    private static final String TOKEN_SUFFIX = "@@";

    private ReadmeMarkdownParser() {}

    /** 提取 README 中全部引用的图片/SVG 地址（含 picture 的明暗双源及徽章图），按出现顺序去重。 */
    public static List<String> extractMediaUrls(String rawReadme, String owner, String repo, String defaultBranch) {
        if (rawReadme == null || rawReadme.isBlank()) return List.of();
        List<Block> blocks = parse(rawReadme, owner, repo, defaultBranch);
        Set<String> urls = new LinkedHashSet<>();
        for (Block b : blocks) {
            if (b.media != null) {
                addMediaSpecUrls(urls, b.media);
            }
            for (MediaSpec m : b.mediaRow) {
                addMediaSpecUrls(urls, m);
            }
        }
        return List.copyOf(urls);
    }

    private static void addMediaSpecUrls(Set<String> urls, MediaSpec m) {
        addIfValid(urls, m.lightUrl);
        addIfValid(urls, m.darkUrl);
        addIfValid(urls, m.fallbackUrl);
    }

    private static void addIfValid(Set<String> urls, String u) {
        if (u != null && !u.isBlank() && !isTrackerUrl(u)) {
            urls.add(u);
        }
    }

    public static List<Block> parse(String rawReadme, String owner, String repo, String defaultBranch) {
        if (rawReadme == null || rawReadme.isBlank()) return List.of();
        String normalized = rawReadme.replace("\r\n", "\n").replace('\r', '\n');
        normalized = HTML_COMMENT.matcher(normalized).replaceAll("");

        // 0. 收集 Markdown 引用链接/图片定义（跳过围栏代码块）
        Map<String, String> refDefs = new LinkedHashMap<>();
        String text = collectReferenceDefinitions(normalized, refDefs);

        List<Block> placeholders = new ArrayList<>();

        // 1. 提取 <picture>（带亮暗 <source>）
        text = replacePictures(text, owner, repo, defaultBranch, placeholders);
        // 2. 提取独立 <img ...>（含 align="right" 浮动图）
        text = replaceStandaloneImgs(text, owner, repo, defaultBranch, placeholders);
        // 3. 提取 <br clear="right|all" />
        text = replaceClearBreaks(text, placeholders);
        // 4. 提取对齐段落 <p align="..."> / <div align="...">
        text = replaceAlignedBlocks(text, placeholders, refDefs);

        // 5. 常规 HTML 排版标签转 Markdown，并展开引用式徽章/图片/链接
        text = expandMarkdownImageLinks(text, owner, repo, defaultBranch, refDefs);
        text = expandReferenceLinks(text, refDefs);
        text = HTML_BR.matcher(text).replaceAll("\n");
        text = HTML_HR.matcher(text).replaceAll("\n---\n");
        text = HTML_HEADING.matcher(text).replaceAll("\n## $2\n");
        text = HTML_LIST_ITEM.matcher(text).replaceAll("\n- $1\n");
        text = HTML_CELL_END.matcher(text).replaceAll(" | ");
        text = HTML_STRONG.matcher(text).replaceAll("**$1**");
        text = HTML_CODE.matcher(text).replaceAll("`$1`");
        text = HTML_LINK.matcher(text).replaceAll("[$1](https://github.com)");
        text = HTML_BLOCK_END.matcher(text).replaceAll("\n");
        text = HTML_ANY_TAG.matcher(text).replaceAll("");
        text = decodeHtmlEntities(text);

        List<Block> out = new ArrayList<>();
        List<String> paragraph = new ArrayList<>();
        List<String> quoteLines = new ArrayList<>();
        List<String> codeLines = new ArrayList<>();
        boolean inCode = false;

        for (String rawLine : text.split("\n", -1)) {
            String trimmed = rawLine.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                flushParagraph(out, paragraph);
                flushQuote(out, quoteLines);
                if (!inCode) {
                    inCode = true;
                    codeLines.clear();
                } else {
                    if (!codeLines.isEmpty()) {
                        out.add(new Block(BlockKind.CODE, Align.LEFT, List.of(), List.copyOf(codeLines), null));
                    }
                    inCode = false;
                    codeLines.clear();
                }
                continue;
            }
            if (inCode) {
                String line = rawLine.replace('\t', ' ');
                if (!line.isBlank() || !codeLines.isEmpty()) codeLines.add(line);
                continue;
            }

            if (trimmed.isEmpty()) {
                flushParagraph(out, paragraph);
                flushQuote(out, quoteLines);
                continue;
            }

            if (trimmed.startsWith(">")) {
                flushParagraph(out, paragraph);
                String quote = trimmed.replaceFirst("^>+\\s*", "");
                if (!quote.isEmpty()) quoteLines.add(quote);
                continue;
            }
            flushQuote(out, quoteLines);

            // 检查是否整行仅由 1 个或多个 Markdown 图片组成（如双徽章行）
            List<MediaSpec> inlineImages = tryParseImageOnlyLine(trimmed, owner, repo, defaultBranch);
            if (inlineImages != null && !inlineImages.isEmpty()) {
                flushParagraph(out, paragraph);
                if (inlineImages.size() == 1) {
                    out.add(new Block(BlockKind.IMAGE, Align.LEFT, List.of(), List.of(), inlineImages.get(0)));
                } else {
                    out.add(new Block(BlockKind.IMAGE_ROW, Align.LEFT, List.of(), List.of(),
                            null, List.copyOf(inlineImages), null, null));
                }
                continue;
            }

            if (trimmed.contains(TOKEN_PREFIX)) {
                flushParagraph(out, paragraph);
                emitLineWithPlaceholders(trimmed, placeholders, out);
                continue;
            }

            if (TABLE_SEP.matcher(trimmed).matches()) continue;

            if (trimmed.equals("---") || trimmed.equals("***") || trimmed.equals("___")) {
                flushParagraph(out, paragraph);
                out.add(new Block(BlockKind.RULE, Align.LEFT, List.of(), List.of(), null));
                continue;
            }

            if (trimmed.startsWith("#")) {
                flushParagraph(out, paragraph);
                int level = 0;
                while (level < trimmed.length() && trimmed.charAt(level) == '#') level++;
                String heading = trimmed.substring(level).trim();
                if (!heading.isEmpty()) {
                    BlockKind hk = level == 1 ? BlockKind.H1 : level == 2 ? BlockKind.H2 : BlockKind.H3;
                    out.add(new Block(hk, Align.LEFT, parseInlineRuns(heading), List.of(), null));
                }
                continue;
            }

            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                flushParagraph(out, paragraph);
                String item = trimmed.substring(2).trim();
                if (!item.isEmpty()) {
                    out.add(new Block(BlockKind.LIST, Align.LEFT, parseInlineRuns(item), List.of(), null));
                }
                continue;
            }

            Matcher ol = ORDERED_LIST.matcher(trimmed);
            if (ol.matches()) {
                flushParagraph(out, paragraph);
                String marker = ol.group(1);
                String item = ol.group(2).trim();
                if (!item.isEmpty()) {
                    out.add(new Block(BlockKind.LIST, Align.LEFT, parseInlineRuns(item), List.of(),
                            null, List.of(), marker, null));
                }
                continue;
            }

            if (trimmed.startsWith("|") && trimmed.endsWith("|")) {
                flushParagraph(out, paragraph);
                String row = trimmed.substring(1, trimmed.length() - 1).replace("|", " · ").trim();
                if (!row.isEmpty()) {
                    out.add(new Block(BlockKind.TEXT, Align.LEFT, parseInlineRuns(row), List.of(), null));
                }
                continue;
            }

            if (rawLine.endsWith("  ") && !trimmed.isEmpty()) {
                paragraph.add(trimmed);
                flushParagraph(out, paragraph);
                continue;
            }
            paragraph.add(trimmed);
        }
        flushParagraph(out, paragraph);
        flushQuote(out, quoteLines);
        if (inCode && !codeLines.isEmpty()) {
            out.add(new Block(BlockKind.CODE, Align.LEFT, List.of(), List.copyOf(codeLines), null));
        }
        return out;
    }

    private static String collectReferenceDefinitions(String text, Map<String, String> refDefs) {
        StringBuilder kept = new StringBuilder(text.length());
        boolean inCode = false;
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCode = !inCode;
            } else if (!inCode) {
                Matcher def = REF_DEF_LINE.matcher(trimmed);
                if (def.matches()) {
                    refDefs.put(def.group(1).trim().toLowerCase(Locale.ROOT), def.group(2).trim());
                    continue;
                }
            }
            if (kept.length() > 0) kept.append('\n');
            kept.append(line);
        }
        return kept.toString();
    }

    /** 将 [![alt](img)](link)、[![id]](link)、![alt][id] 规范化为 ![alt](imgUrl)。 */
    private static String expandMarkdownImageLinks(String text, String owner, String repo, String branch,
                                                   Map<String, String> refDefs) {
        StringBuilder out = new StringBuilder(text.length());
        boolean inCode = false;
        for (String line : text.split("\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCode = !inCode;
            } else if (!inCode) {
                // 1. [![alt](imgUrl)](linkUrl) -> ![alt](imgUrl)
                line = LINKED_INLINE_IMG.matcher(line).replaceAll("![$1]($2)");
                // 2. [![alt][refId]](linkUrl)
                line = replaceRefImages(LINKED_REF_IMG_FULL, line, refDefs, true);
                // 3. [![shortcutId]](linkUrl)
                line = replaceShortcutRefImages(line, refDefs);
                // 4. ![alt][refId]
                line = replaceRefImages(MD_REF_IMG, line, refDefs, true);
            }
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private static String replaceRefImages(Pattern p, String line, Map<String, String> refDefs, boolean isImage) {
        Matcher m = p.matcher(line);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String altOrText = m.group(1);
            String refId = m.group(2).trim();
            String key = (refId.isEmpty() ? altOrText : refId).trim().toLowerCase(Locale.ROOT);
            String resolved = refDefs.get(key);
            String rep = resolved != null
                    ? (isImage ? "![" + altOrText + "](" + resolved + ")" : "[" + altOrText + "](" + resolved + ")")
                    : altOrText;
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String replaceShortcutRefImages(String line, Map<String, String> refDefs) {
        Matcher m = LINKED_SHORTCUT_IMG.matcher(line);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String id = m.group(1).trim();
            String resolved = refDefs.get(id.toLowerCase(Locale.ROOT));
            String rep = resolved != null ? "![" + id + "](" + resolved + ")" : "[" + id + "]";
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String expandReferenceLinks(String text, Map<String, String> refDefs) {
        if (refDefs.isEmpty()) return text;
        StringBuilder out = new StringBuilder(text.length());
        boolean inCode = false;
        for (String line : text.split("\n", -1)) {
            if (line.trim().startsWith("```") || line.trim().startsWith("~~~")) {
                inCode = !inCode;
            } else if (!inCode) {
                line = replaceRefImages(MD_REF_LINK, line, refDefs, false);
            }
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    private static List<MediaSpec> tryParseImageOnlyLine(String trimmed, String owner, String repo, String branch) {
        Matcher m = MD_IMAGE.matcher(trimmed);
        List<MediaSpec> specs = new ArrayList<>();
        int pos = 0;
        while (m.find()) {
            if (!trimmed.substring(pos, m.start()).isBlank()) return null;
            String resolved = resolveUrl(m.group(2).trim(), owner, repo, branch);
            if (resolved != null && !isTrackerUrl(resolved)) {
                specs.add(new MediaSpec(null, null, resolved, m.group(1).trim(), null, null));
            }
            pos = m.end();
        }
        if (pos == 0 || !trimmed.substring(pos).isBlank()) return null;
        return specs;
    }

    private static void flushQuote(List<Block> out, List<String> quoteLines) {
        if (quoteLines.isEmpty()) return;
        String calloutTag = null;
        int start = 0;
        Matcher cm = CALLOUT_MARKER.matcher(quoteLines.get(0).trim());
        if (cm.matches()) {
            calloutTag = cm.group(1).toUpperCase(Locale.ROOT);
            start = 1;
        }
        List<InlineRun> runs = new ArrayList<>();
        for (int i = start; i < quoteLines.size(); i++) {
            if (i > start) runs.add(new InlineRun(RunKind.TEXT, " "));
            runs.addAll(parseInlineRuns(quoteLines.get(i)));
        }
        if (calloutTag != null || !runs.isEmpty()) {
            out.add(new Block(BlockKind.QUOTE, Align.LEFT, runs, List.of(), null, List.of(), null, calloutTag));
        }
        quoteLines.clear();
    }

    private static void emitLineWithPlaceholders(String line, List<Block> placeholders, List<Block> out) {
        List<Block> rowImages = new ArrayList<>();
        boolean onlyImagePlaceholders = true;
        int scanPos = 0;
        while (scanPos < line.length()) {
            int start = line.indexOf(TOKEN_PREFIX, scanPos);
            if (start < 0) {
                if (!line.substring(scanPos).isBlank()) onlyImagePlaceholders = false;
                break;
            }
            if (!line.substring(scanPos, start).isBlank()) {
                onlyImagePlaceholders = false;
                break;
            }
            int end = line.indexOf(TOKEN_SUFFIX, start + TOKEN_PREFIX.length());
            if (end < 0) {
                onlyImagePlaceholders = false;
                break;
            }
            int idx = Integer.parseInt(line.substring(start + TOKEN_PREFIX.length(), end));
            Block b = placeholders.get(idx);
            if (b.kind != BlockKind.IMAGE || b.media == null) {
                onlyImagePlaceholders = false;
                break;
            }
            rowImages.add(b);
            scanPos = end + TOKEN_SUFFIX.length();
        }
        if (onlyImagePlaceholders && rowImages.size() > 1) {
            Align align = rowImages.get(0).align;
            List<MediaSpec> specs = rowImages.stream().map(b -> b.media).toList();
            out.add(new Block(BlockKind.IMAGE_ROW, align, List.of(), List.of(), null, specs, null, null));
            return;
        }

        int pos = 0;
        while (pos < line.length()) {
            int start = line.indexOf(TOKEN_PREFIX, pos);
            if (start < 0) {
                String tail = line.substring(pos).trim();
                if (!tail.isEmpty()) {
                    out.add(new Block(BlockKind.TEXT, Align.LEFT, parseInlineRuns(tail), List.of(), null));
                }
                break;
            }
            if (start > pos) {
                String before = line.substring(pos, start).trim();
                if (!before.isEmpty()) {
                    out.add(new Block(BlockKind.TEXT, Align.LEFT, parseInlineRuns(before), List.of(), null));
                }
            }
            int end = line.indexOf(TOKEN_SUFFIX, start + TOKEN_PREFIX.length());
            if (end < 0) break;
            int idx = Integer.parseInt(line.substring(start + TOKEN_PREFIX.length(), end));
            out.add(placeholders.get(idx));
            pos = end + TOKEN_SUFFIX.length();
        }
    }

    private static String replacePictures(String text, String owner, String repo, String branch,
                                        List<Block> placeholders) {
        Matcher m = PICTURE_TAG.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String inner = m.group(1);
            String darkUrl = null;
            String lightUrl = null;
            Matcher sm = SOURCE_TAG.matcher(inner);
            while (sm.find()) {
                String attrs = sm.group(1);
                String mediaAttr = attr(attrs, "media").toLowerCase(Locale.ROOT);
                String srcset = firstSrcsetUrl(attr(attrs, "srcset"));
                String resolved = resolveUrl(srcset, owner, repo, branch);
                if (resolved == null) continue;
                if (mediaAttr.contains("dark")) darkUrl = resolved;
                else if (mediaAttr.contains("light")) lightUrl = resolved;
            }
            Matcher im = IMG_TAG.matcher(inner);
            Block imgBlock = null;
            if (im.find()) {
                imgBlock = buildImageBlock(im.group(1), lightUrl, darkUrl, owner, repo, branch);
            } else if (lightUrl != null || darkUrl != null) {
                imgBlock = new Block(BlockKind.IMAGE, Align.LEFT, List.of(), List.of(),
                        new MediaSpec(lightUrl, darkUrl, lightUrl != null ? lightUrl : darkUrl, "", null, null));
            }
            String replacement = imgBlock != null ? registerPlaceholder(imgBlock, placeholders) : "";
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String replaceStandaloneImgs(String text, String owner, String repo, String branch,
                                                List<Block> placeholders) {
        Matcher m = IMG_TAG.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Block imgBlock = buildImageBlock(m.group(1), null, null, owner, repo, branch);
            String replacement = imgBlock != null ? registerPlaceholder(imgBlock, placeholders) : "";
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String replaceClearBreaks(String text, List<Block> placeholders) {
        Matcher m = BR_CLEAR_TAG.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String tok = registerPlaceholder(
                    new Block(BlockKind.CLEAR_FLOAT, Align.LEFT, List.of(), List.of(), null), placeholders);
            m.appendReplacement(sb, Matcher.quoteReplacement("\n" + tok + "\n"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String replaceAlignedBlocks(String text, List<Block> placeholders, Map<String, String> refDefs) {
        Matcher m = ALIGN_BLOCK_TAG.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String alignStr = m.group(3).toLowerCase(Locale.ROOT);
            Align align = "right".equals(alignStr) ? Align.RIGHT
                    : "center".equals(alignStr) ? Align.CENTER : Align.LEFT;
            String inner = m.group(4);
            String cleaned = inner.replaceAll("\\s*\\n\\s*", " ");
            cleaned = HTML_STRONG.matcher(cleaned).replaceAll("**$1**");
            cleaned = HTML_CODE.matcher(cleaned).replaceAll("`$1`");
            cleaned = HTML_LINK.matcher(cleaned).replaceAll("[$1](https://github.com)");
            cleaned = HTML_ANY_TAG.matcher(cleaned).replaceAll("");
            cleaned = expandReferenceLinks(cleaned, refDefs);
            cleaned = decodeHtmlEntities(cleaned).trim();
            if (cleaned.isEmpty()) {
                m.appendReplacement(sb, "");
            } else if (cleaned.contains(TOKEN_PREFIX)) {
                m.appendReplacement(sb, Matcher.quoteReplacement("\n" + cleaned + "\n"));
            } else {
                String tok = registerPlaceholder(
                        new Block(BlockKind.TEXT, align, parseInlineRuns(cleaned), List.of(), null),
                        placeholders);
                m.appendReplacement(sb, Matcher.quoteReplacement("\n" + tok + "\n"));
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static Block buildImageBlock(String attrs, String lightUrl, String darkUrl,
                                         String owner, String repo, String branch) {
        String src = resolveUrl(attr(attrs, "src"), owner, repo, branch);
        if (src == null && lightUrl == null && darkUrl == null) return null;
        String effectiveCheck = src != null ? src : (lightUrl != null ? lightUrl : darkUrl);
        if (isTrackerUrl(effectiveCheck)) return null;

        String alt = attr(attrs, "alt");
        String alignAttr = attr(attrs, "align").toLowerCase(Locale.ROOT);
        String widthAttr = attr(attrs, "width").trim();

        Float widthPct = null;
        Integer widthPx = null;
        if (widthAttr.endsWith("%")) {
            try {
                float v = Float.parseFloat(widthAttr.substring(0, widthAttr.length() - 1).trim());
                if (v > 0 && v <= 100) widthPct = v / 100f;
            } catch (NumberFormatException ignored) {}
        } else if (!widthAttr.isEmpty()) {
            try {
                int px = Integer.parseInt(widthAttr.replaceAll("px$", "").trim());
                if (px > 0) widthPx = px;
            } catch (NumberFormatException ignored) {}
        }

        BlockKind kind = "right".equals(alignAttr) ? BlockKind.FLOAT_RIGHT : BlockKind.IMAGE;
        Align align = "center".equals(alignAttr) ? Align.CENTER : "right".equals(alignAttr) ? Align.RIGHT : Align.LEFT;
        return new Block(kind, align, List.of(), List.of(),
                new MediaSpec(lightUrl, darkUrl, src, alt, widthPct, widthPx));
    }

    private static String registerPlaceholder(Block block, List<Block> placeholders) {
        int id = placeholders.size();
        placeholders.add(block);
        return "\n" + TOKEN_PREFIX + id + TOKEN_SUFFIX + "\n";
    }

    private static void flushParagraph(List<Block> out, List<String> paragraph) {
        if (paragraph.isEmpty()) return;
        String joined = String.join(" ", paragraph);
        List<InlineRun> runs = parseInlineRuns(joined);
        if (!runs.isEmpty()) {
            out.add(new Block(BlockKind.TEXT, Align.LEFT, runs, List.of(), null));
        }
        paragraph.clear();
    }

    /** 将行内 `code`、[link](url)、**bold**（含嵌套链接与代码）拆成 Styled InlineRun。 */
    public static List<InlineRun> parseInlineRuns(String text) {
        return parseInlineRuns(text, false);
    }

    private static List<InlineRun> parseInlineRuns(String text, boolean boldContext) {
        if (text == null || text.isBlank()) return List.of();
        String cleaned = MD_IMAGE.matcher(text).replaceAll("");
        List<InlineRun> runs = new ArrayList<>();
        Matcher m = INLINE_TOKEN.matcher(cleaned);
        int pos = 0;
        while (m.find()) {
            if (m.start() > pos) {
                addTextRun(runs, boldContext ? RunKind.BOLD : RunKind.TEXT, cleaned.substring(pos, m.start()));
            }
            if (m.group(1) != null) {
                addTextRun(runs, RunKind.CODE_CHIP, m.group(1));
            } else if (m.group(2) != null) {
                String inner = m.group(2).replace("**", "").trim();
                addTextRun(runs, RunKind.LINK, inner);
            } else if (m.group(4) != null) {
                runs.addAll(parseInlineRuns(m.group(4), true));
            }
            pos = m.end();
        }
        if (pos < cleaned.length()) {
            addTextRun(runs, boldContext ? RunKind.BOLD : RunKind.TEXT, cleaned.substring(pos));
        }
        return runs;
    }

    private static void addTextRun(List<InlineRun> runs, RunKind kind, String s) {
        String collapsed = s.replaceAll("\\s{2,}", " ");
        if (!collapsed.isEmpty()) {
            runs.add(new InlineRun(kind, collapsed));
        }
    }

    /** 将相对资源路径与 GitHub blob 链接解析为 raw.githubusercontent.com 可直连地址。 */
    public static String resolveUrl(String rawUrl, String owner, String repo, String defaultBranch) {
        if (rawUrl == null || rawUrl.isBlank()) return null;
        String u = decodeHtmlEntities(rawUrl.trim());
        if (u.startsWith("data:") || u.startsWith("javascript:")) return null;

        String branch = (defaultBranch == null || defaultBranch.isBlank()) ? "HEAD" : defaultBranch;
        if (u.startsWith("https://") || u.startsWith("http://")) {
            if (u.startsWith("http://")) u = "https://" + u.substring("http://".length());
            if (u.startsWith("https://github.com/")) {
                String rest = u.substring("https://github.com/".length());
                String[] parts = rest.split("/", 5);
                if (parts.length == 5 && ("blob".equals(parts[2]) || "raw".equals(parts[2]))) {
                    return "https://raw.githubusercontent.com/" + parts[0] + "/" + parts[1]
                            + "/" + parts[3] + "/" + parts[4].replace("?raw=true", "");
                }
            }
            return u;
        }
        if (u.startsWith("//")) return "https:" + u;

        String rel = u;
        while (rel.startsWith("./")) rel = rel.substring(2);
        while (rel.startsWith("/")) rel = rel.substring(1);
        if (rel.isEmpty() || owner == null || repo == null) return null;
        return "https://raw.githubusercontent.com/"
                + encodeSegment(owner) + "/" + encodeSegment(repo) + "/" + encodeSegment(branch) + "/" + rel;
    }

    private static boolean isTrackerUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("komarev.com/ghpvc");
    }

    private static String attr(String attrs, String name) {
        Matcher m = ATTR_PATTERN.matcher(attrs);
        while (m.find()) {
            if (name.equalsIgnoreCase(m.group(1))) {
                for (int g = 2; g <= 4; g++) {
                    if (m.group(g) != null) return m.group(g);
                }
            }
        }
        return "";
    }

    private static String firstSrcsetUrl(String srcset) {
        if (srcset == null || srcset.isBlank()) return "";
        String first = srcset.split(",")[0].trim();
        int sp = first.indexOf(' ');
        return sp >= 0 ? first.substring(0, sp) : first;
    }

    private static String encodeSegment(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String decodeHtmlEntities(String s) {
        return s.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }
}
