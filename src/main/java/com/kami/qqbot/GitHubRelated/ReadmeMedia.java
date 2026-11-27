package com.kami.qqbot.GitHubRelated;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.FloatSize;
import com.github.weisj.jsvg.view.ViewBox;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;

/** 封装 README 内嵌图片资源：支持光栅图片（含 WebP/PNG/JPEG/GIF）与矢量 SVG。 */
public final class ReadmeMedia {

    private final BufferedImage raster;
    private final SVGDocument svg;
    private final float width;
    private final float height;

    private ReadmeMedia(BufferedImage raster, SVGDocument svg, float width, float height) {
        this.raster = raster;
        this.svg = svg;
        this.width = width;
        this.height = height;
    }

    public static ReadmeMedia fromRaster(BufferedImage image) {
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) return null;
        return new ReadmeMedia(image, null, image.getWidth(), image.getHeight());
    }

    public static ReadmeMedia fromSvg(SVGDocument doc) {
        if (doc == null) return null;
        FloatSize size = doc.size();
        float w = size.width > 0 ? size.width : 400f;
        float h = size.height > 0 ? size.height : 200f;
        return new ReadmeMedia(null, doc, w, h);
    }

    /** 根据 URL/Content-Type 及字节头自动解码 SVG 或光栅图片（含 WebP）。 */
    public static ReadmeMedia decode(byte[] bytes, String url, String contentType) {
        if (bytes == null || bytes.length == 0) return null;
        if (looksLikeSvg(bytes, url, contentType)) {
            try {
                SVGDocument doc = new SVGLoader().load(
                        new ByteArrayInputStream(bytes), null, LoaderContext.createDefault());
                return fromSvg(doc);
            } catch (Exception e) {
                return null;
            }
        }
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (iis == null) return null;
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                BufferedImage img = reader.read(0);
                return fromRaster(img);
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            return null;
        }
    }

    static boolean looksLikeSvg(byte[] bytes, String url, String contentType) {
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("svg")) return true;
        if (url != null) {
            String clean = url.toLowerCase(Locale.ROOT);
            int q = clean.indexOf('?');
            if (q >= 0) clean = clean.substring(0, q);
            if (clean.endsWith(".svg")) return true;
        }
        int checkLen = Math.min(bytes.length, 512);
        String head = new String(bytes, 0, checkLen, StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
        return head.startsWith("<svg") || (head.startsWith("<?xml") && head.contains("<svg"));
    }

    public float width() { return width; }
    public float height() { return height; }
    public boolean isVector() { return svg != null; }

    public void render(Graphics2D g, float x, float y, float targetW, float targetH, double cornerArc) {
        if (targetW <= 0 || targetH <= 0) return;
        if (svg != null) {
            Shape oldClip = g.getClip();
            g.clip(new java.awt.geom.Rectangle2D.Float(x, y, targetW, targetH));
            svg.render((java.awt.Component) null, g, new ViewBox(x, y, targetW, targetH));
            g.setClip(oldClip);
        } else if (raster != null) {
            Shape oldClip = g.getClip();
            if (cornerArc > 0) {
                g.clip(new RoundRectangle2D.Double(x, y, targetW, targetH, cornerArc, cornerArc));
            }
            g.drawImage(raster, Math.round(x), Math.round(y), Math.round(targetW), Math.round(targetH), null);
            g.setClip(oldClip);
        }
    }
}
