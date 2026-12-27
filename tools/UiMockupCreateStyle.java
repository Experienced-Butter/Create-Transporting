import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Batch 2 UI mockups styled after Create 6.0 "Stock Keeper" / factory logistics
 * and the Create mailbox screen. Palette and key sprites are sampled from Create's
 * own GUI textures (stock_keeper.png, requester.png, frogport_and_mailbox.png).
 * Design previews only.
 */
public final class UiMockupCreateStyle {
    static final int W = 1280, H = 800;
    static final String VANILLA_JAR =
            "E:/Minecraft/.minecraft/libraries/net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-extra.jar";
    static final String CREATE_JAR = "client-smoke/run/mods/create-1.21.1-6.0.10.jar";
    static final String OWN_DIR = "src/main/resources/assets/create_village_transit/textures/";
    static final Path OUT = Path.of("v0.4-UI-MOCKUPS/batch2-create-style");

    static ZipFile vanZip, creZip;
    static final Map<String, BufferedImage> ICONS = new HashMap<>();
    static Graphics2D g;

    // Palette sampled from Create GUI textures
    static final Color OUTLINE = c(0x2B1D17);
    static final Color BROWN = c(0x8C5D4B);
    static final Color BROWN_L = c(0x9B6A56);
    static final Color BROWN_D = c(0x754939);
    static final Color BROWN_DD = c(0x5F3B2E);
    static final Color BLUE = c(0x68849F);
    static final Color BLUE_L = c(0x81A1BC);
    static final Color BLUE_D = c(0x4E6982);
    static final Color CREAM = c(0xF8F8EC);
    static final Color PARCH = c(0xEDD8BB);
    static final Color PARCH_L = c(0xFFF1D8);
    static final Color PARCH_D = c(0xC9AC85);
    static final Color GREY = c(0xC6C6C6);
    static final Color GREY_L = c(0xE4E4E0);
    static final Color GREY_D = c(0x8D8F8D);
    static final Color GREY_DD = c(0x6D6F6D);
    static final Color SLOT_T = c(0xB59370);
    static final Color SLOT_TL = c(0xD1B28A);
    static final Color SLOT_TD = c(0x8A6A4B);
    static final Color INK = c(0x3A2B21);
    static final Color INK_D = c(0x2A1D16);
    static final Color TXT = c(0xF8F8EC);
    static final Color TXT_MUTED = c(0xD8BFA2);
    static final Color GOLD = c(0xFFE08A);
    static final Color GREEN = c(0x8BE29A);
    static final Color GREEN_D = c(0x3F7D4C);
    static final Color AMBER = c(0xFFC75A);
    static final Color AMBER_D = c(0x9A6B22);
    static final Color RED = c(0xF08A7E);
    static final Color RED_D = c(0x8E4339);
    static final Color LIGHT_BLUE = c(0x9DC7E8);

    // Create sprites
    static BufferedImage STOCK_KEEPER_TEX, REQUESTER_TEX, MAILBOX_TEX;

    public static void main(String[] args) throws Exception {
        Files.createDirectories(OUT);
        vanZip = new ZipFile(VANILLA_JAR);
        creZip = new ZipFile(CREATE_JAR);
        STOCK_KEEPER_TEX = cre("gui/stock_keeper.png");
        REQUESTER_TEX = cre("gui/requester.png");
        MAILBOX_TEX = cre("gui/frogport_and_mailbox.png");
        render("01-market-board.png", UiMockupCreateStyle::drawMarketBoard);
        render("02-order-detail.png", UiMockupCreateStyle::drawOrderDetail);
        render("03-receiving-box.png", UiMockupCreateStyle::drawReceivingBox);
        render("04-organization.png", UiMockupCreateStyle::drawOrganization);
        render("05-binding-flow.png", UiMockupCreateStyle::drawBindingFlow);
        vanZip.close();
        creZip.close();
        System.out.println("Create-style mockups written to " + OUT);
    }

    interface Painter {
        void paint();
    }

    static void render(String file, Painter p) throws Exception {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        drawWorldBackdrop();
        p.paint();
        // tiny batch label
        textRight("v0.4 货运 UI 草图 · 批次 2 · Create 物流风格 · " + file.substring(0, 2),
                W - 18, 22, zh(12, true), new Color(238, 220, 190, 150));
        g.dispose();
        ImageIO.write(img, "png", OUT.resolve(file).toFile());
    }

    // ------------------------------------------------------------------ assets

    interface Loader {
        BufferedImage get() throws Exception;
    }

    static BufferedImage icon(String key, Loader loader) {
        try {
            BufferedImage b = ICONS.get(key);
            if (b == null) {
                b = loader.get();
                if (b == null) throw new IllegalStateException("missing " + key);
                ICONS.put(key, b);
            }
            return b;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static BufferedImage van(String path) {
        return icon("van:" + path, () -> {
            ZipEntry e = vanZip.getEntry("assets/minecraft/textures/" + path);
            if (e == null) return null;
            try (InputStream in = vanZip.getInputStream(e)) {
                return ImageIO.read(in);
            }
        });
    }

    static BufferedImage cre(String path) {
        return icon("cre:" + path, () -> {
            ZipEntry e = creZip.getEntry("assets/create/textures/" + path);
            if (e == null) return null;
            try (InputStream in = creZip.getInputStream(e)) {
                return ImageIO.read(in);
            }
        });
    }

    static BufferedImage crop(BufferedImage src, int x, int y, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gg = out.createGraphics();
        gg.drawImage(src, 0, 0, w, h, x, y, x + w, y + h, null);
        gg.dispose();
        return out;
    }

    // ------------------------------------------------------------------ text

    static Color c(int rgb) {
        return new Color(rgb);
    }

    static Color alpha(Color col, int a) {
        return new Color(col.getRed(), col.getGreen(), col.getBlue(), a);
    }

    static Font zh(int size, boolean bold) {
        return new Font("Microsoft YaHei", bold ? Font.BOLD : Font.PLAIN, size);
    }

    static Font pixel(int size, boolean bold) {
        return new Font("Bahnschrift", bold ? Font.BOLD : Font.PLAIN, size);
    }

    static void text(String s, int x, int y, Font f, Color col) {
        g.setFont(f);
        g.setColor(col);
        g.drawString(s, x, y);
    }

    static void textShadow(String s, int x, int y, Font f, Color col) {
        g.setFont(f);
        g.setColor(alpha(Color.BLACK, 150));
        g.drawString(s, x + 1, y + 2);
        g.setColor(col);
        g.drawString(s, x, y);
    }

    static void textRight(String s, int right, int y, Font f, Color col) {
        g.setFont(f);
        text(s, right - g.getFontMetrics().stringWidth(s), y, f, col);
    }

    static void textRightShadow(String s, int right, int y, Font f, Color col) {
        g.setFont(f);
        textShadow(s, right - g.getFontMetrics().stringWidth(s), y, f, col);
    }

    static void textCenter(String s, int cx, int y, Font f, Color col) {
        g.setFont(f);
        text(s, cx - g.getFontMetrics().stringWidth(s) / 2, y, f, col);
    }

    static int tw(String s, Font f) {
        g.setFont(f);
        return g.getFontMetrics().stringWidth(s);
    }

    // ------------------------------------------------------------------ pixel primitives

    static void rect(int x, int y, int w, int h, Color col) {
        g.setColor(col);
        g.fillRect(x, y, w, h);
    }

    static void frame(int x, int y, int w, int h, Color fill, Color border, int thickness) {
        rect(x, y, w, h, border);
        rect(x + thickness, y + thickness, w - thickness * 2, h - thickness * 2, fill);
    }

    static void bevel(int x, int y, int w, int h, Color light, Color dark) {
        rect(x, y, w, 2, light);
        rect(x, y, 2, h, light);
        rect(x, y + h - 2, w, 2, dark);
        rect(x + w - 2, y, 2, h, dark);
    }

    static void drawWorldBackdrop() {
        // dim pixel-ish world scene: sky, hills, grass, rails
        g.setPaint(new GradientPaint(0, 0, c(0x1D2A2B), 0, 430, c(0x33423A)));
        g.fillRect(0, 0, W, 430);
        g.setPaint(new GradientPaint(0, 430, c(0x2C3A2C), 0, H, c(0x1B241D)));
        g.fillRect(0, 430, W, H - 430);
        // distant blocky hills
        for (int i = 0; i < 12; i++) {
            int bx = i * 132 - 40, bh = 80 + (i * 53) % 180;
            rect(bx, 430 - bh, 128, bh, new Color(38 + i % 3 * 5, 58 + i % 4 * 5, 48, 180));
            rect(bx, 430 - bh, 128, 8, new Color(70, 100, 78, 140));
        }
        // ground blocks
        for (int gy = 0; gy < 8; gy++) {
            for (int gx = 0; gx < 40; gx++) {
                int shade = ((gx + gy) % 3) * 7;
                rect(gx * 34, 430 + gy * 48, 34, 48, new Color(38 + shade, 52 + shade, 34 + shade / 2, 190));
            }
        }
        // rail line
        rect(0, 632, W, 70, c(0x2A2721));
        for (int x = 10; x < W; x += 64) rect(x, 642, 40, 10, c(0x4A3A2B));
        rect(0, 634, W, 6, c(0x7C7B76));
        rect(0, 664, W, 6, c(0x7C7B76));
        // dark vignette overlay
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.72f,
                new float[]{0.35f, 1f}, new Color[]{new Color(8, 7, 6, 95), new Color(8, 7, 6, 190)}));
        g.fillRect(0, 0, W, H);
    }

