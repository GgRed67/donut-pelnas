package lt.donutpelnas;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Meniu, atidaromas su /pelnas. */
final class MenuScreen extends Screen {
    private static final String[] TABS = {"Lentelė", "Nustatymai", "Istorija", "Kalendorius"};
    private static final String[] FILTERS = {"Visos", "Gauta", "Išleista", "Mokesčiai"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final int PANEL_W = 320;
    private static final int PANEL_H = 222;

    private final Tracker tracker;
    private int tab = 0;
    private int filter = 0;
    private int page = 0;
    private String search = "";
    private YearMonth month;
    private LocalDate selected;
    private boolean confirmReset = false;
    private int left;
    private int top;

    MenuScreen(Tracker tracker) {
        super(Component.literal("Donut Pelnas"));
        this.tracker = tracker;
        this.month = YearMonth.from(tracker.today());
        this.selected = tracker.today();
    }

    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        left = (width - PANEL_W) / 2;
        top = Math.max(0, (height - PANEL_H) / 2);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            String name = i == tab ? "[" + TABS[i] + "]" : TABS[i];
            button(name, left + 4 + i * 78, top + 4, 76, () -> {
                tab = index;
                page = 0;
                confirmReset = false;
                rebuild();
            });
        }
        if (tab == 0) initHud();
        else if (tab == 1) initSettings();
        else if (tab == 2) initHistory();
        else initCalendar();
    }

    private void initHud() {
        int y = top + 30;
        button("Lentelė: " + (tracker.flag("hud", true) ? "įjungta" : "išjungta"), left + 8, y, 150, () -> {
            tracker.set("hud", Boolean.toString(!tracker.flag("hud", true)));
            rebuild();
        });
        button("Vaizdas: " + (tracker.flag("maza", false) ? "maža" : "kortelė"), left + 162, y, 150, () -> {
            tracker.set("maza", Boolean.toString(!tracker.flag("maza", false)));
            rebuild();
        });
        y += 24;
        button("← Kairėn", left + 8, y, 74, () -> move(-10, 0));
        button("Dešinėn →", left + 84, y, 74, () -> move(10, 0));
        button("↑ Aukštyn", left + 162, y, 74, () -> move(0, -10));
        button("↓ Žemyn", left + 238, y, 74, () -> move(0, 10));
        y += 24;
        button("Į kairį kraštą", left + 8, y, 100, () -> place(4, 4));
        button("Į dešinį kraštą", left + 110, y, 100, () -> place(100000, 4));
        button("Atstatyti dydį", left + 212, y, 100, () -> {
            tracker.set("dydis", "100");
            rebuild();
        });
        y += 24;
        button("Mažinti", left + 8, y, 74, () -> resize(-10));
        button("Didinti", left + 238, y, 74, () -> resize(10));
        y += 24;
        button("Tema: " + Hud.THEME_NAMES[Hud.theme(tracker)], left + 8, y, 150, () -> {
            tracker.set("tema", Integer.toString(Hud.theme(tracker) + 1));
            rebuild();
        });
        button(confirmReset ? "Tikrai išvalyti?" : "Išvalyti šiandieną", left + 162, y, 150, () -> {
            if (confirmReset) tracker.resetToday();
            confirmReset = !confirmReset;
            rebuild();
        });
    }

    private void initSettings() {
        long goal = tracker.number("tikslas", 0);
        amountRow(top + 44, goal > 0 ? Tracker.format(goal) : "", "pvz. 5B", value -> tracker.set("tikslas", Long.toString(value)));
        amountRow(top + 86, tracker.hasBalance() ? Tracker.format(tracker.balance()) : "", "pvz. 16B", tracker::setBalance);
        button("Pay tikrinimas: " + (tracker.flag("tikrinti", true) ? "įjungtas" : "išjungtas"), left + 8, top + 112, 304, () -> {
            tracker.set("tikrinti", Boolean.toString(!tracker.flag("tikrinti", true)));
            rebuild();
        });
        amountRow(top + 148, Tracker.format(tracker.number("riba", DonutPelnasClient.DEFAULT_LIMIT)), "pvz. 100M",
                value -> tracker.set("riba", Long.toString(value)));
    }

    private interface AmountAction {
        void accept(long cents);
    }

    private void amountRow(int y, String current, String hint, AmountAction action) {
        EditBox box = new EditBox(font, left + 8, y, 220, 18, Component.literal(hint));
        box.setMaxLength(20);
        box.setValue(current.replace("$", ""));
        addRenderableWidget(box);
        button("Išsaugoti", left + 232, y - 1, 80, () -> {
            String raw = box.getValue().strip();
            if (raw.isEmpty()) return;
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
        EditBox box = new EditBox(font, left + 8, top + 30, 200, 18, Component.literal("Paieška"));
        box.setMaxLength(40);
        box.setValue(search);
        box.setResponder(value -> {
            search = value;
            page = 0;
        });
        addRenderableWidget(box);
        button("Rodo: " + FILTERS[filter], left + 212, top + 29, 100, () -> {
            filter = (filter + 1) % FILTERS.length;
            page = 0;
            rebuild();
        });
        button("< Naujesni", left + 8, top + 196, 90, () -> page = Math.max(0, page - 1));
        button("Senesni >", left + 222, top + 196, 90, () -> page++);
    }

    private void initCalendar() {
        button("<", left + 8, top + 28, 30, () -> {
            month = month.minusMonths(1);
            selected = month.atDay(1);
            rebuild();
        });
        button(">", left + 282, top + 28, 30, () -> {
            month = month.plusMonths(1);
            selected = month.atDay(1);
            rebuild();
        });
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            LocalDate date = month.atDay(day);
            int cell = offset + day - 1;
            Tracker.Totals t = tracker.totals(date, date);
            ChatFormatting color = t.net() > 0 ? ChatFormatting.GREEN
                    : t.net() < 0 ? ChatFormatting.RED : ChatFormatting.WHITE;
            String text = date.equals(selected) ? "[" + day + "]" : Integer.toString(day);
            addRenderableWidget(Button.builder(Component.literal(text).withStyle(color), b -> {
                selected = date;
                rebuild();
            }).bounds(left + 27 + (cell % 7) * 38, top + 52 + (cell / 7) * 22, 36, 20).build());
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(left, top, left + PANEL_W, top + PANEL_H, Hud.background(tracker));
        g.fill(left, top, left + PANEL_W, top + 2, Hud.accent(tracker));
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (tab == 0) drawHudTab(g);
        else if (tab == 1) drawSettings(g);
        else if (tab == 2) drawHistory(g);
        else drawCalendar(g);
    }

    private void drawHudTab(GuiGraphicsExtractor g) {
        center(g, "Dydis: " + tracker.number("dydis", 100) + "%", top + 108, 0xFFFFFFFF);
        center(g, "Lentelę matysi uždaręs meniu (DonutSMP serveryje).", top + 156, 0xFFA8B0BC);
        Tracker.Totals t = tracker.totals(tracker.today(), tracker.today());
        center(g, "Šiandien: " + Tracker.signed(t.net()), top + 176, Hud.color(t.net()));
    }

    private void drawSettings(GuiGraphicsExtractor g) {
        g.text(font, "Dienos tikslas (įrašyk 0, jei nenori tikslo)", left + 8, top + 32, 0xFFFFFFFF, true);
        g.text(font, "Balansas (arba parašyk /bal)", left + 8, top + 74, 0xFFFFFFFF, true);
        g.text(font, "Klausti patvirtinimo, kai /pay suma nuo:", left + 8, top + 136, 0xFFFFFFFF, true);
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
        int rows = 12;
        int pages = Math.max(1, (list.size() + rows - 1) / rows);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < rows && page * rows + i < list.size(); i++) {
            Tracker.Entry e = list.get(page * rows + i);
            int y = top + 54 + i * 11;
            String label = TIME.format(e.at()) + "  " + e.label();
            if (font.width(label) > 230) {
                while (font.width(label + "...") > 230) label = label.substring(0, label.length() - 1);
                label += "...";
            }
            g.text(font, label, left + 8, y, 0xFFFFFFFF, true);
            String amount = Tracker.signed(e.amount());
            g.text(font, amount, left + PANEL_W - 8 - font.width(amount), y, Hud.color(e.amount()), true);
        }
        if (list.isEmpty()) center(g, "Įrašų nėra.", top + 90, 0xFFA8B0BC);
        center(g, (page + 1) + " / " + pages, top + 202, 0xFFA8B0BC);
    }

    private void drawCalendar(GuiGraphicsExtractor g) {
        center(g, month.getYear() + "-" + String.format("%02d", month.getMonthValue()), top + 34, 0xFFFFFFFF);
        Tracker.Totals day = tracker.totals(selected, selected);
        Tracker.Totals week = tracker.totals(selected.minusDays(selected.getDayOfWeek().getValue() - 1),
                selected.plusDays(7 - selected.getDayOfWeek().getValue()));
        Tracker.Totals whole = tracker.totals(month.atDay(1), month.atEndOfMonth());
        center(g, selected + ": gauta " + Tracker.format(day.in()) + ", išleista " + Tracker.format(day.out()),
                top + 187, 0xFFFFFFFF);
        center(g, "Diena " + Tracker.signed(day.net()) + "   Savaitė " + Tracker.signed(week.net())
                + "   Mėnuo " + Tracker.signed(whole.net()), top + 200, Hud.color(day.net()));
    }

    private void center(GuiGraphicsExtractor g, String text, int y, int color) {
        g.text(font, text, left + (PANEL_W - font.width(text)) / 2, y, color, true);
    }

    private void move(int dx, int dy) {
        place(Math.max(0, tracker.number("x", 4) + dx), Math.max(0, tracker.number("y", 4) + dy));
    }

    private void place(long x, long y) {
        // Neleidžiam pozicijai išeiti už ekrano.
        tracker.set("x", Long.toString(Math.min(x, Math.max(0, width - Hud.WIDTH * tracker.number("dydis", 100) / 100))));
        tracker.set("y", Long.toString(Math.min(y, Math.max(0, height - 20))));
    }

    private void resize(int step) {
        long size = Math.max(50, Math.min(150, tracker.number("dydis", 100) + step));
        tracker.set("dydis", Long.toString(size));
    }

    private void button(String text, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, w, 20).build());
    }

    private void rebuild() {
        clearWidgets();
        init();
    }
}
