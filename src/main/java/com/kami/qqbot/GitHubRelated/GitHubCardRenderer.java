package com.kami.qqbot.GitHubRelated;

import com.kami.qqbot.BilibiliRelated.CompactNumberFormatter;
import com.kami.qqbot.CardRenderer;
import com.kami.qqbot.Config;
import com.kami.qqbot.GitHubRelated.GitHubRepo.ActionStatus;
import com.kami.qqbot.GitHubRelated.GitHubRepo.Contributor;
import com.kami.qqbot.GitHubRelated.GitHubRepo.LatestCommit;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.Align;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.Block;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.BlockKind;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.InlineRun;
import com.kami.qqbot.GitHubRelated.ReadmeMarkdownParser.RunKind;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * GitHub 仓库卡片渲染（全部使用 raw.ttf + Java2D 矢量图标，无 Emoji 依赖）。
 * - 北京时间白天（06:00–17:59）使用白色亮色主题，夜间（18:00–05:59）切换深色主题；
 * - 顶部保留安全留白，避免手机端看图时被顶部状态栏/返回栏遮挡；
 * - 适配空仓库、Archived、Fork、Template、Profile README、关闭 Issues、超大仓库无 Contributors 等特殊仓库。
 */
public final class GitHubCardRenderer {

    private static final int WIDTH = 880;
    private static final int HEADER_CARD_H = 390;
    private static final int TOP_SAFE = 84;   // 顶部手机 UI 安全留白
    private static final int PAD_X = 28;
    private static final int PAD_BOTTOM = 26;
    private static final int README_GAP = 14;
    private static final DateTimeFormatter DATE_OUT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private static final Map<String, Color> LANG_COLORS = Map.ofEntries(
            Map.entry("java", new Color(0xB07219)),
            Map.entry("kotlin", new Color(0xA97BFF)),
            Map.entry("python", new Color(0x3572A5)),
            Map.entry("javascript", new Color(0xF1E05A)),
            Map.entry("typescript", new Color(0x3178C6)),
            Map.entry("go", new Color(0x00ADD8)),
            Map.entry("rust", new Color(0xDEA584)),
            Map.entry("c", new Color(0x555555)),
            Map.entry("c++", new Color(0xF34B7D)),
            Map.entry("c#", new Color(0x178600)),
            Map.entry("html", new Color(0xE34C26)),
            Map.entry("css", new Color(0x563D7C)),
            Map.entry("shell", new Color(0x89E051)),
            Map.entry("vue", new Color(0x41B883)),
            Map.entry("swift", new Color(0xF05138)),
            Map.entry("dart", new Color(0x00B4AB))
    );

    private static final class Palette {
        final Color canvasBg;
        final Color panelBg;
        final Color subCardBg;
        final Color border;
        final Color divider;
        final Color textPrimary;
        final Color textSecondary;
        final Color textMuted;
        final Color accent;
        final Color starColor;
        final Color issueColor;
        final Color passBg;
        final Color passFg;
        final Color failBg;
        final Color failFg;
        final Color runBg;
        final Color runFg;
        final Color neutralBg;
        final Color neutralFg;
        final Color warnBg;
        final Color warnFg;

        Palette(boolean dark) {
            if (dark) {
                canvasBg = new Color(0x0D1117);
                panelBg = new Color(0x161B22);
                subCardBg = new Color(0x1C222B);
                border = new Color(0x30363D);
                divider = new Color(0x282E36);
                textPrimary = new Color(0xF0F6FC);
                textSecondary = new Color(0x9EA7B3);
                textMuted = new Color(0x768390);
                accent = new Color(0x58A6FF);
                starColor = new Color(0xE3B341);
                issueColor = new Color(0x3FB950);
                passBg = new Color(0x12261E);
                passFg = new Color(0x3FB950);
                failBg = new Color(0x2E1518);
                failFg = new Color(0xF85149);
                runBg = new Color(0x2A2210);
                runFg = new Color(0xD29922);
                neutralBg = new Color(0x21262D);
                neutralFg = new Color(0x8B949E);
                warnBg = new Color(0x2D210B);
                warnFg = new Color(0xE3B341);
            } else {
                canvasBg = new Color(0xFFFFFF);
                panelBg = new Color(0xFFFFFF);
                subCardBg = new Color(0xF6F8FA);
                border = new Color(0xD0D7DE);
                divider = new Color(0xE6EBF0);
                textPrimary = new Color(0x1F2328);
                textSecondary = new Color(0x59636E);
                textMuted = new Color(0x818B98);
                accent = new Color(0x0969DA);
                starColor = new Color(0xBF8700);
                issueColor = new Color(0x1A7F37);
                passBg = new Color(0xDAFBE1);
                passFg = new Color(0x1A7F37);
                failBg = new Color(0xFFEBE9);
                failFg = new Color(0xCF222E);
                runBg = new Color(0xFFF8C5);
                runFg = new Color(0x9A6700);
                neutralBg = new Color(0xEFF2F5);
                neutralFg = new Color(0x59636E);
                warnBg = new Color(0xFFF3CD);
                warnFg = new Color(0x9A6700);
            }
        }
    }

    private GitHubCardRenderer() {}

    /** 北京时间 18:00 到次日 05:59 为深色模式，其余时段为白色模式。 */
    public static boolean isNightTime(ZonedDateTime beijingNow) {
        int hour = beijingNow.getHour();
        return hour < 6 || hour >= 18;
    }

    public static byte[] render(Config config, GitHubRepo repo, Map<String, BufferedImage> avatars) {
        return render(config, repo, avatars, Map.of(), ZonedDateTime.now(ZoneOffset.ofHours(8)));
    }

    public static byte[] render(Config config, GitHubRepo repo, Map<String, BufferedImage> avatars,
                                Map<String, ReadmeMedia> mediaMap) {
        return render(config, repo, avatars, mediaMap, ZonedDateTime.now(ZoneOffset.ofHours(8)));
    }

    public static byte[] render(Config config, GitHubRepo repo, Map<String, BufferedImage> avatars,
                                ZonedDateTime beijingNow) {
        return render(config, repo, avatars, Map.of(), beijingNow);
    }

