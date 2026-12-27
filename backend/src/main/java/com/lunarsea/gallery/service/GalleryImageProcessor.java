package com.lunarsea.gallery.service;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifDirectoryBase;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.lunarsea.common.exception.BadRequestException;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Turns an admin-uploaded original into the same gallery derivatives as the
 * Python importer: a display copy (long side <= 1800), a thumbnail (long side
 * <= 520), a five-colour palette and a colour-room slug.
 *
 * <p>Unlike the batch importer, uploads are encoded as JPEG because the JVM
 * can write JPEG/PNG/GIF natively but not WebP. WebP originals can still be
 * read through the bundled TwelveMonkeys ImageIO plugin.</p>
 */
@Component
public class GalleryImageProcessor {

    public static final int DISPLAY_MAX_SIDE = 1800;
    public static final int THUMB_MAX_SIDE = 520;
    private static final float DISPLAY_QUALITY = 0.86f;
    private static final float THUMB_QUALITY = 0.78f;
    private static final int[] HUE_BOUNDS = {15, 68, 198, 290};
    private static final String[] HUE_SLUGS = {"crimson", "amber", "verdant", "indigo"};
    private static final Set<String> SUPPORTED = Set.of("JPEG", "PNG", "GIF", "WEBP");

    public record ProcessedImage(
            byte[] displayJpeg,
            byte[] thumbnailJpeg,
            int width,
            int height,
            String format,
            int frames,
            List<String> palette,
            String category
    ) {
        public boolean animated() {
            return frames > 1;
        }
    }

