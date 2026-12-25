package lt.donutpelnas;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Meniu, atidaromas su /pelnas: skiltys kairėje, turinys dešinėje. */
final class MenuScreen extends Screen {
    private static final String[] TABS = {"Dienos pelnas", "Istorija"};
    private static final String[] FILTERS = {"Visos", "Gauta", "Išleista", "Mokesčiai"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final int PANEL_W = 318;
    private static final int PANEL_H = 232;
    private static final int SIDE = 88;
    private static final int CONTENT_W = 220;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA8B0BC;

    private final Tracker tracker;
    private int tab = 0;
    private int filter = 0;
    private int page = 0;
    private String search = "";
    private boolean confirmReset = false;

    private boolean moving = false;
    private boolean dragging = false;
    private boolean sliding = false;
    private long liveSize;
    private int hudX;
    private int hudY;
    private int grabX;
    private int grabY;
    private int mouseX;
    private int mouseY;

    private int left;
    private int top;
    private int cx;

    MenuScreen(Tracker tracker) {
        super(Component.literal("Donut Pelnas"));
        this.tracker = tracker;
    }

    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = (width - PANEL_W) / 2;
        top = Math.max(0, (height - PANEL_H) / 2);
        cx = left + SIDE + 4;
        liveSize = tracker.number("dydis", 100);
        if (moving) {
            button("Baigti perkėlimą", width / 2 - 60, height - 48, 120, () -> {
                moving = false;
                rebuild();
            });
            return;
        }
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            String name = i == tab ? "> " + TABS[i] : TABS[i];
            button(name, left + 4, top + 28 + i * 24, SIDE - 6, () -> {
                tab = index;
                page = 0;
                confirmReset = false;
                rebuild();
            });
        }
        button("Baigta", left + 4, top + PANEL_H - 24, SIDE - 6, () -> onClose());
        if (tab == 0) initProfit();
        else initHistory();
    }

    private void initProfit() {
        button("Lentelė: " + (tracker.flag("hud", true) ? "įjungta" : "išjungta"), cx, top + 42, 108, () -> {
            tracker.set("hud", Boolean.toString(!tracker.flag("hud", true)));
            rebuild();
        });
        button("Vaizdas: " + (tracker.flag("maza", false) ? "maža" : "kortelė"), cx + 112, top + 42, 108, () -> {
            tracker.set("maza", Boolean.toString(!tracker.flag("maza", false)));
            rebuild();
        });
        button("Perkelti pele", cx, top + 66, 108, () -> {
            moving = true;
            float scale = Hud.scale(tracker.number("dydis", 100));
            hudX = (int) Math.max(0, Math.min(tracker.number("x", 4), width - (int) (Hud.WIDTH * scale)));
            hudY = (int) Math.max(0, Math.min(tracker.number("y", 4), height - (int) (Hud.height(tracker) * scale)));
            rebuild();
        });
        button("Atstatyti vietą", cx + 112, top + 66, 108, () -> {
            tracker.set("x", "4");
            tracker.set("y", "4");
        });
        // Slankiklis piešiamas extractRenderState metode.
        button("100%", cx + 160, top + 90, 60, () -> {
            tracker.set("dydis", "100");
            liveSize = 100;
        });
        long goal = tracker.number("tikslas", 0);
        amountRow(top + 128, goal > 0 ? Tracker.format(goal) : "", value -> tracker.set("tikslas", Long.toString(value)));
        button(confirmReset ? "Tikrai išvalyti?" : "Išvalyti šiandieną", cx, top + 154, CONTENT_W, () -> {
            if (confirmReset) tracker.resetToday();
            confirmReset = !confirmReset;
            rebuild();
        });
    }

    private interface AmountAction {
        void accept(long cents);
    }

    private void amountRow(int y, String current, AmountAction action) {
        EditBox box = new EditBox(font, cx, y, 140, 18, Component.literal("Suma"));
        box.setMaxLength(20);
        box.setValue(current.replace("$", ""));
        addRenderableWidget(box);
        button("Išsaugoti", cx + 144, y - 1, 76, () -> {
            String raw = box.getValue().strip();
            if (!Tracker.isAmount(raw)) return;
            try {
                action.accept(Tracker.parse(raw));
                rebuild();
            } catch (ArithmeticException e) {
                box.setValue("");
            }
        });
    }

    private void initHistory() {
        EditBox box = new EditBox(font, cx, top + 29, 130, 18, Component.literal("Paieška"));
        box.setMaxLength(40);
        box.setValue(search);
        box.setResponder(value -> {
            search = value;
            page = 0;
        });
        addRenderableWidget(box);
        button(FILTERS[filter], cx + 134, top + 28, 86, () -> {
            filter = (filter + 1) % FILTERS.length;
            page = 0;
            rebuild();
        });
        button("< Naujesni", cx, top + 204, 76, () -> page = Math.max(0, page - 1));
        button("Senesni >", cx + 144, top + 204, 76, () -> page++);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        mouseX = mx;
        mouseY = my;
        if (moving) {
            drawMoving(g);
            super.extractRenderState(g, mx, my, delta);
            return;
        }
        if (sliding) liveSize = sizeAt(mx);
        g.fill(left, top, left + PANEL_W, top + PANEL_H, Hud.background(tracker));
        g.fill(left, top, left + PANEL_W, top + 2, Hud.accent(tracker));
        g.fill(left + SIDE, top + 24, left + SIDE + 1, top + PANEL_H - 4, 0x40FFFFFF);
        super.extractRenderState(g, mx, my, delta);
        g.text(font, "Donut Pelnas", left + 6, top + 9, Hud.accent(tracker), true);
        String version = "v2.3";
        g.text(font, version, left + PANEL_W - 6 - font.width(version), top + 9, GRAY, true);
        g.text(font, TABS[tab], cx, top + 9, WHITE, true);
        if (tab == 0) drawProfit(g);
        else drawHistory(g);
    }

    private void drawMoving(GuiGraphicsExtractor g) {
        float scale = Hud.scale(tracker.number("dydis", 100));
        int w = (int) (Hud.WIDTH * scale);
        int h = (int) (Hud.height(tracker) * scale);
        if (dragging) {
            hudX = Math.max(0, Math.min(mouseX - grabX, width - w));
            hudY = Math.max(0, Math.min(mouseY - grabY, height - h));
        }
        g.fill(hudX - 1, hudY - 1, hudX + w + 1, hudY + h + 1, Hud.accent(tracker));
        Hud.drawAt(g, tracker, hudX, hudY, scale);
        String help = "Nutempk lentelę pele, kur nori";
        g.text(font, help, (width - font.width(help)) / 2, height - 64, WHITE, true);
    }

    private void drawProfit(GuiGraphicsExtractor g) {
        g.text(font, "Seka mokėjimus, pirkimus ir balansą.", cx, top + 29, GRAY, true);
        // Dydžio slankiklis: nuo 50% iki 150%.
        g.fill(cx, top + 90, cx + 156, top + 110, 0x80000000);
        int knob = cx + (int) ((liveSize - 50) * 150 / 100);
        g.fill(cx, top + 108, knob + 3, top + 110, Hud.accent(tracker));
        g.fill(knob, top + 90, knob + 6, top + 110, Hud.accent(tracker));
        String label = "Dydis: " + liveSize + "%";
        g.text(font, label, cx + (156 - font.width(label)) / 2, top + 96, WHITE, true);
        g.text(font, "Dienos tikslas (0 = be tikslo)", cx, top + 116, WHITE, true);
        Tracker.Totals t = tracker.totals(tracker.today(), tracker.today());
        center(g, "Šiandien: " + Tracker.signed(t.net()), top + 196, Hud.color(t.net()));
    }

    private void drawHistory(GuiGraphicsExtractor g) {
        List<Tracker.Entry> list = new ArrayList<>();
        List<Tracker.Entry> all = tracker.entries();
        String needle = search.toLowerCase(Locale.ROOT);
        for (int i = all.size() - 1; i >= 0; i--) {
            Tracker.Entry e = all.get(i);
            if (filter == 1 && e.amount() < 0) continue;
            if (filter == 2 && e.amount() >= 0) continue;
            if (filter == 3 && e.tax() == 0) continue;
            String haystack = (TIME.format(e.at()) + " " + e.label() + " " + Tracker.format(e.amount()))
                    .toLowerCase(Locale.ROOT);
            if (haystack.contains(needle)) list.add(e);
        }
        int rows = 7;
        int pages = Math.max(1, (list.size() + rows - 1) / rows);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < rows && page * rows + i < list.size(); i++) {
            Tracker.Entry e = list.get(page * rows + i);
            int y = top + 52 + i * 21;
            g.text(font, TIME.format(e.at()), cx, y, GRAY, true);
            String amount = Tracker.signed(e.amount());
            g.text(font, amount, cx + CONTENT_W - font.width(amount), y, Hud.color(e.amount()), true);
            String label = e.label();
            if (font.width(label) > CONTENT_W) {
                while (font.width(label + "...") > CONTENT_W) label = label.substring(0, label.length() - 1);
                label += "...";
            }
            g.text(font, label, cx, y + 10, WHITE, true);
        }
        if (list.isEmpty()) center(g, "Įrašų nėra.", top + 100, GRAY);
        center(g, (page + 1) + " / " + pages, top + 210, GRAY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (moving) {
            float scale = Hud.scale(tracker.number("dydis", 100));
            if (mouseX >= hudX && mouseX <= hudX + Hud.WIDTH * scale
                    && mouseY >= hudY && mouseY <= hudY + Hud.height(tracker) * scale) {
                dragging = true;
                grabX = mouseX - hudX;
                grabY = mouseY - hudY;
                return true;
            }
        } else if (tab == 0 && mouseX >= cx && mouseX <= cx + 156 && mouseY >= top + 90 && mouseY <= top + 110) {
            sliding = true;
            liveSize = sizeAt(mouseX);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) {
            dragging = false;
            tracker.set("x", Integer.toString(hudX));
            tracker.set("y", Integer.toString(hudY));
        }
        if (sliding) {
            sliding = false;
            tracker.set("dydis", Long.toString(liveSize));
        }
        return super.mouseReleased(event);
    }

    private long sizeAt(int x) {
        return Math.max(50, Math.min(150, 50 + (x - cx - 3) * 100L / 150));
    }

    private void center(GuiGraphicsExtractor g, String text, int y, int color) {
        g.text(font, text, cx + (CONTENT_W - font.width(text)) / 2, y, color, true);
    }

    private void button(String text, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, w, 20).build());
    }

    private void rebuild() {
        clearWidgets();
        init();
    }
}