    public static byte[] render(Config config, GitHubRepo repo, Map<String, BufferedImage> avatars,
                                Map<String, ReadmeMedia> mediaMap, ZonedDateTime beijingNow) {
        CardRenderer.loadFont(config.assetDir);
        boolean dark = isNightTime(beijingNow);
        Palette p = new Palette(dark);

        int cardX = PAD_X;
        int cardY = TOP_SAFE;
        int cardW = WIDTH - 2 * PAD_X;
        int cardH = HEADER_CARD_H;
        int innerPad = 24;

        ReadmeLayout readmeLayout = null;
        if (!repo.missingSpecialRepo() && repo.readmeText() != null && !repo.readmeText().isBlank()) {
            readmeLayout = measureReadme(repo, mediaMap == null ? Map.of() : mediaMap, cardW - 2 * innerPad, dark);
        }

        int totalHeight = TOP_SAFE + cardH + PAD_BOTTOM
                + (readmeLayout != null ? README_GAP + readmeLayout.panelHeight : 0);

        double scale = Math.max(1, config.renderScale);
        BufferedImage out = new BufferedImage(
                (int) Math.round(WIDTH * scale),
                (int) Math.round(totalHeight * scale),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        setupGraphics(g);
        g.scale(scale, scale);

        // 整卡纯净底色 + 顶部安全留白区（不放装饰条或关键文字）
        g.setColor(p.canvasBg);
        g.fillRect(0, 0, WIDTH, totalHeight);

        // 主卡片容器（从 TOP_SAFE 以下开始）
        drawPanelFrame(g, p, cardX, cardY, cardW, cardH);

        if (repo.missingSpecialRepo()) {
            drawMissingSpecialRepo(g, p, repo, avatars,
                    cardX + innerPad, cardY + 22, cardW - 2 * innerPad, cardH - 44);
        } else {
            int leftX = cardX + innerPad;
            int leftW = 468;
            int rightX = leftX + leftW + 24;
            int rightW = (cardX + cardW - innerPad) - rightX;
            int contentTop = cardY + 22;
            int contentBottom = cardY + cardH - 22;

            drawLeftSection(g, p, repo, avatars, leftX, contentTop, leftW, contentBottom - contentTop);
            drawRightSection(g, p, repo, avatars, rightX, contentTop, rightW, contentBottom - contentTop, beijingNow);

            if (readmeLayout != null) {
                int readmeY = cardY + cardH + README_GAP;
                drawPanelFrame(g, p, cardX, readmeY, cardW, readmeLayout.panelHeight);
                drawReadmePanel(g, p, readmeLayout, cardX, readmeY, cardW, innerPad);
            }
        }

        g.dispose();
        return toPng(out);
    }

    private static void setupGraphics(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    private static void drawPanelFrame(Graphics2D g, Palette p, int x, int y, int w, int h) {
        g.setColor(p.panelBg);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 16, 16));
        g.setColor(p.border);
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, 16, 16));
    }

    /** 特殊个人仓库（owner/owner）尚未创建时的专属卡片：特大灰色加粗提示文案 + 底部所有者信息。 */
    private static void drawMissingSpecialRepo(Graphics2D g, Palette p, GitHubRepo repo,
                                               Map<String, BufferedImage> avatars,
                                               int x, int y, int w, int h) {
        drawPill(g, x, y, "PROFILE SPECIAL REPO", p.neutralBg, p.accent, 11);
        int pillW = measurePillWidth(g, "PROFILE SPECIAL REPO", 11);
        drawPill(g, x + pillW + 8, y, "未创建", p.neutralBg, p.textMuted, 11);

        int ownerBlockH = 66;
        int ownerTop = y + h - ownerBlockH;

        String notice = "用户是个萌萌哒还没准备这个仓库呢";
        Font noticeFont = CardRenderer.font(Font.BOLD, 42);
        FontMetrics fm = g.getFontMetrics(noticeFont);
        List<String> lines = wrapText(g, notice, noticeFont, w, 2);
        int lineH = fm.getAscent() + fm.getDescent() + 10;
        int blockH = lines.size() * lineH;
        int areaTop = y + 36;
        int areaH = ownerTop - areaTop;
        int textY = areaTop + Math.max(0, (areaH - blockH) / 2);

        g.setFont(noticeFont);
        g.setColor(p.textMuted);
        for (String line : lines) {
            textY += fm.getAscent();
            int lw = fm.stringWidth(line);
            float lx = x + (w - lw) / 2f;
            g.drawString(line, lx, textY);
            g.drawString(line, lx + 0.9f, textY);
            textY += fm.getDescent() + 10;
        }

        int[] ownerArea = drawOwnerFooter(g, p, repo, avatars, x, y + h - ownerBlockH, w);
        Font metaFont = CardRenderer.font(Font.PLAIN, 12);
        g.setFont(metaFont);
        g.setColor(p.textMuted);
        String sub = "github.com/" + repo.fullName();
        g.drawString(truncate(g, sub, metaFont, ownerArea[2]), ownerArea[0], ownerArea[1]);
    }

    private static void drawLeftSection(Graphics2D g, Palette p, GitHubRepo repo,
                                        Map<String, BufferedImage> avatars,
                                        int x, int y, int w, int h) {
        int curY = y;

        // 1. 顶部标签行（适配特殊仓库标签 + 语种）
        curY = drawBadges(g, p, repo, x, curY, w);

        // 2. 项目名称（主标题）
        curY += 12;
        String title = repo.name();
        Font titleFont = fitTitleFont(g, title, w);
        List<String> titleLines = wrapText(g, title, titleFont, w, 2);
        FontMetrics tfm = g.getFontMetrics(titleFont);
        for (String line : titleLines) {
            curY += tfm.getAscent();
            g.setFont(titleFont);
            g.setColor(p.textPrimary);
            g.drawString(line, x, curY);
            curY += tfm.getDescent() + 2;
        }

        // 3. 副标题（仓库简介：按所有者区上方实际可用高度自动截断，不硬性限制 2/3 行）
        int ownerTop = y + h - 66;
        curY += 8;
        String desc = repo.description();
        boolean hasDesc = desc != null && !desc.isBlank();
        String descText = hasDesc ? sanitizeForFont(desc.trim()) : "暂无仓库简介";
        Font descFont = CardRenderer.font(Font.PLAIN, 15);
        FontMetrics dfm = g.getFontMetrics(descFont);
        int descLineHeight = dfm.getAscent() + dfm.getDescent() + 4;
        int descAvailableH = Math.max(descLineHeight, (ownerTop - 14) - curY);
        int maxDescLines = Math.max(1, descAvailableH / descLineHeight);
        List<String> descLines = wrapText(g, descText, descFont, w, maxDescLines);
        g.setFont(descFont);
        g.setColor(hasDesc ? p.textSecondary : p.textMuted);
        for (String line : descLines) {
            curY += dfm.getAscent();
            g.drawString(line, x, curY);
            curY += dfm.getDescent() + 4;
        }

        // 4. 底部：加粗的仓库所有者名称 + 元信息
        int[] ownerArea = drawOwnerFooter(g, p, repo, avatars, x, ownerTop, w);
        drawOwnerMeta(g, p, repo, ownerArea[0], ownerArea[1], ownerArea[2]);
    }

    /** 绘制底部所有者分割线、头像与加粗所有者名称，返回次级元信息的 {textX, metaBaseline, maxWidth}。 */
    private static int[] drawOwnerFooter(Graphics2D g, Palette p, GitHubRepo repo,
                                         Map<String, BufferedImage> avatars,
                                         int x, int ownerTop, int w) {
        g.setColor(p.divider);
        g.setStroke(new BasicStroke(1f));
        g.draw(new Line2D.Double(x, ownerTop, x + w, ownerTop));

        int avatarSize = 44;
        int avatarY = ownerTop + 16;
        BufferedImage ownerImg = repo.ownerAvatarUrl() != null ? avatars.get(repo.ownerAvatarUrl()) : null;
        drawRoundAvatar(g, p, ownerImg, repo.ownerLogin(), x, avatarY, avatarSize, 10);

        int textX = x + avatarSize + 14;
        Font ownerFont = CardRenderer.font(Font.BOLD, 21);
        g.setFont(ownerFont);
        g.setColor(p.textPrimary);
        int ownerBaseline = avatarY + 21;
        String ownerDisplay = truncate(g, repo.ownerLogin(), ownerFont, w - avatarSize - 90);
        // raw.ttf 本身是单字重，微偏移双绘强化所有者名称的加粗视觉层级
        g.drawString(ownerDisplay, textX, ownerBaseline);
        g.drawString(ownerDisplay, textX + 0.6f, ownerBaseline);

        int ownerW = g.getFontMetrics(ownerFont).stringWidth(ownerDisplay);
        String roleTag = "Organization".equalsIgnoreCase(repo.ownerType()) ? "ORG" : "OWNER";
        drawPill(g, textX + ownerW + 10, ownerBaseline - 14, roleTag, p.neutralBg, p.textMuted, 11);

        return new int[]{textX, avatarY + 41, w - avatarSize - 14};
    }

    private static int drawBadges(Graphics2D g, Palette p, GitHubRepo repo, int x, int y, int maxW) {
        int cx = x;
        int cy = y;
        int badgeH = 22;

        List<BadgeSpec> badges = new ArrayList<>();
        if (repo.archived()) badges.add(new BadgeSpec("ARCHIVED", p.warnBg, p.warnFg));
        if (repo.empty()) badges.add(new BadgeSpec("EMPTY REPO", p.neutralBg, p.neutralFg));
        if (repo.fork()) badges.add(new BadgeSpec("FORK", p.neutralBg, p.accent));
        if (repo.template()) badges.add(new BadgeSpec("TEMPLATE", p.passBg, p.passFg));
        if (repo.profileRepo()) badges.add(new BadgeSpec("PROFILE README", p.neutralBg, p.accent));
        if (repo.orgMetaRepo()) badges.add(new BadgeSpec("ORG CONFIG", p.neutralBg, p.accent));
        if (!repo.hasIssues()) badges.add(new BadgeSpec("ISSUES OFF", p.neutralBg, p.textMuted));
        if (badges.isEmpty()) {
            badges.add(new BadgeSpec("GITHUB REPOSITORY", p.neutralBg, p.textSecondary));
        }

        for (BadgeSpec b : badges) {
            int bw = measurePillWidth(g, b.text, 11);
            if (cx + bw > x + maxW && cx > x) {
                cx = x;
                cy += badgeH + 6;
            }
            drawPill(g, cx, cy, b.text, b.bg, b.fg, 11);
            cx += bw + 8;
        }
        return cy + badgeH;
    }

    private static void drawOwnerMeta(Graphics2D g, Palette p, GitHubRepo repo, int x, int baseline, int maxW) {
        int cx = x;
        Font metaFont = CardRenderer.font(Font.PLAIN, 12);
        FontMetrics fm = g.getFontMetrics(metaFont);

        if (repo.language() != null) {
            Color langColor = LANG_COLORS.getOrDefault(repo.language().toLowerCase(Locale.ROOT), p.accent);
            g.setColor(langColor);
            g.fill(new Ellipse2D.Double(cx, baseline - 9, 9, 9));
            cx += 14;
            g.setFont(metaFont);
            g.setColor(p.textSecondary);
            g.drawString(repo.language(), cx, baseline);
            cx += fm.stringWidth(repo.language()) + 14;
        }
        if (repo.license() != null) {
            g.setFont(metaFont);
            g.setColor(p.textSecondary);
            String lic = repo.license();
            if (cx + fm.stringWidth(lic) <= x + maxW) {
                g.drawString(lic, cx, baseline);
                cx += fm.stringWidth(lic) + 14;
            }
        }
        if (repo.fork() && repo.parentFullName() != null) {
            g.setFont(metaFont);
            g.setColor(p.textMuted);
            String forked = truncate(g, "forked from " + repo.parentFullName(), metaFont, (x + maxW) - cx);
            if (!forked.isEmpty()) {
                g.drawString(forked, cx, baseline);
            }
        }
    }

    private static void drawRightSection(Graphics2D g, Palette p, GitHubRepo repo,
                                         Map<String, BufferedImage> avatars,
                                         int x, int y, int w, int h, ZonedDateTime beijingNow) {
        int gap = 12;
        int contribH = 92;
        int statH = 90;
        int commitH = h - contribH - statH - 2 * gap;

        // 1. Contributors 堆积头像区
        drawSubCard(g, p, x, y, w, contribH);
        drawContributorsCard(g, p, repo, avatars, x, y, w, contribH);

        // 2. Stars & Issues 双指标卡
        int statY = y + contribH + gap;
        int boxW = (w - gap) / 2;
        drawMetricBox(g, p, x, statY, boxW, statH, true,
                CompactNumberFormatter.format(repo.stars()), "Stars");
        String issueValue = repo.hasIssues() ? CompactNumberFormatter.format(repo.openIssues()) : "已关闭";
        drawMetricBox(g, p, x + boxW + gap, statY, w - boxW - gap, statH, false,
                issueValue, "Issues");

        // 3. 最近 Commit + Actions 通过状态
        int commitY = statY + statH + gap;
        drawSubCard(g, p, x, commitY, w, commitH);
        drawCommitAndActionsCard(g, p, repo, x, commitY, w, commitH, beijingNow);
    }

    private static void drawContributorsCard(Graphics2D g, Palette p, GitHubRepo repo,
                                             Map<String, BufferedImage> avatars,
                                             int x, int y, int w, int h) {
        int pad = 16;
        Font labelFont = CardRenderer.font(Font.PLAIN, 12);
        g.setFont(labelFont);
        g.setColor(p.textMuted);
        g.drawString("CONTRIBUTORS", x + pad, y + 22);

        List<Contributor> list = repo.contributors();
        String countText;
        if (list.isEmpty()) {
            countText = repo.contributorsTruncated() ? "人数较多" : (repo.empty() ? "0" : "Owner");
        } else {
            countText = repo.contributorsTruncated() ? list.size() + "+" : String.valueOf(list.size());
        }
        int cw = g.getFontMetrics(labelFont).stringWidth(countText);
        g.setColor(p.textSecondary);
        g.drawString(countText, x + w - pad - cw, y + 22);

        int avatarSize = 38;
        int step = 28;
        int ay = y + 38;
        int ax = x + pad;

        if (list.isEmpty()) {
            BufferedImage ownerImg = repo.ownerAvatarUrl() != null ? avatars.get(repo.ownerAvatarUrl()) : null;
            drawStackedAvatar(g, p, ownerImg, repo.ownerLogin(), ax, ay, avatarSize);
            g.setFont(CardRenderer.font(Font.PLAIN, 12));
            g.setColor(p.textMuted);
            String tip = repo.contributorsTruncated() ? "大型仓库 · 已展示所有者"
                    : (repo.empty() ? "空仓库暂无贡献记录" : repo.ownerLogin());
            g.drawString(truncate(g, tip, g.getFont(), w - pad * 2 - avatarSize - 10),
                    ax + avatarSize + 10, ay + 24);
            return;
        }

        int showCount = Math.min(5, list.size());
        for (int i = 0; i < showCount; i++) {
            Contributor c = list.get(i);
            BufferedImage img = c.avatarUrl() != null ? avatars.get(c.avatarUrl()) : null;
            drawStackedAvatar(g, p, img, c.login(), ax + i * step, ay, avatarSize);
        }

        if (list.size() > 5 || repo.contributorsTruncated()) {
            int extraX = ax + showCount * step;
            String plus = repo.contributorsTruncated() ? "+" : "+" + (list.size() - 5);
            drawCircleBadge(g, p, extraX, ay, avatarSize, plus);
        }
    }

    private static void drawMetricBox(Graphics2D g, Palette p, int x, int y, int w, int h,
                                      boolean isStar, String value, String label) {
        drawSubCard(g, p, x, y, w, h);
        int pad = 14;
        if (isStar) {
            drawStarIcon(g, x + pad + 8, y + 22, 8.5, p.starColor);
        } else {
            drawIssueIcon(g, x + pad + 8, y + 22, 7.5, p.issueColor);
        }

        Font labelFont = CardRenderer.font(Font.PLAIN, 13);
        g.setFont(labelFont);
        g.setColor(p.textSecondary);
        g.drawString(label, x + pad + 22, y + 27);

        Font valFont = CardRenderer.font(Font.BOLD, value.length() > 5 ? 21 : 25);
        g.setFont(valFont);
        g.setColor(p.textPrimary);
        String fitted = truncate(g, value, valFont, w - 2 * pad);
        g.drawString(fitted, x + pad, y + 66);
    }

    private static void drawCommitAndActionsCard(Graphics2D g, Palette p, GitHubRepo repo,
                                                 int x, int y, int w, int h, ZonedDateTime beijingNow) {
        int pad = 16;
        Font labelFont = CardRenderer.font(Font.PLAIN, 12);
        g.setFont(labelFont);
        g.setColor(p.textMuted);
        drawCommitIcon(g, x + pad + 7, y + 19, p.accent);
        String headerLabel = "COMMIT";
        g.drawString(headerLabel, x + pad + 20, y + 23);

        LatestCommit commit = repo.latestCommit();
        if (commit != null) {
            int labelW = g.getFontMetrics(labelFont).stringWidth(headerLabel);
            drawPill(g, x + pad + 20 + labelW + 8, y + 9, commit.sha(), p.panelBg, p.accent, 11);
            if (commit.committedAt() != null) {
                String timeText = formatCommitTime(commit.committedAt(), beijingNow);
                if (!timeText.isEmpty()) {
                    int tw = g.getFontMetrics(labelFont).stringWidth(timeText);
                    g.setColor(p.textMuted);
                    g.drawString(timeText, x + w - pad - tw, y + 23);
                }
            }
        }

        if (commit == null) {
            g.setFont(CardRenderer.font(Font.PLAIN, 13));
            g.setColor(p.textMuted);
            g.drawString("暂无提交记录", x + pad, y + 54);
        } else {
            Font msgFont = CardRenderer.font(Font.PLAIN, 13);
            FontMetrics mfm = g.getFontMetrics(msgFont);
            g.setFont(msgFont);
            g.setColor(p.textPrimary);
            String msg = commit.message().isBlank() ? "(no commit message)" : commit.message();
            List<String> msgLines = wrapText(g, msg, msgFont, w - 2 * pad, 2);
            int msgY = y + 40;
            for (String line : msgLines) {
                msgY += mfm.getAscent();
                g.drawString(line, x + pad, msgY);
                msgY += mfm.getDescent() + 3;
            }
        }

        // Actions 状态栏（卡片底部）
        ActionStatus action = repo.actionStatus();
        int barH = 34;
        int barY = y + h - pad - barH;
        int barW = w - 2 * pad;

        Color bg;
        Color fg;
        switch (action.state()) {
            case PASSED -> { bg = p.passBg; fg = p.passFg; }
            case FAILED -> { bg = p.failBg; fg = p.failFg; }
            case RUNNING -> { bg = p.runBg; fg = p.runFg; }
            case CANCELLED, NONE -> { bg = p.neutralBg; fg = p.neutralFg; }
            default -> { bg = p.neutralBg; fg = p.neutralFg; }
        }
        g.setColor(bg);
        g.fill(new RoundRectangle2D.Double(x + pad, barY, barW, barH, 8, 8));
        g.setColor(alpha(fg, 0.45));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x + pad + 0.5, barY + 0.5, barW - 1, barH - 1, 8, 8));

        drawActionIcon(g, x + pad + 16, barY + barH / 2.0, action.state(), fg);
        Font actionFont = CardRenderer.font(Font.BOLD, 13);
        g.setFont(actionFont);
        g.setColor(fg);
        g.drawString(truncate(g, action.label(), actionFont, barW - 38), x + pad + 30, barY + 22);
    }

    // ── 矢量图标绘制（全部 Java2D 自绘，不依赖 Emoji） ────────────────────────

    private static void drawStarIcon(Graphics2D g, double cx, double cy, double rOuter, Color color) {
        double rInner = rOuter * 0.45;
        GeneralPath star = new GeneralPath();
        for (int i = 0; i < 10; i++) {
            double angle = -Math.PI / 2 + i * Math.PI / 5;
            double r = (i % 2 == 0) ? rOuter : rInner;
            double px = cx + Math.cos(angle) * r;
            double py = cy + Math.sin(angle) * r;
            if (i == 0) star.moveTo(px, py);
            else star.lineTo(px, py);
        }
        star.closePath();
        g.setColor(color);
        g.fill(star);
    }

    private static void drawIssueIcon(Graphics2D g, double cx, double cy, double r, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke(1.8f));
        g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        g.fill(new Ellipse2D.Double(cx - 2.1, cy - 2.1, 4.2, 4.2));
    }

    private static void drawCommitIcon(Graphics2D g, double cx, double cy, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new Line2D.Double(cx - 7, cy, cx - 3.5, cy));
        g.draw(new Line2D.Double(cx + 3.5, cy, cx + 7, cy));
        g.draw(new Ellipse2D.Double(cx - 3.5, cy - 3.5, 7, 7));
    }

    private static void drawActionIcon(Graphics2D g, double cx, double cy, ActionStatus.State state, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (state) {
            case PASSED -> {
                GeneralPath check = new GeneralPath();
                check.moveTo(cx - 5, cy);
                check.lineTo(cx - 1.5, cy + 4);
                check.lineTo(cx + 5.5, cy - 4);
                g.draw(check);
            }
            case FAILED -> {
                g.draw(new Line2D.Double(cx - 4, cy - 4, cx + 4, cy + 4));
                g.draw(new Line2D.Double(cx + 4, cy - 4, cx - 4, cy + 4));
            }
            case RUNNING -> {
                g.draw(new Ellipse2D.Double(cx - 5, cy - 5, 10, 10));
                g.fill(new Ellipse2D.Double(cx - 2, cy - 2, 4, 4));
            }
            case CANCELLED, NONE -> g.draw(new Line2D.Double(cx - 4.5, cy, cx + 4.5, cy));
        }
    }

    // ── 通用绘制与文本排版 ──────────────────────────────────────────────────

    private static void drawSubCard(Graphics2D g, Palette p, int x, int y, int w, int h) {
        g.setColor(p.subCardBg);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 12, 12));
        g.setColor(p.border);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, 12, 12));
    }

    private static void drawStackedAvatar(Graphics2D g, Palette p, BufferedImage img, String login,
                                          int x, int y, int size) {
        // 外环背景色描边制造干净堆叠遮罩
        g.setColor(p.subCardBg);
        g.fill(new Ellipse2D.Double(x - 2, y - 2, size + 4, size + 4));
        Shape old = g.getClip();
        g.setClip(new Ellipse2D.Double(x, y, size, size));
        if (img != null) {
            g.drawImage(img, x, y, size, size, null);
        } else {
            g.setColor(p.neutralBg);
            g.fillRect(x, y, size, size);
            String initial = (login != null && !login.isEmpty())
                    ? login.substring(0, 1).toUpperCase(Locale.ROOT) : "?";
            Font f = CardRenderer.font(Font.BOLD, 15);
            g.setFont(f);
            g.setColor(p.textPrimary);
            FontMetrics fm = g.getFontMetrics(f);
            g.drawString(initial, x + (size - fm.stringWidth(initial)) / 2f, y + (size + fm.getAscent() - fm.getDescent()) / 2f);
        }
        g.setClip(old);
        g.setColor(p.border);
        g.setStroke(new BasicStroke(1f));
        g.draw(new Ellipse2D.Double(x, y, size, size));
    }

    private static void drawCircleBadge(Graphics2D g, Palette p, int x, int y, int size, String text) {
        g.setColor(p.subCardBg);
        g.fill(new Ellipse2D.Double(x - 2, y - 2, size + 4, size + 4));
        g.setColor(p.neutralBg);
        g.fill(new Ellipse2D.Double(x, y, size, size));
        g.setColor(p.border);
        g.setStroke(new BasicStroke(1f));
        g.draw(new Ellipse2D.Double(x, y, size, size));
        Font f = CardRenderer.font(Font.BOLD, 12);
        g.setFont(f);
        g.setColor(p.textSecondary);
        FontMetrics fm = g.getFontMetrics(f);
        g.drawString(text, x + (size - fm.stringWidth(text)) / 2f, y + (size + fm.getAscent() - fm.getDescent()) / 2f);
    }

    private static void drawRoundAvatar(Graphics2D g, Palette p, BufferedImage img, String login,
                                        int x, int y, int size, double arc) {
        Shape old = g.getClip();
        g.setClip(new RoundRectangle2D.Double(x, y, size, size, arc, arc));
        if (img != null) {
            g.drawImage(img, x, y, size, size, null);
        } else {
            g.setColor(p.neutralBg);
            g.fillRect(x, y, size, size);
            String initial = (login != null && !login.isEmpty())
                    ? login.substring(0, 1).toUpperCase(Locale.ROOT) : "?";
            Font f = CardRenderer.font(Font.BOLD, 18);
            g.setFont(f);
            g.setColor(p.textPrimary);
            FontMetrics fm = g.getFontMetrics(f);
            g.drawString(initial, x + (size - fm.stringWidth(initial)) / 2f, y + (size + fm.getAscent() - fm.getDescent()) / 2f);
        }
        g.setClip(old);
        g.setColor(p.border);
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x, y, size, size, arc, arc));
    }

    private static int measurePillWidth(Graphics2D g, String text, float fontSize) {
        Font f = CardRenderer.font(Font.PLAIN, fontSize);
        return g.getFontMetrics(f).stringWidth(text) + 16;
    }

    private static void drawPill(Graphics2D g, int x, int y, String text, Color bg, Color fg, float fontSize) {
        Font f = CardRenderer.font(Font.PLAIN, fontSize);
        FontMetrics fm = g.getFontMetrics(f);
        int w = fm.stringWidth(text) + 16;
        int h = Math.round(fontSize) + 10;
        g.setColor(bg);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, h, h));
        g.setColor(alpha(fg, 0.35));
        g.setStroke(new BasicStroke(1f));
        g.draw(new RoundRectangle2D.Double(x + 0.5, y + 0.5, w - 1, h - 1, h, h));
        g.setFont(f);
        g.setColor(fg);
        g.drawString(text, x + 8, y + (h + fm.getAscent() - fm.getDescent()) / 2f - 0.5f);
    }

    private static Font fitTitleFont(Graphics2D g, String title, int maxW) {
        for (int sz : new int[]{34, 30, 26}) {
            Font f = CardRenderer.font(Font.BOLD, sz);
            if (g.getFontMetrics(f).stringWidth(title) <= maxW) {
                return f;
            }
        }
        return CardRenderer.font(Font.BOLD, 25);
    }

    /** 中英文混排自动换行（优先在空格或连字符边界换行），超出 maxLines 时末行截断加省略号。 */
    private static List<String> wrapText(Graphics2D g, String text, Font f, int maxW, int maxLines) {
        FontMetrics fm = g.getFontMetrics(f);
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int lastBreakPos = -1;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);
            String ch = new String(Character.toChars(cp));
            if (ch.equals("\n") || ch.equals("\r")) {
                i += charCount;
                continue;
            }
            if (fm.stringWidth(current + ch) <= maxW) {
                current.append(ch);
                if (ch.equals(" ") || ch.equals("-") || ch.equals("_") || ch.equals("/")) {
                    lastBreakPos = current.length();
                }
                i += charCount;
            } else {
                if (lines.size() + 1 == maxLines) {
                    String rem = current + text.substring(i);
                    lines.add(truncate(g, rem, f, maxW));
                    return lines;
                }
                if (lastBreakPos > 0 && lastBreakPos < current.length()) {
                    String head = current.substring(0, lastBreakPos).trim();
                    String tail = current.substring(lastBreakPos);
                    lines.add(head);
                    current.setLength(0);
                    current.append(tail);
                    lastBreakPos = -1;
                } else if (current.length() > 0) {
                    lines.add(current.toString().trim());
                    current.setLength(0);
                    lastBreakPos = -1;
                } else {
                    lines.add(ch);
                    i += charCount;
                }
            }
        }
        if (current.length() > 0 && lines.size() < maxLines) {
            lines.add(current.toString().trim());
        }
        return lines;
    }

    private static String truncate(Graphics2D g, String s, Font f, double maxW) {
        if (s == null || maxW <= 0) return "";
        FontMetrics fm = g.getFontMetrics(f);
        if (fm.stringWidth(s) <= maxW) return s;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int len = Character.charCount(cp);
            String next = sb + s.substring(i, i + len) + "…";
            if (fm.stringWidth(next) > maxW) break;
            sb.append(s, i, i + len);
            i += len;
        }
        return sb + "…";
    }

    private static String formatCommitTime(String isoUtc, ZonedDateTime beijingNow) {
        try {
            Instant committed = Instant.parse(isoUtc);
            Duration diff = Duration.between(committed, beijingNow.toInstant());
            long minutes = Math.max(0, diff.toMinutes());
            if (minutes < 1) return "刚刚";
            if (minutes < 60) return minutes + "m ago";
            long hours = diff.toHours();
            if (hours < 24) return hours + "h ago";
            long days = diff.toDays();
            if (days < 14) return days + "d ago";
            return committed.atZone(ZoneOffset.ofHours(8)).format(DATE_OUT);
        } catch (Exception e) {
            return "";
        }
    }

    private static Color alpha(Color c, double a) {
        int al = Math.max(0, Math.min(255, (int) Math.round(a * 255)));
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), al);
    }

    private static byte[] toPng(BufferedImage img) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("GitHub 卡片 PNG 导出失败: " + e.getMessage(), e);
        }
    }

    private static final class PlacedToken {
        final RunKind kind;
        final String text;
        final int width;

        PlacedToken(RunKind kind, String text, int width) {
            this.kind = kind;
            this.text = text;
            this.width = width;
        }
    }

    private static final class PlacedLine {
        final List<PlacedToken> tokens;
        final int totalWidth;
        final int lineHeight;
        final int ascent;

        PlacedLine(List<PlacedToken> tokens, int totalWidth, int lineHeight, int ascent) {
            this.tokens = tokens;
            this.totalWidth = totalWidth;
            this.lineHeight = lineHeight;
            this.ascent = ascent;
        }
    }

    private static final class PlacedItem {
        final BlockKind kind;
        final Align align;
        final int relX;
        final int relY;
        final int width;
        final int height;
        final int availW;
        final Font font;
        final List<PlacedLine> lines;
        final ReadmeMedia media;
        final String listMarker;
        final String calloutTag;

        PlacedItem(BlockKind kind, Align align, int relX, int relY, int width, int height, int availW,
                   Font font, List<PlacedLine> lines, ReadmeMedia media) {
            this(kind, align, relX, relY, width, height, availW, font, lines, media, null, null);
        }

        PlacedItem(BlockKind kind, Align align, int relX, int relY, int width, int height, int availW,
                   Font font, List<PlacedLine> lines, ReadmeMedia media,
                   String listMarker, String calloutTag) {
            this.kind = kind;
            this.align = align;
            this.relX = relX;
            this.relY = relY;
            this.width = width;
            this.height = height;
            this.availW = availW;
            this.font = font;
            this.lines = lines;
            this.media = media;
            this.listMarker = listMarker;
            this.calloutTag = calloutTag;
        }
    }

    private static int[] computeImageSize(ReadmeMarkdownParser.MediaSpec spec, ReadmeMedia m,
                                          int contentW, int availW) {
        int targetW;
        if (spec.widthPercent != null) {
            targetW = Math.min(availW, Math.max(24, Math.round(contentW * spec.widthPercent)));
        } else if (spec.widthPx != null) {
            targetW = Math.min(availW, Math.max(16, spec.widthPx));
        } else if (m.height() <= 32f && m.width() <= availW * 0.6f) {
            float scale = Math.min(1.2f, availW / Math.max(1f, m.width()));
            targetW = Math.max(12, Math.round(m.width() * scale));
        } else {
            targetW = Math.min(availW, Math.max(24, Math.round(m.width())));
        }
        int targetH = Math.max(12, Math.round(targetW * m.height() / Math.max(1f, m.width())));
        return new int[]{targetW, targetH};
    }

    private static final class ReadmeLayout {
        final List<PlacedItem> items;
        final int panelHeight;

        ReadmeLayout(List<PlacedItem> items, int panelHeight) {
            this.items = items;
            this.panelHeight = panelHeight;
        }
    }

    /** 完整排版 README（无高度截断限制）：支持右浮动图片、明暗主题 picture、SVG/WebP、对齐段落与行内代码标签。 */
    private static ReadmeLayout measureReadme(GitHubRepo repo, Map<String, ReadmeMedia> mediaMap,
                                              int contentW, boolean dark) {
        List<Block> blocks = ReadmeMarkdownParser.parse(
                repo.readmeText(), repo.ownerLogin(), repo.name(), repo.defaultBranch());
        if (blocks.isEmpty()) return null;

        BufferedImage tmp = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D mg = tmp.createGraphics();
        setupGraphics(mg);

        int headerH = 44;
        int topPad = 18;
        int bottomPad = 24;
        int curY = headerH + topPad;

        boolean floatActive = false;
        int floatRightW = 0;
        int floatBottomY = 0;

        List<PlacedItem> items = new ArrayList<>();

        for (Block b : blocks) {
            if (floatActive && curY >= floatBottomY) {
                floatActive = false;
                floatRightW = 0;
            }

            if (b.kind == BlockKind.CLEAR_FLOAT) {
                if (floatActive) {
                    curY = Math.max(curY, floatBottomY + 10);
                    floatActive = false;
                    floatRightW = 0;
                }
                continue;
            }

            if (b.kind == BlockKind.RULE) {
                if (floatActive) {
                    curY = Math.max(curY, floatBottomY + 10);
                    floatActive = false;
                    floatRightW = 0;
                }
                items.add(new PlacedItem(BlockKind.RULE, Align.LEFT, 0, curY + 6, contentW, 1, contentW, null, List.of(), null));
                curY += 20;
                continue;
            }

            if (b.kind == BlockKind.FLOAT_RIGHT) {
                if (floatActive) {
                    curY = Math.max(curY, floatBottomY + 12);
                }
                String url = b.media.urlForTheme(dark);
                ReadmeMedia m = url != null ? mediaMap.get(url) : null;
                if (m != null) {
                    float pct = b.media.widthPercent != null ? Math.max(0.28f, Math.min(0.55f, b.media.widthPercent)) : 0.45f;
                    int drawW = b.media.widthPx != null
                            ? Math.min((int) (contentW * 0.55f), Math.max(120, b.media.widthPx))
                            : Math.round(contentW * pct);
                    int drawH = Math.max(36, Math.round(drawW * m.height() / m.width()));
                    items.add(new PlacedItem(BlockKind.FLOAT_RIGHT, Align.RIGHT, contentW - drawW, curY, drawW, drawH, drawW, null, List.of(), m));
                    floatRightW = drawW;
                    floatBottomY = curY + drawH;
                    floatActive = true;
                } else if (b.media.alt != null && !b.media.alt.isBlank()) {
                    List<InlineRun> altRun = List.of(new InlineRun(RunKind.CODE_CHIP, b.media.alt));
                    Font f = CardRenderer.font(Font.PLAIN, 12.5f);
                    List<PlacedLine> lines = wrapRuns(mg, altRun, f, contentW);
                    if (!lines.isEmpty()) {
                        int h = sumLineHeight(lines);
                        items.add(new PlacedItem(BlockKind.TEXT, Align.RIGHT, 0, curY, contentW, h, contentW, f, lines, null));
                        curY += h + 8;
                    }
                }
                continue;
            }

            int availW = floatActive ? Math.max(220, contentW - floatRightW - 22) : contentW;

            if (b.kind == BlockKind.IMAGE) {
                String url = b.media.urlForTheme(dark);
                ReadmeMedia m = url != null ? mediaMap.get(url) : null;
                if (m != null) {
                    int[] sz = computeImageSize(b.media, m, contentW, availW);
                    int targetW = sz[0];
                    int targetH = sz[1];
                    int relX = b.align == Align.CENTER ? (availW - targetW) / 2
                            : b.align == Align.RIGHT ? (availW - targetW) : 0;
                    items.add(new PlacedItem(BlockKind.IMAGE, b.align, relX, curY, targetW, targetH, availW, null, List.of(), m));
                    curY += targetH + 12;
                } else if (b.media.alt != null && !b.media.alt.isBlank()) {
                    List<InlineRun> altRun = List.of(new InlineRun(RunKind.BOLD, b.media.alt));
                    Font f = CardRenderer.font(Font.BOLD, 16);
                    List<PlacedLine> lines = wrapRuns(mg, altRun, f, availW);
                    if (!lines.isEmpty()) {
                        int h = sumLineHeight(lines);
                        items.add(new PlacedItem(BlockKind.TEXT, b.align, 0, curY, availW, h, availW, f, lines, null));
                        curY += h + 8;
                    }
                }
                continue;
            }

            if (b.kind == BlockKind.IMAGE_ROW && !b.mediaRow.isEmpty()) {
                final int gap = 8;
                final int rowGap = 6;
                List<List<PlacedItem>> rows = new ArrayList<>();
                List<Integer> rowWidths = new ArrayList<>();
                List<Integer> rowHeights = new ArrayList<>();
                List<PlacedItem> curRow = new ArrayList<>();
                int rowW = 0;
                int rowH = 0;
                List<String> fallbackAlts = new ArrayList<>();

                for (ReadmeMarkdownParser.MediaSpec spec : b.mediaRow) {
                    String url = spec.urlForTheme(dark);
                    ReadmeMedia m = url != null ? mediaMap.get(url) : null;
                    if (m == null) {
                        if (spec.alt != null && !spec.alt.isBlank()) fallbackAlts.add(spec.alt);
                        continue;
                    }
                    int[] sz = computeImageSize(spec, m, contentW, availW);
                    int iw = sz[0];
                    int ih = sz[1];
                    int needed = curRow.isEmpty() ? iw : (gap + iw);
                    if (!curRow.isEmpty() && rowW + needed > availW) {
                        rows.add(curRow);
                        rowWidths.add(rowW);
                        rowHeights.add(rowH);
                        curRow = new ArrayList<>();
                        rowW = 0;
                        rowH = 0;
                    }
                    int localX = curRow.isEmpty() ? 0 : rowW + gap;
                    curRow.add(new PlacedItem(BlockKind.IMAGE, b.align, localX, 0, iw, ih, availW, null, List.of(), m));
                    rowW = localX + iw;
                    rowH = Math.max(rowH, ih);
                }
                if (!curRow.isEmpty()) {
                    rows.add(curRow);
                    rowWidths.add(rowW);
                    rowHeights.add(rowH);
                }
                if (!rows.isEmpty()) {
                    for (int r = 0; r < rows.size(); r++) {
                        List<PlacedItem> row = rows.get(r);
                        int rw = rowWidths.get(r);
                        int rh = rowHeights.get(r);
                        int startX = b.align == Align.CENTER ? Math.max(0, (availW - rw) / 2)
                                : b.align == Align.RIGHT ? Math.max(0, availW - rw) : 0;
                        for (PlacedItem badge : row) {
                            int dy = (rh - badge.height) / 2;
                            items.add(new PlacedItem(BlockKind.IMAGE, b.align, startX + badge.relX, curY + dy,
                                    badge.width, badge.height, availW, null, List.of(), badge.media));
                        }
                        curY += rh + rowGap;
                    }
                    curY += 6;
                } else if (!fallbackAlts.isEmpty()) {
                    List<InlineRun> altRun = List.of(new InlineRun(RunKind.CODE_CHIP, String.join("  ", fallbackAlts)));
                    Font f = CardRenderer.font(Font.PLAIN, 12.5f);
                    List<PlacedLine> lines = wrapRuns(mg, altRun, f, availW);
                    if (!lines.isEmpty()) {
                        int h = sumLineHeight(lines);
                        items.add(new PlacedItem(BlockKind.TEXT, b.align, 0, curY, availW, h, availW, f, lines, null));
                        curY += h + 8;
                    }
                }
                continue;
            }

            if (b.kind == BlockKind.CODE) {
                Font font = fontForReadmeBlock(BlockKind.CODE);
                FontMetrics fm = mg.getFontMetrics(font);
                int lineH = fm.getAscent() + fm.getDescent() + 4;
                List<PlacedLine> codePlaced = new ArrayList<>();
                for (String cl : b.codeLines) {
                    String safe = sanitizeForFont(cl);
                    List<String> wrapped = wrapText(mg, safe.isEmpty() ? " " : safe, font, availW - 24, 100);
                    for (String wl : wrapped) {
                        int lw = fm.stringWidth(wl);
                        codePlaced.add(new PlacedLine(List.of(new PlacedToken(RunKind.TEXT, wl, lw)), lw, lineH, fm.getAscent()));
                    }
                }
                if (!codePlaced.isEmpty()) {
                    int boxH = sumLineHeight(codePlaced) + 20;
                    items.add(new PlacedItem(BlockKind.CODE, Align.LEFT, 0, curY, availW, boxH, availW, font, codePlaced, null));
                    curY += boxH + 10;
                }
                continue;
            }

            Font font = fontForReadmeBlock(b.kind);
            int indent = 0;
            if (b.kind == BlockKind.LIST) {
                if (b.listMarker != null && !b.listMarker.isBlank()) {
                    indent = Math.max(24, mg.getFontMetrics(font).stringWidth(b.listMarker) + 8);
                } else {
                    indent = 18;
                }
            } else if (b.kind == BlockKind.QUOTE) {
                indent = 14;
            }
            int lineMaxW = Math.max(120, availW - indent);
            List<PlacedLine> lines = wrapRuns(mg, b.runs, font, lineMaxW);
            int calloutHeaderH = 0;
            if (b.kind == BlockKind.QUOTE && b.calloutTag != null && !b.calloutTag.isBlank()) {
                calloutHeaderH = mg.getFontMetrics(CardRenderer.font(Font.BOLD, 13f)).getHeight() + 4;
            }
            if (lines.isEmpty() && calloutHeaderH == 0) continue;

            int h = calloutHeaderH + sumLineHeight(lines);
            int extraAfter = switch (b.kind) {
                case H1 -> 12;
                case H2 -> 10;
                case H3 -> 7;
                case LIST -> 6;
                case QUOTE -> 9;
                default -> 9;
            };
            items.add(new PlacedItem(b.kind, b.align, indent, curY, lineMaxW, h, lineMaxW, font, lines, null,
                    b.listMarker, b.calloutTag));
            curY += h + extraAfter;
        }

        if (floatActive) {
            curY = Math.max(curY, floatBottomY + 6);
        }
        mg.dispose();
        if (items.isEmpty()) return null;
        return new ReadmeLayout(items, curY + bottomPad);
    }

    private static int sumLineHeight(List<PlacedLine> lines) {
        int sum = 0;
        for (PlacedLine l : lines) sum += l.lineHeight;
        return sum;
    }

    private static List<PlacedLine> wrapRuns(Graphics2D g, List<InlineRun> runs, Font baseFont, int maxW) {
        FontMetrics baseFm = g.getFontMetrics(baseFont);
        Font chipFont = CardRenderer.font(Font.PLAIN, Math.max(11.5f, baseFont.getSize2D() - 1f));
        FontMetrics chipFm = g.getFontMetrics(chipFont);
        int lineH = Math.max(baseFm.getAscent() + baseFm.getDescent() + 6,
                chipFm.getAscent() + chipFm.getDescent() + 10);

        // 先把每个 InlineRun 拆成可换行的原子 token
        List<PlacedToken> atoms = new ArrayList<>();
        for (InlineRun r : runs) {
            String clean = sanitizeForFont(r.text);
            if (clean.isEmpty()) continue;
            if (r.kind == RunKind.CODE_CHIP) {
                int cw = Math.min(maxW, chipFm.stringWidth(clean) + 14);
                atoms.add(new PlacedToken(RunKind.CODE_CHIP, clean, cw));
            } else {
                tokenizeTextIntoAtoms(clean, r.kind, baseFm, maxW, atoms);
            }
        }

        List<PlacedLine> lines = new ArrayList<>();
        List<PlacedToken> cur = new ArrayList<>();
        int curW = 0;

        for (PlacedToken tok : atoms) {
            boolean isSpaceOnly = tok.kind != RunKind.CODE_CHIP && tok.text.trim().isEmpty();
            if (cur.isEmpty() && isSpaceOnly) continue;

            int gap = (!cur.isEmpty() && (tok.kind == RunKind.CODE_CHIP || cur.get(cur.size() - 1).kind == RunKind.CODE_CHIP) && !isSpaceOnly) ? 4 : 0;
            if (!cur.isEmpty() && curW + gap + tok.width > maxW) {
                trimTrailingSpace(cur);
                if (!cur.isEmpty()) {
                    lines.add(new PlacedLine(List.copyOf(cur), measureLineWidth(cur), lineH, baseFm.getAscent()));
                }
                cur.clear();
                curW = 0;
                if (isSpaceOnly) continue;
                gap = 0;
            }
            cur.add(tok);
            curW += gap + tok.width;
        }
        trimTrailingSpace(cur);
        if (!cur.isEmpty()) {
            lines.add(new PlacedLine(List.copyOf(cur), measureLineWidth(cur), lineH, baseFm.getAscent()));
        }
        return lines;
    }

    private static void tokenizeTextIntoAtoms(String text, RunKind kind, FontMetrics fm, int maxW, List<PlacedToken> out) {
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int len = Character.charCount(cp);
            String ch = new String(Character.toChars(cp));
            boolean isCjk = Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN
                    || Character.UnicodeScript.of(cp) == Character.UnicodeScript.HIRAGANA
                    || Character.UnicodeScript.of(cp) == Character.UnicodeScript.KATAKANA;

            if (Character.isWhitespace(cp)) {
                flushWordToken(word, kind, fm, maxW, out);
                out.add(new PlacedToken(kind, " ", fm.stringWidth(" ")));
            } else if (isCjk) {
                flushWordToken(word, kind, fm, maxW, out);
                out.add(new PlacedToken(kind, ch, fm.stringWidth(ch)));
            } else {
                word.append(ch);
            }
            i += len;
        }
        flushWordToken(word, kind, fm, maxW, out);
    }

    private static void flushWordToken(StringBuilder word, RunKind kind, FontMetrics fm, int maxW, List<PlacedToken> out) {
        if (word.length() == 0) return;
        String s = word.toString();
        word.setLength(0);
        if (fm.stringWidth(s) <= maxW) {
            out.add(new PlacedToken(kind, s, fm.stringWidth(s)));
            return;
        }
        // 单个超长无空格串兜底按字符切分
        StringBuilder part = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int len = Character.charCount(cp);
            String ch = s.substring(i, i + len);
            if (part.length() > 0 && fm.stringWidth(part + ch) > maxW) {
                String ps = part.toString();
                out.add(new PlacedToken(kind, ps, fm.stringWidth(ps)));
                part.setLength(0);
            }
            part.append(ch);
            i += len;
        }
        if (part.length() > 0) {
            String ps = part.toString();
            out.add(new PlacedToken(kind, ps, fm.stringWidth(ps)));
        }
    }

    private static void trimTrailingSpace(List<PlacedToken> tokens) {
        while (!tokens.isEmpty()) {
            PlacedToken last = tokens.get(tokens.size() - 1);
            if (last.kind != RunKind.CODE_CHIP && last.text.trim().isEmpty()) {
                tokens.remove(tokens.size() - 1);
            } else {
                break;
            }
        }
    }

    private static int measureLineWidth(List<PlacedToken> tokens) {
        int sum = 0;
        for (int i = 0; i < tokens.size(); i++) {
            PlacedToken t = tokens.get(i);
            if (i > 0 && (t.kind == RunKind.CODE_CHIP || tokens.get(i - 1).kind == RunKind.CODE_CHIP)) {
                sum += 4;
            }
            sum += t.width;
        }
        return sum;
    }

    private static void drawReadmePanel(Graphics2D g, Palette p, ReadmeLayout layout,
                                        int cardX, int cardY, int cardW, int pad) {
        int headerH = 44;
        int baseX = cardX + pad;
        int contentW = cardW - 2 * pad;

        drawBookIcon(g, baseX + 7, cardY + 22, p.accent);
        Font hdrFont = CardRenderer.font(Font.BOLD, 13);
        g.setFont(hdrFont);
        g.setColor(p.textPrimary);
        g.drawString("README.md", baseX + 22, cardY + 27);

        g.setColor(p.divider);
        g.setStroke(new BasicStroke(1f));
        g.draw(new Line2D.Double(cardX + 1, cardY + headerH, cardX + cardW - 1, cardY + headerH));

        for (PlacedItem item : layout.items) {
            int iy = cardY + item.relY;
            if (item.kind == BlockKind.RULE) {
                g.setColor(p.divider);
                g.setStroke(new BasicStroke(1f));
                g.draw(new Line2D.Double(baseX, iy, baseX + item.width, iy));
                continue;
            }
            if (item.kind == BlockKind.IMAGE || item.kind == BlockKind.FLOAT_RIGHT) {
                if (item.media != null) {
                    double arc = item.media.isVector() ? 0 : (item.height <= 32 ? 4 : 10);
                    item.media.render(g, baseX + item.relX, iy, item.width, item.height, arc);
                }
                continue;
            }
            if (item.kind == BlockKind.CODE) {
                g.setColor(p.subCardBg);
                g.fill(new RoundRectangle2D.Double(baseX, iy, item.width, item.height, 8, 8));
                g.setColor(p.border);
                g.setStroke(new BasicStroke(1f));
                g.draw(new RoundRectangle2D.Double(baseX + 0.5, iy + 0.5, item.width - 1, item.height - 1, 8, 8));
                g.setFont(item.font);
                g.setColor(p.textPrimary);
                int ly = iy + 10;
                for (PlacedLine l : item.lines) {
                    g.drawString(l.tokens.get(0).text, baseX + 12, ly + l.ascent);
                    ly += l.lineHeight;
                }
                continue;
            }

            int curLineY = iy;
            if (item.kind == BlockKind.QUOTE) {
                g.setColor(calloutColor(item.calloutTag, p));
                g.fill(new RoundRectangle2D.Double(baseX, iy + 2, 3, Math.max(12, item.height - 6), 2, 2));
                if (item.calloutTag != null && !item.calloutTag.isBlank()) {
                    Font tagFont = CardRenderer.font(Font.BOLD, 13f);
                    FontMetrics tagFm = g.getFontMetrics(tagFont);
                    g.setFont(tagFont);
                    int tagBaseline = iy + tagFm.getAscent();
                    g.drawString(item.calloutTag, baseX + item.relX, tagBaseline);
                    g.drawString(item.calloutTag, baseX + item.relX + 0.45f, tagBaseline);
                    curLineY += tagFm.getHeight() + 4;
                }
            } else if (item.kind == BlockKind.LIST && !item.lines.isEmpty()) {
                if (item.listMarker != null && !item.listMarker.isBlank()) {
                    g.setFont(item.font);
                    g.setColor(p.accent);
                    g.drawString(item.listMarker, baseX, iy + item.lines.get(0).ascent);
                } else {
                    g.setColor(p.accent);
                    g.fill(new Ellipse2D.Double(baseX + 4, iy + item.lines.get(0).ascent - 6, 5, 5));
                }
            }

            Font chipFont = CardRenderer.font(Font.PLAIN, Math.max(11.5f, item.font.getSize2D() - 1f));
            FontMetrics chipFm = g.getFontMetrics(chipFont);
            boolean heading = item.kind == BlockKind.H1 || item.kind == BlockKind.H2 || item.kind == BlockKind.H3;

            for (PlacedLine line : item.lines) {
                int lx = baseX + item.relX;
                if (item.align == Align.CENTER) {
                    lx += Math.max(0, (item.availW - line.totalWidth) / 2);
                } else if (item.align == Align.RIGHT) {
                    lx += Math.max(0, item.availW - line.totalWidth);
                }
                int baseline = curLineY + line.ascent;
                for (int i = 0; i < line.tokens.size(); i++) {
                    PlacedToken tok = line.tokens.get(i);
                    if (i > 0 && (tok.kind == RunKind.CODE_CHIP || line.tokens.get(i - 1).kind == RunKind.CODE_CHIP)) {
                        lx += 4;
                    }
                    if (tok.kind == RunKind.CODE_CHIP) {
                        int chipH = chipFm.getAscent() + chipFm.getDescent() + 6;
                        int chipY = baseline - chipFm.getAscent() - 3;
                        g.setColor(p.subCardBg);
                        g.fill(new RoundRectangle2D.Double(lx, chipY, tok.width, chipH, 6, 6));
                        g.setColor(p.border);
                        g.setStroke(new BasicStroke(1f));
                        g.draw(new RoundRectangle2D.Double(lx + 0.5, chipY + 0.5, tok.width - 1, chipH - 1, 6, 6));
                        g.setFont(chipFont);
                        g.setColor(p.textPrimary);
                        g.drawString(truncate(g, tok.text, chipFont, tok.width - 10), lx + 7, baseline);
                    } else if (tok.kind == RunKind.LINK) {
                        g.setFont(item.font);
                        g.setColor(p.accent);
                        g.drawString(tok.text, lx, baseline);
                    } else if (tok.kind == RunKind.BOLD || heading) {
                        g.setFont(item.font);
                        g.setColor(p.textPrimary);
                        g.drawString(tok.text, lx, baseline);
                        g.drawString(tok.text, lx + 0.45f, baseline);
                    } else {
                        g.setFont(item.font);
                        g.setColor(p.textSecondary);
                        g.drawString(tok.text, lx, baseline);
                    }
                    lx += tok.width;
                }
                curLineY += line.lineHeight;
            }

            if (item.kind == BlockKind.H1 || item.kind == BlockKind.H2) {
                g.setColor(p.divider);
                g.setStroke(new BasicStroke(1f));
                g.draw(new Line2D.Double(baseX, iy + item.height + 4, baseX + contentW, iy + item.height + 4));
            }
        }
    }

    private static Color calloutColor(String tag, Palette p) {
        if (tag == null) return p.accent;
        boolean dark = p.subCardBg.getRed() < 128;
        return switch (tag) {
            case "TIP" -> dark ? new Color(0x3FB950) : new Color(0x1A7F37);
            case "IMPORTANT" -> dark ? new Color(0xA371F7) : new Color(0x8250DF);
            case "WARNING" -> dark ? new Color(0xD29922) : new Color(0x9A6700);
            case "CAUTION" -> dark ? new Color(0xF85149) : new Color(0xCF222E);
            default -> p.accent;
        };
    }

    private static void drawBookIcon(Graphics2D g, double cx, double cy, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Double(cx - 6.5, cy - 7, 13, 14, 2.5, 2.5));
        g.draw(new Line2D.Double(cx - 3.5, cy - 2.5, cx + 3.5, cy - 2.5));
        g.draw(new Line2D.Double(cx - 3.5, cy + 1, cx + 3.5, cy + 1));
        g.draw(new Line2D.Double(cx - 3.5, cy + 4.5, cx + 1.5, cy + 4.5));
    }

    private static Font fontForReadmeBlock(BlockKind kind) {
        return switch (kind) {
            case H1 -> CardRenderer.font(Font.BOLD, 19.5f);
            case H2 -> CardRenderer.font(Font.BOLD, 16.5f);
            case H3 -> CardRenderer.font(Font.BOLD, 14.5f);
            case CODE -> CardRenderer.font(Font.PLAIN, 12.5f);
            default -> CardRenderer.font(Font.PLAIN, 13.5f);
        };
    }

    /** 过滤 raw.ttf 不支持的 Emoji 等字符，避免出现缺字方块。 */
    private static String sanitizeForFont(String text) {
        if (text == null || text.isEmpty()) return "";
        Font f = CardRenderer.font(Font.PLAIN, 14);
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int len = Character.charCount(cp);
            if (cp == '\t') {
                sb.append("  ");
            } else if (cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D) {
                // 忽略 Emoji 变体选择符与零宽连接符
            } else if (Character.isWhitespace(cp) || f.canDisplay(cp)) {
                sb.appendCodePoint(cp);
            }
            i += len;
        }
        return sb.toString();
    }

    private static final class BadgeSpec {
        final String text;
        final Color bg;
        final Color fg;

        BadgeSpec(String text, Color bg, Color fg) {
            this.text = text;
            this.bg = bg;
            this.fg = fg;
        }
    }
}
