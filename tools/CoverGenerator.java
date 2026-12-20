import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Generates the Create: Village Transit promotional cover using real textures from
 * vanilla Minecraft 1.21.1, Create 6.0.10 and this mod's own assets.
 *
 * Build:  javac -d tools/cover-classes tools/CoverGenerator.java
 * Run:    java -Djava.awt.headless=true -cp tools/cover-classes CoverGenerator
 */
public final class CoverGenerator {
    static final int W = 1920;
    static final int H = 1080;
    static final String VANILLA_JAR =
            "E:/Minecraft/.minecraft/libraries/net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-extra.jar";
    static final String CREATE_JAR = "client-smoke/run/mods/create-1.21.1-6.0.10.jar";
    static final String OWN_DIR = "src/main/resources/assets/create_village_transit/textures/";

    static ZipFile vanillaZip;
    static ZipFile createZip;
    static final Map<String, BufferedImage> CACHE = new HashMap<>();
    static final Random RND = new Random(20261219L);

    static Graphics2D G;

    public static void main(String[] args) throws Exception {
        vanillaZip = new ZipFile(VANILLA_JAR);
        createZip = new ZipFile(CREATE_JAR);
        fontSheet = van("font/ascii.png");
        createZip = new ZipFile(CREATE_JAR);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        G = img.createGraphics();
        G.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        G.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        G.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        G.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        drawSky();
        drawDistantVillage();
        drawGroundAndTrack();
        drawSmoke();
        drawTrain();
        drawForeground();
        drawTitle();
        drawFooter();
        drawVignette();
        G.dispose();

        Path outDir = Path.of("release-materials");
        Files.createDirectories(outDir);
        ImageIO.write(img, "png", outDir.resolve("cover-1920x1080.png").toFile());
        // 1280x720 preview for uploaders that prefer that size
        BufferedImage small = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D sg = small.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        sg.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        sg.drawImage(img, 0, 0, 1280, 720, null);
        sg.dispose();
        ImageIO.write(small, "png", outDir.resolve("cover-1280x720.png").toFile());
        vanillaZip.close();
        createZip.close();
        System.out.println("cover written");
    }

    // ------------------------------------------------------------------ assets

