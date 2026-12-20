import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Generates static UI mockups for v0.4 freight: market board, order detail,
 * receiving box, organization management and receiving-box binding flow.
 * Pure design previews (no game code).
 */
public final class UiMockupGenerator {
    static final int W = 1280, H = 800;
    static final String VANILLA_JAR =
            "E:/Minecraft/.minecraft/libraries/net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-extra.jar";
    static final String CREATE_JAR = "client-smoke/run/mods/create-1.21.1-6.0.10.jar";
    static final String OWN_DIR = "src/main/resources/assets/create_village_transit/textures/";
    static final Path OUT = Path.of("v0.4-UI-MOCKUPS");

    static ZipFile vanZip, creZip;
    static final Map<String, BufferedImage> ICONS = new HashMap<>();
    static Graphics2D g;

    static final Color BG0 = new Color(18, 14, 11);
    static final Color BG1 = new Color(42, 31, 23);
    static final Color PANEL = new Color(39, 30, 24);
    static final Color PANEL_DARK = new Color(28, 22, 18);
    static final Color PANEL_LIGHT = new Color(54, 42, 32);
    static final Color BRASS = new Color(201, 154, 74);
    static final Color BRASS_LIGHT = new Color(244, 214, 148);
    static final Color BRASS_DARK = new Color(104, 72, 32);
    static final Color INK = new Color(245, 232, 208);
    static final Color MUTED = new Color(186, 165, 137);
    static final Color GREEN = new Color(112, 224, 132);
    static final Color GREEN_DARK = new Color(30, 92, 52);
    static final Color AMBER = new Color(255, 201, 92);
    static final Color RED = new Color(255, 112, 102);
    static final Color BLUE = new Color(143, 211, 255);
    static final Color BLUE_DARK = new Color(34, 72, 104);
    static final Color PURPLE = new Color(196, 164, 255);
    static final Color SLOT = new Color(20, 16, 13);
    static final Color SLOT_BORDER = new Color(68, 52, 36);

    public static void main(String[] args) throws Exception {
        Files.createDirectories(OUT);
        vanZip = new ZipFile(VANILLA_JAR);
        creZip = new ZipFile(CREATE_JAR);
        render("01-market-board.png", UiMockupGenerator::drawMarketBoard);
        render("02-order-detail.png", UiMockupGenerator::drawOrderDetail);
        render("03-receiving-box.png", UiMockupGenerator::drawReceivingBox);
        render("04-organization.png", UiMockupGenerator::drawOrganization);
        render("05-binding-flow.png", UiMockupGenerator::drawBindingFlow);
        vanZip.close();
        creZip.close();
        System.out.println("mockups written");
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
        drawBackdrop();
        p.paint();
        g.dispose();
        ImageIO.write(img, "png", OUT.resolve(file).toFile());
    }

    // ------------------------------------------------------------------ assets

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

    static BufferedImage own(String path) {
        return icon("own:" + path, () -> ImageIO.read(new java.io.File(OWN_DIR + path)));
    }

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

    // ------------------------------------------------------------------ primitives

