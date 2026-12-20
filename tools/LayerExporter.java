import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

/**
 * Exports the title and footer/badge layers from CoverGenerator as transparent PNGs
 * for CurseForge (16:9), MCMod.cn (16:10, 240x150) and mod-loader/avatar use (1:1).
 */
public final class LayerExporter {
    static final Path OUT = Path.of("release-materials/cover-layers");

    public static void main(String[] args) throws Exception {
        CoverGenerator.vanillaZip = new ZipFile(CoverGenerator.VANILLA_JAR);
        CoverGenerator.createZip = new ZipFile(CoverGenerator.CREATE_JAR);
        CoverGenerator.fontSheet = CoverGenerator.van("font/ascii.png");

        Files.createDirectories(OUT);

        // ---------------- CurseForge 16:9 (1920x1080 master + 1280x720)
        Path cf = OUT.resolve("curseforge-16x9");
        Files.createDirectories(cf);
        render(cf.resolve("title-full-1920x1080.png"), 1920, 1080,
                g -> drawWideTitle(g, 1920, true, 1.0));
        render(cf.resolve("title-main-1920x1080.png"), 1920, 1080,
                g -> drawWideTitle(g, 1920, false, 1.0));
        render(cf.resolve("footer-1920x1080.png"), 1920, 1080,
                g -> drawFooter(g, 1920, 1080, 1.0f, true));
        render(cf.resolve("footer-right-1920x1080.png"), 1920, 1080,
                g -> drawFooter(g, 1920, 1080, 1.0f, false));

        // 1280x720 direct-rendered (crisper than scaling)
        render(cf.resolve("title-full-1280x720.png"), 1280, 720,
                g -> drawCompactWideTitle(g, 1280, 720, true));
        render(cf.resolve("title-main-1280x720.png"), 1280, 720,
                g -> drawCompactWideTitle(g, 1280, 720, false));
        render(cf.resolve("footer-1280x720.png"), 1280, 720,
                g -> drawFooter(g, 1280, 720, 0.6667f, true));
        render(cf.resolve("footer-right-1280x720.png"), 1280, 720,
                g -> drawFooter(g, 1280, 720, 0.6667f, false));

        // ---------------- MCMod.cn 16:10 (240x150 exact, 480x300 2x, 1920x1200 master)
        Path mc = OUT.resolve("mcmod-16x10");
        Files.createDirectories(mc);
        render(mc.resolve("title-full-1920x1200.png"), 1920, 1200,
                g -> drawWideTitle(g, 1920, true, 1.0));
        render(mc.resolve("title-main-1920x1200.png"), 1920, 1200,
                g -> drawWideTitle(g, 1920, false, 1.0));
        render(mc.resolve("footer-1920x1200.png"), 1920, 1200,
                g -> drawFooter(g, 1920, 1200, 1.0f, true));
        // compact 480x300 layout tailored for 240x150 display
        render(mc.resolve("title-full-480x300.png"), 480, 300,
                g -> drawMcmodTitle(g, 480, 300, true));
        render(mc.resolve("title-main-480x300.png"), 480, 300,
                g -> drawMcmodTitle(g, 480, 300, false));
        render(mc.resolve("footer-480x300.png"), 480, 300,
                g -> drawFooter(g, 480, 300, 0.46f, true));
        downscale(mc.resolve("title-full-480x300.png"), mc.resolve("title-full-240x150.png"), 240, 150);
        downscale(mc.resolve("title-main-480x300.png"), mc.resolve("title-main-240x150.png"), 240, 150);
        downscale(mc.resolve("footer-480x300.png"), mc.resolve("footer-240x150.png"), 240, 150);

        // ---------------- Mod loader / project avatar 1:1 (400x400 minimum, 512x512)
        Path ld = OUT.resolve("loader-1x1");
        Files.createDirectories(ld);
        render(ld.resolve("logo-title-512x512.png"), 512, 512,
                g -> drawSquareTitle(g, 512, false));
        downscale(ld.resolve("logo-title-512x512.png"), ld.resolve("logo-title-400x400.png"), 400, 400);
        render(ld.resolve("logo-with-footer-512x512.png"), 512, 512,
                g -> drawSquareTitle(g, 512, true));
        downscale(ld.resolve("logo-with-footer-512x512.png"), ld.resolve("logo-with-footer-400x400.png"), 400, 400);
        render(ld.resolve("footer-512x512.png"), 512, 512,
                g -> drawFooter(g, 512, 512, 0.82f, true));

        // ---------------- pure white RGB + original alpha masks for recolouring
        Path masks = OUT.resolve("masks");
        Files.createDirectories(masks);
        List<Path> sources = new ArrayList<>();
        try (var stream = Files.walk(OUT)) {
            stream.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".png")
                    && !p.startsWith(masks) && !p.getFileName().toString().startsWith("mask-"))
                    .forEach(sources::add);
        }
        for (Path src : sources) {
            Path rel = OUT.relativize(src);
            Path dst = masks.resolve(rel.getParent()).resolve("mask-" + rel.getFileName());
            Files.createDirectories(dst.getParent());
            writeWhiteMask(src, dst);
        }

        CoverGenerator.vanillaZip.close();
        CoverGenerator.createZip.close();
        System.out.println("layers written: " + sources.size() + " + white masks");
    }

    interface Drawer {
        void draw(Graphics2D g);
    }

    static void render(Path out, int w, int h, Drawer drawer) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        CoverGenerator.G = g;
        drawer.draw(g);
        g.dispose();
        Files.createDirectories(out.getParent());
        ImageIO.write(img, "png", out.toFile());
    }

    static void downscale(Path src, Path dst, int w, int h) throws Exception {
        BufferedImage in = ImageIO.read(src.toFile());
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
        g.drawImage(in, 0, 0, w, h, null);
        g.dispose();
        ImageIO.write(out, "png", dst.toFile());
    }

    static void writeWhiteMask(Path src, Path dst) throws Exception {
        BufferedImage in = ImageIO.read(src.toFile());
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                int argb = in.getRGB(x, y);
                int a = argb >>> 24;
                out.setRGB(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        ImageIO.write(out, "png", dst.toFile());
    }

    // ------------------------------------------------------------------ layout functions

    static final Color OUTLINE_GOLD = new Color(54, 30, 15);
    static final Color OUTLINE_GREEN = new Color(8, 38, 22);

    static void drawWideTitle(Graphics2D g, int w, boolean extras, double scale) {
        int s1 = 11, s2 = 13;
        int cx = w / 2;
        CoverGenerator.drawLogoText("CREATE:", cx, 42, s1,
                new Color(255, 247, 210), new Color(250, 200, 82), new Color(196, 118, 34),
                OUTLINE_GOLD, new Color(128, 72, 22), new Color(55, 28, 10), 9);
        CoverGenerator.drawLogoText("VILLAGE TRANSIT", cx, 150, s2,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                OUTLINE_GREEN, new Color(26, 102, 56), new Color(10, 42, 25), 11);
        if (extras) {
            CoverGenerator.drawPixelText("RAILWAYS  -  VILLAGES  -  PASSENGERS  -  CATERING", cx, 300, 4,
                    new Color(255, 240, 205), new Color(55, 33, 20));
            Font zh = CoverGenerator.pickFont(new String[]{"Microsoft YaHei", "Microsoft YaHei UI", "SimHei", "SansSerif"}, Font.BOLD, 46);
            CoverGenerator.drawOutlinedText("\u673a\u68b0\u52a8\u529b\uff1a\u901a\u52e4\u8fd0\u8f93", zh, cx, 386,
                    new Color(255, 238, 190), new Color(50, 30, 18));
        }
    }

    static void drawCompactWideTitle(Graphics2D g, int w, int h, boolean extras) {
        int cx = w / 2;
        CoverGenerator.drawLogoText("CREATE:", cx, 28, 7,
                new Color(255, 247, 210), new Color(250, 200, 82), new Color(196, 118, 34),
                OUTLINE_GOLD, new Color(128, 72, 22), new Color(55, 28, 10), 6);
        CoverGenerator.drawLogoText("VILLAGE TRANSIT", cx, 100, 9,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                OUTLINE_GREEN, new Color(26, 102, 56), new Color(10, 42, 25), 8);
        if (extras) {
            CoverGenerator.drawPixelText("RAILWAYS  -  VILLAGES  -  PASSENGERS  -  CATERING", cx, 200, 3,
                    new Color(255, 240, 205), new Color(55, 33, 20));
            Font zh = CoverGenerator.pickFont(new String[]{"Microsoft YaHei", "Microsoft YaHei UI", "SimHei", "SansSerif"}, Font.BOLD, 30);
            CoverGenerator.drawOutlinedText("\u673a\u68b0\u52a8\u529b\uff1a\u901a\u52e4\u8fd0\u8f93", zh, cx, 258,
                    new Color(255, 238, 190), new Color(50, 30, 18));
        }
    }

    /** 480x300 (2x the 240x150 MCMod cover) compact stacked lockup. */
    static void drawMcmodTitle(Graphics2D g, int w, int h, boolean extras) {
        int cx = w / 2;
        CoverGenerator.drawLogoText("CREATE:", cx, 16, 4,
                new Color(255, 247, 210), new Color(250, 200, 82), new Color(196, 118, 34),
                OUTLINE_GOLD, new Color(128, 72, 22), new Color(55, 28, 10), 4);
        CoverGenerator.drawLogoText("VILLAGE", cx, 60, 5,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                OUTLINE_GREEN, new Color(26, 102, 56), new Color(10, 42, 25), 5);
        CoverGenerator.drawLogoText("TRANSIT", cx, 108, 5,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                OUTLINE_GREEN, new Color(26, 102, 56), new Color(10, 42, 25), 5);
        if (extras) {
            Font zh = CoverGenerator.pickFont(new String[]{"Microsoft YaHei", "Microsoft YaHei UI", "SimHei", "SansSerif"}, Font.BOLD, 22);
            CoverGenerator.drawOutlinedText("\u673a\u68b0\u52a8\u529b\uff1a\u901a\u52e4\u8fd0\u8f93", zh, cx, 182,
                    new Color(255, 238, 190), new Color(50, 30, 18));
        }
        // small compact tagline to keep the lockup readable at 240x150
        CoverGenerator.drawPixelText("VILLAGE PASSENGER RAILWAYS", cx, 204, 2,
                new Color(255, 240, 205), new Color(55, 33, 20));
    }

    /** 512x512 square lockup for mod-loader logoFile / CurseForge project avatar. */
    static void drawSquareTitle(Graphics2D g, int size, boolean footer) {
        int cx = size / 2;
        CoverGenerator.drawLogoText("CREATE:", cx, 56, 6,
                new Color(255, 247, 210), new Color(250, 200, 82), new Color(196, 118, 34),
                OUTLINE_GOLD, new Color(128, 72, 22), new Color(55, 28, 10), 6);
        CoverGenerator.drawLogoText("VILLAGE", cx, 132, 7,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                OUTLINE_GREEN, new Color(26, 102, 56), new Color(10, 42, 25), 7);
        CoverGenerator.drawLogoText("TRANSIT", cx, 200, 7,
                new Color(232, 255, 224), new Color(98, 226, 116), new Color(26, 142, 68),
                OUTLINE_GREEN, new Color(26, 102, 56), new Color(10, 42, 25), 7);
        CoverGenerator.drawPixelText("VILLAGE PASSENGER RAILWAYS", cx, 282, 2,
                new Color(255, 240, 205), new Color(55, 33, 20));
        Font zh = CoverGenerator.pickFont(new String[]{"Microsoft YaHei", "Microsoft YaHei UI", "SimHei", "SansSerif"}, Font.BOLD, 30);
        CoverGenerator.drawOutlinedText("\u673a\u68b0\u52a8\u529b\uff1a\u901a\u52e4\u8fd0\u8f93", zh, cx, 350,
                new Color(255, 238, 190), new Color(50, 30, 18));
        if (footer) {
            drawFooter(g, size, size, 0.78f, true);
        }
    }

    static void drawFooter(Graphics2D g, int w, int h, float scale, boolean includeVersion) {
        String footer = "MINECRAFT 1.21.1  -  NEOFORGE  -  CREATE 6.0.10";
        int fs = Math.max(8, Math.round(20 * scale));
        Font f = CoverGenerator.pickFont(new String[]{"Bahnschrift", "Segoe UI", "Arial", "SansSerif"}, Font.BOLD, fs);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(footer);
        int margin = Math.round(34 * scale);
        int x = w - tw - margin;
        int y = h - Math.round(26 * scale);
        g.setColor(new Color(0, 0, 0, 140));
        g.drawString(footer, x + 2, y + 2);
        g.setColor(new Color(255, 240, 210, 205));
        g.drawString(footer, x, y);
        if (includeVersion) {
            String ver = "v0.3.16";
            int vx = margin;
            g.setColor(new Color(0, 0, 0, 140));
            g.drawString(ver, vx + 2, y + 2);
            g.setColor(new Color(255, 240, 210, 180));
            g.drawString(ver, vx, y);
        }
    }
}