    static BufferedImage cached(String key, java.util.concurrent.Callable<BufferedImage> loader) {
        try {
            BufferedImage img = CACHE.get(key);
            if (img == null) {
                img = loader.call();
                if (img == null) {
                    throw new IllegalStateException("missing texture " + key);
                }
                CACHE.put(key, img);
            }
            return img;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static BufferedImage van(String path) {
        return cached("van:" + path, () -> {
            ZipEntry e = vanillaZip.getEntry("assets/minecraft/textures/" + path);
            if (e == null) {
                return null;
            }
            try (InputStream in = vanillaZip.getInputStream(e)) {
                return ImageIO.read(in);
            }
        });
    }

    static BufferedImage cre(String path) {
        return cached("cre:" + path, () -> {
            ZipEntry e = createZip.getEntry("assets/create/textures/" + path);
            if (e == null) {
                return null;
            }
            try (InputStream in = createZip.getInputStream(e)) {
                return ImageIO.read(in);
            }
        });
    }

    static BufferedImage own(String path) {
        return cached("own:" + path, () -> ImageIO.read(new File(OWN_DIR + path)));
    }

    // ------------------------------------------------------------------ drawing primitives

    static Color rgba(int r, int g, int b, int a) {
        return new Color(clamp(r), clamp(g), clamp(b), clamp(a));
    }

    static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static Color lerp(Color a, Color b, double t) {
        t = Math.max(0, Math.min(1, t));
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                (int) Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    static int shadeArgb(int argb, float shade) {
        int a = (argb >>> 24);
        int r = (argb >> 16) & 255;
        int g = (argb >> 8) & 255;
        int b = argb & 255;
        r = clamp((int) (r * shade));
        g = clamp((int) (g * shade));
        b = clamp((int) (b * shade));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Draws an image's pixels snapped to rectangles; keeps pixel art crisp at any size. */
    static void texRect(double x, double y, double w, double h, BufferedImage tex, float shade, float alpha) {
        int tw = tex.getWidth();
        int th = tex.getHeight();
        double pw = w / tw;
        double ph = h / th;
        for (int ty = 0; ty < th; ty++) {
            for (int tx = 0; tx < tw; tx++) {
                int argb = tex.getRGB(tx, ty);
                int sa = (argb >>> 24);
                if (sa < 8) {
                    continue;
                }
                float a = (sa / 255f) * alpha;
                if (a <= 0.004f) {
                    continue;
                }
                int rgb = shadeArgb(argb, shade);
                int r = (rgb >> 16) & 255;
                int g = (rgb >> 8) & 255;
                int b = rgb & 255;
                G.setColor(new Color(r, g, b, Math.round(a * 255f)));
                G.fill(new Rectangle2D.Double(x + tx * pw, y + ty * ph, pw + 0.35, ph + 0.35));
            }
        }
    }

    static void texRect(int x, int y, int w, int h, BufferedImage tex, float shade, float alpha) {
        texRect((double) x, (double) y, (double) w, (double) h, tex, shade, alpha);
    }

    /** Tiles a texture across a rectangle in square blocks (blockSize pixels per texture tile). */
    static void texTiles(int x, int y, int w, int h, int blockSize, BufferedImage tex, float shade) {
        for (int by = 0; by < h; by += blockSize) {
            for (int bx = 0; bx < w; bx += blockSize) {
                float jitter = 0.95f + RND.nextFloat() * 0.09f;
                texRect(x + bx, y + by, Math.min(blockSize, w - bx), Math.min(blockSize, h - by),
                        tex, shade * jitter, 1f);
            }
        }
    }

    /** Draws a textured quad (p0 TL, p1 TR, p2 BR, p3 BL) with pixel-grid mapping. */
    static void texQuad(double[] p0, double[] p1, double[] p2, double[] p3, BufferedImage tex, float shade, float alpha) {
        int tw = tex.getWidth();
        int th = tex.getHeight();
        for (int ty = 0; ty < th; ty++) {
            for (int tx = 0; tx < tw; tx++) {
                int argb = tex.getRGB(tx, ty);
                int sa = (argb >>> 24);
                if (sa < 8) {
                    continue;
                }
                int rgb = shadeArgb(argb, shade);
                float a = (sa / 255f) * alpha;
                G.setColor(new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Math.round(a * 255f)));
                double u0 = tx / (double) tw;
                double u1 = (tx + 1) / (double) tw;
                double v0 = ty / (double) th;
                double v1 = (ty + 1) / (double) th;
                double[] a0 = bilerp(p0, p1, p2, p3, u0, v0);
                double[] a1 = bilerp(p0, p1, p2, p3, u1, v0);
                double[] a2 = bilerp(p0, p1, p2, p3, u1, v1);
                double[] a3 = bilerp(p0, p1, p2, p3, u0, v1);
                Path2D path = new Path2D.Double();
                path.moveTo(a0[0], a0[1]);
                path.lineTo(a1[0], a1[1]);
                path.lineTo(a2[0], a2[1]);
                path.lineTo(a3[0], a3[1]);
                path.closePath();
                G.fill(path);
            }
        }
    }

    static double[] bilerp(double[] p0, double[] p1, double[] p2, double[] p3, double u, double v) {
        double tx = p0[0] + (p1[0] - p0[0]) * u;
        double ty = p0[1] + (p1[1] - p0[1]) * u;
        double bx = p3[0] + (p2[0] - p3[0]) * u;
        double by = p3[1] + (p2[1] - p3[1]) * u;
        return new double[]{tx + (bx - tx) * v, ty + (by - ty) * v};
    }

    /** Simple 2.5D cube: front face at x,y,w,h; top and right faces extruded by (dx, dy). */
    static void cube(int x, int y, int w, int h, int dx, int dy, BufferedImage top, BufferedImage front,
                     BufferedImage side, float shade) {
        // top
        texQuad(new double[]{x, y}, new double[]{x + w, y}, new double[]{x + w + dx, y + dy},
                new double[]{x + dx, y + dy}, top, shade * 1.18f, 1f);
        // right side
        texQuad(new double[]{x + w, y}, new double[]{x + w + dx, y + dy}, new double[]{x + w + dx, y + h + dy},
                new double[]{x + w, y + h}, side, shade * 0.74f, 1f);
        // front
        texRect(x, y, w, h, front, shade, 1f);
        // outline / bevel
        G.setColor(new Color(15, 12, 10, 130));
        G.setStroke(new BasicStroke(Math.max(2f, w / 48f)));
        G.draw(new Rectangle2D.Double(x, y, w, h));
        G.setColor(new Color(255, 240, 200, 42));
        G.draw(new Line2D.Double(x + 2, y + 2, x + w - 2, y + 2));
    }

    static void sprite(BufferedImage img, int x, int y, int w, int h) {
        G.drawImage(img, x, y, w, h, null);
    }

    static void spriteShadow(BufferedImage img, int x, int y, int w, int h) {
        G.setColor(new Color(0, 0, 0, 80));
        G.fill(new Ellipse2D.Double(x + w * 0.08, y + h * 0.78, w * 0.84, h * 0.24));
        G.drawImage(img, x, y, w, h, null);
    }

    static void glow(double cx, double cy, double radius, Color color, float alpha) {
        int a = Math.round(color.getAlpha() * alpha);
        Color c0 = new Color(color.getRed(), color.getGreen(), color.getBlue(), a);
        Color c1 = new Color(color.getRed(), color.getGreen(), color.getBlue(), 0);
        RadialGradientPaint paint = new RadialGradientPaint(
                new Point2D.Double(cx, cy), (float) radius, new float[]{0f, 0.45f, 1f},
                new Color[]{c0, new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.round(a * 0.42f)), c1});
        G.setPaint(paint);
        G.fill(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));
    }

    static void rect(int x, int y, int w, int h, Color c) {
        G.setColor(c);
        G.fillRect(x, y, w, h);
    }

    // ------------------------------------------------------------------ background

    static void drawSky() {
        // horizon / sunset sky
        LinearGradientPaint sky = new LinearGradientPaint(0, 0, 0, 720, new float[]{
                0f, 0.28f, 0.50f, 0.66f, 0.78f, 0.88f, 1f},
                new Color[]{
                        new Color(9, 18, 40), new Color(30, 46, 82), new Color(78, 70, 112),
                        new Color(168, 92, 103), new Color(232, 124, 92), new Color(255, 181, 112),
                        new Color(255, 225, 166)});
        G.setPaint(sky);
        G.fillRect(0, 0, W, H);

        // stars
        for (int i = 0; i < 130; i++) {
            int sx = RND.nextInt(W);
            int sy = RND.nextInt(360);
            if (sy > 290 && RND.nextBoolean()) {
                continue;
            }
            int a = 80 + RND.nextInt(120);
            int s = RND.nextInt(10) == 0 ? 3 : 2;
            G.setColor(new Color(255, 248, 225, a));
            G.fillRect(sx, sy, s, s);
        }

        // sun + glow
        glow(1520, 548, 330, new Color(255, 205, 120, 160), 1f);
        glow(1520, 548, 145, new Color(255, 245, 200, 210), 1f);
        LinearGradientPaint sunPaint = new LinearGradientPaint(1460, 488, 1580, 608, new float[]{0f, 1f},
                new Color[]{new Color(255, 255, 242), new Color(255, 212, 118)});
        G.setPaint(sunPaint);
        G.fill(new RoundRectangle2D.Double(1470, 498, 100, 100, 22, 22));
        G.setColor(new Color(255, 255, 235, 135));
        G.setStroke(new BasicStroke(6f));
        G.draw(new RoundRectangle2D.Double(1466, 494, 108, 108, 26, 26));

        // sun rays
        G.setColor(new Color(255, 230, 170, 28));
        for (int i = 0; i < 9; i++) {
            double ang = Math.toRadians(200 + i * 17);
            double x1 = 1520 + Math.cos(ang) * 170;
            double y1 = 548 + Math.sin(ang) * 170;
            double x2 = 1520 + Math.cos(ang) * 430;
            double y2 = 548 + Math.sin(ang) * 430;
            G.setStroke(new BasicStroke(26f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            G.draw(new Line2D.Double(x1, y1, x2, y2));
        }

        // blocky clouds
        cloud(130, 400, 1.35f, 105);
        cloud(760, 470, 0.95f, 85);
        cloud(1220, 400, 0.75f, 78);
        cloud(1630, 390, 1.2f, 95);
        cloud(420, 560, 0.7f, 65);
        cloud(1020, 585, 0.6f, 58);

        // distant atmosphere band
        LinearGradientPaint haze = new LinearGradientPaint(0, 560, 0, 760, new float[]{0f, 1f},
                new Color[]{new Color(255, 190, 140, 0), new Color(255, 186, 130, 58)});
        G.setPaint(haze);
        G.fillRect(0, 560, W, 200);
    }

    static void cloud(int x, int y, float s, int alpha) {
        Color c = new Color(255, 232, 218, alpha);
        Color shade = new Color(196, 148, 152, Math.round(alpha * 0.55f));
        int[][] blocks = {
                {0, 18, 150, 26}, {28, 6, 92, 24}, {64, -8, 56, 26}, {116, 8, 72, 22},
                {160, 22, 76, 22}, {38, 34, 130, 18}
        };
        for (int[] b : blocks) {
            int bx = x + Math.round(b[0] * s);
            int by = y + Math.round(b[1] * s);
            int bw = Math.round(b[2] * s);
            int bh = Math.round(b[3] * s);
            G.setColor(shade);
            G.fillRect(bx + 4, by + bh - 5, bw - 8, 8);
            G.setColor(c);
            G.fillRect(bx, by, bw, bh);
        }
    }

    static void steppedHill(int baseY, int height, int stepW, Color color, double seed) {
        G.setColor(color);
        Random r = new Random((long) (seed * 1000));
        int x = -stepW;
        int cur = baseY;
        while (x < W + stepW) {
            int target = baseY - (int) (height * (0.35 + 0.65 * Math.abs(Math.sin(x * 0.0021 + seed * 7.3))));
            if (r.nextInt(4) == 0) {
                target -= r.nextInt(18);
            }
            cur += Integer.compare(target, cur) * Math.min(18, Math.max(6, Math.abs(target - cur)));
            G.fillRect(x, cur, stepW + 1, baseY - cur + 80);
            x += stepW;
        }
    }

    static void drawDistantVillage() {
        // layered blocky hills
        steppedHill(710, 165, 64, new Color(63, 76, 118), 1.2);
        steppedHill(722, 120, 48, new Color(55, 96, 102), 2.7);
        steppedHill(736, 86, 36, new Color(44, 102, 75), 4.1);

        // distant trees silhouettes
        for (int i = 0; i < 26; i++) {
            int x = 40 + i * 74 + RND.nextInt(34);
            int y = 648 + RND.nextInt(42);
            int h = 26 + RND.nextInt(34);
            G.setColor(new Color(28, 62, 55, 230));
            G.fillRect(x, y - h, 8, h);
            G.setColor(new Color(34, 82, 65, 235));
            G.fillRect(x - 16, y - h - 18, 40, 22);
            G.fillRect(x - 8, y - h - 28, 24, 16);
        }

        // distant village on the right hillside
        drawTinyHouse(1500, 610, 74, 58, 0.82f, true);
        drawTinyHouse(1590, 590, 88, 68, 1.0f, false);
        drawTinyHouse(1700, 606, 72, 58, 0.9f, true);
        drawTinyHouse(1780, 582, 92, 72, 1.08f, false);
        // village station tower (brass + emerald)
        drawTinyStation(1392, 548, 1.05f);
        // small church / windmill-like tower
        drawTinyHouse(1848, 560, 66, 92, 1.2f, true);
    }

    static void drawTinyHouse(int x, int y, int w, int h, float scale, boolean twinLights) {
        BufferedImage planks = van("block/oak_planks.png");
        BufferedImage planksDark = van("block/spruce_planks.png");
        texRect(x, y, w, h, planks, 0.62f * scale, 1f);
        // roof
        G.setColor(new Color(55, 36, 32));
        G.fillRect(x - 8, y - 18, w + 16, 18);
        texRect(x - 8, y - 18, w + 16, 14, planksDark, 0.46f, 1f);
        G.setColor(new Color(255, 185, 105, 60));
        G.fillRect(x - 8, y - 20, w + 16, 3);
        // beams
        G.setColor(new Color(45, 30, 24, 220));
        G.fillRect(x + w / 2 - 3, y, 6, h);
        G.fillRect(x, y + h / 2 - 3, w, 6);
        // lit windows
        int glowCol = 255;
        int wx1 = x + w / 5;
        int wx2 = x + w * 3 / 5;
        int wy = y + h / 3;
        int ww = Math.max(10, w / 6);
        int wh = Math.max(12, h / 4);
        drawWindow(wx1, wy, ww, wh);
        if (twinLights) {
            drawWindow(wx2, wy, ww, wh);
        }
        // soft warm spill
        glow(x + w / 2.0, y + h / 2.0, w * 0.9, new Color(255, 180, 90, 42), 1f);
    }

    static void drawWindow(int x, int y, int w, int h) {
        G.setColor(new Color(48, 30, 22));
        G.fillRect(x - 3, y - 3, w + 6, h + 6);
        LinearGradientPaint p = new LinearGradientPaint(x, y, x, y + h, new float[]{0f, 1f},
                new Color[]{new Color(255, 240, 166), new Color(240, 152, 66)});
        G.setPaint(p);
        G.fillRect(x, y, w, h);
        glow(x + w / 2.0, y + h / 2.0, w * 2.4, new Color(255, 190, 90, 55), 1f);
    }

    static void drawTinyStation(int x, int y, float s) {
        BufferedImage brass = cre("block/brass_casing.png");
        BufferedImage emerald = van("block/emerald_block.png");
        int w = Math.round(56 * s);
        int h = Math.round(86 * s);
        texRect(x, y, w, h, brass, 0.72f, 1f);
        // roof cap
        G.setColor(new Color(49, 34, 25));
        G.fillRect(x - 8, y - 16, w + 16, 16);
        texRect(x - 8, y - 16, w + 16, 12, brass, 0.62f, 1f);
        // emerald beacon
        int bs = Math.round(26 * s);
        texRect(x + w / 2 - bs / 2, y - 16 - bs, bs, bs, emerald, 1.0f, 1f);
        glow(x + w / 2.0, y - 16 - bs / 2.0, 70 * s, new Color(90, 255, 150, 120), 1f);
        // glowing side windows
        drawWindow(x + 8, y + 18, Math.round(14 * s), Math.round(18 * s));
        drawWindow(x + w - 8 - Math.round(14 * s), y + 18, Math.round(14 * s), Math.round(18 * s));
        // signal lamp on top
        G.setColor(new Color(30, 24, 20));
        G.fillRect(x + w - 6, y - 44, 5, 30);
        G.setColor(new Color(255, 208, 96));
        G.fillRect(x + w - 8, y - 50, 9, 9);
        glow(x + w - 3.5, y - 45, 34, new Color(255, 190, 80, 150), 1f);
    }

    static void drawGroundAndTrack() {
        // grass ground with dark foreground gradient
        LinearGradientPaint ground = new LinearGradientPaint(0, 690, 0, H, new float[]{0f, 0.45f, 1f},
                new Color[]{new Color(63, 108, 65), new Color(42, 82, 51), new Color(20, 36, 29)});
        G.setPaint(ground);
        G.fillRect(0, 690, W, H - 690);

        // grass texture veil
        BufferedImage grass = van("block/grass_block_top.png");
        for (int y = 700; y < 900; y += 56) {
            for (int x = 0; x < W; x += 56) {
                float a = Math.max(0.05f, 0.30f - (y - 700) / 1400f);
                texRect(x, y, 56, 56, grass, 0.78f, a);
            }
        }

        // terraced midground grass steps
        for (int i = 0; i < 3; i++) {
            int y = 742 + i * 56;
            G.setColor(new Color(30, 62, 44, 55));
            G.fillRect(0, y, W, 6);
            G.setColor(new Color(165, 214, 150, 26));
            G.fillRect(0, y - 4, W, 4);
        }

        // dirt stairs / small hill on left foreground edge
        BufferedImage dirt = van("block/dirt.png");
        texTiles(0, 878, 320, 202, 56, dirt, 0.36f);
        G.setColor(new Color(22, 46, 33, 185));
        G.fillRect(0, 872, 320, 24);

        // track ballast
        LinearGradientPaint ballast = new LinearGradientPaint(0, 886, 0, 960, new float[]{0f, 0.5f, 1f},
                new Color[]{new Color(82, 78, 80), new Color(55, 53, 58), new Color(31, 31, 36)});
        G.setPaint(ballast);
        G.fillRect(0, 886, W, 76);
        BufferedImage gravel = van("block/gravel.png");
        for (int y = 890; y < 956; y += 34) {
            for (int x = -RND.nextInt(20); x < W; x += 38) {
                texRect(x, y, 38, 34, gravel, 0.55f + RND.nextFloat() * 0.15f, 0.55f);
            }
        }
        // top edge of ballast
        G.setColor(new Color(120, 112, 108, 100));
        G.fillRect(0, 886, W, 4);

        // sleepers
        BufferedImage sleepers = van("block/oak_planks.png");
        for (int x = -24; x < W; x += 58) {
            int w = 46;
            int y = 898 + (int) (Math.sin(x * 0.02) * 1.5);
            texRect(x, y, w, 14, sleepers, 0.30f, 0.95f);
            G.setColor(new Color(15, 11, 8, 120));
            G.fillRect(x, y + 11, w, 4);
            G.setColor(new Color(230, 190, 120, 24));
            G.fillRect(x + 2, y, w - 4, 2);
        }

        // foreground ground strip
        LinearGradientPaint fg = new LinearGradientPaint(0, 958, 0, H, new float[]{0f, 0.25f, 1f},
                new Color[]{new Color(31, 58, 38), new Color(24, 46, 33), new Color(13, 24, 21)});
        G.setPaint(fg);
        G.fillRect(0, 952, W, H - 952);
        for (int x = -20; x < W; x += 52) {
            texRect(x, 956 + RND.nextInt(8), 52, 52, grass, 0.34f, 0.35f);
        }
        // grass blades silhouette along track edge
        for (int x = 0; x < W; x += 9) {
            int h = 10 + RND.nextInt(20);
            G.setColor(new Color(58, 112, 66, 220));
            G.fillRect(x, 958 - h, 4, h);
            if (RND.nextInt(3) == 0) {
                G.setColor(new Color(98, 156, 86, 190));
                G.fillRect(x + 5, 958 - h + 4, 3, h - 4);
            }
        }

        // rails
        BufferedImage iron = van("block/iron_block.png");
        for (int railY : new int[]{892, 922}) {
            texRect(0, railY, W, 10, iron, 0.55f, 1f);
            G.setColor(new Color(230, 236, 240, 155));
            G.fillRect(0, railY, W, 2);
            G.setColor(new Color(16, 18, 22, 150));
            G.fillRect(0, railY + 8, W, 2);
            // subtle fasteners
            for (int x = 20; x < W; x += 58) {
                G.setColor(new Color(205, 170, 92, 190));
                G.fillRect(x, railY + 2, 8, 5);
                G.setColor(new Color(35, 25, 15, 160));
                G.fillRect(x + 2, railY + 3, 4, 3);
            }
        }
        // rail glints
        G.setColor(new Color(255, 240, 200, 70));
        for (int i = 0; i < 9; i++) {
            int x = 100 + RND.nextInt(W - 180);
            G.fillRect(x, 892, 60 + RND.nextInt(90), 2);
        }
    }

    // ------------------------------------------------------------------ train

    static void drawSmoke() {
        // trailing steam from the chimney, drifting to the right (train faces left)
        int[][] puffs = {
                {470, 520, 46, 90}, {535, 480, 58, 82}, {620, 452, 68, 70}, {715, 462, 78, 58},
                {820, 490, 88, 44}, {935, 525, 96, 32}, {1040, 560, 80, 22}
        };
        for (int[] p : puffs) {
            G.setColor(new Color(255, 241, 222, p[3]));
            G.fill(new RoundRectangle2D.Double(p[0] - p[2], p[1] - p[2] * 0.62, p[2] * 2, p[2] * 1.24, 26, 26));
            G.setColor(new Color(255, 206, 165, Math.round(p[3] * 0.55f)));
            G.fill(new RoundRectangle2D.Double(p[0] - p[2] * 0.62, p[1] + p[2] * 0.15, p[2] * 1.5, p[2] * 0.65, 18, 18));
            G.setColor(new Color(255, 255, 248, Math.round(p[3] * 0.6f)));
            G.fill(new RoundRectangle2D.Double(p[0] - p[2] * 0.7, p[1] - p[2] * 0.42, p[2] * 1.1, p[2] * 0.45, 18, 18));
        }
    }

    static void drawTrain() {
        // ground shadow
        G.setColor(new Color(0, 0, 0, 100));
        G.fill(new Ellipse2D.Double(235, 878, 1600, 44));
        G.setColor(new Color(0, 0, 0, 60));
        G.fill(new Ellipse2D.Double(280, 864, 1500, 54));

        BufferedImage brass = cre("block/brass_casing.png");
        BufferedImage railway = cre("block/railway_casing.png");
        BufferedImage copper = cre("block/copper/copper_tiles.png");
        BufferedImage planks = van("block/oak_planks.png");
        BufferedImage darkWood = van("block/spruce_planks.png");
        BufferedImage wheel = cre("block/bogey/wheel.png");
        BufferedImage frame = cre("block/bogey/frame.png");
        BufferedImage ironBlock = van("block/iron_block.png");
        BufferedImage emeraldBlock = van("block/emerald_block.png");
        BufferedImage villager = van("entity/villager/villager.png");

        // ---------------- couplings
        drawCoupling(818, 806, 864, 806, railway, wheel);
        drawCoupling(1368, 812, 1408, 812, railway, wheel);

        // ---------------- locomotive
        // cowcatcher
        G.setColor(new Color(41, 38, 40));
        Path2D cow = new Path2D.Double();
        cow.moveTo(300, 790);
        cow.lineTo(246, 868);
        cow.lineTo(328, 868);
        cow.lineTo(328, 790);
        cow.closePath();
        G.fill(cow);
        texRect(286, 806, 44, 54, railway, 0.55f, 0.95f);
        G.setColor(new Color(225, 176, 86, 210));
        for (int i = 0; i < 4; i++) {
            G.setStroke(new BasicStroke(5f));
            G.draw(new Line2D.Double(292 - i * 12, 792 + i * 16, 315 - i * 10, 858));
        }
        // buffer beam
        texRect(300, 775, 30, 38, rail(railway), 0.65f, 1f);
        G.setColor(new Color(40, 30, 25, 240));
        G.fillRect(296, 800, 44, 10);

        // boiler (copper tiles, shaded)
        int bx = 330, by = 632, bw = 365, bh = 160;
        for (int ty = 0; ty < bh; ty += 40) {
            float bandShade = 1.06f - (ty / (float) bh) * 0.28f;
            for (int tx = 0; tx < bw; tx += 44) {
                int w = Math.min(44, bw - tx);
                int h = Math.min(40, bh - ty);
                texRect(bx + tx, by + ty, w, h, copper, bandShade, 1f);
            }
        }
        // boiler top highlight & bottom shade
        G.setColor(new Color(255, 233, 190, 80));
        G.fillRect(bx + 6, by, bw - 12, 7);
        G.setColor(new Color(25, 12, 8, 95));
        G.fillRect(bx, by + bh - 22, bw, 22);
        // brass boiler bands
        for (int bandX : new int[]{452, 548, 648}) {
            texRect(bandX, by, 16, bh, brass, 1.05f, 1f);
            G.setColor(new Color(255, 235, 185, 95));
            G.fillRect(bandX + 1, by, 4, bh);
            G.setColor(new Color(35, 22, 12, 160));
            G.fillRect(bandX + 12, by, 4, bh);
            for (int ry = by + 18; ry < by + bh; ry += 34) {
                G.setColor(new Color(255, 230, 170, 180));
                G.fillRect(bandX + 6, ry, 4, 4);
            }
        }
        // rivet rows on boiler
        G.setColor(new Color(255, 222, 160, 70));
        for (int rx = bx + 24; rx < bx + bw; rx += 32) {
            G.fillRect(rx, by + 12, 4, 4);
            G.fillRect(rx, by + bh - 28, 4, 4);
        }

        // smokebox front (round dark face with brass rim)
        int cx = 328, cy = 712, r = 80;
        G.setColor(new Color(40, 36, 40));
        G.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        BufferedImage frameTex = frame;
        Shape oldClip = G.getClip();
        G.setClip(new Ellipse2D.Double(cx - r + 7, cy - r + 7, r * 2 - 14, r * 2 - 14));
        texRect(cx - r, cy - r, r * 2, r * 2, frameTex, 0.78f, 1f);
        G.setClip(oldClip);
        G.setStroke(new BasicStroke(11f));
        G.setColor(new Color(195, 138, 58));
        G.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        G.setStroke(new BasicStroke(4f));
        G.setColor(new Color(255, 226, 160, 170));
        G.draw(new Arc2D.Double(cx - r + 4, cy - r + 4, r * 2 - 8, r * 2 - 8, 40, 110, Arc2D.OPEN));
        G.setColor(new Color(20, 16, 14, 200));
        G.setStroke(new BasicStroke(3f));
        G.draw(new Ellipse2D.Double(cx - 30, cy - 30, 60, 60));
        G.draw(new Line2D.Double(cx - 24, cy, cx + 24, cy));
        // front brass number plate
        G.setColor(new Color(20, 15, 12));
        G.fillRect(cx - 28, cy - 108, 56, 22);
        G.setColor(new Color(246, 205, 116));
        G.fillRect(cx - 24, cy - 104, 48, 14);

        // headlamp on top front of boiler
        G.setColor(new Color(34, 28, 24));
        G.fillRect(310, 588, 40, 46);
        texRect(310, 588, 40, 46, railway, 0.9f, 1f);
        G.setColor(new Color(22, 18, 16));
        G.fillRect(300, 580, 60, 12);
        glow(318, 658, 150, new Color(255, 220, 130, 150), 1f);
        texRect(316, 638, 28, 28, own("block/lamp_glass.png"), 1.25f, 1f);
        G.setStroke(new BasicStroke(5f));
        G.setColor(new Color(210, 160, 76));
        G.draw(new Ellipse2D.Double(312, 634, 36, 36));
        // light cone
        LinearGradientPaint beam = new LinearGradientPaint(318, 654, 4, 780, new float[]{0f, 1f},
                new Color[]{new Color(255, 238, 170, 92), new Color(255, 238, 170, 0)});
        G.setPaint(beam);
        Path2D beamPath = new Path2D.Double();
        beamPath.moveTo(306, 646);
        beamPath.lineTo(8, 690);
        beamPath.lineTo(8, 842);
        beamPath.lineTo(318, 668);
        beamPath.closePath();
        G.fill(beamPath);

        // chimney
        texRect(404, 546, 64, 96, railway, 0.92f, 1f);
        G.setColor(new Color(255, 232, 186, 90));
        G.fillRect(410, 548, 8, 86);
        G.setColor(new Color(20, 15, 12, 150));
        G.fillRect(452, 548, 10, 86);
        texRect(388, 526, 96, 24, brass, 1.05f, 1f);
        G.setColor(new Color(20, 15, 12));
        G.fillRect(394, 520, 84, 12);
        G.setColor(new Color(255, 232, 186, 100));
        G.fillRect(396, 522, 80, 4);
        // steam dome
        G.setColor(new Color(58, 44, 32));
        G.fill(new RoundRectangle2D.Double(532, 588, 62, 46, 30, 30));
        texRect(536, 594, 54, 38, brass, 1.0f, 1f);
        G.setColor(new Color(255, 232, 186, 85));
        G.fill(new RoundRectangle2D.Double(542, 592, 28, 8, 8, 8));

        // running board & chassis
        texRect(322, 790, 560, 18, darkWood, 0.48f, 1f);
        G.setColor(new Color(255, 214, 140, 80));
        G.fillRect(324, 790, 556, 3);
        G.setColor(new Color(22, 17, 16, 220));
        G.fillRect(322, 806, 560, 18);
        texRect(322, 806, 560, 16, railway, 0.62f, 1f);
        // brass sand pipes
        G.setStroke(new BasicStroke(4f));
        G.setColor(new Color(214, 164, 82, 220));
        G.draw(new Line2D.Double(450, 790, 450, 828));
        G.draw(new Line2D.Double(600, 790, 600, 828));

        // big driving wheels
        drawWheel(wheel, 392, 846, 54);
        drawWheel(wheel, 512, 846, 54);
        drawWheel(wheel, 632, 846, 54);
        // pilot wheel
        drawWheel(wheel, 268, 864, 32);
        // coupling rods
        G.setStroke(new BasicStroke(12f));
        G.setColor(new Color(26, 22, 22));
        G.draw(new Line2D.Double(392, 858, 632, 858));
        G.setStroke(new BasicStroke(7f));
        G.setColor(new Color(228, 180, 94));
        G.draw(new Line2D.Double(392, 856, 632, 856));
        G.setColor(new Color(255, 244, 200, 190));
        G.draw(new Line2D.Double(394, 853, 630, 853));
        for (int hx : new int[]{392, 512, 632}) {
            G.setColor(new Color(38, 30, 24));
            G.fillOval(hx - 9, 847, 18, 18);
            G.setColor(new Color(245, 205, 118));
            G.fillOval(hx - 5, 851, 10, 10);
        }

        // cab
        int cabX = 640, cabY = 576, cabW = 230, cabH = 214;
        texTiles(cabX, cabY, cabW, cabH, 48, planks, 0.90f);
        G.setColor(new Color(70, 44, 26, 95));
        G.fillRect(cabX, cabY, cabW, 30);
        // brass pillars
        texRect(cabX, cabY, 26, cabH, brass, 0.95f, 1f);
        texRect(cabX + cabW - 26, cabY, 26, cabH, brass, 0.95f, 1f);
        texRect(cabX + cabW / 2 - 13, cabY, 26, cabH, brass, 0.90f, 1f);
        // window (left half) and door (right half)
        drawTrainWindow(cabX + 36, cabY + 48, 86, 100, villager, 0.94f, true);
        drawTrainWindow(cabX + 126, cabY + 48, 82, 100, villager, 0.86f, false);
        // cab lower panel stripe
        G.setColor(new Color(35, 24, 18, 210));
        G.fillRect(cabX + 20, cabY + 164, cabW - 40, 8);
        G.setColor(new Color(255, 224, 156, 70));
        G.fillRect(cabX + 20, cabY + 172, cabW - 40, 3);
        // roof
        G.setColor(new Color(40, 31, 28));
        G.fill(new RoundRectangle2D.Double(cabX - 28, cabY - 32, cabW + 56, 42, 22, 22));
        texRect(cabX - 26, cabY - 30, cabW + 52, 34, railway, 0.72f, 1f);
        G.setColor(new Color(255, 216, 150, 90));
        G.fillRect(cabX - 12, cabY - 32, cabW + 24, 4);
        G.setColor(new Color(15, 12, 10, 190));
        G.fillRect(cabX - 22, cabY + 2, cabW + 44, 8);

        // ---------------- carriage 1 (travellers)
        drawCarriage(868, 620, 500, 190, planks, brass, railway, wheel, villager, 1, false);

        // ---------------- carriage 2 (catering / food shelf)
        drawCarriage(1380, 630, 452, 184, planks, brass, railway, wheel, villager, 2, true);

        // gold trim / emerald accents along both carriages
        for (int[] strip : new int[][]{{888, 768, 460}, {1400, 776, 412}}) {
            texRect(strip[0], strip[1], strip[2], 12, emeraldBlock, 0.90f, 0.95f);
            G.setColor(new Color(255, 255, 230, 80));
            G.fillRect(strip[0], strip[1], strip[2], 3);
        }
        // coupling faces / buffers
        for (int x : new int[]{856, 1358}) {
            G.setColor(new Color(35, 29, 26));
            G.fillRect(x, 806, 30, 30);
            texRect(x + 2, 808, 26, 26, railway, 0.9f, 1f);
            G.setColor(new Color(235, 192, 102));
            G.fillRect(x + 10, 816, 10, 10);
        }
    }

    static BufferedImage rail(BufferedImage t) {
        return t;
    }

    static void drawCoupling(int x1, int y1, int x2, int y2, BufferedImage metal, BufferedImage wheel) {
        G.setStroke(new BasicStroke(12f));
        G.setColor(new Color(26, 22, 22));
        G.draw(new Line2D.Double(x1, y1, x2, y2));
        G.setStroke(new BasicStroke(6f));
        G.setColor(new Color(224, 176, 92));
        G.draw(new Line2D.Double(x1, y1 - 2, x2, y2 - 2));
    }

    static void drawWheel(BufferedImage wheel, int cx, int cy, int r) {
        G.setColor(new Color(22, 18, 18));
        G.fillOval(cx - r - 4, cy - r - 4, r * 2 + 8, r * 2 + 8);
        Shape old = G.getClip();
        G.setClip(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        // Create's wheel texture is drawn over a dark rim for readability
        texRect(cx - r, cy - r, r * 2, r * 2, wheel, 1.0f, 1f);
        G.setClip(old);
        G.setStroke(new BasicStroke(Math.max(4f, r * 0.13f)));
        G.setColor(new Color(196, 144, 62));
        G.draw(new Ellipse2D.Double(cx - r + 2, cy - r + 2, r * 2 - 4, r * 2 - 4));
        G.setColor(new Color(255, 235, 180, 120));
        G.setStroke(new BasicStroke(Math.max(2f, r * 0.06f)));
        G.draw(new Arc2D.Double(cx - r + 5, cy - r + 5, r * 2 - 10, r * 2 - 10, 35, 95, Arc2D.OPEN));
        G.setColor(new Color(32, 24, 20));
        G.fillOval(cx - r / 4, cy - r / 4, r / 2, r / 2);
        G.setColor(new Color(247, 205, 112));
        G.fillOval(cx - r / 8, cy - r / 8, r / 4, r / 4);
    }

    static void drawBogie(BufferedImage wheel, int cx, int cy, int wheelR, int halfSpan, BufferedImage metal) {
        // frame bar
        G.setColor(new Color(28, 23, 22));
        G.fill(new RoundRectangle2D.Double(cx - halfSpan - 34, cy - wheelR - 24, halfSpan * 2 + 68, 30, 12, 12));
        texRect(cx - halfSpan - 32, cy - wheelR - 22, halfSpan * 2 + 64, 24, metal, 0.68f, 1f);
        G.setColor(new Color(235, 190, 102, 170));
        G.fillRect(cx - halfSpan - 26, cy - wheelR - 18, halfSpan * 2 + 52, 3);
        drawWheel(wheel, cx - halfSpan, cy, wheelR);
        drawWheel(wheel, cx + halfSpan, cy, wheelR);
        // axle
        G.setColor(new Color(36, 30, 26));
        G.setStroke(new BasicStroke(8f));
        G.draw(new Line2D.Double(cx - halfSpan, cy, cx + halfSpan, cy));
        G.setColor(new Color(224, 178, 92));
        G.setStroke(new BasicStroke(3f));
        G.draw(new Line2D.Double(cx - halfSpan, cy - 1, cx + halfSpan, cy - 1));
    }

    static void drawTrainWindow(int x, int y, int w, int h, BufferedImage villager, float light, boolean passenger) {
        // dark wood/brass frame
        G.setColor(new Color(28, 21, 18));
        G.fillRoundRect(x - 7, y - 7, w + 14, h + 14, 12, 12);
        G.setColor(new Color(214, 162, 82));
        G.fillRoundRect(x - 4, y - 4, w + 8, h + 8, 8, 8);
        G.setColor(new Color(23, 20, 22));
        G.fillRect(x, y, w, h);
        // warm interior
        LinearGradientPaint p = new LinearGradientPaint(x, y, x, y + h, new float[]{0f, 1f},
                new Color[]{new Color(255, 226, 154), new Color(216, 126, 70)});
        G.setPaint(p);
        G.fillRect(x + 3, y + 3, w - 6, h - 6);
        if (passenger) {
            // villager face + robe
            int fw = Math.round(w * 0.44f);
            int fh = Math.round(fw * 1.25f);
            int fx = x + (w - fw) / 2;
            int fy = y + h - fh - Math.round(h * 0.14f);
            // robe
            G.setColor(new Color(80, 72, 72));
            G.fillRoundRect(fx - fw / 3, fy + fh - 4, fw + fw * 2 / 3, Math.round(fh * 0.65f), 10, 10);
            G.setColor(new Color(116, 104, 102));
            G.fillRect(fx - fw / 6, fy + fh - 2, fw + fw / 3, 6);
            // head
            BufferedImage face = villager.getSubimage(8, 8, 8, 10);
            int headW = Math.round(fw * 1.15f);
            int headH = Math.round(headW * 10f / 8f);
            G.drawImage(face, fx - (headW - fw) / 2, fy, headW, headH, null);
            // subtle glass reflection
            G.setColor(new Color(255, 255, 255, 38));
            G.fillPolygon(new int[]{x + 8, x + w / 3, x + w / 3 + 18, x + 8}, new int[]{y + 4, y + 4, y + h - 4, y + h - 4}, 4);
        } else {
            // cab interior: silhouette + warm lamp
            G.setColor(new Color(94, 56, 34, 200));
            G.fillRect(x + 6, y + h - 28, w - 12, 24);
            G.fillOval(x + w / 2 - 14, y + h - 54, 28, 30);
            G.setColor(new Color(255, 240, 175, 220));
            G.fillOval(x + w - 26, y + 14, 12, 14);
            glow(x + w - 20, y + 20, 40, new Color(255, 222, 130, 140), 1f);
        }
        // mullions
        G.setColor(new Color(70, 45, 26));
        G.fillRect(x + w / 2 - 2, y, 4, h);
        G.fillRect(x, y + h / 2 - 2, w, 4);
        // outer glow
        glow(x + w / 2.0, y + h / 2.0, w * 1.1, new Color(255, 196, 96, 52), 1f);
    }

    static void drawCarriage(int x, int y, int w, int h, BufferedImage planks, BufferedImage brass,
                             BufferedImage railway, BufferedImage wheel, BufferedImage villager,
                             int index, boolean catering) {
        // body
        texTiles(x, y, w, h, 48, planks, 0.88f);
        // wood grain shade & top/bottom trims
        G.setColor(new Color(50, 32, 24, 90));
        G.fillRect(x, y, w, 20);
        G.setColor(new Color(30, 22, 18, 180));
        G.fillRect(x, y + h - 8, w, 8);
        // brass frame
        texRect(x, y, 28, h, brass, 0.95f, 1f);
        texRect(x + w - 28, y, 28, h, brass, 0.95f, 1f);
        texRect(x, y, w, 20, brass, 0.95f, 1f);
        texRect(x, y + h - 22, w, 22, railway, 0.66f, 1f);
        G.setColor(new Color(255, 227, 166, 80));
        G.fillRect(x + 30, y + 2, w - 60, 4);
        // roof
        G.setColor(new Color(28, 23, 22));
        G.fill(new RoundRectangle2D.Double(x - 22, y - 30, w + 44, 42, 24, 24));
        texRect(x - 20, y - 28, w + 40, 32, railway, 0.74f, 1f);
        G.setColor(new Color(255, 216, 150, 90));
        G.fillRect(x - 8, y - 30, w + 16, 4);
        G.setColor(new Color(15, 12, 10, 180));
        G.fillRect(x - 18, y + 4, w + 36, 8);

        if (!catering) {
            // three lit windows with villager passengers
            int[] wins = {x + 54, x + 188, x + 322};
            for (int i = 0; i < 3; i++) {
                drawTrainWindow(wins[i], y + 48, 108, 104, villager, 0.92f, true);
            }
            // door in the middle? keep continuous passenger windows; add small brass handle accents
            for (int hx : new int[]{x + 168, x + 302}) {
                G.setColor(new Color(50, 36, 24));
                G.fillRect(hx, y + 48, 8, h - 70);
            }
        } else {
            // open catering car: seats + food shelf
            int ix = x + 34;
            int iy = y + 36;
            int iw = w - 68;
            int ih = h - 62;
            // dark warm interior
            LinearGradientPaint interior = new LinearGradientPaint(ix, iy, ix, iy + ih, new float[]{0f, 1f},
                    new Color[]{new Color(92, 53, 34), new Color(40, 27, 24)});
            G.setPaint(interior);
            G.fillRect(ix, iy, iw, ih);
            texRect(ix, iy, iw, ih, planks, 0.42f, 0.55f);
            // back wall panelling
            G.setColor(new Color(255, 208, 130, 32));
            for (int px = ix + 16; px < ix + iw; px += 42) {
                G.fillRect(px, iy, 3, ih);
            }
            // hanging lanterns
            for (int lx : new int[]{ix + 68, ix + iw - 56}) {
                G.setColor(new Color(25, 20, 18));
                G.fillRect(lx, iy, 3, 18);
                texRect(lx - 8, iy + 18, 20, 24, own("block/lamp_glass.png"), 1.05f, 1f);
                glow(lx + 2, iy + 30, 62, new Color(255, 210, 120, 130), 1f);
            }
            // seats on the left with villagers
            BufferedImage seatBlue = own("block/passenger_seat_blue.png");
            BufferedImage seatRed = own("block/passenger_seat_red.png");
            drawSeatPassenger(ix + 18, iy + 44, seatBlue, villager, 0.95f);
            drawSeatPassenger(ix + 104, iy + 44, seatRed, villager, 0.95f);

            // food shelf counter (Create depot style)
            int sx = ix + iw - 226;
            int sy = iy + ih - 54;
            int sw = 214;
            BufferedImage depot = cre("block/depot_side.png");
            cube(sx, sy, sw, 46, 18, -14, brass, depot, railway, 0.92f);
            G.setColor(new Color(255, 224, 156, 90));
            G.fillRect(sx + 2, sy + 2, sw - 4, 4);
            // food display on the shelf
            spriteShadow(van("item/bread.png"), sx + 8, sy - 56, 58, 58);
            spriteShadow(van("item/honey_bottle.png"), sx + 64, sy - 54, 50, 54);
            spriteShadow(van("item/cooked_beef.png"), sx + 112, sy - 54, 58, 54);
            spriteShadow(van("item/apple.png"), sx + 168, sy - 44, 42, 42);
            // sparkle over food
            sparkle(sx + 44, sy - 62, 12, new Color(255, 236, 170, 230));
            sparkle(sx + 140, sy - 58, 10, new Color(255, 236, 170, 200));
            glow(sx + sw / 2.0, sy - 20, 130, new Color(255, 208, 120, 48), 1f);
        }

        // underframe
        G.setColor(new Color(25, 20, 19));
        G.fillRect(x + 8, y + h - 6, w - 16, 16);
        texRect(x + 10, y + h - 4, w - 20, 12, railway, 0.64f, 1f);

        // bogies
        drawBogie(wheel, x + w / 4, y + h + 44, 30, 47, railway);
        drawBogie(wheel, x + w * 3 / 4, y + h + 44, 30, 47, railway);
    }

    static void drawSeatPassenger(int x, int y, BufferedImage seat, BufferedImage villager, float light) {
        // seat back
        texRect(x, y, 68, 74, seat, light, 1f);
        G.setColor(new Color(20, 16, 14, 190));
        G.drawRect(x, y, 68, 74);
        G.setColor(new Color(255, 238, 200, 60));
        G.fillRect(x + 4, y + 4, 60, 4);
        // villager sitting in front of the seat
        int headW = 44;
        int headH = 55;
        int fx = x + 12;
        int fy = y - 26;
        G.setColor(new Color(77, 69, 67));
        G.fillRoundRect(fx - 4, fy + headH - 2, headW + 8, 38, 14, 14);
        G.setColor(new Color(115, 103, 100));
        G.fillRect(fx + 2, fy + headH + 4, headW - 4, 7);
        BufferedImage face = villager.getSubimage(8, 8, 8, 10);
        G.drawImage(face, fx, fy, headW, headH, null);
        // highlight on head
        G.setColor(new Color(255, 238, 205, 32));
        G.fillRect(fx + 4, fy + 3, headW - 12, 5);
    }

    static void sparkle(double x, double y, double r, Color c) {
        glow(x, y, r * 2.4, c, 0.65f);
        G.setColor(c);
        Path2D star = new Path2D.Double();
        star.moveTo(x, y - r);
        star.lineTo(x + r * 0.28, y - r * 0.28);
        star.lineTo(x + r, y);
        star.lineTo(x + r * 0.28, y + r * 0.28);
        star.lineTo(x, y + r);
        star.lineTo(x - r * 0.28, y + r * 0.28);
        star.lineTo(x - r, y);
        star.lineTo(x - r * 0.28, y - r * 0.28);
        star.closePath();
        G.fill(star);
    }

    // ------------------------------------------------------------------ foreground

    static void drawForeground() {
        BufferedImage base = own("block/lamp_base.png");
        BufferedImage post = own("block/lamp_post.png");
        BufferedImage cap = own("block/lamp_cap.png");
        BufferedImage glass = own("block/lamp_glass.png");
        BufferedImage brass = cre("block/brass_casing.png");
        BufferedImage railway = cre("block/railway_casing.png");
        BufferedImage stationTop = own("block/village_station_top_active.png");
        BufferedImage stationSide = own("block/village_station_side_active.png");
        BufferedImage emerald = van("block/emerald_block.png");
        BufferedImage planks = van("block/oak_planks.png");

        // --- tall platform lamp on the left
        glow(96, 486, 270, new Color(255, 212, 120, 120), 1f);
        glow(96, 486, 100, new Color(255, 245, 200, 170), 1f);
        // post
        for (int py = 540; py < 900; py += 32) {
            texRect(74, py, 44, 32, post, 0.85f, 1f);
        }
        G.setColor(new Color(255, 224, 160, 65));
        G.fillRect(78, 540, 5, 360);
        G.setColor(new Color(20, 15, 12, 150));
        G.fillRect(110, 540, 8, 360);
        // base
        texRect(54, 880, 84, 66, base, 0.95f, 1f);
        texRect(46, 936, 100, 22, brass, 0.90f, 1f);
        G.setColor(new Color(20, 15, 12, 180));
        G.fillRect(46, 952, 100, 8);
        G.setColor(new Color(255, 232, 180, 90));
        G.fillRect(54, 882, 84, 4);
        // lamp head
        texRect(60, 470, 72, 62, glass, 1.15f, 1f);
        G.setStroke(new BasicStroke(5f));
        G.setColor(new Color(40, 30, 24));
        G.drawRect(60, 470, 72, 62);
        G.setColor(new Color(255, 246, 205, 160));
        G.fillRect(68, 478, 54, 8);
        texRect(52, 442, 88, 30, cap, 1.0f, 1f);
        G.setColor(new Color(25, 19, 16));
        G.fillRect(52, 468, 88, 6);
        G.setColor(new Color(255, 225, 160, 90));
        G.fillRect(58, 444, 76, 4);
        // finial
        G.setColor(new Color(52, 40, 30));
        G.fillRect(90, 422, 12, 22);
        G.fillRect(84, 428, 24, 8);
        G.setColor(new Color(245, 204, 118));
        G.fillRect(95, 424, 4, 16);
        // light halo particles
        for (int i = 0; i < 14; i++) {
            double ang = RND.nextDouble() * Math.PI * 2;
            double rr = 80 + RND.nextDouble() * 120;
            int px = (int) (96 + Math.cos(ang) * rr);
            int py = (int) (486 + Math.sin(ang) * rr * 0.9);
            G.setColor(new Color(255, 236, 170, 80 + RND.nextInt(100)));
            G.fillRect(px, py, 3 + RND.nextInt(3), 3 + RND.nextInt(3));
        }

        // --- village station block bottom-left
        glow(286, 916, 110, new Color(90, 255, 160, 90), 1f);
        cube(212, 948, 136, 104, 28, -24, stationTop, stationSide, brass, 0.96f);
        // emerald beacon on top
        int ex = 256, ey = 902;
        cube(ex, ey, 44, 38, 14, -12, emerald, emerald, emerald, 1.05f);
        glow(ex + 22, ey + 14, 80, new Color(120, 255, 165, 130), 1f);
        sparkle(ex + 24, ey - 8, 8, new Color(220, 255, 220, 220));

        // --- food shelf bottom-right
        BufferedImage depot = cre("block/depot_side.png");
        int fsX = 1470, fsY = 950, fsW = 168, fsH = 82;
        // shadow
        G.setColor(new Color(0, 0, 0, 90));
        G.fill(new Ellipse2D.Double(fsX - 14, fsY + fsH - 6, fsW + 60, 26));
        cube(fsX, fsY, fsW, fsH, 24, -20, planks, depot, brass, 0.95f);
        G.setColor(new Color(255, 224, 150, 80));
        G.fillRect(fsX + 2, fsY + 2, fsW - 4, 4);
        // food items resting on the shelf
        BufferedImage bread = van("item/bread.png");
        BufferedImage honey = van("item/honey_bottle.png");
        BufferedImage beef = van("item/cooked_beef.png");
        BufferedImage apple = van("item/apple.png");
        spriteShadow(bread, fsX - 2, fsY - 54, 66, 66);
        spriteShadow(honey, fsX + 58, fsY - 56, 58, 62);
        spriteShadow(beef, fsX + 110, fsY - 52, 64, 60);
        spriteShadow(apple, fsX + 170, fsY - 44, 50, 50);
        glow(fsX + fsW / 2.0, fsY - 12, 120, new Color(255, 204, 120, 45), 1f);

        // --- food dispenser (red postbox) bottom-right
        int fdX = 1694, fdY = 942, fdW = 112, fdH = 104;
        G.setColor(new Color(0, 0, 0, 90));
        G.fill(new Ellipse2D.Double(fdX - 12, fdY + fdH - 4, fdW + 36, 28));
        // body red panels with brass trim
        texTiles(fdX, fdY, fdW, fdH, 48, own("block/passenger_seat_red.png"), 0.94f);
        G.setColor(new Color(105, 24, 24, 120));
        G.fillRect(fdX, fdY, fdW, 16);
        texRect(fdX, fdY, 16, fdH, brass, 0.96f, 1f);
        texRect(fdX + fdW - 16, fdY, 16, fdH, brass, 0.96f, 1f);
        texRect(fdX, fdY, fdW, 14, brass, 1.0f, 1f);
        texRect(fdX, fdY + fdH - 16, fdW, 16, railway, 0.72f, 1f);
        // slot + little food icon
        G.setColor(new Color(28, 18, 16));
        G.fillRoundRect(fdX + 24, fdY + 30, fdW - 48, 16, 6, 6);
        G.setColor(new Color(255, 214, 140, 85));
        G.fillRect(fdX + 28, fdY + 32, fdW - 56, 3);
        spriteShadow(bread, fdX + 30, fdY + 50, 44, 44);
        // top little lamp/knob
        G.setColor(new Color(44, 34, 26));
        G.fillRect(fdX + fdW / 2 - 7, fdY - 24, 14, 24);
        texRect(fdX + fdW / 2 - 12, fdY - 38, 24, 18, brass, 1.1f, 1f);
        glow(fdX + fdW / 2.0, fdY - 30, 42, new Color(255, 220, 140, 100), 1f);
        G.setColor(new Color(20, 15, 12, 170));
        G.drawRect(fdX, fdY, fdW, fdH);

        // --- coins floating around
        drawCoin("item/emerald_coin.png", 420, 986, 58);
        drawCoin("item/gold_coin.png", 502, 1032, 44);
        drawCoin("item/copper_coin.png", 1322, 1022, 46);
        drawCoin("item/emerald_coin.png", 1388, 990, 48);
        drawCoin("item/emerald_coin.png", 1862, 982, 54);
        drawCoin("item/gold_coin.png", 1826, 1044, 40);
        drawCoin("item/diamond_coin.png", 110, 1002, 46);

        // --- grass tufts / flowers along bottom edges
        drawFlowers(0, 1080, 320, 12);
        drawFlowers(1240, 1080, 680, 12);
        // subtle light dust
        for (int i = 0; i < 60; i++) {
            int x = RND.nextInt(W);
            int y = 380 + RND.nextInt(560);
            int a = 20 + RND.nextInt(45);
            G.setColor(new Color(255, 232, 180, a));
            G.fillRect(x, y, 2, 2);
        }
    }

    static void drawCoin(String ownPath, int x, int y, int size) {
        BufferedImage coin = own(ownPath);
        glow(x + size / 2.0, y + size / 2.0, size * 1.25, new Color(255, 220, 120, 75), 1f);
        spriteShadow(coin, x, y, size, size);
        sparkle(x + size * 0.86, y + size * 0.12, size * 0.16, new Color(255, 246, 200, 180));
    }

    static void drawFlowers(int x0, int groundY, int width, int count) {
        for (int i = 0; i < count; i++) {
            int x = x0 + RND.nextInt(width);
            int h = 14 + RND.nextInt(20);
            G.setColor(new Color(44, 92, 52, 235));
            G.fillRect(x, groundY - h, 3, h);
            G.setColor(new Color(82, 136, 76, 220));
            G.fillRect(x + 4, groundY - h + 5, 3, h - 5);
            int col = RND.nextInt(4);
            Color petal = col == 0 ? new Color(255, 221, 118) : col == 1 ? new Color(242, 118, 118)
                    : col == 2 ? new Color(235, 238, 248) : new Color(189, 146, 255);
            G.setColor(petal);
            int fy = groundY - h - 5;
            G.fillRect(x - 3, fy + 3, 9, 5);
            G.fillRect(x, fy, 3, 11);
            G.setColor(new Color(255, 245, 185));
            G.fillRect(x + 1, fy + 4, 2, 2);
        }
    }

    // ------------------------------------------------------------------ title & typography

    static BufferedImage fontSheet;

    static int advance(char c) {
        return c == ' ' ? 5 : 9;
    }

    static boolean glyphOn(char c, int gx, int gy) {
        int code = c;
        int col = code & 15;
        int row = code >> 4;
        int texX = col * 8 + gx;
        int texY = row * 8 + gy;
        if (texX < 0 || texY < 0 || texX >= fontSheet.getWidth() || texY >= fontSheet.getHeight()) {
            return false;
        }
        return (fontSheet.getRGB(texX, texY) >>> 24) > 64;
    }

    static boolean[][] textMask(String text) {
        int baseW = 0;
        for (int i = 0; i < text.length(); i++) {
            baseW += advance(text.charAt(i));
        }
        boolean[][] mask = new boolean[baseW + 4][10];
        int cursor = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ') {
                for (int gy = 0; gy < 8; gy++) {
                    for (int gx = 0; gx < 8; gx++) {
                        if (glyphOn(c, gx, gy)) {
                            int mx = cursor + gx;
                            if (mx >= 0 && mx < mask.length) {
                                mask[mx][gy] = true;
                            }
                        }
                    }
                }
            }
            cursor += advance(c);
        }
        return mask;
    }

    static int maskWidth(boolean[][] mask) {
        int maxX = 0;
        for (int x = 0; x < mask.length; x++) {
            for (int y = 0; y < mask[x].length; y++) {
                if (mask[x][y]) {
                    maxX = Math.max(maxX, x);
                }
            }
        }
        return maxX + 1;
    }

    static void drawLogoText(String text, int centerX, int topY, int scale, Color cTop, Color cMid, Color cBot,
                             Color outline, Color extrTop, Color extrBot, int depth) {
        boolean[][] mask = textMask(text);
        int baseW = maskWidth(mask);
        int left = centerX - (baseW * scale) / 2;
        int outlinePx = Math.max(3, scale / 3);
        double ex = 0.9;
        double ey = 1.55;
        // soft shadow on sky
        for (int d = depth + 16; d > depth + 2; d -= 3) {
            for (int x = 0; x < baseW; x++) {
                for (int y = 0; y < 8; y++) {
                    if (!mask[x][y]) continue;
                    G.setColor(new Color(0, 0, 0, 10 + (depth + 16 - d) * 2));
                    int px = (int) (left + x * scale + d * 0.5);
                    int py = (int) (topY + y * scale + d * 1.0);
                    G.fillRect(px, py, scale, scale);
                }
            }
        }
        // extrusion layers + outline
        for (int d = depth; d >= 1; d--) {
            float t = d / (float) depth;
            Color layer = lerp(extrBot, extrTop, t);
            for (int x = 0; x < baseW; x++) {
                for (int y = 0; y < 8; y++) {
                    if (!mask[x][y]) continue;
                    int px = (int) Math.round(left + x * scale + d * ex);
                    int py = (int) Math.round(topY + y * scale + d * ey);
                    G.setColor(outline);
                    G.fillRect(px - outlinePx, py - outlinePx, scale + outlinePx * 2, scale + outlinePx * 2);
                    G.setColor(layer);
                    G.fillRect(px, py, scale + 1, scale + 1);
                }
            }
        }
        // top face outline
        for (int x = 0; x < baseW; x++) {
            for (int y = 0; y < 8; y++) {
                if (!mask[x][y]) continue;
                int px = left + x * scale;
                int py = topY + y * scale;
                G.setColor(outline);
                G.fillRect(px - outlinePx, py - outlinePx, scale + outlinePx * 2, scale + outlinePx * 2);
            }
        }
        // top face gradient + bevel
        for (int x = 0; x < baseW; x++) {
            for (int y = 0; y < 8; y++) {
                if (!mask[x][y]) continue;
                boolean up = y <= 0 || !mask[x][Math.max(0, y - 1)];
                boolean down = y >= 7 || !mask[x][y + 1];
                boolean l = x <= 0 || !mask[x - 1][y];
                boolean r = x + 1 >= baseW || !mask[x + 1][y];
                double t = y / 7.0;
                Color c = t < 0.5 ? lerp(cTop, cMid, t / 0.5) : lerp(cMid, cBot, (t - 0.5) / 0.5);
                int rgb = c.getRGB();
                float shade = 1.0f;
                if (up) shade *= 1.24f;
                if (l) shade *= 1.10f;
                if (down) shade *= 0.80f;
                if (r) shade *= 0.88f;
                // gentle pixel texture
                float noise = 0.97f + ((x * 13 + y * 7) % 5) * 0.012f;
                rgb = shadeArgb(rgb, shade * noise);
                G.setColor(new Color(rgb, true));
                int px = left + x * scale;
                int py = topY + y * scale;
                G.fillRect(px, py, scale + 1, scale + 1);
                // top highlight line
                if (up) {
                    G.setColor(new Color(255, 255, 240, 95));
                    G.fillRect(px, py, scale, Math.max(2, scale / 5));
                }
            }
        }
    }

    static void drawPixelText(String text, int centerX, int topY, int scale, Color fill, Color outline) {
        boolean[][] mask = textMask(text);
        int baseW = maskWidth(mask);
        int left = centerX - (baseW * scale) / 2;
        int o = Math.max(2, scale / 2);
        for (int x = 0; x < baseW; x++) {
            for (int y = 0; y < 8; y++) {
                if (!mask[x][y]) continue;
                int px = left + x * scale;
                int py = topY + y * scale;
                G.setColor(outline);
                G.fillRect(px - o, py - o, scale + o * 2, scale + o * 2);
            }
        }
        G.setColor(fill);
        for (int x = 0; x < baseW; x++) {
            for (int y = 0; y < 8; y++) {
                if (!mask[x][y]) continue;
                G.fillRect(left + x * scale, topY + y * scale, scale + 1, scale + 1);
            }
        }
    }

    static void drawOutlinedText(String text, Font font, int centerX, int baseline, Color fill, Color outline) {
        G.setFont(font);
        FontMetrics fm = G.getFontMetrics();
        int tw = fm.stringWidth(text);
        int x = centerX - tw / 2;
        // soft shadow
        G.setColor(new Color(0, 0, 0, 150));
        G.drawString(text, x + 5, baseline + 7);
        // outline
        G.setColor(outline);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                if (dx == 0 && dy == 0) continue;
                if (dx * dx + dy * dy > 10) continue;
                G.drawString(text, x + dx, baseline + dy);
            }
        }
        G.setColor(fill);
        G.drawString(text, x, baseline);
    }