    static Color c(int rgb, int a) {
        return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, a);
    }

    static Color c(int rgb) {
        return new Color(rgb);
    }

    static void rr(int x, int y, int w, int h, int arc, Color fill) {
        g.setColor(fill);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, arc, arc));
    }

    static void rrGrad(int x, int y, int w, int h, int arc, Color a, Color b, boolean horizontal) {
        g.setPaint(new GradientPaint(x, y, a, horizontal ? x + w : x, horizontal ? y : y + h, b));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, arc, arc));
    }

    static void border(int x, int y, int w, int h, int arc, Color col, float width) {
        g.setColor(col);
        g.setStroke(new BasicStroke(width));
        g.draw(new RoundRectangle2D.Double(x, y, w, h, arc, arc));
    }

    static Font zh(int size, boolean bold) {
        return new Font("Microsoft YaHei", bold ? Font.BOLD : Font.PLAIN, size);
    }

    static Font num(int size, boolean bold) {
        return new Font("Bahnschrift", bold ? Font.BOLD : Font.PLAIN, size);
    }

    static void text(String s, int x, int y, Font f, Color col) {
        g.setFont(f);
        g.setColor(col);
        g.drawString(s, x, y);
    }

    static void textShadow(String s, int x, int y, Font f, Color col) {
        g.setFont(f);
        g.setColor(new Color(0, 0, 0, 150));
        g.drawString(s, x + 1, y + 2);
        g.setColor(col);
        g.drawString(s, x, y);
    }

    static void textRight(String s, int right, int y, Font f, Color col) {
        g.setFont(f);
        int w = g.getFontMetrics().stringWidth(s);
        text(s, right - w, y, f, col);
    }

    static void textCenter(String s, int cx, int y, Font f, Color col) {
        g.setFont(f);
        int w = g.getFontMetrics().stringWidth(s);
        text(s, cx - w / 2, y, f, col);
    }

    static int textW(String s, Font f) {
        g.setFont(f);
        return g.getFontMetrics().stringWidth(s);
    }

    static void drawBackdrop() {
        g.setPaint(new GradientPaint(0, 0, BG0, W, H, BG1));
        g.fillRect(0, 0, W, H);
        // subtle diagonal brass bands
        for (int i = -H; i < W; i += 140) {
            g.setColor(new Color(201, 154, 74, 8));
            g.fillPolygon(new int[]{i, i + 42, i + H + 42, i + H}, new int[]{0, 0, H, H}, 4);
        }
        // atmospheric glow
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W * 0.5, H * 0.42), 520,
                new float[]{0f, 1f}, new Color[]{new Color(199, 140, 70, 36), new Color(0, 0, 0, 0)}));
        g.fillRect(0, 0, W, H);
        // vignette
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.72f,
                new float[]{0.55f, 1f}, new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 120)}));
        g.fillRect(0, 0, W, H);
    }

    static void mockLabel(String label) {
        text("v0.4 货运 UI 草图 · 批次 1 · " + label, 24, 24, zh(13, false), c(0xC9A05A, 150));
    }

    static void panel(int x, int y, int w, int h) {
        g.setColor(new Color(0, 0, 0, 90));
        g.fill(new RoundRectangle2D.Double(x + 7, y + 9, w, h, 18, 18));
        rrGrad(x, y, w, h, 18, new Color(45, 34, 26), new Color(27, 21, 17), false);
        border(x, y, w, h, 18, new Color(16, 11, 8), 5f);
        border(x + 4, y + 4, w - 8, h - 8, 14, BRASS_DARK, 2f);
        border(x + 7, y + 7, w - 14, h - 14, 11, new Color(222, 180, 104, 95), 1f);
        // corner rivets
        for (int[] pt : new int[][]{{x + 18, y + 18}, {x + w - 18, y + 18}, {x + 18, y + h - 18}, {x + w - 18, y + h - 18}}) {
            g.setColor(new Color(28, 19, 12));
            g.fillOval(pt[0] - 5, pt[1] - 5, 10, 10);
            g.setColor(new Color(230, 188, 108));
            g.fillOval(pt[0] - 3, pt[1] - 3, 5, 5);
        }
    }

    static void titleBar(int x, int y, int w, String title, String subtitle) {
        rr(x + 8, y + 8, w - 16, subtitle == null ? 58 : 72, 12, new Color(22, 16, 13, 185));
        border(x + 8, y + 8, w - 16, subtitle == null ? 58 : 72, 12, new Color(201, 154, 74, 95), 1.5f);
        text(title, x + 30, y + 43, zh(25, true), BRASS_LIGHT);
        if (subtitle != null) {
            text(subtitle, x + 31, y + 68, zh(13, false), MUTED);
        }
        // close button
        int cx = x + w - 44, cy = y + 34;
        g.setColor(new Color(70, 38, 30));
        g.fillOval(cx - 13, cy - 13, 26, 26);
        border(cx - 13, cy - 13, 26, 26, 26, new Color(180, 116, 84), 1.5f);
        g.setColor(new Color(240, 210, 180));
        g.setStroke(new BasicStroke(2.5f));
        g.drawLine(cx - 5, cy - 5, cx + 5, cy + 5);
        g.drawLine(cx + 5, cy - 5, cx - 5, cy + 5);
    }

    static void button(int x, int y, int w, int h, String label, String style) {
        Color top, bot, borderC, textC;
        switch (style) {
            case "primary" -> {
                top = new Color(222, 178, 96);
                bot = new Color(142, 96, 42);
                borderC = new Color(255, 229, 166);
                textC = new Color(30, 20, 11);
            }
            case "success" -> {
                top = new Color(78, 152, 92);
                bot = new Color(36, 86, 52);
                borderC = GREEN;
                textC = new Color(236, 255, 238);
            }
            case "danger" -> {
                top = new Color(128, 60, 52);
                bot = new Color(76, 32, 30);
                borderC = new Color(230, 130, 116);
                textC = new Color(255, 230, 222);
            }
            case "pending" -> {
                top = new Color(52, 88, 122);
                bot = new Color(30, 53, 82);
                borderC = BLUE;
                textC = new Color(224, 242, 255);
            }
            case "disabled" -> {
                top = new Color(66, 58, 50);
                bot = new Color(45, 39, 34);
                borderC = new Color(110, 98, 82);
                textC = new Color(160, 148, 128);
            }
            default -> {
                top = new Color(86, 68, 50);
                bot = new Color(50, 39, 30);
                borderC = new Color(190, 148, 88);
                textC = INK;
            }
        }
        g.setColor(new Color(0, 0, 0, 85));
        g.fill(new RoundRectangle2D.Double(x + 2, y + 3, w, h, 10, 10));
        rrGrad(x, y, w, h, 10, top, bot, false);
        border(x, y, w, h, 10, borderC, 1.6f);
        g.setColor(new Color(255, 255, 255, 34));
        g.fill(new RoundRectangle2D.Double(x + 4, y + 3, w - 8, 5, 6, 6));
        textCenter(label, x + w / 2, y + h / 2 + 5, zh(14, true), textC);
    }

    static void chip(int x, int y, String label, Color color, boolean fill) {
        int w = textW(label, zh(12, true)) + 20;
        if (fill) {
            rr(x, y, w, 24, 12, new Color(color.getRed(), color.getGreen(), color.getBlue(), 38));
            border(x, y, w, 24, 12, new Color(color.getRed(), color.getGreen(), color.getBlue(), 150), 1.2f);
        } else {
            rr(x, y, w, 24, 12, new Color(20, 15, 12, 160));
            border(x, y, w, 24, 12, new Color(color.getRed(), color.getGreen(), color.getBlue(), 110), 1.2f);
        }
        text(label, x + 10, y + 17, zh(12, true), color);
    }

    static int chipW(String label) {
        return textW(label, zh(12, true)) + 20;
    }

    static void slot(int x, int y, int size, BufferedImage img, String count, String badge, Color badgeColor) {
        rr(x, y, size, size, 7, SLOT);
        border(x, y, size, size, 7, SLOT_BORDER, 2f);
        g.setColor(new Color(255, 244, 210, 18));
        g.drawLine(x + 4, y + 4, x + size - 4, y + 4);
        if (img != null) {
            int is = size - 14;
            g.drawImage(img, x + 7, y + 7, is, is, null);
        }
        if (count != null) {
            textShadow(count, x + size - 5 - textW(count, num(13, true)), y + size - 5, num(13, true), INK);
        }
        if (badge != null) {
            g.setColor(new Color(badgeColor.getRed(), badgeColor.getGreen(), badgeColor.getBlue(), 220));
            g.fillOval(x + size - 17, y + 3, 15, 15);
            g.setColor(new Color(20, 18, 15));
            g.setStroke(new BasicStroke(1.8f));
            if ("!".equals(badge)) {
                g.drawLine(x + size - 10, y + 7, x + size - 10, y + 11);
                g.fillOval(x + size - 11, y + 13, 2, 2);
            } else {
                g.drawLine(x + size - 14, y + 10, x + size - 11, y + 13);
                g.drawLine(x + size - 11, y + 13, x + size - 6, y + 7);
            }
        }
    }

    static void progress(int x, int y, int w, int h, double ratio, Color fill, Color back) {
        rr(x, y, w, h, h, back);
        int fw = Math.max(2, (int) Math.round(w * Math.max(0, Math.min(1, ratio))));
        rr(x, y, fw, h, h, fill);
        g.setColor(new Color(255, 255, 255, 50));
        g.fillRect(x + 4, y + 2, Math.max(0, fw - 8), 2);
    }

    static void slider(int x, int y, int w, double value, Color fill) {
        rr(x, y, w, 6, 3, new Color(18, 14, 11));
        int fw = (int) Math.round(w * value);
        rr(x, y, Math.max(6, fw), 6, 3, fill);
        int knobX = x + fw;
        g.setColor(new Color(28, 20, 14));
        g.fillOval(knobX - 9, y - 6, 18, 18);
        g.setColor(BRASS_LIGHT);
        g.fillOval(knobX - 6, y - 3, 12, 12);
    }

    static void check(int x, int y, boolean on, String label) {
        rr(x, y, 18, 18, 5, SLOT);
        border(x, y, 18, 18, 5, on ? GREEN : SLOT_BORDER, 1.8f);
        if (on) {
            g.setColor(GREEN);
            g.setStroke(new BasicStroke(2.4f));
            g.drawLine(x + 4, y + 9, x + 8, y + 13);
            g.drawLine(x + 8, y + 13, x + 14, y + 5);
        }
        if (label != null) {
            text(label, x + 26, y + 14, zh(13, false), INK);
        }
    }

    static void field(int x, int y, int w, int h, String text, String placeholder, boolean locked) {
        rr(x, y, w, h, 8, new Color(17, 13, 11));
        border(x, y, w, h, 8, locked ? new Color(104, 86, 60) : new Color(115, 86, 50), 1.5f);
        if (locked) {
            rr(x, y, w, h, 8, new Color(80, 68, 54, 90));
        }
        text(text, x + 12, y + h / 2 + 5, zh(14, false), text.isEmpty() ? MUTED : INK);
        if (placeholder != null) {
            text(placeholder, x + w - textW(placeholder, zh(11, false)) - 10, y + h / 2 + 4, zh(11, false), MUTED);
        }
    }

    static void divider(int x, int y, int w) {
        g.setColor(new Color(201, 154, 74, 55));
        g.fillRect(x, y, w, 1);
    }

    static void countdown(int x, int y, String time) {
        rr(x, y, 220, 36, 18, new Color(24, 36, 54, 220));
        border(x, y, 220, 36, 18, new Color(112, 170, 235, 160), 1.4f);
        g.setColor(BLUE);
        g.fillOval(x + 12, y + 11, 14, 14);
        g.setColor(new Color(20, 20, 25));
        g.fillOval(x + 15, y + 14, 8, 8);
        g.setColor(BLUE);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(x + 19, y + 14, x + 19, y + 18);
        g.drawLine(x + 19, y + 18, x + 22, y + 18);
        text("下一周期处理 " + time, x + 34, y + 24, zh(13, true), new Color(220, 240, 255));
    }

    static void parcelIcon(int x, int y, int size, Color tagColor) {
        int w = size, h = size;
        // shadow
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new RoundRectangle2D.Double(x + 4, y + h * 0.72, w * 0.9, h * 0.22, 8, 8));
        // box
        rrGrad(x + 2, y + 8, w - 4, h - 12, 6, new Color(191, 144, 86), new Color(120, 82, 48), false);
        border(x + 2, y + 8, w - 4, h - 12, 6, new Color(61, 38, 20), 1.8f);
        // tape
        g.setColor(new Color(222, 186, 124, 210));
        g.fillRect(x + w / 2 - 3, y + 8, 6, h - 12);
        // label
        rr(x + 5, y + 11, (int) (w * 0.42), (int) (h * 0.3), 4, new Color(242, 232, 214));
        g.setColor(tagColor);
        g.fillRect(x + 8, y + 15, (int) (w * 0.28), 3);
        g.fillRect(x + 8, y + 21, (int) (w * 0.2), 3);
    }

    // ------------------------------------------------------------------ 01 Market Board

    static void drawMarketBoard() {
        mockLabel("01 市场公告板");
        panel(40, 38, 1200, 724);
        titleBar(40, 38, 1200, "绿谷商会 · 市场公告板", "市场名创建后不可改名 · 仅作订单/地址命名空间（无税、无托管）");
        countdown(958, 55, "00:42");
        // tabs
        String[] tabs = {"需求采购  12", "供货出售  5", "我的订单  3", "历史记录"};
        int tx = 62;
        for (int i = 0; i < tabs.length; i++) {
            int tw = textW(tabs[i], zh(14, true)) + 34;
            boolean active = i == 0;
            rr(tx, 126, tw, 36, 10, active ? new Color(96, 72, 44) : new Color(34, 26, 21));
            border(tx, 126, tw, 36, 10, active ? BRASS : new Color(86, 68, 48), active ? 1.8f : 1f);
            textCenter(tabs[i], tx + tw / 2, 149, zh(14, true), active ? BRASS_LIGHT : MUTED);
            tx += tw + 8;
        }
        field(890, 127, 190, 34, "", "筛选：物品 / 地址 / 市场", false);
        field(1090, 127, 126, 34, "报酬优先", null, false);

        // Order cards
        int cx = 62, cw = 808, cy = 180, ch = 142, gap = 12;
        drawOrderCard(cx, cy, cw, ch, "item/bread.png", "精麦面包 ×20", "采购", BRASS,
                "村庄采购 · 货到付款", "北境商会/绿谷站", "绿谷村", "招标：北境商会 · 东岭集市",
                "276", "货款 240 + 运费 36（同条件客运×1.0）", "待接单", GREEN, "查看详情", "primary", null);
        drawOrderCard(cx, cy + (ch + gap), cw, ch, "item/iron_ingot.png", "铁锭 ×16", "采购", BRASS,
                "村庄采购 · 货到付款", "北境商会/绿谷站", "绿谷村", "招标：北境商会",
                "260", "货款 224 + 运费 36（同条件客运×1.0）", "部分完成 8/16", AMBER, "继续供货", "success", 0.5);
        drawOrderCard(cx, cy + (ch + gap) * 2, cw, ch, "item/water_bucket.png", "水桶 ×8", "采购", BRASS,
                "村庄采购 · 沙漠群系需求", "东岭集市/沙丘站", "沙丘村", "招标：东岭集市",
                "196", "货款 160 + 运费 36（同条件客运×1.0）", "已锁定 · 等待处理", PURPLE, "等待处理…", "pending", null);

        // info hint under cards
        rr(62, 640, 808, 70, 12, new Color(24, 35, 48, 200));
        border(62, 640, 808, 70, 12, new Color(112, 170, 235, 120), 1.3f);
        text("队列反馈示例", 80, 663, zh(13, true), BLUE);
        text("点击【接单 / 取消 / 补发】后不会立刻生效：先显示【等待处理】，下一处理周期统一执行后通知成功/失败原因。", 80, 683, zh(12, false), INK);
        text("当前剩余：00:42 · 本周期队列：3 条 · 处理中 1 条", 80, 699, zh(11, false), MUTED);

        // right sidebar
        int sx = 890, sy = 180, sw = 326;
        rr(sx, sy, sw, 220, 12, new Color(23, 18, 14, 190));
        border(sx, sy, sw, 220, 12, new Color(110, 82, 48), 1.3f);
        text("市场信息", sx + 18, sy + 28, zh(15, true), BRASS_LIGHT);
        divider(sx + 16, sy + 38, sw - 32);
        text("市场名称", sx + 18, sy + 62, zh(12, false), MUTED);
        text("绿谷商会", sx + 96, sy + 62, zh(14, true), INK);
        chip(sx + 244, sy + 44, "不可改名", AMBER, true);
        text("成员 / 组织", sx + 18, sy + 92, zh(12, false), MUTED);
        text("8 人 / 4 个组织", sx + 114, sy + 92, zh(13, false), INK);
        text("活跃收货箱", sx + 18, sy + 118, zh(12, false), MUTED);
        text("6 个（2 临时失效）", sx + 114, sy + 118, zh(13, false), INK);
        text("本周期", sx + 18, sy + 148, zh(12, false), MUTED);
        text("处理中 · 00:42", sx + 114, sy + 148, zh(13, true), BLUE);
        progress(sx + 18, sy + 160, sw - 36, 8, 0.63, BLUE, new Color(16, 22, 30));
        text("名称删除/改名后进入 24H 冷却", sx + 18, sy + 194, zh(11, false), MUTED);

        rr(sx, sy + 236, sw, 178, 12, new Color(23, 18, 14, 190));
        border(sx, sy + 236, sw, 178, 12, new Color(110, 82, 48), 1.3f);
        text("市场规则", sx + 18, sy + 264, zh(15, true), BRASS_LIGHT);
        text("• 市场名创建后永久固定", sx + 18, sy + 292, zh(12, false), INK);
        text("• 前缀 = 市场名/地址名", sx + 18, sy + 316, zh(12, false), INK);
        text("• 征收 0% 税，无托管资金", sx + 18, sy + 340, zh(12, false), INK);
        text("• 订单操作下周期统一结算", sx + 18, sy + 364, zh(12, false), INK);
        text("• 货运收益不占用客运限额", sx + 18, sy + 388, zh(12, false), INK);

        button(sx, sy + 432, 154, 38, "市场管理", "secondary");
        button(sx + 164, sy + 432, 162, 38, "创建 / 加入市场", "secondary");

        // bottom bar
        text("第 1 / 3 页", 64, 742, zh(12, false), MUTED);
        button(150, 718, 156, 36, "发布采购单", "primary");
        button(316, 718, 156, 36, "发布供货单", "primary");
        button(1008, 718, 112, 36, "刷新", "secondary");
        button(1128, 718, 92, 36, "帮助", "secondary");
    }

    static void drawOrderCard(int x, int y, int w, int h, String iconPath, String title, String type, Color typeColor,
                              String sub, String address, String buyer, String marketText, String reward,
                              String rewardBreak, String status, Color statusColor, String action, String actionStyle,
                              Double progressRatio) {
        rr(x, y, w, h, 12, new Color(33, 26, 21));
        border(x, y, w, h, 12, new Color(105, 82, 52), 1.2f);
        g.setColor(new Color(255, 255, 255, 14));
        g.fill(new RoundRectangle2D.Double(x + 3, y + 3, w - 6, 20, 8, 8));
        slot(x + 16, y + 18, 56, van(iconPath), null, null, null);
        text(title, x + 86, y + 34, zh(19, true), INK);
        chip(x + 86 + textW(title, zh(19, true)) + 12, y + 16, type, typeColor, true);
        text(sub, x + 86, y + 58, zh(12, false), MUTED);
        // address chip
        chip(x + 86, y + 70, address, BLUE, false);
        text("买家：" + buyer, x + 86 + chipW(address) + 12, y + 87, zh(12, false), MUTED);
        chip(x + 86 + chipW(address) + 12 + textW("买家：" + buyer, zh(12, false)) + 8, y + 70, marketText, BRASS, true);
        // right reward
        textRight("总报酬", x + w - 146, y + 32, zh(12, false), MUTED);
        textRight(reward, x + w - 146, y + 58, num(24, true), BRASS_LIGHT);
        textRight(rewardBreak, x + w - 28, y + 80, zh(10, false), MUTED);
        // status + action
        rr(x + w - 144, y + 96, 122, 26, 13, new Color(statusColor.getRed(), statusColor.getGreen(), statusColor.getBlue(), 32));
        border(x + w - 144, y + 96, 122, 26, 13, new Color(statusColor.getRed(), statusColor.getGreen(), statusColor.getBlue(), 130), 1.1f);
        textCenter(status, x + w - 83, y + 114, zh(12, true), statusColor);
        button(x + w - 262, y + 92, 108, 34, action, actionStyle);
        if (progressRatio != null) {
            progress(x + 86, y + 116, 320, 8, progressRatio, AMBER, new Color(20, 16, 13));
            text(String.format("%.0f%%", progressRatio * 100), x + 86 + 330, y + 124, num(12, true), AMBER);
        }
    }

    // ------------------------------------------------------------------ 02 Order Detail

    static void drawOrderDetail() {
        mockLabel("02 订单详情 / 部分送达");
        panel(78, 38, 1124, 724);
        titleBar(78, 38, 1124, "订单 #VT-7F3A · 精麦面包 ×40", "统一市场订单：采购单 · 锁定组织：金穗运输");
        chip(920, 56, "采购 · 已锁定", AMBER, true);
        countdown(958, 90, "00:42");

        // status strip
        chip(110, 134, "已锁定：金穗运输", GREEN, true);
        chip(292, 134, "部分完成 15 / 40", AMBER, true);
        chip(482, 134, "货到付款", BLUE, true);
        chip(620, 134, "招标：北境商会 / 东岭集市", BRASS, true);

        // left card
        int lx = 108, ly = 176, lw = 548, lh = 470;
        rr(lx, ly, lw, lh, 12, new Color(25, 20, 16, 190));
        border(lx, ly, lw, lh, 12, new Color(110, 82, 48), 1.3f);
        slot(lx + 20, ly + 22, 68, van("item/bread.png"), null, null, null);
        text("精麦面包", lx + 104, ly + 48, zh(23, true), INK);
        text("需求 40 · 已完成 15 · 剩余 25", lx + 104, ly + 72, zh(13, false), MUTED);
        chip(lx + 300, ly + 30, "常见原料", MUTED, false);
        progress(lx + 20, ly + 108, lw - 40, 14, 15.0 / 40.0, AMBER, new Color(19, 15, 12));
        text("进度 37.5%（整单满足后一次性结算）", lx + 20, ly + 144, zh(12, false), MUTED);
        text("余量 25", lx + lw - 68, ly + 144, zh(12, true), AMBER);

        divider(lx + 20, ly + 158, lw - 40);
        text("费用明细", lx + 20, ly + 184, zh(14, true), BRASS_LIGHT);
        text("货物单价", lx + 20, ly + 210, zh(12, false), MUTED);
        text("12 / 个（稀有度：常见，单件上限 18）", lx + 132, ly + 210, zh(12, false), INK);
        text("批次货款", lx + 20, ly + 234, zh(12, false), MUTED);
        text("480（40 × 12）", lx + 132, ly + 234, zh(12, false), INK);
        text("运费", lx + 20, ly + 258, zh(12, false), MUTED);
        text("36（同条件客运票价 ×1.0，每单只结一次）", lx + 132, ly + 258, zh(12, false), INK);
        text("订单总额", lx + 20, ly + 286, zh(13, true), BRASS_LIGHT);
        text("516", lx + 132, ly + 287, num(18, true), BRASS_LIGHT);

        divider(lx + 20, ly + 300, lw - 40);
        text("收货地址（任一有效地址可收货，共享订单进度）", lx + 20, ly + 324, zh(13, true), BLUE);
        chip(lx + 20, ly + 336, "√ 北境商会/绿谷站  有效", GREEN, true);
        chip(lx + 238, ly + 336, "! 北境商会/绿谷南仓  临时失效·保留", AMBER, true);
        rr(lx + 20, ly + 368, 130, 26, 8, new Color(20, 16, 13));
        border(lx + 20, ly + 368, 130, 26, 8, new Color(110, 88, 60), 1f);
        textCenter("+ 指定更多地址", lx + 85, ly + 386, zh(11, false), MUTED);
        text("多余物品：村庄收货箱 → 丢弃；玩家组织收货箱 → 归收货组织", lx + 20, ly + 416, zh(11, false), MUTED);
        text("失效地址送达：村庄买方不结算销毁；组织买方仍付款", lx + 20, ly + 436, zh(11, false), MUTED);

        // right card
        int rx = 680, ry = 176, rw = 490, rh = 470;
        rr(rx, ry, rw, rh, 12, new Color(25, 20, 16, 190));
        border(rx, ry, rw, rh, 12, new Color(110, 82, 48), 1.3f);
        text("订单流程", rx + 20, ry + 30, zh(15, true), BRASS_LIGHT);
        String[] steps = {"已发布采购单", "买卖双方绑定 / 加入市场", "组织锁定：金穗运输", "部分送达 15 / 40（当前）", "整单完成 → 结算"};
        int sy = ry + 58;
        for (int i = 0; i < steps.length; i++) {
            boolean done = i < 4;
            boolean cur = i == 3;
            g.setColor(cur ? AMBER : done ? GREEN : new Color(90, 76, 60));
            g.fillOval(rx + 22, sy - 9, 12, 12);
            if (i < steps.length - 1) {
                g.setColor(new Color(110, 92, 68, 150));
                g.fillRect(rx + 27, sy + 2, 2, 28);
            }
            text(steps[i], rx + 46, sy + 2, zh(12, true), cur ? AMBER : done ? INK : MUTED);
            sy += 36;
        }
        divider(rx + 20, sy + 2, rw - 40);
        text("操作", rx + 20, sy + 28, zh(15, true), BRASS_LIGHT);
        button(rx + 20, sy + 42, 210, 38, "手动补发剩余 25", "primary");
        field(rx + 240, sy + 44, 228, 34, "北境商会/绿谷站", null, false);
        text("补发使用最新有效地址；旧包仍有效，新老都到只按剩余需求结算一次。", rx + 20, sy + 98, zh(11, false), MUTED);
        button(rx + 20, sy + 116, 150, 34, "取消订单", "danger");
        button(rx + 182, sy + 116, 142, 34, "返回市场", "secondary");
        // pending feedback example
        rr(rx + 20, sy + 166, 448, 70, 10, new Color(28, 44, 64, 220));
        border(rx + 20, sy + 166, 448, 70, 10, new Color(112, 170, 235, 140), 1.2f);
        text("等待处理", rx + 36, sy + 190, zh(13, true), BLUE);
        text("“取消订单”已提交 → 将在下一处理周期（00:42）执行", rx + 36, sy + 212, zh(12, false), INK);
        text("若已结算/被对方处理，会自动拒绝并提示原因", rx + 36, sy + 228, zh(11, false), MUTED);

        // footer note
        rr(108, 664, 1062, 66, 10, new Color(20, 16, 13, 180));
        border(108, 664, 1062, 66, 10, new Color(104, 82, 52), 1f);
        text("规则提示", 126, 687, zh(12, true), BRASS_LIGHT);
        text("货款按稀有度定价并封顶；运费与客运同条件相近且每单只付一次；订单/货运不占用客运限额，订单系统无全局订单数量上限。", 126, 708, zh(12, false), INK);
    }

    // ------------------------------------------------------------------ 03 Receiving Box

    static void drawReceivingBox() {
        mockLabel("03 收货箱 GUI");
        panel(90, 38, 1100, 724);
        titleBar(90, 38, 1100, "收货箱 · 北境商会/绿谷站", "收货箱是村庄/组织唯一收发货组件；绑定市场后前缀永久锁定");
        chip(806, 52, "玩家组织收货箱", BLUE, true);
        chip(974, 52, "模式：已锁定", GREEN, true);

        // left area
        int lx = 116, ly = 138, lw = 670;
        text("收货地址", lx, ly + 12, zh(13, true), BRASS_LIGHT);
        field(lx, ly + 22, 150, 38, "北境商会/", "前缀已锁定", true);
        field(lx + 156, ly + 22, 250, 38, "绿谷站", "可编辑后缀", false);
        button(lx + 416, ly + 24, 88, 34, "保存", "primary");
        chip(lx + 516, ly + 28, "有效", GREEN, true);
        text("完整地址全局唯一 · 同一市场内后缀唯一（村庄/组织共用命名空间）· 修改后缀旧地址进入 24H 隔离", lx, ly + 80, zh(11, false), MUTED);

        divider(lx, ly + 96, lw);
        text("存储栏位", lx, ly + 124, zh(15, true), BRASS_LIGHT);
        text("参考 Create 原版邮箱：仅地址匹配的包裹可自动取出/输出；错地址包裹原样留存等待接走", lx + 88, ly + 124, zh(11, false), MUTED);
        // slots 2x9
        int sx = lx, sy = ly + 140, ss = 58, gap = 7;
        String[] icons = {"item/bread.png", "item/iron_ingot.png", "item/emerald.png"};
        for (int i = 0; i < 18; i++) {
            int col = i % 9, row = i / 9;
            int x = sx + col * (ss + gap), y = sy + row * (ss + gap);
            if (i == 0 || i == 1) {
                // matched settled package slot
                slot(x, y, ss, null, null, "√", GREEN);
                parcelIcon(x + 12, y + 9, 36, BLUE);
                chip(x + 3, y + 42, "已结算", GREEN, true);
            } else if (i == 2) {
                slot(x, y, ss, null, null, "!", AMBER);
                parcelIcon(x + 12, y + 9, 36, AMBER);
                chip(x + 1, y + 42, "错地址", AMBER, true);
            } else if (i == 3) {
                slot(x, y, ss, null, null, "!", AMBER);
                parcelIcon(x + 12, y + 9, 36, AMBER);
                chip(x + 1, y + 42, "待接走", AMBER, true);
            } else {
                slot(x, y, ss, null, null, null, null);
            }
        }
        // slot legend
        text("√ 地址匹配：先结算，随后可取走", lx, sy + 2 * (ss + gap) + 22, zh(12, false), GREEN);
        text("! 错地址：原样留存，不结算、不自动输出，等待列车/载具/玩家取走", lx + 250, sy + 2 * (ss + gap) + 22, zh(12, false), AMBER);
        button(lx, sy + 2 * (ss + gap) + 42, 168, 38, "取出匹配包裹", "primary");
        button(lx + 178, sy + 2 * (ss + gap) + 42, 150, 38, "全部取出", "secondary");
        button(lx + 338, sy + 2 * (ss + gap) + 42, 118, 38, "刷新", "secondary");

        // right sidebar
        int rx = 802, ry = 138, rw = 348;
        rr(rx, ry, rw, 196, 12, new Color(23, 18, 14, 190));
        border(rx, ry, rw, 196, 12, new Color(110, 82, 48), 1.3f);
        text("绑定信息", rx + 18, ry + 28, zh(15, true), BRASS_LIGHT);
        text("市场", rx + 18, ry + 56, zh(12, false), MUTED);
        text("北境商会（不可改名）", rx + 82, ry + 56, zh(12, false), INK);
        text("绑定目标", rx + 18, ry + 82, zh(12, false), MUTED);
        text("Create 列车站点 · 绿谷站", rx + 82, ry + 82, zh(12, false), INK);
        text("台灯链路", rx + 18, ry + 108, zh(12, false), MUTED);
        text("→ 组织交易站 · 金穗运输", rx + 82, ry + 108, zh(12, false), INK);
        text("模式", rx + 18, ry + 134, zh(12, false), MUTED);
        text("玩家组织收货箱（首次绑定后锁定）", rx + 82, ry + 134, zh(12, true), BLUE);
        text("改模式需拆除重放；拆箱内容物掉落不消失", rx + 18, ry + 158, zh(11, false), MUTED);
        text("站点断联→临时失效但保留地址；拆箱→24H 隔离", rx + 18, ry + 176, zh(11, false), MUTED);

        rr(rx, ry + 208, rw, 158, 12, new Color(23, 18, 14, 190));
        border(rx, ry + 208, rw, 158, 12, new Color(110, 82, 48), 1.3f);
        text("统计与状态", rx + 18, ry + 236, zh(15, true), BRASS_LIGHT);
        text("匹配待取", rx + 18, ry + 264, zh(12, false), MUTED);
        text("2 个", rx + 108, ry + 264, zh(13, true), GREEN);
        text("错地址待取", rx + 18, ry + 290, zh(12, false), MUTED);
        text("2 个（不结算）", rx + 108, ry + 290, zh(13, true), AMBER);
        text("在途/超时", rx + 18, ry + 316, zh(12, false), MUTED);
        text("24H 到期自动删除", rx + 108, ry + 316, zh(12, false), INK);
        chip(rx + 18, ry + 332, "有效", GREEN, true);
        chip(rx + 86, ry + 332, "临时失效·保留", AMBER, false);
        chip(rx + 214, ry + 332, "隔离中", MUTED, false);

        rr(rx, ry + 378, rw, 168, 12, new Color(23, 18, 14, 190));
        border(rx, ry + 378, rw, 168, 12, new Color(110, 82, 48), 1.3f);
        text("模式规则", rx + 18, ry + 406, zh(15, true), BRASS_LIGHT);
        text("玩家组织收货箱：", rx + 18, ry + 434, zh(12, true), BLUE);
        text("• 匹配包裹先结算，再可取走", rx + 18, ry + 456, zh(12, false), INK);
        text("• 多余物品归收货组织所有", rx + 18, ry + 478, zh(12, false), INK);
        text("• 错地址包裹留存等待接走", rx + 18, ry + 500, zh(12, false), INK);
        text("村庄收货箱：匹配后多余物品丢弃/销毁", rx + 18, ry + 524, zh(11, false), MUTED);

        button(116, 710, 120, 38, "关闭", "secondary");
        button(1080, 710, 140, 38, "更换市场（拆箱）", "disabled");
    }

    // ------------------------------------------------------------------ 04 Organization

    static void drawOrganization() {
        mockLabel("04 贸易组织管理");
        panel(70, 38, 1140, 724);
        titleBar(70, 38, 1140, "贸易组织 · 金穗运输", "成员/权重独立于 FTB Teams · 权重在订单锁定时快照");
        chip(820, 52, "FTB Teams 已联动：金穗农夫", BLUE, true);
        chip(1080, 52, "长官", AMBER, true);

        // left members panel
        int lx = 96, ly = 140, lw = 570, lh = 520;
        rr(lx, ly, lw, lh, 12, new Color(23, 18, 14, 190));
        border(lx, ly, lw, lh, 12, new Color(110, 82, 48), 1.3f);
        text("成员与分成权重", lx + 20, ly + 30, zh(16, true), BRASS_LIGHT);
        text("权重在订单锁定时快照，之后调整只影响新订单", lx + 170, ly + 30, zh(11, false), MUTED);
        // table header
        text("成员", lx + 20, ly + 62, zh(11, false), MUTED);
        text("角色", lx + 230, ly + 62, zh(11, false), MUTED);
        text("权重", lx + 320, ly + 62, zh(11, false), MUTED);
        text("预计分成（示例净额 300）", lx + 420, ly + 62, zh(11, false), MUTED);
        divider(lx + 16, ly + 72, lw - 32);

        String[] names = {"麦田里的风", "Butter", "Moss", "Aki", "FtbGuest"};
        String[] roles = {"长官", "成员", "成员", "成员", "成员"};
        int[] pct = {40, 30, 20, 10, 0};
        int[] colors = {0xE0B46A, 0x7FB4E8, 0x7FD692, 0xD69BE8, 0xB7A58C};
        int rowY = ly + 88;
        for (int i = 0; i < names.length; i++) {
            int rowX = lx + 16;
            if (i == 2) {
                rr(lx + 12, rowY - 18, lw - 24, 58, 8, new Color(60, 48, 34, 120));
                border(lx + 12, rowY - 18, lw - 24, 58, 8, new Color(201, 154, 74, 70), 1f);
            }
            g.setColor(new Color(colors[i]));
            g.fillRoundRect(rowX + 4, rowY - 2, 28, 28, 7, 7);
            text(names[i].substring(0, 1), rowX + 12, rowY + 18, zh(14, true), new Color(25, 18, 12));
            text(names[i], rowX + 42, rowY + 18, zh(14, true), INK);
            text(roles[i], rowX + 214, rowY + 18, zh(12, i == 0), i == 0 ? AMBER : MUTED);
            slider(rowX + 270, rowY + 12, 125, pct[i] / 100.0, i == 0 ? AMBER : BRASS);
            text(pct[i] + "%", rowX + 410, rowY + 17, num(14, true), INK);
            text("预计 " + (300 * pct[i] / 100), rowX + 468, rowY + 17, zh(12, false), BRASS_LIGHT);
            rowY += 70;
        }
        divider(lx + 16, rowY - 10, lw - 32);
        text("权重合计", lx + 20, rowY + 20, zh(13, true), BRASS_LIGHT);
        text("100%", lx + 98, rowY + 20, num(16, true), GREEN);
        chip(lx + 154, rowY + 4, "√ 合法", GREEN, true);
        button(lx + 300, rowY + 2, 118, 32, "+ 邀请成员", "secondary");
        text("同一 FTB 团队成员可分别加入不同组织；不同团队也可同属本组织。", lx + 20, rowY + 52, zh(11, false), MUTED);

        // right FTB panel
        int rx = 686, ry = 140, rw = 496;
        rr(rx, ry, rw, 146, 12, new Color(23, 18, 14, 190));
        border(rx, ry, rw, 146, 12, new Color(110, 82, 48), 1.3f);
        text("FTB Teams 联动（可选）", rx + 18, ry + 30, zh(15, true), BRASS_LIGHT);
        text("已检测到 FTB Teams · 队伍：金穗农夫（4 人）", rx + 18, ry + 58, zh(12, false), INK);
        text("仅用于批量邀请/团队展示；组织成员与 FTB 团队独立", rx + 18, ry + 80, zh(11, false), MUTED);
        button(rx + 18, ry + 92, 188, 34, "批量邀请团队成员", "secondary");
        button(rx + 216, ry + 92, 136, 34, "查看团队列表", "secondary");

        // auto accept panel
        int ay = ry + 162;
        rr(rx, ay, rw, 358, 12, new Color(23, 18, 14, 190));
        border(rx, ay, rw, 358, 12, new Color(110, 82, 48), 1.3f);
        text("自动接单门槛", rx + 18, ay + 30, zh(15, true), BRASS_LIGHT);
        check(rx + 18, ay + 44, true, "启用自动接单（仅组织交易站 / 队列处理）");
        text("最低单价", rx + 18, ay + 94, zh(12, false), MUTED);
        field(rx + 96, ay + 76, 110, 34, "≥ 8", null, false);
        text("最低总报酬", rx + 226, ay + 94, zh(12, false), MUTED);
        field(rx + 312, ay + 76, 110, 34, "≥ 60", null, false);
        text("可接市场", rx + 18, ay + 136, zh(12, false), MUTED);
        check(rx + 18, ay + 148, true, "北境商会");
        check(rx + 136, ay + 148, true, "东岭集市");
        check(rx + 254, ay + 148, false, "南谷集市");
        text("货物类别", rx + 18, ay + 190, zh(12, false), MUTED);
        chip(rx + 18, ay + 202, "√ 原料", GREEN, true);
        chip(rx + 104, ay + 202, "√ 工具", GREEN, true);
        chip(rx + 190, ay + 202, "食物", MUTED, false);
        chip(rx + 262, ay + 202, "其他", MUTED, false);
        text("低于门槛的订单不会自动锁定；手动接单不受此限制。", rx + 18, ay + 254, zh(11, false), MUTED);
        text("自动接单会等待下一市场处理周期执行，并显示等待状态。", rx + 18, ay + 274, zh(11, false), MUTED);
        button(rx + 18, ay + 296, 144, 38, "保存设置", "primary");
        button(rx + 176, ay + 296, 128, 38, "恢复默认", "secondary");

        button(96, 690, 150, 38, "保存权重", "primary");
        button(258, 690, 120, 38, "返回", "secondary");
        button(1010, 690, 176, 38, "退出 / 解散组织", "danger");
    }

    // ------------------------------------------------------------------ 05 Binding Flow

    static void drawBindingFlow() {
        mockLabel("05 收货箱绑定流程 / 放置确认");
        // stylized world backdrop
        g.setPaint(new GradientPaint(0, 360, new Color(28, 48, 48), 0, H, new Color(18, 28, 26)));
        g.fillRect(0, 360, W, H - 360);
        // rails
        g.setColor(new Color(70, 62, 54));
        g.fillRect(0, 650, W, 86);
        g.setColor(new Color(28, 24, 20));
        for (int x = 20; x < W; x += 74) {
            g.fillRect(x, 664, 48, 10);
        }
        g.setColor(new Color(170, 180, 184));
        g.fillRect(0, 642, W, 7);
        g.fillRect(0, 678, W, 7);
        // station block (isometric-ish)
        BufferedImage brass = cre("block/brass_casing.png");
        BufferedImage emerald = van("block/emerald_block.png");
        drawIsoBlock(610, 470, 150, 130, brass, emerald);
        // highlight outline around station
        g.setColor(new Color(255, 227, 150, 220));
        g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Double(566, 430, 360, 260, 24, 24));
        // target label
        rr(870, 444, 350, 58, 12, new Color(20, 16, 13, 235));
        border(870, 444, 350, 58, 12, BRASS, 1.8f);
        text("绑定目标：Create 列车站点 · 绿谷站", 886, 470, zh(14, true), BRASS_LIGHT);
        text("台灯链路 → 组织交易站 · 金穗运输绿谷站", 886, 490, zh(11, false), MUTED);

        // left step panel
        int x = 40, y = 44, w = 360, h = 332;
        rr(x, y, w, h, 14, new Color(24, 19, 15, 228));
        border(x, y, w, h, 14, new Color(110, 82, 48), 1.5f);
        text("绑定收货箱 · 3 步", x + 20, y + 34, zh(19, true), BRASS_LIGHT);
        text("参考配发站：先选市场/目标，再放置生效", x + 20, y + 58, zh(11, false), MUTED);
        // step 1
        stepDot(x + 22, y + 86, "1", true, false);
        text("选择市场", x + 46, y + 92, zh(13, true), INK);
        chip(x + 46, y + 102, "√ 北境商会（前缀锁定 北境商会/）", BLUE, true);
        // step 2
        stepDot(x + 22, y + 150, "2", true, false);
        text("选择绑定目标（手持右键）", x + 46, y + 156, zh(13, true), INK);
        chip(x + 46, y + 166, "√ 列车站点 · 绿谷站（已连接轨道）", GREEN, true);
        text("或：对接连接器 / Shift 右键贴靠", x + 46, y + 202, zh(11, false), MUTED);
        // step 3
        stepDot(x + 22, y + 232, "3", true, true);
        text("放置生效（右键方块表面）", x + 46, y + 238, zh(13, true), INK);
        text("目标须经站台灯连到村庄站点或组织交易站", x + 46, y + 260, zh(11, false), MUTED);
        text("当前预览：玩家组织收货箱（模式将锁定）", x + 46, y + 282, zh(12, true), BLUE);
        button(x + 20, y + 294, 154, 30, "重新选择市场", "secondary");

        // right confirm panel
        int rx = 854, ry = 524, rw = 386, rh = 238;
        rr(rx, ry, rw, rh, 14, new Color(24, 19, 15, 235));
        border(rx, ry, rw, rh, 14, new Color(110, 82, 48), 1.5f);
        text("放置确认", rx + 20, ry + 30, zh(17, true), BRASS_LIGHT);
        text("完整地址", rx + 20, ry + 60, zh(12, false), MUTED);
        field(rx + 96, ry + 42, 152, 32, "北境商会/", "已锁定", true);
        field(rx + 254, ry + 42, 112, 32, "绿谷站", null, false);
        text("市场内后缀唯一；错误地址的普通包裹会原样留箱等待接走", rx + 20, ry + 94, zh(11, false), MUTED);
        chip(rx + 20, ry + 106, "玩家组织收货箱", BLUE, true);
        chip(rx + 166, ry + 106, "模式锁定·改需拆重放", AMBER, true);
        text("绑定组织：金穗运输 · 交易站：金穗运输绿谷站", rx + 20, ry + 148, zh(11, false), INK);
        text("绑定站点：列车站点 · 绿谷站", rx + 20, ry + 168, zh(11, false), INK);
        button(rx + 20, ry + 186, 148, 36, "确认放置", "primary");
        button(rx + 180, ry + 186, 92, 36, "取消", "secondary");

        // light-blue receiving box icon preview near target
        drawReceivingBoxIcon(565, 392, 86);

        // error toast sample
        rr(40, 538, 576, 42, 12, new Color(68, 30, 28, 235));
        border(40, 538, 576, 42, 12, new Color(230, 130, 116, 170), 1.4f);
        text("示例失败反馈：目标未连接站台灯 / 村庄站点或组织交易站，无法绑定", 58, 565, zh(12, true), new Color(255, 226, 218));

        // mode comparison little note
        rr(40, 392, 360, 126, 14, new Color(24, 19, 15, 220));
        border(40, 392, 360, 126, 14, new Color(110, 82, 48), 1.2f);
        text("首次生效锁定两种模式", 58, 420, zh(13, true), BRASS_LIGHT);
        text("村庄收货箱：台灯→村庄站点；结算后销毁/丢弃多余", 58, 446, zh(11, false), INK);
        text("组织收货箱：台灯→组织交易站；结算后包裹可取走", 58, 468, zh(11, false), INK);
        text("改模式必须拆掉收货箱重放（旧地址 24H 隔离）", 58, 494, zh(11, false), AMBER);
    }

    static void stepDot(int x, int y, String n, boolean done, boolean current) {
        g.setColor(current ? AMBER : done ? GREEN : new Color(100, 86, 68));
        g.fillOval(x - 11, y - 11, 22, 22);
        textCenter(n, x, y + 4, num(12, true), new Color(24, 18, 12));
    }

    static void drawIsoBlock(int x, int y, int w, int h, BufferedImage sideTex, BufferedImage topTex) {
        // front face
        g.setColor(new Color(0, 0, 0, 80));
        g.fill(new Ellipse2D.Double(x - 30, y + h + 8, w + 120, 50));
        // top
        Polygon top = new Polygon(new int[]{x, x + w, x + w + 46, x + 46}, new int[]{y, y, y - 32, y - 32}, 4);
        g.setClip(top);
        for (int tx = 0; tx < w + 50; tx += 40) {
            for (int ty = -40; ty < 10; ty += 40) {
                g.drawImage(topTex, x + tx, y + ty, 40, 40, null);
            }
        }
        g.setClip(null);
        g.setColor(new Color(20, 16, 12, 110));
        g.fillPolygon(top);
        // front
        for (int tx = 0; tx < w; tx += 40) {
            for (int ty = 0; ty < h; ty += 40) {
                int cw = Math.min(40, w - tx), ch = Math.min(40, h - ty);
                g.drawImage(sideTex, x + tx, y + ty, cw, ch, null);
                g.setColor(new Color(0, 0, 0, 28));
                g.fillRect(x + tx, y + ty, cw, ch);
            }
        }
        // right side
        Polygon right = new Polygon(new int[]{x + w, x + w + 46, x + w + 46, x + w}, new int[]{y, y - 32, y + h - 32, y + h}, 4);
        g.setClip(right);
        for (int tx = 0; tx < 50; tx += 40) {
            for (int ty = -40; ty < h; ty += 40) {
                g.drawImage(sideTex, x + w + tx, y + ty, 40, 40, null);
            }
        }
        g.setClip(null);
        g.setColor(new Color(20, 16, 12, 150));
        g.fillPolygon(right);
        g.setColor(new Color(20, 14, 10));
        g.setStroke(new BasicStroke(4f));
        g.drawPolygon(top);
        g.drawRect(x, y, w, h);
        g.drawPolygon(right);
        // small emerald beacon
        g.setColor(new Color(46, 128, 74));
        g.fillRect(x + w / 2 - 16, y - 70, 32, 34);
        g.setColor(new Color(112, 224, 132));
        g.fillRect(x + w / 2 - 16, y - 70, 32, 5);
        g.fillRect(x + w / 2 - 16, y - 70, 5, 34);
    }

    static void drawReceivingBoxIcon(int x, int y, int size) {
        // glowing light-blue postbox
        g.setColor(new Color(120, 210, 255, 50));
        g.fillOval(x - 28, y - 18, size + 56, size + 46);
        // post
        g.setColor(new Color(47, 74, 92));
        g.fillRect(x + size / 2 - 7, y + size - 12, 14, 30);
        // box body
        int bh = (int) (size * 0.78);
        rrGrad(x, y, size, bh, 14, new Color(156, 224, 255), new Color(74, 150, 200), false);
        border(x, y, size, bh, 14, new Color(28, 68, 92), 4f);
        g.setColor(new Color(224, 246, 255, 140));
        g.fill(new RoundRectangle2D.Double(x + 8, y + 7, size - 16, 9, 6, 6));
        // slot
        rr(x + size / 2 - 22, y + 24, 44, 12, 4, new Color(25, 54, 72));
        g.setColor(new Color(190, 238, 255, 100));
        g.fillRect(x + size / 2 - 17, y + 26, 34, 3);
        // front label
        rr(x + 14, y + 46, size - 28, 16, 5, new Color(240, 250, 255, 220));
        textCenter("收货", x + size / 2, y + 58, zh(10, true), new Color(45, 96, 128));
    }
}
