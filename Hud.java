package lt.donutpelnas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** Ekrano lentelė: didelė kortelė arba maža eilutė. */
final class Hud {
    static final int WIDTH = 186;
    static final String[] THEME_NAMES = {"Naktis", "Miškas", "Žarijos", "Violetinė"};
    private static final int[] BACKGROUND = {0xE0101624, 0xE00F1F17, 0xE0241310, 0xE01B1230};
    private static final int[] ACCENT = {0xFF6FC3FF, 0xFF7CE0A0, 0xFFFF9D5C, 0xFFC79BFF};

    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA8B0BC;
    private static final int GREEN = 0xFF66F08A;
    private static final int RED = 0xFFFF6B6B;

    static int theme(Tracker t) {
        return (int) Math.floorMod(t.number("tema", 0), (long) THEME_NAMES.length);
    }

    static int background(Tracker t) {
        return BACKGROUND[theme(t)];
    }

    static int accent(Tracker t) {
        return ACCENT[theme(t)];
    }

    static int height(Tracker t) {
        if (t.flag("maza", false)) return 16;
        return t.number("tikslas", 0) > 0 ? 108 : 86;
    }

    static float scale(long percent) {
        return Math.max(50, Math.min(150, percent)) / 100f;
    }

    static void draw(GuiGraphicsExtractor g, Tracker t) {
        float scale = scale(t.number("dydis", 100));
        int x = (int) Math.max(0, Math.min(t.number("x", 4), g.guiWidth() - (int) (WIDTH * scale)));
        int y = (int) Math.max(0, Math.min(t.number("y", 4), g.guiHeight() - (int) (height(t) * scale)));
        drawAt(g, t, x, y, scale);
    }

    static void drawAt(GuiGraphicsExtractor g, Tracker t, int x, int y, float scale) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(scale);
        if (t.flag("maza", false)) small(g, t);
        else card(g, t, t.number("tikslas", 0), height(t));
        g.pose().popMatrix();
    }

    private static void small(GuiGraphicsExtractor g, Tracker t) {
        Font font = Minecraft.getInstance().font;
        long net = t.totals(t.today(), t.today()).net();
        g.fill(0, 0, WIDTH, 16, background(t));
        g.text(font, "Šiandien:", 5, 4, GRAY, true);
        right(g, font, Tracker.signed(net), WIDTH - 5, 4, color(net));
    }

    private static void card(GuiGraphicsExtractor g, Tracker t, long goal, int height) {
        Font font = Minecraft.getInstance().font;
        Tracker.Totals today = t.totals(t.today(), t.today());

        g.fill(0, 0, WIDTH, height, background(t));
        g.fill(0, 0, WIDTH, 2, accent(t));
        g.text(font, "ŠIANDIEN", 5, 6, accent(t), true);
        right(g, font, "Bal: " + (t.hasBalance() ? Tracker.format(t.balance()) : "/bal"), WIDTH - 5, 6, GRAY);

        g.pose().pushMatrix();
        g.pose().translate(5f, 18f);
        g.pose().scale(1.6f);
        g.text(font, Tracker.signed(today.net()), 0, 0, color(today.net()), true);
        g.pose().popMatrix();

        g.text(font, "Gauta " + Tracker.format(today.in()), 5, 35, GREEN, true);
        right(g, font, "Išleista " + Tracker.format(today.out()), WIDTH - 5, 35, RED);

        graph(g, t.todayCurve(), 5, 47, WIDTH - 10, 34, color(today.net()));

        if (goal > 0) {
            double done = Math.max(0, today.net()) / (double) goal;
            g.text(font, "Tikslas " + Tracker.format(goal), 5, 87, WHITE, true);
            right(g, font, (int) Math.min(999, done * 100) + "%", WIDTH - 5, 87, WHITE);
            g.fill(5, 99, WIDTH - 5, 103, 0x40FFFFFF);
            g.fill(5, 99, 5 + (int) ((WIDTH - 10) * Math.min(1, done)), 103, accent(t));
        }
    }

    private static void graph(GuiGraphicsExtractor g, List<Long> points, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, 0x50000000);
        long min = 0, max = 0;
        for (long p : points) {
            min = Math.min(min, p);
            max = Math.max(max, p);
        }
        if (max == min) max = min + 1;
        int previous = -1;
        for (int column = 0; column < w; column++) {
            long value = points.get((int) ((long) column * points.size() / w));
            int py = y + h - 1 - (int) ((double) (value - min) / (max - min) * (h - 1));
            int from = previous < 0 ? py : Math.min(previous, py);
            int to = previous < 0 ? py : Math.max(previous, py);
            g.fill(x + column, from, x + column + 1, to + 1, color);
            previous = py;
        }
    }

    private static void right(GuiGraphicsExtractor g, Font font, String text, int rightX, int y, int color) {
        g.text(font, text, rightX - font.width(text), y, color, true);
    }

    static int color(long value) {
        return value > 0 ? GREEN : value < 0 ? RED : WHITE;
    }
}