    static void drawTitle() {
        // Main logo in Minecraft title style: blocky extruded letters
        drawLogoText("CREATE:", 960, 42, 11,
                new Color(255, 247, 210), new Color(250, 200, 82), new Color(196, 118, 34),
                new Color(54, 30, 15), new Color(128, 72, 22), new Color(55, 28, 10), 9);
        drawLogoText("VILLAGE TRANSIT", 960, 150, 13,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                new Color(8, 38, 22), new Color(26, 102, 56), new Color(10, 42, 25), 11);

        // tagline (pixel font)
        drawPixelText("RAILWAYS  -  VILLAGES  -  PASSENGERS  -  CATERING", 960, 300, 4,
                new Color(255, 240, 205), new Color(55, 33, 20));

        // Chinese subtitle
        String chinese = "\u673a\u68b0\u52a8\u529b\uff1a\u901a\u52e4\u8fd0\u8f93";
        Font zh = pickFont(new String[]{"Microsoft YaHei", "Microsoft YaHei UI", "SimHei", "SansSerif"}, Font.BOLD, 46);
        drawOutlinedText(chinese, zh, 960, 386, new Color(255, 238, 190), new Color(50, 30, 18));
    }

    static Font pickFont(String[] names, int style, int size) {
        java.util.Set<String> available = new java.util.HashSet<>();
        for (String f : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            available.add(f.toLowerCase());
        }
        for (String n : names) {
            if (available.contains(n.toLowerCase())) {
                return new Font(n, style, size);
            }
        }
        return new Font(Font.SANS_SERIF, style, size);
    }

