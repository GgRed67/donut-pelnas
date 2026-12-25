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
import java.time.LocalDate;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Skaito mokėjimų žinutes ir saugo dienos sumas. Sumos laikomos centais. */
public final class Tracker {
    // Žaidėjo vardas; Bedrock vardai prasideda tašku.
    private static final String NAME = "\\.?[A-Za-z0-9_]{1,20}";
    private static final String AMOUNT = "\\$\\s?([0-9][0-9,]*(?:\\.[0-9]+)?\\s?[KMBTkmbt]?)";
    private static final String END = "[.!]?";

    // Visa eilutė turi sutapti, todėl kito žaidėjo chate parašytas tekstas neįskaitomas.
    private static final Pattern RECEIVED = Pattern.compile(NAME + " (?:has )?paid you " + AMOUNT + END);
    private static final Pattern RECEIVED_BY = Pattern.compile("You were paid " + AMOUNT + " by " + NAME + END);
    private static final Pattern RECEIVED_AWAY = Pattern.compile("You were paid " + AMOUNT + " while you were away" + END);
    private static final Pattern SENT = Pattern.compile(
            "You (?:have )?paid " + NAME + " " + AMOUNT + "(?: \\(\\+\\s?" + AMOUNT + " tax\\))?" + END);

    private final Path file;
    private final Supplier<LocalDate> today;
    private final Properties data = new Properties();

    public Tracker(Path file, Supplier<LocalDate> today) {
        this.file = file;
        this.today = today;
        if (Files.exists(file)) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                data.load(in);
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("[DonutPelnas] Nepavyko perskaityti " + file + ": " + e);
            }
        }
    }

    /** Grąžina true, jei žinutė buvo mokėjimas ir buvo įskaityta. */
    public boolean onMessage(String message) {
        String text = message.replaceAll("§.", "").strip();
        Matcher m;
        if ((m = RECEIVED.matcher(text)).matches()
                || (m = RECEIVED_BY.matcher(text)).matches()
                || (m = RECEIVED_AWAY.matcher(text)).matches()) {
            add(parse(m.group(1)));
            return true;
        }
        if ((m = SENT.matcher(text)).matches()) {
            long total = parse(m.group(1));
            if (m.group(2) != null) total += parse(m.group(2));
            add(-total);
            return true;
        }
        return false;
    }

    /** Teigiama suma eina į "gauta", neigiama į "prarasta". */
    public void add(long cents) {
        String key = today.get() + (cents >= 0 ? ".gauta" : ".prarasta");
        data.setProperty(key, Long.toString(read(key) + Math.abs(cents)));
        save();
    }

    public long gained(LocalDate day) {
        return read(day + ".gauta");
    }

    public long lost(LocalDate day) {
        return read(day + ".prarasta");
    }

    public LocalDate today() {
        return today.get();
    }

    public void resetToday() {
        data.remove(today.get() + ".gauta");
        data.remove(today.get() + ".prarasta");
        save();
    }

    public String setting(String key, String fallback) {
        return data.getProperty(key, fallback);
    }

    public void set(String key, String value) {
        data.setProperty(key, value);
        save();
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

    private long read(String key) {
        try {
            return Long.parseLong(data.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                data.store(out, "Donut Pelnas");
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[DonutPelnas] Nepavyko išsaugoti " + file + ": " + e);
        }
    }
}