    /** Brown Create-style window body with a parchment scroll title. */
    static void brownWindow(int x, int y, int w, int h, String title) {
        rect(x + 8, y + 10, w, h, new Color(0, 0, 0, 95));
        frame(x, y, w, h, BROWN, OUTLINE, 3);
        // leather bands
        rect(x + 3, y + 3, w - 6, 10, BROWN_L);
        rect(x + 3, y + 13, w - 6, 3, BROWN);
        rect(x + 3, y + h - 16, w - 6, 13, BROWN_DD);
        for (int by = y + 42; by < y + h - 24; by += 44) {
            rect(x + 3, by, w - 6, 1, alpha(BROWN_DD, 90));
            rect(x + 3, by + 1, w - 6, 1, alpha(BROWN_L, 60));
        }
        rect(x + 3, y + 3, 6, h - 6, alpha(BROWN_L, 70));
        rect(x + w - 9, y + 3, 6, h - 6, alpha(BROWN_DD, 110));
        if (title != null) {
            int bw = Math.max(320, tw(title, zh(20, true)) + 180);
            drawScrollBanner((x + w) / 2 - bw / 2, y - 42, bw, 44, title);
        }
    }

    /** Uses Create's scroll banner sprite from stock_keeper.png (3-sliced). */
    static void drawScrollBanner(int x, int y, int w, int h, String title) {
        rect(x + 4, y + 6, w, h, new Color(0, 0, 0, 60));
        BufferedImage left = crop(STOCK_KEEPER_TEX, 15, 4, 12, 16);
        BufferedImage mid = crop(STOCK_KEEPER_TEX, 27, 4, 204, 16);
        BufferedImage right = crop(STOCK_KEEPER_TEX, 231, 4, 12, 16);
        int lw = 46, rw = 46;
        g.drawImage(left, x, y, lw, h, null);
        g.drawImage(mid, x + lw, y, w - lw - rw, h, null);
        g.drawImage(right, x + w - rw, y, rw, h, null);
        textShadow(title, x + w / 2 - tw(title, zh(20, true)) / 2, y + 30, zh(20, true), INK_D);
    }

    /** Blue header + stone body window, styled after Create mailbox / frogport GUI. */
    static void blueStoneWindow(int x, int y, int w, int h, String title) {
        rect(x + 8, y + 10, w, h, new Color(0, 0, 0, 95));
        // outer
        rect(x, y, w, h, OUTLINE);
        // blue header
        rect(x + 3, y + 3, w - 6, 34, BLUE);
        rect(x + 3, y + 3, w - 6, 4, alpha(BLUE_L, 180));
        rect(x + 3, y + 31, w - 6, 4, BLUE_D);
        // stone body
        rect(x + 3, y + 37, w - 6, h - 40, c(0xBDBDBA));
        // subtle dither like Create stone GUI
        for (int yy = y + 37; yy < y + h - 3; yy += 4) {
            for (int xx = x + 3 + ((yy / 4) % 2) * 3; xx < x + w - 3; xx += 6) {
                rect(xx, yy, 3, 1, c(0xB0B0AD));
            }
        }
        rect(x + 3, y + 37, w - 6, 3, GREY_L);
        rect(x + 3, y + h - 10, w - 6, 7, GREY_D);
        rect(x + 3, y + 37, 4, h - 40, alpha(GREY_L, 130));
        rect(x + w - 7, y + 37, 4, h - 40, alpha(GREY_DD, 110));
        textShadow(title, x + 16, y + 26, zh(18, true), CREAM);
    }

    /** Create-style grey footer bar with the characteristic arrow-and-check button. */
    static void greyFooter(int x, int y, int w, int h) {
        frame(x, y, w, h, GREY, c(0x393A38), 3);
        rect(x + 3, y + 3, w - 6, 4, GREY_L);
        rect(x + 3, y + h - 9, w - 6, 6, GREY_D);
        // arrow notch button on right
        int aw = 64, ax = x + w - aw - 6;
        Polygon arrow = new Polygon(
                new int[]{ax, ax + aw - 20, ax + aw, ax + aw - 20, ax},
                new int[]{y + 4, y + 4, y + h / 2, y + h - 4, y + h - 4}, 5);
        g.setColor(c(0x3A3A38));
        g.fillPolygon(new Polygon(
                new int[]{ax - 3, ax + aw - 21, ax + aw + 3, ax + aw - 21, ax - 3},
                new int[]{y + 1, y + 1, y + h / 2, y + h - 1, y + h - 1}, 5));
        g.setColor(GREY);
        g.fillPolygon(arrow);
        // arrow bevel
        g.setColor(GREY_L);
        g.drawLine(ax + 2, y + 5, ax + aw - 21, y + 5);
        g.setColor(GREY_D);
        g.drawLine(ax + aw - 21, y + h - 5, ax + 2, y + h - 5);
        // check square inside
        int cs = 34, cx = ax + 6, cy = y + h / 2 - cs / 2;
        frame(cx, cy, cs, cs, c(0x9B9C99), c(0x3A3A38), 2);
        bevel(cx + 2, cy + 2, cs - 4, cs - 4, c(0xB9B9B5), c(0x7F817F));
        pixelCheck(cx + cs / 2, cy + cs / 2, cs - 14, c(0xF8F8EC));
    }