    static void drawFooter() {
        String footer = "MINECRAFT 1.21.1  -  NEOFORGE  -  CREATE 6.0.10";
        Font f = pickFont(new String[]{"Bahnschrift", "Segoe UI", "Arial", "SansSerif"}, Font.BOLD, 20);
        G.setFont(f);
        FontMetrics fm = G.getFontMetrics();
        int tw = fm.stringWidth(footer);
        int x = W - tw - 34;
        int y = H - 26;
        G.setColor(new Color(0, 0, 0, 140));
        G.drawString(footer, x + 2, y + 2);
        G.setColor(new Color(255, 240, 210, 205));
        G.drawString(footer, x, y);
        // small version badge bottom-left
        String ver = "v0.3.16";
        G.setColor(new Color(0, 0, 0, 140));
        G.drawString(ver, 36, y + 2);
        G.setColor(new Color(255, 240, 210, 180));
        G.drawString(ver, 34, y);
    }

    static void drawVignette() {
        // darkened corners for focus
        RadialGradientPaint vig = new RadialGradientPaint(new Point2D.Double(W / 2.0, H * 0.52), W * 0.72f,
                new float[]{0.55f, 0.82f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 34), new Color(0, 0, 0, 108)});
        G.setPaint(vig);
        G.fillRect(0, 0, W, H);
        // bottom shadow strip to make foreground pop
        LinearGradientPaint bottom = new LinearGradientPaint(0, H - 220, 0, H, new float[]{0f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 78)});
        G.setPaint(bottom);
        G.fillRect(0, H - 220, W, 220);
    }
}
