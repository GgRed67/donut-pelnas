package lt.donutpelnas;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DonutPelnasClient implements ClientModInitializer {
    static final long DEFAULT_LIMIT = 100_000_000L * 100;
    private static final Pattern PAY = Pattern.compile("(?i)pay (\\S+) (\\S+)\\s*");

    private Tracker tracker;
    private boolean openMenu;
    private String pendingPay = "";
    private long pendingUntil;

    @Override
    public void onInitializeClient() {
        tracker = new Tracker(FabricLoader.getInstance().getConfigDir(), LocalDateTime::now);

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onMessage(message, overlay));
        // Jei kitas modas paslepia žinutę, vis tiek ją suskaičiuojam.
        ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> onMessage(message, overlay));

        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> allow(command));

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("donutpelnas", "hud"), (graphics, delta) -> {
                    if (tracker.flag("hud", true) && onDonut()) Hud.draw(graphics, tracker);
                });

        // Meniu atidaromas kitame tike, kai chato langas jau uždarytas.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (openMenu) {
                openMenu = false;
                client.gui.setScreen(new MenuScreen(tracker));
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("pelnas")
                        .executes(c -> {
                            openMenu = true;
                            return 1;
                        })
                        .then(ClientCommands.literal("pridek")
                                .then(ClientCommands.argument("suma", StringArgumentType.word())
                                        .executes(c -> manual(c.getSource(),
                                                StringArgumentType.getString(c, "suma"), 1))))
                        .then(ClientCommands.literal("atimk")
                                .then(ClientCommands.argument("suma", StringArgumentType.word())
                                        .executes(c -> manual(c.getSource(),
                                                StringArgumentType.getString(c, "suma"), -1))))
                        .then(ClientCommands.literal("zinutes").executes(c -> {
                            var list = tracker.unknownMessages();
                            if (list.isEmpty()) return say(c.getSource(), "Neatpažintų žinučių su $ nebuvo.");
                            for (String line : list) say(c.getSource(), "Neatpažinta: " + line);
                            return 1;
                        }))
        ));
    }

    private void onMessage(Component message, boolean overlay) {
        if (overlay || !onDonut()) return;
        var player = Minecraft.getInstance().player;
        tracker.onMessage(message.getString(), player == null ? "" : player.getGameProfile().name());
    }

    /** Didelį /pay reikia parašyti du kartus per 10 sekundžių. */
    private boolean allow(String command) {
        Matcher m = PAY.matcher(command);
        if (!tracker.flag("tikrinti", true) || !onDonut() || !m.matches() || !Tracker.isAmount(m.group(2))) return true;
        long amount;
        try {
            amount = Tracker.parse(m.group(2));
        } catch (ArithmeticException e) {
            return true;
        }
        if (amount < tracker.number("riba", DEFAULT_LIMIT)) return true;
        String key = command.strip().toLowerCase(Locale.ROOT);
        if (key.equals(pendingPay) && System.currentTimeMillis() < pendingUntil) {
            pendingPay = "";
            return true;
        }
        pendingPay = key;
        pendingUntil = System.currentTimeMillis() + 10_000;
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(Component.literal("[Pelnas] Pervedi " + Tracker.format(amount) + " žaidėjui "
                    + m.group(1) + ". Jei tikrai, per 10 s parašyk tą pačią komandą dar kartą."));
        }
        return false;
    }

    private static boolean onDonut() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("donutsmp");
    }

    private int manual(FabricClientCommandSource source, String raw, int sign) {
        if (!Tracker.isAmount(raw)) return say(source, "Neteisinga suma. Pavyzdys: 500, 10K, 2.5M");
        try {
            tracker.add(sign * Tracker.parse(raw), 0, "Pridėta ranka");
        } catch (ArithmeticException e) {
            return say(source, "Suma per didelė.");
        }
        long net = tracker.totals(tracker.today(), tracker.today()).net();
        return say(source, "Šiandien: " + Tracker.signed(net));
    }

    private static int say(FabricClientCommandSource source, String text) {
        source.sendFeedback(Component.literal("[Pelnas] " + text));
        return 1;
    }
}