    public ProcessedImage process(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new BadRequestException("请选择要添加的图片");
        }
        int orientation = readExifOrientation(bytes);
        BufferedImage source;
        String format;
        int frames;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw new BadRequestException("无法读取这张图片");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new BadRequestException("仅支持 JPG、PNG、GIF、WebP 图片");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, false, true);
                format = normalizeFormat(reader.getFormatName());
                if (!SUPPORTED.contains(format)) {
                    throw new BadRequestException("仅支持 JPG、PNG、GIF、WebP 图片");
                }
                frames = readFrameCount(reader);
                int declaredWidth = reader.getWidth(0);
                int declaredHeight = reader.getHeight(0);
                if (declaredWidth <= 0 || declaredHeight <= 0
                        || declaredWidth > 20_000 || declaredHeight > 20_000
                        || (long) declaredWidth * declaredHeight > 100_000_000L) {
                    throw new BadRequestException("图片尺寸过大或无效（最大支持 20000×20000 且不超过 1 亿像素）");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                source = reader.read(0, param);
                if (source == null) {
                    throw new BadRequestException("无法识别这张图片");
                }
            } finally {
                reader.dispose();
            }
        } catch (BadRequestException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new BadRequestException("无法识别这张图片，请上传有效的 JPG、PNG、GIF 或 WebP 文件");
        }

        BufferedImage oriented = applyExifOrientation(source, orientation);
        if (oriented.getWidth() < 1 || oriented.getHeight() < 1) {
            throw new BadRequestException("图片尺寸不正确");
        }
        int width = oriented.getWidth();
        int height = oriented.getHeight();

        BufferedImage display = scaleToFit(oriented, DISPLAY_MAX_SIDE);
        BufferedImage thumbnail = scaleToFit(oriented, THUMB_MAX_SIDE);
        byte[] displayJpeg = encodeJpeg(display, DISPLAY_QUALITY);
        byte[] thumbnailJpeg = encodeJpeg(thumbnail, THUMB_QUALITY);

        BufferedImage analysis = scaleToFit(oriented, 128);
        Analysis measured = analyse(analysis);

        return new ProcessedImage(
                displayJpeg,
                thumbnailJpeg,
                width,
                height,
                format,
                frames,
                measured.palette(),
                measured.category()
        );
    }

    private int readFrameCount(ImageReader reader) {
        try {
            int count = reader.getNumImages(true);
            return Math.max(1, count);
        } catch (IOException | RuntimeException exception) {
            return 1;
        }
    }

    private String normalizeFormat(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (value.contains("JPEG") || value.equals("JPG")) {
            return "JPEG";
        }
        if (value.equals("PNG")) {
            return "PNG";
        }
        if (value.equals("GIF")) {
            return "GIF";
        }
        if (value.contains("WEBP")) {
            return "WEBP";
        }
        return value;
    }

    private int readExifOrientation(byte[] bytes) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(bytes));
            for (ExifIFD0Directory directory : metadata.getDirectoriesOfType(ExifIFD0Directory.class)) {
                Integer value = directory.getInteger(ExifDirectoryBase.TAG_ORIENTATION);
                if (value != null && value >= 1 && value <= 8) {
                    return value;
                }
            }
        } catch (Exception ignored) {
            // Not every format carries EXIF; orientation 1 is the safe default.
        }
        return 1;
    }

    /**
     * Applies the EXIF orientation to actual pixels. Java ImageIO has no
     * ImageOps.exif_transpose equivalent, so the eight EXIF cases are mapped to
     * affine transforms here. Destination dimensions follow orientation.
     */
    private BufferedImage applyExifOrientation(BufferedImage source, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return source;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        boolean swap = orientation >= 5;
        int destW = swap ? h : w;
        int destH = swap ? w : h;
        int type = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage dest = new BufferedImage(destW, destH, type);
        Graphics2D graphics = dest.createGraphics();
        try {
            AffineTransform transform = switch (orientation) {
                case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);       // flip horizontal
                case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);      // rotate 180
                case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);       // flip vertical
                case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);        // transpose
                case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);       // rotate 90 CW
                case 7 -> new AffineTransform(0, -1, -1, 0, h, w);      // transverse
                case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);       // rotate 90 CCW
                default -> new AffineTransform();
            };
            graphics.setTransform(transform);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return dest;
    }

    private BufferedImage scaleToFit(BufferedImage source, int maxSide) {
        int w = source.getWidth();
        int h = source.getHeight();
        int longSide = Math.max(w, h);
        if (longSide <= maxSide) {
            return source;
        }
        double scale = (double) maxSide / longSide;
        int targetW = Math.max(1, (int) Math.round(w * scale));
        int targetH = Math.max(1, (int) Math.round(h * scale));
        return drawScaled(source, targetW, targetH);
    }

    private BufferedImage drawScaled(BufferedImage source, int targetW, int targetH) {
        int type = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage dest = new BufferedImage(targetW, targetH, type);
        Graphics2D graphics = dest.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(source, 0, 0, targetW, targetH, null);
        } finally {
            graphics.dispose();
        }
        return dest;
    }

    private byte[] encodeJpeg(BufferedImage source, float quality) {
        BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            graphics.setComposite(AlphaComposite.SrcOver);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IllegalStateException("No JPEG ImageWriter available");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to encode gallery derivative", exception);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }

    private record Analysis(List<String> palette, String category) {
    }

    private Analysis analyse(BufferedImage sample) {
        int w = sample.getWidth();
        int h = sample.getHeight();
        int[] counts = new int[4096];
        long[] sumR = new long[4096];
        long[] sumG = new long[4096];
        long[] sumB = new long[4096];
        double[] weights = new double[HUE_SLUGS.length];
        int selected = 0;
        int pixels = w * h;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = sample.getRGB(x, y);
                int a = (argb >>> 24) & 0xff;
                int rawR = (argb >>> 16) & 0xff;
                int rawG = (argb >>> 8) & 0xff;
                int rawB = argb & 0xff;
                double alpha = a / 255.0;
                // Transparent artwork is measured over warm paper white.
                int r = (int) Math.round(rawR * alpha + 246 * (1 - alpha));
                int g = (int) Math.round(rawG * alpha + 245 * (1 - alpha));
                int b = (int) Math.round(rawB * alpha + 241 * (1 - alpha));
                int key = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
                counts[key]++;
                sumR[key] += r;
                sumG[key] += g;
                sumB[key] += b;
                double rf = r / 255.0;
                double gf = g / 255.0;
                double bf = b / 255.0;
                double max = Math.max(rf, Math.max(gf, bf));
                double min = Math.min(rf, Math.min(gf, bf));
                double delta = max - min;
                double sat = max > 1e-6 ? delta / max : 0;
                double value = max;
                if (sat > 0.15 && value > 0.12) {
                    double hue;
                    if (delta < 1e-6) {
                        hue = 0;
                    } else if (max == rf) {
                        hue = 60.0 * (((gf - bf) / delta) % 6);
                        if (hue < 0) {
                            hue += 360.0;
                        }
                    } else if (max == gf) {
                        hue = 60.0 * ((bf - rf) / delta + 2);
                    } else {
                        hue = 60.0 * ((rf - gf) / delta + 4);
                    }
                    int bucket;
                    if (hue < HUE_BOUNDS[0] || hue >= HUE_BOUNDS[3]) {
                        bucket = 0;
                    } else if (hue < HUE_BOUNDS[1]) {
                        bucket = 1;
                    } else if (hue < HUE_BOUNDS[2]) {
                        bucket = 2;
                    } else {
                        bucket = 3;
                    }
                    weights[bucket] += sat * value;
                    selected++;
                }
            }
        }

        List<String> palette = buildPalette(counts, sumR, sumG, sumB);
        double chromaticRatio = (double) selected / pixels;
        double meanWeight = 0;
        for (double weight : weights) {
            meanWeight += weight;
        }
        meanWeight /= pixels;
        if (chromaticRatio < 0.10 || meanWeight < 0.035) {
            return new Analysis(palette, "mono");
        }
        int best = 0;
        for (int i = 1; i < weights.length; i++) {
            if (weights[i] > weights[best]) {
                best = i;
            }
        }
        if (weights[best] <= 0) {
            return new Analysis(palette, "mono");
        }
        return new Analysis(palette, HUE_SLUGS[best]);
    }

    private List<String> buildPalette(int[] counts, long[] sumR, long[] sumG, long[] sumB) {
        List<Integer> buckets = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) {
                buckets.add(i);
            }
        }
        buckets.sort(Comparator.comparingInt((Integer index) -> counts[index]).reversed());
        List<String> palette = new ArrayList<>();
        List<int[]> chosen = new ArrayList<>();
        for (int index : buckets) {
            int[] rgb = averageColor(index, counts, sumR, sumG, sumB);
            if (chosen.stream().noneMatch(existing -> colourDistance(existing, rgb) < 28 * 28)) {
                palette.add(hex(rgb));
                chosen.add(rgb);
                if (palette.size() == 5) {
                    break;
                }
            }
        }
        if (palette.size() < 5) {
            for (int index : buckets) {
                int[] rgb = averageColor(index, counts, sumR, sumG, sumB);
                String value = hex(rgb);
                if (!palette.contains(value)) {
                    palette.add(value);
                    if (palette.size() == 5) {
                        break;
                    }
                }
            }
        }
        int pad = 0;
        while (palette.size() < 5 && pad < 64) {
            int[] base = chosen.isEmpty() ? new int[]{128, 128, 128} : chosen.get(pad % chosen.size());
            int shift = 16 + pad * 13;
            int signR = base[0] > 200 ? -1 : 1;
            int signG = base[1] < 55 ? 1 : -1;
            int signB = base[2] > 200 ? -1 : 1;
            int[] tinted = {
                    clamp(base[0] + signR * shift),
                    clamp(base[1] + signG * shift),
                    clamp(base[2] + signB * (shift / 2))
            };
            String value = hex(tinted);
            if (!palette.contains(value)) {
                palette.add(value);
            }
            pad++;
        }
        String[] fallback = {"#1f2937", "#475569", "#94a3b8", "#cbd5e1", "#f1f5f9"};
        for (String color : fallback) {
            if (palette.size() >= 5) {
                break;
            }
            if (!palette.contains(color)) {
                palette.add(color);
            }
        }
        return palette;
    }

    private int[] averageColor(int index, int[] counts, long[] sumR, long[] sumG, long[] sumB) {
        int count = Math.max(1, counts[index]);
        return new int[]{
                (int) Math.round((double) sumR[index] / count),
                (int) Math.round((double) sumG[index] / count),
                (int) Math.round((double) sumB[index] / count)
        };
    }

    private int colourDistance(int[] a, int[] b) {
        int dr = a[0] - b[0];
        int dg = a[1] - b[1];
        int db = a[2] - b[2];
        return dr * dr + dg * dg + db * db;
    }

    private int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private String hex(int[] rgb) {
        return String.format("#%02X%02X%02X", clamp(rgb[0]), clamp(rgb[1]), clamp(rgb[2]));
    }
}
