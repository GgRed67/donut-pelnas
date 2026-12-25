package lt.donutpelnas;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.time.LocalDate;
import java.util.Locale;

public final class DonutPelnasClient implements ClientModInitializer {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREEN = 0xFF55FF55;
    private static final int RED = 0xFFFF5555;
    private static final int GOLD = 0xFFFFAA00;

    private Tracker tracker;

    @Override
    public void onInitializeClient() {
        tracker = new Tracker(FabricLoader.getInstance().getConfigDir().resolve("donutpelnas.properties"),
                LocalDate::now);

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onMessage(message, overlay));
        // Jei kitas modas paslepia mokėjimo žinutę, vis tiek ją suskaičiuojam.
        ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> onMessage(message, overlay));

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("donutpelnas", "hud"), this::draw);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("pelnas")
                        .executes(c -> {
                            LocalDate day = tracker.today();
                            return say(c.getSource(), "Šiandien: " + summary(day));
                        })
                        .then(ClientCommands.literal("hud").executes(c -> {
                            boolean show = !hudOn();
                            tracker.set("hud", Boolean.toString(show));
                            return say(c.getSource(), show ? "Lentelė įjungta." : "Lentelė išjungta.");
                        }))
                        .then(ClientCommands.literal("kampas").executes(c -> {
                            tracker.set("kampas", Integer.toString((corner() + 1) % 4));
                            return say(c.getSource(), "Lentelė perkelta.");
                        }))
                        .then(ClientCommands.literal("reset").executes(c -> {
                            tracker.resetToday();
                            return say(c.getSource(), "Šios dienos skaičiai išvalyti.");
                        }))
                        .then(ClientCommands.literal("istorija").executes(c -> {
                            for (int i = 0; i < 7; i++) {
                                LocalDate day = tracker.today().minusDays(i);
                                say(c.getSource(), day + ": " + summary(day));
                            }
                            return 1;
                        }))
                        .then(ClientCommands.literal("pridek")
                                .then(ClientCommands.argument("suma", StringArgumentType.word())
                                        .executes(c -> manual(c.getSource(),
                                                StringArgumentType.getString(c, "suma"), 1))))
                        .then(ClientCommands.literal("atimk")
                                .then(ClientCommands.argument("suma", StringArgumentType.word())
                                        .executes(c -> manual(c.getSource(),
                                                StringArgumentType.getString(c, "suma"), -1))))
        ));
    }

    private void onMessage(Component message, boolean overlay) {
        if (!overlay && onDonut()) {
            tracker.onMessage(message.getString());
        }
    }

    private static boolean onDonut() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("donutsmp");
    }

    private int manual(FabricClientCommandSource source, String raw, int sign) {
        if (!raw.matches("[0-9][0-9,]{0,14}(\\.[0-9]{1,3})?[KMBTkmbt]?")) {
            return say(source, "Neteisinga suma. Pavyzdys: 500, 10K, 2.5M");
        }
        try {
            tracker.add(sign * Tracker.parse(raw));
        } catch (ArithmeticException e) {
            return say(source, "Suma per didelė.");
        }
        return say(source, "Šiandien: " + summary(tracker.today()));
    }

    private String summary(LocalDate day) {
        long gained = tracker.gained(day);
        long lost = tracker.lost(day);
        return "gauta " + Tracker.format(gained) + ", prarasta " + Tracker.format(lost)
                + ", iš viso " + Tracker.signed(gained - lost);
    }

    private static int say(FabricClientCommandSource source, String text) {
        source.sendFeedback(Component.literal("[Pelnas] " + text));
        return 1;
    }

    private boolean hudOn() {
        return Boolean.parseBoolean(tracker.setting("hud", "true"));
    }

    /** 0 = viršus kairėje, 1 = viršus dešinėje, 2 = apačia dešinėje, 3 = apačia kairėje. */
    private int corner() {
        try {
            return Math.floorMod(Integer.parseInt(tracker.setting("kampas", "0")), 4);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (!hudOn() || !onDonut()) return;

        long gained = tracker.gained(tracker.today());
        long lost = tracker.lost(tracker.today());
        long net = gained - lost;
        String[] lines = {
                "ŠIANDIEN",
                "Gauta: +" + Tracker.format(gained),
                "Prarasta: -" + Tracker.format(lost),
                "Iš viso: " + Tracker.signed(net)
        };
        int[] colors = {GOLD, GREEN, RED, net > 0 ? GREEN : net < 0 ? RED : WHITE};

        var font = Minecraft.getInstance().font;
        int width = 0;
        for (String line : lines) width = Math.max(width, font.width(line));
        width += 8;
        int height = lines.length * 10 + 6;

        int corner = corner();
        int x = corner == 1 || corner == 2 ? graphics.guiWidth() - width - 4 : 4;
        int y = corner >= 2 ? graphics.guiHeight() - height - 4 : 4;

        graphics.fill(x, y, x + width, y + height, 0x90000000);
        for (int i = 0; i < lines.length; i++) {
            graphics.text(font, lines[i], x + 4, y + 4 + i * 10, colors[i], true);
        }
    }
}
