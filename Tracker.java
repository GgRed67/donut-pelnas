package lt.donutpelnas;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Skaito DonutSMP žinutes, saugo operacijas ir nustatymus. Sumos laikomos centais. */
public final class Tracker {
    /** amount: teigiamas = gauta, neigiamas = išleista (mokestis jau įskaičiuotas). */
    public record Entry(long time, long amount, long tax, String label) {
        public LocalDate date() {
            return at().toLocalDate();
        }

        public LocalDateTime at() {
            return LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault());
        }
    }

    public record Totals(long in, long out) {
        public long net() {
            return in - out;
        }
    }

    private static final String NAME = "\\.?[A-Za-z0-9_]{1,20}";
    private static final String NUMBER = "[0-9][0-9,]*(?:\\.[0-9]+)?\\s?[KMBTkmbt]?";
    private static final String AMOUNT = "\\$\\s?(" + NUMBER + ")";
    private static final String TAX = "(?: \\(\\+\\s?" + AMOUNT + " tax\\))?";
    private static final String END = "[.!]?";

    // Visa eilutė turi sutapti, todėl žaidėjo chate parašytas tekstas neįskaitomas.
    private static final Pattern PAID_ME = line("(" + NAME + ") (?:has )?paid you " + AMOUNT);
    private static final Pattern PAID_BY = line("You were paid " + AMOUNT + " by (" + NAME + ")");
    private static final Pattern PAID_AWAY = line("You were paid " + AMOUNT + " while you were away");
    private static final Pattern I_PAID = line("You (?:have )?paid (" + NAME + ") " + AMOUNT + TAX);
    private static final Pattern SOLD_AH = line("(" + NAME + ") bought your (.+?) for " + AMOUNT);
    private static final Pattern SOLD_MANY = line("(" + NAME + ") sold multiple items for " + AMOUNT);
    private static final Pattern I_SOLD = line("You sold (.+?) for " + AMOUNT);
    private static final Pattern I_BOUGHT = line("You bought (.+?) for " + AMOUNT);
    private static final Pattern I_LISTED = line("You listed (.+?) for " + AMOUNT + TAX);
    private static final Pattern BALANCE = line("You have " + AMOUNT);
    private static final Pattern AWAY_AUCTION = line("You earned " + AMOUNT + " from auction while you were away");
    // Atskira eilutė, pvz. "$ 4.2K": pajamos iš /sell.
    private static final Pattern SELL_LINE = line("\\+?" + AMOUNT);

    private static Pattern line(String regex) {
        return Pattern.compile(regex + END);
    }

    private final Path settingsFile;
    private final Path logFile;
    private final Supplier<LocalDateTime> clock;
    private final Properties settings = new Properties();
    private final List<Entry> entries = new ArrayList<>();
    private final Deque<String> unknown = new ArrayDeque<>();

    public Tracker(Path folder, Supplier<LocalDateTime> clock) {
        this.settingsFile = folder.resolve("donutpelnas.properties");
        this.logFile = folder.resolve("donutpelnas-istorija.tsv");
        this.clock = clock;
        try {
            if (Files.exists(settingsFile)) {
                try (Reader in = Files.newBufferedReader(settingsFile, StandardCharsets.UTF_8)) {
                    settings.load(in);
                }
            }
            if (Files.exists(logFile)) {
                for (String row : Files.readAllLines(logFile, StandardCharsets.UTF_8)) {
                    String[] p = row.split("\t", 4);
                    if (p.length != 4) continue;
                    try {
                        entries.add(new Entry(Long.parseLong(p[0]), Long.parseLong(p[1]), Long.parseLong(p[2]), p[3]));
                    } catch (NumberFormatException ignored) {
                        // Sugadinta eilutė praleidžiama.
                    }
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[DonutPelnas] Nepavyko perskaityti duomenų: " + e);
        }
    }

    /** Grąžina true, jei žinutė atpažinta. */
    public boolean onMessage(String message, String myName) {
        boolean found = false;
        // Serveris gali atsiųsti kelias eilutes vienoje žinutėje.
        for (String part : message.split("\n")) found |= onLine(part, myName);
        return found;
    }

    private boolean onLine(String raw, String myName) {
        // Išmetam spalvas, nematomus ženklus ir ikonėles, suvienodinam tarpus.
        String text = raw.replaceAll("§.", "")
                .replaceAll("[\\p{Cf}\\p{Co}]", "")
                .replace('\uFF04', '$')
                .replaceAll("[\\h\\s]+", " ")
                .strip();
        if (!text.contains("$")) return false;
        try {
            return read(text, myName, raw);
        } catch (ArithmeticException | NumberFormatException e) {
            return false;
        }
    }

    private boolean read(String text, String myName, String raw) {
        Matcher m;
        if ((m = PAID_ME.matcher(text)).matches()) {
            add(parse(m.group(2)), 0, "Gavai iš " + m.group(1));
        } else if ((m = PAID_BY.matcher(text)).matches()) {
            add(parse(m.group(1)), 0, "Gavai iš " + m.group(2));
        } else if ((m = PAID_AWAY.matcher(text)).matches()) {
            add(parse(m.group(1)), 0, "Gauta, kol nebuvai");
        } else if ((m = I_PAID.matcher(text)).matches()) {
            long tax = m.group(3) == null ? 0 : parse(m.group(3));
            add(-(parse(m.group(2)) + tax), tax, "Pervedei " + m.group(1));
        } else if ((m = SOLD_AH.matcher(text)).matches()) {
            add(parse(m.group(3)), 0, m.group(1) + " nupirko " + m.group(2));
        } else if ((m = SOLD_MANY.matcher(text)).matches()) {
            // Įskaitom tik savo pardavimą.
            if (!m.group(1).equalsIgnoreCase(myName)) return false;
            add(parse(m.group(2)), 0, "Pardavei daiktus");
        } else if ((m = I_SOLD.matcher(text)).matches()) {
            add(parse(m.group(2)), 0, "Pardavei " + m.group(1));
        } else if ((m = I_BOUGHT.matcher(text)).matches()) {
            add(-parse(m.group(2)), 0, "Pirkai " + m.group(1));
        } else if ((m = I_LISTED.matcher(text)).matches()) {
            // Įdėjus į /ah pinigai nenueina, tik mokestis.
            if (m.group(3) != null) {
                long tax = parse(m.group(3));
                add(-tax, tax, "Mokestis už " + m.group(1));
            }
        } else if ((m = AWAY_AUCTION.matcher(text)).matches()) {
            add(parse(m.group(1)), 0, "Aukcionas, kol nebuvai");
        } else if ((m = SELL_LINE.matcher(text)).matches()) {
            add(parse(m.group(1)), 0, "Pardavimas (/sell)");
        } else if ((m = BALANCE.matcher(text)).matches()) {
            setBalance(parse(m.group(1)));
        } else {
            // Neįprastus ženklus parodom kodais, kad būtų matyti, kas trukdo.
            StringBuilder shown = new StringBuilder();
            raw.codePoints().forEach(c -> {
                if (c >= 32 && c < 127) shown.appendCodePoint(c);
                else shown.append(String.format("[%04X]", c));
            });
            unknown.addFirst(shown.toString());
            while (unknown.size() > 8) unknown.removeLast();
            return false;
        }
        return true;
    }

    public void add(long amount, long tax, String label) {
        long time = clock.get().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        Entry entry = new Entry(time, amount, tax, label.replace('\t', ' ').replace('\n', ' '));
        entries.add(entry);
        if (hasBalance()) setBalance(balance() + amount);
        try {
            Files.createDirectories(logFile.getParent());
            Files.writeString(logFile, row(entry), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("[DonutPelnas] Nepavyko išsaugoti: " + e);
        }
    }

    public void resetToday() {
        LocalDate today = today();
        entries.removeIf(e -> e.date().equals(today));
        StringBuilder out = new StringBuilder();
        for (Entry e : entries) out.append(row(e));
        try {
            Files.createDirectories(logFile.getParent());
            Files.writeString(logFile, out.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[DonutPelnas] Nepavyko išsaugoti: " + e);
        }
    }

    private static String row(Entry e) {
        return e.time() + "\t" + e.amount() + "\t" + e.tax() + "\t" + e.label() + "\n";
    }

    public LocalDate today() {
        return clock.get().toLocalDate();
    }

    public List<Entry> entries() {
        return entries;
    }

    public List<String> unknownMessages() {
        return new ArrayList<>(unknown);
    }

    /** Sumos nuo "from" iki "to" imtinai. */
    public Totals totals(LocalDate from, LocalDate to) {
        long in = 0, out = 0;
        for (Entry e : entries) {
            LocalDate d = e.date();
            if (d.isBefore(from) || d.isAfter(to)) continue;
            if (e.amount() >= 0) in += e.amount();
            else out -= e.amount();
        }
        return new Totals(in, out);
    }

    /** Šiandienos pelno eiga grafikui; pirmas taškas visada 0. */
    public List<Long> todayCurve() {
        LocalDate today = today();
        List<Long> points = new ArrayList<>();
        long sum = 0;
        points.add(sum);
        for (Entry e : entries) {
            if (!e.date().equals(today)) continue;
            sum += e.amount();
            points.add(sum);
        }
        return points;
    }

    public boolean hasBalance() {
        return settings.getProperty("balansas") != null;
    }

    public long balance() {
        return number("balansas", 0);
    }

    public void setBalance(long cents) {
        set("balansas", Long.toString(cents));
    }

    public long number(String key, long fallback) {
        try {
            return Long.parseLong(settings.getProperty(key, Long.toString(fallback)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean flag(String key, boolean fallback) {
        return Boolean.parseBoolean(settings.getProperty(key, Boolean.toString(fallback)));
    }

    public void set(String key, String value) {
        settings.setProperty(key, value);
        try {
            Files.createDirectories(settingsFile.getParent());
            Path tmp = settingsFile.resolveSibling(settingsFile.getFileName() + ".tmp");
            try (Writer out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                settings.store(out, "Donut Pelnas");
            }
            Files.move(tmp, settingsFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[DonutPelnas] Nepavyko išsaugoti: " + e);
        }
    }

    public static boolean isAmount(String raw) {
        return raw.strip().matches("\\$?[0-9][0-9,]{0,14}(\\.[0-9]{1,3})?[KMBTkmbt]?");
    }

    /** "1,500", "250.50", "7.4M" -> centai. */
    public static long parse(String raw) {
        String s = raw.replace(",", "").replace(" ", "").replace("$", "").toUpperCase(Locale.ROOT);
        long multiplier = 1;
        if (!s.isEmpty()) {
            int index = "KMBT".indexOf(s.charAt(s.length() - 1));
            if (index >= 0) {
                for (int i = 0; i <= index; i++) multiplier *= 1000;
                s = s.substring(0, s.length() - 1);
            }
        }
        return new BigDecimal(s)
                .multiply(BigDecimal.valueOf(multiplier))
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    public static String format(long cents) {
        double value = Math.abs(cents) / 100.0;
        String[] suffixes = {"", "K", "M", "B", "T"};
        int i = 0;
        while (value >= 999.995 && i < suffixes.length - 1) {
            value /= 1000;
            i++;
        }
        String number = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
        return "$" + number + suffixes[i];
    }

    public static String signed(long cents) {
        return (cents > 0 ? "+" : cents < 0 ? "-" : "") + format(cents);
    }
}