    static void pixelCheck(int cx, int cy, int size, Color col) {
        g.setColor(col);
        g.setStroke(new BasicStroke(Math.max(3f, size / 5f), BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
        g.drawLine(cx - size / 2, cy, cx - size / 8, cy + size / 3);
        g.drawLine(cx - size / 8, cy + size / 3, cx + size / 2, cy - size / 3);
    }

    static void pixelButton(int x, int y, int w, int h, String label, String style) {
        Color fill, light, dark, txt;
        switch (style) {
            case "blue" -> { fill = BLUE; light = BLUE_L; dark = BLUE_D; txt = CREAM; }
            case "red" -> { fill = c(0xA85F53); light = c(0xC77B6E); dark = c(0x7A4239); txt = CREAM; }
            case "parch" -> { fill = PARCH; light = PARCH_L; dark = PARCH_D; txt = INK; }
            case "cream" -> { fill = CREAM; light = Color.WHITE; dark = c(0xC7C2B2); txt = INK; }
            case "disabled" -> { fill = c(0x9B9A95); light = c(0xB3B2AE); dark = c(0x7E7D79); txt = c(0xD8D6CF); }
            default -> { fill = GREY; light = GREY_L; dark = GREY_D; txt = c(0x2B2420); }
        }
        rect(x + 2, y + 3, w, h, new Color(0, 0, 0, 60));
        frame(x, y, w, h, fill, c(0x342C26), 2);
        // bevel
        rect(x + 2, y + 2, w - 4, 3, light);
        rect(x + 2, y + 2, 3, h - 4, light);
        rect(x + 2, y + h - 5, w - 4, 3, dark);
        rect(x + w - 5, y + 2, 3, h - 4, dark);
        textShadow(label, x + w / 2 - tw(label, zh(13, true)) / 2, y + h / 2 + 5, zh(13, true), txt);
    }

    static void editBox(int x, int y, int w, int h, String text, String placeholder, boolean locked, boolean quill) {
        int tx = x;
        if (quill) {
            drawQuill(x, y - 4, h + 8);
            tx = x + 28;
            w -= 28;
        }
        frame(tx, y, w, h, locked ? c(0xE3DCCB) : CREAM, c(0x3A2D25), 2);
        rect(tx + 2, y + 2, w - 4, 2, c(0xFFFFFF));
        rect(tx + 2, y + h - 4, w - 4, 2, c(0xD3CDBD));
        if (locked) {
            // padlock icon
            drawLock(tx + 7, y + h / 2 - 7);
        }
        if (text != null && !text.isEmpty()) {
            text(text, tx + (locked ? 24 : 8), y + h / 2 + 5, zh(13, false), INK);
        }
        if (placeholder != null) {
            textRight(placeholder, tx + w - 8, y + h / 2 + 4, zh(10, false), c(0x9C8D7A));
        }
        if (!locked) {
            // blinking caret mock
            rect(tx + (text == null ? 8 : Math.min(w - 12, 8 + tw(text, zh(13, false)) + 3)), y + 8, 1, h - 16, c(0x777777));
        }
    }

    static void drawLock(int x, int y) {
        rect(x + 2, y + 7, 11, 9, c(0x8C5D4B));
        rect(x + 2, y + 7, 11, 2, c(0xD7B48B));
        rect(x + 4, y + 1, 7, 7, null);
        g.setColor(c(0x4A3529));
        g.setStroke(new BasicStroke(2f));
        g.drawArc(x + 4, y + 1, 7, 10, 0, 180);
        rect(x + 7, y + 10, 2, 4, c(0x2B1D17));
    }

    static void drawQuill(int x, int y, int h) {
        // sampled from Create requester.png
        BufferedImage q = crop(REQUESTER_TEX, 40, 71, 28, 31);
        g.drawImage(q, x, y, (int) (28 * (h / 31.0)), h, null);
    }

    static void drawMagnifier(int x, int y, int size) {
        BufferedImage m = crop(STOCK_KEEPER_TEX, 66, 17, 17, 17);
        g.drawImage(m, x, y, size, size, null);
    }

    static void slotTan(int x, int y, int size, BufferedImage img, String count, String badge, Color badgeCol) {
        frame(x, y, size, size, SLOT_T, c(0x35261D), 2);
        // tan slot bevel similar to Stock Keeper item slots
        rect(x + 2, y + 2, size - 4, 3, SLOT_TL);
        rect(x + 2, y + 2, 3, size - 4, SLOT_TL);
        rect(x + 2, y + size - 5, size - 4, 3, SLOT_TD);
        rect(x + size - 5, y + 2, 3, size - 4, SLOT_TD);
        frame(x + 6, y + 6, size - 12, size - 12, c(0x9F7C58), c(0x7E5F43), 2);
        if (img != null) {
            g.drawImage(img, x + 8, y + 8, size - 16, size - 16, null);
        }
        if (count != null) {
            textShadow(count, x + size - 5 - tw(count, pixel(13, true)), y + size - 4, pixel(13, true), CREAM);
        }
        if (badge != null) {
            int bx = x + size - 18, by = y + 3;
            rect(bx, by, 15, 15, c(0x2B1D17));
            rect(bx + 1, by + 1, 13, 13, badgeCol);
            textCenter(badge, bx + 7, by + 12, zh(11, true), c(0x241A14));
        }
    }

    static void slotGrey(int x, int y, int size, BufferedImage img, String count, String badge, Color badgeCol, String tag, Color tagCol) {
        frame(x, y, size, size, c(0x888987), c(0x373836), 2);
        rect(x + 2, y + 2, size - 4, 3, c(0xA8A9A6));
        rect(x + 2, y + 2, 3, size - 4, c(0xA8A9A6));
        rect(x + 2, y + size - 5, size - 4, 3, c(0x6E706E));
        rect(x + size - 5, y + 2, 3, size - 4, c(0x6E706E));
        frame(x + 5, y + 5, size - 10, size - 10, c(0x7B7C7A), c(0x5F605E), 2);
        if (img != null) {
            g.drawImage(img, x + 9, y + 9, size - 18, size - 18, null);
        }
        if (count != null) {
            textShadow(count, x + size - 5 - tw(count, pixel(13, true)), y + size - 4, pixel(13, true), CREAM);
        }
        if (badge != null) {
            int bx = x + size - 18, by = y + 3;
            rect(bx, by, 15, 15, c(0x2B1D17));
            rect(bx + 1, by + 1, 13, 13, badgeCol);
            textCenter(badge, bx + 7, by + 12, zh(11, true), c(0x241A14));
        }
        if (tag != null) {
            int twd = tw(tag, zh(9, true)) + 6;
            rect(x + 2, y + size - 17, twd, 14, c(0x2B1D17));
            rect(x + 3, y + size - 16, twd - 2, 12, tagCol);
            text(tag, x + 5, y + size - 7, zh(9, true), c(0x241A14));
        }
    }

    static void parcelIcon(int x, int y, int size, Color tagColor) {
        rect(x + 3, y + size - 8, size - 6, 5, alpha(Color.BLACK, 60));
        frame(x + 2, y + 4, size - 4, size - 8, c(0xC29560), c(0x4B321F), 2);
        rect(x + 3, y + 5, size - 6, 3, c(0xDDB681));
        rect(x + 3, y + 6, 4, size - 11, c(0x9D7348));
        rect(x + size / 2 - 2, y + 4, 4, size - 8, c(0xE3C690));
        rect(x + 5, y + 8, (int) ((size - 10) * 0.52), (int) (size * 0.32), c(0xF8F8EC));
        rect(x + 7, y + 11, (int) ((size - 10) * 0.36), 2, tagColor);
        rect(x + 7, y + 15, (int) ((size - 10) * 0.25), 2, tagColor);
    }

    static void pixelProgress(int x, int y, int w, int h, double ratio, Color fill) {
        frame(x, y, w, h, c(0x4E3629), c(0x2B1D17), 2);
        int iw = w - 4, ih = h - 4;
        int fw = (int) Math.round(iw * Math.max(0, Math.min(1, ratio)));
        if (fw > 0) {
            rect(x + 2, y + 2, fw, ih, fill);
            rect(x + 2, y + 2, fw, 2, alpha(Color.WHITE, 85));
            rect(x + 2, y + h - 5, fw, 3, alpha(Color.BLACK, 55));
        }
        // segments
        for (int sx = x + 2 + 10; sx < x + w - 2; sx += 12) {
            rect(sx, y + 2, 1, ih, alpha(Color.BLACK, 30));
        }
    }

    static void pixelCheckbox(int x, int y, String label, boolean on, Font font) {
        frame(x, y, 16, 16, on ? BLUE : c(0xA7A7A4), c(0x353532), 2);
        rect(x + 2, y + 2, 12, 2, on ? BLUE_L : c(0xCFCFCC));
        if (on) {
            pixelCheck(x + 8, y + 8, 9, CREAM);
        }
        if (label != null) {
            text(label, x + 24, y + 13, font, INK);
        }
    }

    static void pixelCheckboxLight(int x, int y, String label, boolean on) {
        frame(x, y, 16, 16, on ? BLUE : c(0x6E5241), c(0x2B1D17), 2);
        if (on) {
            pixelCheck(x + 8, y + 8, 9, CREAM);
        }
        if (label != null) {
            textShadow(label, x + 24, y + 13, zh(12, true), TXT);
        }
    }

    static void pixelSlider(int x, int y, int w, double value, Color fill) {
        frame(x, y, w, 8, c(0x5A3D2E), c(0x2B1D17), 2);
        int fw = (int) Math.round((w - 4) * Math.max(0, Math.min(1, value)));
        if (fw > 0) rect(x + 2, y + 2, fw, 4, fill);
        int kx = x + 2 + fw;
        rect(kx - 6, y - 4, 12, 16, c(0x2B1D17));
        rect(kx - 4, y - 2, 8, 12, GREY);
        rect(kx - 4, y - 2, 8, 2, GREY_L);
        rect(kx - 4, y + 8, 8, 2, GREY_D);
    }

    static void tag(int x, int y, String label, Color col, boolean fill) {
        int w = tw(label, zh(11, true)) + 12;
        frame(x, y, w, 20, fill ? col : c(0x2B1D17), fill ? c(0x2B1D17) : col, fill ? 1 : 1);
        if (fill) {
            text(label, x + 6, y + 14, zh(11, true), c(0x241B15));
        } else {
            text(label, x + 6, y + 14, zh(11, true), col);
        }
    }

    static int tagW(String label) {
        return tw(label, zh(11, true)) + 12;
    }

    static void parchment(int x, int y, int w, int h, String title) {
        rect(x + 4, y + 5, w, h, new Color(0, 0, 0, 70));
        frame(x, y, w, h, PARCH, c(0x3B2A20), 2);
        rect(x + 2, y + 2, w - 4, 3, PARCH_L);
        rect(x + 2, y + h - 5, w - 4, 3, PARCH_D);
        rect(x + w - 22, y + h - 12, 20, 10, c(0xD9C09A));
        if (title != null) text(title, x + 12, y + 24, zh(14, true), INK_D);
    }

    static void categoryCard(int x, int y, int w, int h, String label, String count, boolean selected) {
        Color fill = selected ? BLUE : PARCH;
        Color light = selected ? BLUE_L : PARCH_L;
        Color dark = selected ? BLUE_D : PARCH_D;
        Color border = c(0x2F231D);
        Color txt = selected ? CREAM : INK;
        rect(x + 2, y + 2, w, h, new Color(0, 0, 0, 50));
        frame(x, y, w, h, fill, border, 2);
        rect(x + 2, y + 2, w - 4, 3, light);
        rect(x + 2, y + h - 5, w - 4, 3, dark);
        // left notch/arrow like Create category cards
        g.setColor(fill);
        g.fillPolygon(new int[]{x - 5, x, x}, new int[]{y + h / 2, y + 10, y + h - 10}, 3);
        g.setColor(border);
        g.drawLine(x - 5, y + h / 2, x, y + 10);
        g.drawLine(x - 5, y + h / 2, x, y + h - 10);
        text(label, x + 14, y + h / 2 + 5, zh(13, true), txt);
        if (count != null) textRight(count, x + w - 10, y + h / 2 + 5, pixel(13, true), txt);
    }

    static void searchRow(int x, int y, int w, String query, String hint, String rightText) {
        drawMagnifier(x, y, 26);
        editBox(x + 32, y, w - 32, 32, query, hint, false, false);
        if (rightText != null) {
            // right decorative button / countdown
            int rw = tw(rightText, zh(12, true)) + 40;
            frame(x + w - rw, y - 4, rw, 40, BLUE, c(0x2B3540), 2);
            rect(x + w - rw + 2, y - 2, rw - 4, 4, BLUE_L);
            // clock icon
            int cx = x + w - rw + 14, cy = y + 16;
            frame(cx - 7, cy - 7, 14, 14, c(0xE9EEF2), c(0x2B3540), 2);
            rect(cx - 1, cy - 4, 2, 5, BLUE_D);
            rect(cx, cy, 4, 2, BLUE_D);
            text(rightText, x + w - rw + 28, y + 21, zh(12, true), CREAM);
        }
    }

    static void insetBrown(int x, int y, int w, int h) {
        frame(x, y, w, h, c(0x7F5342), c(0x5C3B2E), 2);
        rect(x + 2, y + 2, w - 4, 2, alpha(BROWN_L, 130));
        rect(x + 2, y + h - 4, w - 4, 2, alpha(BROWN_DD, 160));
    }

    // ------------------------------------------------------------------ 01 Market Board

    static void drawMarketBoard() {
        int x = 38, y = 78, w = 1204, h = 676;
        brownWindow(x, y, w, h, "绿谷商会 · 市场公告板");
        // top search/filter row
        searchRow(x + 22, y + 22, 520, "", "搜索物品 / 地址 / 市场…", "下一周期处理 00:42");
        // top right action buttons
        pixelButton(x + w - 292, y + 18, 112, 34, "市场管理", "parch");
        pixelButton(x + w - 172, y + 18, 126, 34, "创建 / 加入市场", "blue");
        // small close x
        pixelButton(x + w - 38, y + 18, 22, 34, "×", "grey");

        // left category sidebar
        int sx = x + 22, sy = y + 70, sw = 190;
        insetBrown(sx, sy, sw, 500);
        rect(sx + 8, sy + 8, sw - 16, 32, BLUE);
        rect(sx + 8, sy + 8, sw - 16, 3, BLUE_L);
        rect(sx + 8, sy + 36, sw - 16, 4, BLUE_D);
        textShadow("市场分类", sx + 18, sy + 30, zh(15, true), CREAM);
        String[][] cats = {{"全部订单", "17"}, {"需求采购", "12"}, {"供货出售", "5"}, {"我的订单", "3"}, {"历史记录", ""}};
        int cy = sy + 54;
        for (int i = 0; i < cats.length; i++) {
            categoryCard(sx, cy, sw - 2, 42, cats[i][0], cats[i][1], i == 1);
            cy += 54;
        }
        pixelButton(sx + 12, sy + 344, sw - 24, 34, "发布采购单", "parch");
        pixelButton(sx + 12, sy + 386, sw - 24, 34, "发布供货单", "parch");
        // market tag mini parchment at bottom of sidebar
        text("市场名：绿谷商会", sx + 12, sy + 448, zh(11, true), TXT_MUTED);
        text("创建后不可改名 · 24H 冷却", sx + 12, sy + 466, zh(10, false), c(0xD7BFA2));

        // order list
        int lx = sx + sw + 18, ly = sy, lw = 654, lh = 500;
        insetBrown(lx, ly, lw, lh);
        // header
        rect(lx + 8, ly + 8, lw - 16, 28, c(0x6C4536));
        text("订单 / 需求", lx + 18, ly + 27, zh(12, true), TXT_MUTED);
        text("交货地址 · 招标市场", lx + 280, ly + 27, zh(12, true), TXT_MUTED);
        textRight("总报酬", lx + lw - 154, ly + 27, zh(12, true), TXT_MUTED);
        textRight("状态 / 操作", lx + lw - 14, ly + 27, zh(12, true), TXT_MUTED);

        drawOrderRow(lx + 8, ly + 42, lw - 16, 138, "item/bread.png", "精麦面包 ×20", "采购",
                "买家：绿谷村 · 货到付款", "北境商会/绿谷站", "招标：北境商会 · 东岭集市",
                "276", "货款 240 + 运费 36", "待接单", GREEN, "查看详情", "grey", "接单", "blue", null);
        drawOrderRow(lx + 8, ly + 186, lw - 16, 138, "item/iron_ingot.png", "铁锭 ×16", "采购",
                "买家：绿谷村 · 货到付款", "北境商会/绿谷站", "招标：北境商会",
                "260", "货款 224 + 运费 36", "部分完成 8/16", AMBER, "继续供货", "blue", "详情", "grey", 0.5);
        drawOrderRow(lx + 8, ly + 330, lw - 16, 138, "item/water_bucket.png", "水桶 ×8", "采购",
                "买家：沙丘村 · 沙漠群系需求", "东岭集市/沙丘站", "招标：东岭集市",
                "196", "货款 160 + 运费 36", "等待处理…", LIGHT_BLUE, "等待处理…", "disabled", "取消", "parch", null);

        // footer inside list (queue hint)
        rect(lx + 8, ly + 472, lw - 16, 22, alpha(c(0x4E6982), 170));
        text("队列示例：点击接单/取消/补发后显示【等待处理】，下一处理周期统一执行并给出结果。", lx + 14, ly + 487, zh(10, true), CREAM);

        // right info column
        int ix = lx + lw + 18, iw = x + w - 22 - ix;
        parchment(ix, ly, iw, 250, "市场信息");
        int ty = ly + 48;
        text("市场名称", ix + 14, ty, zh(11, false), c(0x6B5846));
        text("绿谷商会", ix + 82, ty, zh(13, true), INK);
        tag(ix + iw - 72, ty - 15, "不可改名", AMBER_D, true);
        String[] info = {"成员 / 组织", "8 人 / 4 个组织", "活跃收货箱", "6 个（2 个临时失效）", "本周期", "处理中 · 00:42"};
        for (int i = 0; i < 3; i++) {
            text(info[i * 2], ix + 14, ty + 30 + i * 26, zh(11, false), c(0x6B5846));
            text(info[i * 2 + 1], ix + 98, ty + 30 + i * 26, zh(11, true), INK);
        }
        pixelProgress(ix + 14, ty + 112, iw - 28, 14, 0.63, BLUE);
        text("名称删除 / 改名后进入 24H 冷却", ix + 14, ty + 144, zh(10, false), c(0x6B5846));
        text("订单操作：入队 → 下一周期处理", ix + 14, ty + 162, zh(10, false), c(0x6B5846));

        parchment(ix, ly + 266, iw, 234, "市场规则");
        String[] rules = {
                "· 市场名创建后永久固定，前缀不可变",
                "· 完整地址 = 市场名/地址名",
                "· 市场内后缀唯一（村庄/组织共用）",
                "· 0% 税 · 无托管资金 · 轻量组织",
                "· 货运订单/收益不占用客运限额",
                "· 无全局订单数量上限",
                "· 收货箱淡蓝色，绑定市场后固定前缀",
                "· 站点断联→临时失效，保留地址"
        };
        for (int i = 0; i < rules.length; i++) {
            text(rules[i], ix + 14, ly + 306 + i * 22, zh(10, false), INK);
        }

        // grey footer with arrow
        greyFooter(x + 16, y + h - 66, w - 32, 52);
        text("发布采购 / 供货单 → 等待下一处理周期", x + 34, y + h - 34, zh(12, true), c(0x2B2420));
        pixelButton(x + w - 230, y + h - 60, 140, 38, "发布采购单", "blue");
        pixelButton(x + w - 384, y + h - 60, 140, 38, "发布供货单", "parch");
        // arrow button check already drawn at far right (under overlapping button? leave)
    }

    static void drawOrderRow(int x, int y, int w, int h, String iconPath, String title, String type,
                             String sub, String address, String market, String reward, String breakdown,
                             String status, Color statusColor, String btn1, String style1, String btn2, String style2,
                             Double progress) {
        frame(x, y, w, h, c(0x845645), c(0x5C3B2E), 2);
        rect(x + 2, y + 2, w - 4, 3, alpha(BROWN_L, 100));
        rect(x + 2, y + h - 4, w - 4, 2, alpha(BROWN_DD, 160));
        slotTan(x + 14, y + 18, 58, van(iconPath), null, null, null);
        textShadow(title, x + 86, y + 34, zh(16, true), TXT);
        tag(x + 86 + tw(title, zh(16, true)) + 10, y + 17, type, AMBER, true);
        text(sub, x + 86, y + 58, zh(11, false), TXT_MUTED);
        // address + market parchment tags
        int ax = x + 20;
        tag(ax, y + 92, address, BLUE, false);
        tag(ax + tagW(address) + 8, y + 92, market, PARCH, false);
        if (progress != null) {
            pixelProgress(x + 86, y + 72, 180, 12, progress, AMBER);
            text((int) (progress * 100) + "%", x + 274, y + 82, pixel(11, true), GOLD);
        }
        // reward
        textRight("总报酬", x + w - 160, y + 30, zh(10, false), TXT_MUTED);
        textRightShadow(reward, x + w - 160, y + 60, pixel(24, true), GOLD);
        textRight(breakdown, x + w - 26, y + 66, zh(10, false), TXT_MUTED);
        // status
        frame(x + w - 154, y + 78, 128, 24, c(0x5A3D2E), alpha(statusColor, 180), 1);
        textCenter(status, x + w - 90, y + 94, zh(11, true), statusColor);
        // buttons
        pixelButton(x + w - 274, y + 104, 112, 28, btn1, style1);
        pixelButton(x + w - 154, y + 104, 128, 28, btn2, style2);
    }

    // ------------------------------------------------------------------ 02 Order Detail

    static void drawOrderDetail() {
        int x = 96, y = 82, w = 1088, h = 660;
        brownWindow(x, y, w, h, "订单 #VT-7F3A · 精麦面包 ×40");
        // top tags
        int tx = x + 24, ty = y + 18;
        tag(tx, ty, "采购 · 已锁定", AMBER, true);
        tag(tx + 116, ty, "已锁定：金穗运输", GREEN, true);
        tag(tx + 252, ty, "部分完成 15 / 40", AMBER, true);
        tag(tx + 404, ty, "货到付款", BLUE, true);
        tag(tx + 496, ty, "招标：北境商会 / 东岭集市", PARCH, true);
        // countdown
        frame(x + w - 204, ty - 4, 180, 28, BLUE, c(0x2B3540), 2);
        rect(x + w - 202, ty - 2, 176, 3, BLUE_L);
        text("下一周期处理 00:42", x + w - 190, ty + 15, zh(12, true), CREAM);

        // left main panel
        int lx = x + 24, ly = y + 58, lw = 602, lh = 470;
        insetBrown(lx, ly, lw, lh);
        slotTan(lx + 18, ly + 18, 64, van("item/bread.png"), null, null, null);
        textShadow("精麦面包", lx + 96, ly + 40, zh(19, true), TXT);
        text("需求 40 · 已完成 15 · 剩余 25", lx + 96, ly + 62, zh(11, false), TXT_MUTED);
        tag(lx + lw - 92, ly + 20, "常见原料", PARCH, false);
        pixelProgress(lx + 18, ly + 98, lw - 36, 18, 15.0 / 40.0, AMBER);
        text("进度 37.5% · 整单满足后一次性结算", lx + 18, ly + 134, zh(11, false), TXT_MUTED);
        textRightShadow("余量 25", lx + lw - 18, ly + 134, zh(12, true), AMBER);

        // pricing inset
        int py = ly + 152;
        frame(lx + 18, py, lw - 36, 156, c(0x754B3B), c(0x56372A), 2);
        text("费用明细", lx + 30, py + 24, zh(13, true), GOLD);
        String[][] rows = {
                {"货物单价", "12 / 个（稀有度：常见，单件上限 18）"},
                {"批次货款", "480（40 × 12）"},
                {"运费", "36（同条件客运票价 ×1.0，每单只结一次）"},
                {"订单总额", "516"}
        };
        for (int i = 0; i < rows.length; i++) {
            int ry = py + 48 + i * 24;
            text(rows[i][0], lx + 30, ry, zh(11, false), TXT_MUTED);
            if (i == 3) {
                textShadow(rows[i][1], lx + 132, ry + 2, pixel(18, true), GOLD);
                rect(lx + 28, ry - 16, lw - 56, 1, alpha(BROWN_L, 70));
            } else {
                text(rows[i][1], lx + 132, ry, zh(11, false), TXT);
            }
        }
        // addresses section
        int ay = ly + 322;
        text("收货地址（任一有效地址可收货，共享订单进度）", lx + 18, ay, zh(12, true), LIGHT_BLUE);
        frame(lx + 18, ay + 12, 226, 26, c(0x5B3D2F), GREEN_D, 1);
        text("√ 北境商会/绿谷站   有效", lx + 28, ay + 30, zh(11, true), GREEN);
        frame(lx + 254, ay + 12, 330, 26, c(0x5B3D2F), AMBER_D, 1);
        text("! 北境商会/绿谷南仓   临时失效·保留", lx + 264, ay + 30, zh(11, true), AMBER);
        pixelButton(lx + 18, ay + 46, 126, 26, "+ 指定更多地址", "parch");
        text("多余物品：村庄收货箱 → 丢弃；玩家组织收货箱 → 归收货组织", lx + 18, ay + 92, zh(10, false), TXT_MUTED);
        text("失效送达：村庄买方不结算销毁；组织买方仍付款", lx + 18, ay + 110, zh(10, false), TXT_MUTED);

        // right column
        int rx = lx + lw + 20, ry = ly, rw = x + w - 24 - rx;
        parchment(rx, ry, rw, 230, "订单流程");
        String[] steps = {"已发布采购单", "买卖双方绑定 / 加入市场", "组织锁定：金穗运输", "部分送达 15 / 40（当前）", "整单完成 → 结算"};
        int sy = ry + 48;
        for (int i = 0; i < steps.length; i++) {
            boolean cur = i == 3;
            boolean done = i < 4;
            rect(rx + 16, sy - 8, 10, 10, cur ? AMBER : done ? GREEN : c(0x9C8C79));
            rect(rx + 18, sy - 6, 6, 6, cur ? AMBER_D : done ? GREEN_D : c(0x8B7B69));
            if (i < steps.length - 1) rect(rx + 20, sy + 2, 2, 20, c(0xC9AC86));
            text(steps[i], rx + 36, sy + 2, zh(11, i == 3), cur ? AMBER_D : INK);
            sy += 32;
        }
        // operations
        int oy = ry + 244;
        frame(rx, oy, rw, 226, c(0x7F5342), c(0x5C3B2E), 2);
        text("操作", rx + 14, oy + 24, zh(13, true), GOLD);
        pixelButton(rx + 14, oy + 36, 178, 32, "手动补发剩余 25", "blue");
        editBox(rx + 200, oy + 36, rw - 214, 32, "北境商会/绿谷站", null, false, false);
        text("补发使用最新有效地址；旧包仍有效，新老都到只按剩余需求结算一次。", rx + 14, oy + 86, zh(10, false), TXT_MUTED);
        pixelButton(rx + 14, oy + 100, 120, 30, "取消订单", "red");
        pixelButton(rx + 144, oy + 100, 120, 30, "返回市场", "grey");
        // waiting feedback
        int wy = oy + 144;
        frame(rx + 14, wy, rw - 28, 68, c(0x3F566C), c(0x22313F), 2);
        rect(rx + 16, wy + 2, rw - 32, 3, alpha(LIGHT_BLUE, 150));
        tag(rx + 24, wy + 10, "等待处理", LIGHT_BLUE, false);
        text("“取消订单”已提交 → 将在下一处理周期（00:42）执行", rx + 24, wy + 46, zh(10, true), CREAM);
        text("若已结算/被对方处理，会自动拒绝并提示原因", rx + 24, wy + 60, zh(10, false), c(0xD7E0E8));

        // grey footer with address bar + arrow
        greyFooter(x + 16, y + h - 66, w - 32, 52);
        drawQuill(x + 30, y + h - 70, 42);
        editBox(x + 60, y + h - 58, w - 350, 36, "补发地址：北境商会/绿谷站", "最新有效地址", false, false);
        // footer button
        pixelButton(x + w - 254, y + h - 60, 148, 38, "返回市场", "parch");
    }

    // ------------------------------------------------------------------ 03 Receiving Box

    static void drawReceivingBox() {
        int x = 130, y = 84, w = 1020, h = 640;
        blueStoneWindow(x, y, w, h, "收货箱 · 北境商会/绿谷站");
        // header right mode badges
        frame(x + w - 314, y + 8, 148, 24, BLUE_D, c(0x2B3540), 2);
        textCenter("玩家组织收货箱", x + w - 240, y + 25, zh(11, true), CREAM);
        frame(x + w - 158, y + 8, 112, 24, GREEN_D, c(0x223322), 2);
        textCenter("模式：已锁定", x + w - 102, y + 25, zh(11, true), GREEN);

        // brown address strip in stone body
        insetBrown(x + 18, y + 48, w - 36, 74);
        text("收货地址", x + 32, y + 68, zh(11, true), TXT_MUTED);
        editBox(x + 32, y + 78, 154, 34, "北境商会/", null, true, false);
        editBox(x + 192, y + 78, 232, 34, "绿谷站", "可编辑后缀", false, false);
        pixelButton(x + 436, y + 78, 76, 34, "保存", "blue");
        tag(x + 520, y + 82, "有效", GREEN, true);
        text("前缀锁定 · 后缀市场内唯一 · 改名后旧地址 24H 隔离", x + 590, y + 102, zh(10, false), TXT);

        // storage slots (mailbox grey slots 2x9)
        int sx = x + 28, sy = y + 138, ss = 54, gap = 6;
        for (int i = 0; i < 18; i++) {
            int col = i % 9, row = i / 9;
            int px = sx + col * (ss + gap), py = sy + row * (ss + 2);
            if (i == 0 || i == 1) {
                slotGrey(px, py, ss, null, null, "√", GREEN, "已结算", GREEN);
                parcelIcon(px + 11, py + 9, 32, BLUE);
            } else if (i == 2 || i == 3) {
                slotGrey(px, py, ss, null, null, "!", AMBER, i == 2 ? "错地址" : "待接走", AMBER);
                parcelIcon(px + 11, py + 9, 32, AMBER);
            } else {
                slotGrey(px, py, ss, null, null, null, null, null, null);
            }
        }
        // legend & buttons under slots
        int ly = sy + 2 * (ss + 2) + 6;
        text("√ 地址匹配：先结算，随后可取走 / 输出", sx, ly + 12, zh(11, true), c(0x26402C));
        text("! 错地址：原样留存，不结算、不自动输出，等待列车/载具/玩家取走", sx, ly + 30, zh(11, true), c(0x6B4A12));
        pixelButton(sx, ly + 42, 164, 34, "取出匹配包裹", "blue");
        pixelButton(sx + 174, ly + 42, 126, 34, "全部取出", "parch");
        pixelButton(sx + 310, ly + 42, 96, 34, "刷新", "grey");
        // small capacity note
        text("2×9 参考 Create 邮箱", sx + 420, ly + 64, zh(10, false), c(0x3A3A36));

        // right parchment sidebar
        int rx = sx + 9 * (ss + gap) + 18, ry = y + 48, rw = x + w - 26 - rx;
        parchment(rx, ry, rw, 206, "绑定信息");
        int py = ry + 42;
        text("市场", rx + 14, py, zh(10, false), c(0x6B5846));
        text("北境商会（不可改名）", rx + 66, py, zh(11, true), INK);
        text("绑定目标", rx + 14, py + 22, zh(10, false), c(0x6B5846));
        text("Create 列车站点 · 绿谷站", rx + 66, py + 22, zh(11, true), INK);
        text("台灯链路", rx + 14, py + 44, zh(10, false), c(0x6B5846));
        text("→ 组织交易站 · 金穗运输", rx + 66, py + 44, zh(11, true), INK);
        text("模式", rx + 14, py + 66, zh(10, false), c(0x6B5846));
        text("玩家组织收货箱（首次绑定后锁定）", rx + 66, py + 66, zh(11, true), c(0x2F5674));
        text("改模式需拆掉重放；拆箱内容物掉落", rx + 14, py + 92, zh(10, false), c(0x6B5846));
        text("站点断联 → 临时失效但保留地址", rx + 14, py + 110, zh(10, false), c(0x6B5846));
        text("拆箱 / 解绑 → 地址 24H 隔离", rx + 14, py + 128, zh(10, false), c(0x6B5846));

        parchment(rx, ry + 222, rw, 136, "统计与状态");
        int ty = ry + 222 + 44;
        text("匹配待取", rx + 14, ty, zh(10, false), c(0x6B5846));
        text("2 个", rx + 98, ty, zh(11, true), GREEN_D);
        text("错地址待取", rx + 14, ty + 22, zh(10, false), c(0x6B5846));
        text("2 个（不结算）", rx + 98, ty + 22, zh(11, true), AMBER_D);
        text("在途 / 超时", rx + 14, ty + 44, zh(10, false), c(0x6B5846));
        text("24H 到期自动删除", rx + 98, ty + 44, zh(11, false), INK);
        tag(rx + 14, ty + 56, "有效", GREEN_D, true);
        tag(rx + 70, ty + 56, "临时失效·保留", AMBER_D, true);
        tag(rx + 190, ty + 56, "隔离中", c(0x8C8478), true);

        frame(rx, ry + 368, rw, 150, c(0x7F5342), c(0x5C3B2E), 2);
        text("模式规则", rx + 14, ry + 392, zh(13, true), GOLD);
        text("玩家组织收货箱：", rx + 14, ry + 416, zh(11, true), LIGHT_BLUE);
        text("· 匹配包裹先结算，再可取走", rx + 14, ry + 436, zh(10, false), TXT);
        text("· 多余物品归收货组织所有", rx + 14, ry + 454, zh(10, false), TXT);
        text("· 错地址包裹留存等待接走", rx + 14, ry + 472, zh(10, false), TXT);
        text("村庄收货箱：匹配后多余丢弃/销毁", rx + 14, ry + 494, zh(10, false), TXT_MUTED);

        // lower-left rules card
        parchment(sx, ly + 92, 9 * (ss + gap) - 18, 196, "收货箱规则与流程");
        String[] boxRules = {
                "· 地址格式：市场名/地址名；前缀由市场锁定，后缀可编辑",
                "· 同一市场内后缀唯一（村庄与组织收货箱共用命名空间）",
                "· 匹配地址包裹：先结算，再可取走/输出；多余归收货组织",
                "· 不匹配地址包裹：原样留存等待接走，不结算、不自动输出",
                "· 站点 / 台灯 / 交易站断联 → 临时失效，地址保留",
                "· 拆箱 / 解绑 / 市场删除 → 24H 隔离；在途包裹 24H 超时",
                "· 模式首次绑定生效即锁定；改模式必须拆掉收货箱重放"
        };
        for (int i = 0; i < boxRules.length; i++) {
            text(boxRules[i], sx + 14, ly + 132 + i * 21, zh(10, false), INK);
        }

        // grey footer
        greyFooter(x + 16, y + h - 64, w - 32, 50);
        text("Create 邮箱式输出：仅地址匹配包裹可被自动取出；错地址原样留存", x + 32, y + h - 34, zh(12, true), c(0x2B2420));
        pixelButton(x + w - 250, y + h - 58, 116, 36, "关闭", "parch");
    }

    // ------------------------------------------------------------------ 04 Organization

    static void drawOrganization() {
        int x = 62, y = 82, w = 1156, h = 660;
        brownWindow(x, y, w, h, "贸易组织 · 金穗运输");
        // top tags / buttons
        tag(x + 24, y + 18, "FTB Teams 已联动：金穗农夫", BLUE, false);
        tag(x + 238, y + 18, "长官", AMBER, true);
        pixelButton(x + w - 178, y + 14, 154, 32, "退出 / 解散组织", "red");

        // left members panel
        int lx = x + 24, ly = y + 58, lw = 652, lh = 490;
        insetBrown(lx, ly, lw, lh);
        textShadow("成员与分成权重", lx + 18, ly + 30, zh(16, true), TXT);
        text("权重在订单锁定时快照，之后调整只影响新订单", lx + 190, ly + 30, zh(10, false), TXT_MUTED);
        // column header
        rect(lx + 10, ly + 42, lw - 20, 24, c(0x6C4536));
        text("成员", lx + 22, ly + 59, zh(11, true), TXT_MUTED);
        text("角色", lx + 246, ly + 59, zh(11, true), TXT_MUTED);
        text("权重", lx + 338, ly + 59, zh(11, true), TXT_MUTED);
        text("预计分成（示例净额 300）", lx + 470, ly + 59, zh(11, true), TXT_MUTED);
        String[] names = {"麦田里的风", "Butter", "Moss", "Aki", "FtbGuest"};
        String[] roles = {"长官", "成员", "成员", "成员", "成员"};
        int[] pct = {40, 30, 20, 10, 0};
        Color[] av = {c(0xD8A85E), c(0x6E9FC7), c(0x6FBF83), c(0xB98BCB), c(0x9E8E78)};
        int rowY = ly + 72;
        for (int i = 0; i < names.length; i++) {
            int ry = rowY + i * 64;
            if (i == 2) {
                frame(lx + 10, ry, lw - 20, 56, c(0x93614D), BLUE, 2);
                rect(lx + 12, ry + 2, lw - 24, 2, alpha(BLUE_L, 160));
            } else {
                frame(lx + 10, ry, lw - 20, 56, c(0x845645), c(0x5C3B2E), 1);
            }
            slotTan(lx + 20, ry + 7, 42, null, null, null, null);
            rect(lx + 26, ry + 13, 30, 30, av[i]);
            rect(lx + 28, ry + 15, 26, 3, alpha(Color.WHITE, 80));
            text(names[i].substring(0, 1), lx + 35, ry + 34, zh(14, true), c(0x241B15));
            textShadow(names[i], lx + 72, ry + 33, zh(13, true), TXT);
            text(roles[i], lx + 236, ry + 33, zh(11, i == 0), i == 0 ? AMBER : TXT_MUTED);
            pixelSlider(lx + 320, ry + 24, 108, pct[i] / 100.0, i == 0 ? AMBER : LIGHT_BLUE);
            text(pct[i] + "%", lx + 438, ry + 33, pixel(14, true), GOLD);
            text("预计 " + (300 * pct[i] / 100), lx + 494, ry + 33, zh(12, false), TXT);
        }
        // total row
        rect(lx + 10, ly + 402, lw - 20, 2, alpha(BROWN_L, 80));
        text("权重合计", lx + 22, ly + 436, zh(13, true), TXT);
        text("100%", lx + 112, ly + 438, pixel(18, true), GREEN);
        pixelCheck(lx + 174, ly + 432, 10, GREEN);
        text("合法", lx + 184, ly + 436, zh(12, true), GREEN);
        pixelButton(lx + 430, ly + 418, 138, 32, "+ 邀请成员", "parch");
        text("同一 FTB 团队成员可分别加入不同组织；不同团队也可同属本组织。", lx + 22, ly + 468, zh(10, false), TXT_MUTED);

        // right top FTB panel
        int rx = lx + lw + 20, ry = ly, rw = x + w - 24 - rx;
        parchment(rx, ry, rw, 172, "FTB Teams 联动（可选）");
        text("已检测到 FTB Teams · 队伍：金穗农夫（4 人）", rx + 14, ry + 48, zh(11, true), INK);
        text("仅用于批量邀请 / 团队展示；组织成员独立", rx + 14, ry + 70, zh(10, false), c(0x6B5846));
        text("同一团队可跨组织；不同团队可同属一个组织", rx + 14, ry + 88, zh(10, false), c(0x6B5846));
        pixelButton(rx + 14, ry + 108, 178, 36, "批量邀请团队成员", "blue");
        pixelButton(rx + 202, ry + 108, 132, 36, "查看团队列表", "parch");

        // right bottom auto accept panel
        int ay = ry + 190;
        insetBrown(rx, ay, rw, 300);
        textShadow("自动接单门槛", rx + 16, ay + 26, zh(15, true), TXT);
        pixelCheckboxLight(rx + 16, ay + 40, "启用自动接单（仅组织交易站 / 队列处理）", true);
        text("最低单价", rx + 16, ay + 86, zh(11, false), TXT_MUTED);
        editBox(rx + 84, ay + 68, 108, 32, "≥ 8", null, false, false);
        text("最低总报酬", rx + 208, ay + 86, zh(11, false), TXT_MUTED);
        editBox(rx + 288, ay + 68, 108, 32, "≥ 60", null, false, false);
        text("可接市场", rx + 16, ay + 124, zh(11, false), TXT_MUTED);
        pixelCheckboxLight(rx + 16, ay + 134, "北境商会", true);
        pixelCheckboxLight(rx + 122, ay + 134, "东岭集市", true);
        pixelCheckboxLight(rx + 228, ay + 134, "南谷集市", false);
        text("货物类别", rx + 16, ay + 174, zh(11, false), TXT_MUTED);
        tag(rx + 16, ay + 184, "√ 原料", GREEN_D, true);
        tag(rx + 96, ay + 184, "√ 工具", GREEN_D, true);
        tag(rx + 176, ay + 184, "食物", c(0x7A6D5D), false);
        tag(rx + 236, ay + 184, "其他", c(0x7A6D5D), false);
        text("低于门槛的订单不会自动锁定；手动接单不受限。", rx + 16, ay + 232, zh(10, false), TXT_MUTED);
        text("自动接单等待下一周期执行，并显示等待状态。", rx + 16, ay + 250, zh(10, false), TXT_MUTED);
        pixelButton(rx + 16, ay + 264, 144, 34, "保存设置", "blue");
        pixelButton(rx + 172, ay + 264, 124, 34, "恢复默认", "parch");

        // footer
        greyFooter(x + 16, y + h - 64, w - 32, 50);
        text("权重合计需为 100% · 保存后仅影响之后接的新订单", x + 32, y + h - 34, zh(12, true), c(0x2B2420));
        pixelButton(x + w - 404, y + h - 58, 136, 36, "保存权重", "blue");
        pixelButton(x + w - 258, y + h - 58, 108, 36, "返回", "parch");
    }

    // ------------------------------------------------------------------ 05 Binding Flow

    static void drawBindingFlow() {
        // world scene: rail and brass station block
        int bx = 566, by = 420, bw = 176, bh = 146;
        // target highlight (pixel gold outline)
        g.setColor(alpha(GOLD, 210));
        g.setStroke(new BasicStroke(4f, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
        g.drawRect(540, 356, 410, 250);
        g.setColor(alpha(GOLD, 70));
        g.fillRect(540, 356, 410, 250);
        // draw station block using Create brass casing
        BufferedImage brass = cre("block/brass_casing.png");
        BufferedImage casing = cre("block/andesite_casing.png");
        drawPixelIsoBlock(bx, by, bw, bh, brass, casing);
        // light blue receiving box preview on station
        drawReceivingBoxIcon(520, 342, 86);

        // target label parchment
        parchment(838, 366, 396, 88, "绑定目标：Create 列车站点 · 绿谷站");
        text("台灯链路 → 组织交易站 · 金穗运输绿谷站", 852, 418, zh(11, false), INK);
        tag(852, 426, "当前预览：玩家组织收货箱", BLUE, true);

        // left step window (brown with parchment scroll)
        int x = 44, y = 64, w = 386, h = 400;
        brownWindow(x, y, w, h, "绑定收货箱");
        int sy = y + 22;
        text("参考配发站：手持右键站点/连接器 → 右键方块放置", x + 18, sy + 16, zh(10, false), TXT_MUTED);
        // step 1
        drawStep(x + 20, sy + 38, "1", true, false);
        textShadow("选择市场", x + 54, sy + 48, zh(13, true), TXT);
        tag(x + 54, sy + 58, "√ 北境商会（前缀锁定 北境商会/）", BLUE, false);
        // step 2
        drawStep(x + 20, sy + 116, "2", true, false);
        textShadow("选择绑定目标（手持右键）", x + 54, sy + 126, zh(13, true), TXT);
        tag(x + 54, sy + 136, "√ 列车站点 · 绿谷站（已连接轨道）", GREEN, false);
        text("或：对接连接器 / Shift 右键贴靠", x + 54, sy + 174, zh(10, false), TXT_MUTED);
        // step 3
        drawStep(x + 20, sy + 200, "3", true, true);
        textShadow("放置生效（右键方块表面）", x + 54, sy + 210, zh(13, true), TXT);
        text("目标须经站台灯连到村庄站点或组织交易站", x + 54, sy + 232, zh(10, false), TXT_MUTED);
        text("当前预览：玩家组织收货箱（模式将锁定）", x + 54, sy + 252, zh(11, true), LIGHT_BLUE);
        pixelButton(x + 54, sy + 266, 130, 30, "重新选择市场", "parch");
        // mode comparison in bottom of left window
        frame(x + 16, sy + 310, w - 32, 58, c(0x754B3B), c(0x56372A), 2);
        text("首次生效锁定两种模式", x + 28, sy + 330, zh(11, true), GOLD);
        text("村庄收货箱：台灯→村庄站点；结算后销毁/丢弃多余", x + 28, sy + 348, zh(10, false), TXT);
        text("组织收货箱：台灯→组织交易站；结算后包裹可取走", x + 28, sy + 363, zh(10, false), TXT);

        // confirm window (brown+blue header; use custom)
        int cx = 854, cy = 474, cw = 386, ch = 250;
        rect(cx + 6, cy + 8, cw, ch, new Color(0, 0, 0, 90));
        frame(cx, cy, cw, ch, BROWN, OUTLINE, 3);
        rect(cx + 3, cy + 3, cw - 6, 30, BLUE);
        rect(cx + 3, cy + 3, cw - 6, 4, BLUE_L);
        rect(cx + 3, cy + 29, cw - 6, 4, BLUE_D);
        textShadow("放置确认", cx + 14, cy + 24, zh(15, true), CREAM);
        // address row with quill
        drawQuill(cx + 12, cy + 40, 38);
        editBox(cx + 42, cy + 44, 144, 30, "北境商会/", null, true, false);
        editBox(cx + 192, cy + 44, 112, 30, "绿谷站", null, false, false);
        text("市场内后缀唯一；错误地址普通包裹原样留箱等待接走", cx + 14, cy + 94, zh(10, false), TXT_MUTED);
        tag(cx + 14, cy + 104, "玩家组织收货箱", BLUE, true);
        tag(cx + 146, cy + 104, "模式锁定·改需拆重放", AMBER, true);
        text("绑定组织：金穗运输 · 交易站：金穗运输绿谷站", cx + 14, cy + 148, zh(10, false), TXT);
        text("绑定站点：列车站点 · 绿谷站", cx + 14, cy + 164, zh(10, false), TXT);
        pixelButton(cx + 14, cy + 184, 144, 34, "确认放置", "blue");
        pixelButton(cx + 168, cy + 184, 92, 34, "取消", "grey");
        // small arrow check at right bottom
        frame(cx + 278, cy + 184, 36, 34, GREY, c(0x393A38), 2);
        pixelCheck(cx + 296, cy + 201, 16, c(0x2B2420));

        // error toast (Create-style dark bordered panel)
        frame(48, 624, 600, 54, c(0x4B2E2A), c(0x2B1D17), 3);
        rect(50, 626, 596, 3, alpha(RED, 160));
        tag(60, 638, "!", RED, true);
        text("示例失败反馈：目标未连接站台灯 / 村庄站点或组织交易站，无法绑定", 88, 657, zh(12, true), CREAM);
        // footer hint
        text("左键/右键交互参考配发站；旧地址 24H 隔离；拆箱内容物不消失", 48, 712, zh(11, true), c(0xE8D9C2));
    }

    static void drawStep(int x, int y, String n, boolean done, boolean current) {
        frame(x, y, 24, 24, current ? AMBER : done ? BLUE : c(0x8D8F8D), c(0x2B1D17), 2);
        rect(x + 2, y + 2, 20, 3, alpha(Color.WHITE, 90));
        textCenter(n, x + 12, y + 17, pixel(13, true), c(0x241B15));
    }

    static void drawPixelIsoBlock(int x, int y, int w, int h, BufferedImage sideTex, BufferedImage topTex) {
        // shadow
        g.setColor(new Color(0, 0, 0, 85));
        g.fill(new RoundRectangle2D.Double(x - 26, y + h + 6, w + 110, 46, 10, 10));
        // top face
        Polygon top = new Polygon(new int[]{x, x + w, x + w + 44, x + 44}, new int[]{y, y, y - 34, y - 34}, 4);
        g.setClip(top);
        for (int tx = 0; tx < w + 50; tx += 44) {
            for (int ty = -44; ty < 8; ty += 44) {
                g.drawImage(topTex, x + tx, y + ty, 44, 44, null);
            }
        }
        g.setClip(null);
        g.setColor(new Color(20, 16, 12, 110));
        g.fillPolygon(top);
        // front
        for (int tx = 0; tx < w; tx += 44) {
            for (int ty = 0; ty < h; ty += 44) {
                int cw = Math.min(44, w - tx), chh = Math.min(44, h - ty);
                g.drawImage(sideTex, x + tx, y + ty, cw, chh, null);
                g.setColor(new Color(0, 0, 0, 32));
                g.fillRect(x + tx, y + ty, cw, chh);
            }
        }
        // right side
        Polygon right = new Polygon(new int[]{x + w, x + w + 44, x + w + 44, x + w}, new int[]{y, y - 34, y + h - 34, y + h}, 4);
        g.setClip(right);
        for (int tx = 0; tx < 48; tx += 44) {
            for (int ty = -44; ty < h; ty += 44) {
                g.drawImage(sideTex, x + w + tx, y + ty, 44, 44, null);
            }
        }
        g.setClip(null);
        g.setColor(new Color(20, 16, 12, 150));
        g.fillPolygon(right);
        g.setColor(c(0x1E1915));
        g.setStroke(new BasicStroke(4f));
        g.drawPolygon(top);
        g.drawRect(x, y, w, h);
        g.drawPolygon(right);
        // green gauge strip on top (visual cue)
        g.setColor(c(0x2F6F48));
        g.fillRect(x + w / 2 - 16, y - 68, 32, 30);
        g.setColor(GREEN);
        g.fillRect(x + w / 2 - 16, y - 68, 32, 4);
        g.fillRect(x + w / 2 - 16, y - 68, 4, 30);
    }

    static void drawReceivingBoxIcon(int x, int y, int size) {
        // pixel light-blue postbox, in Create mailbox spirit
        rect(x - 10, y - 8, size + 20, size + 28, new Color(120, 210, 255, 35));
        frame(x, y, size, (int) (size * 0.8), c(0x7FB6D6), c(0x243D4E), 3);
        rect(x + 3, y + 3, size - 6, 6, c(0xB8E0F2));
        rect(x + 3, y + (int) (size * 0.8) - 8, size - 6, 5, c(0x4F7F9C));
        frame(x + size / 2 - 20, y + 20, 40, 12, c(0x203B4C), c(0x1A2A35), 2);
        rect(x + size / 2 - 16, y + 23, 32, 3, c(0x7DB7D6));
        frame(x + size / 2 - 7, y + (int) (size * 0.8) - 2, 14, 28, c(0x5E8BA6), c(0x243D4E), 2);
        frame(x + 16, y + 40, size - 32, 16, PARCH, c(0x3B2A20), 2);
        textCenter("收货", x + size / 2, y + 52, zh(10, true), INK_D);
    }
}
