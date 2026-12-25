package org.Cry_Legende.sHSkins.service;

import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelRegistrar;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.scheduler.Scheduler;
import com.velocitypowered.api.util.GameProfile;
import org.Cry_Legende.sHSkins.config.PluginConfig;
import org.Cry_Legende.sHSkins.listener.SkinListener;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.Cry_Legende.sHSkins.storage.SkinStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.helpers.NOPLogger;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Un skin qui arrive après son joueur : personne ne l'attend, et le joueur finit toujours par le porter. */
class LateSkinTest {

    private static final String NAME = "Alex_264";
    private static final UUID ID = UUID.nameUUIDFromBytes(("OfflinePlayer:" + NAME).getBytes(StandardCharsets.UTF_8));
    private static final Logger LOG = NOPLogger.NOP_LOGGER;
    private static final SkinData OLD = skin("a"), NEW = skin("b");

    @TempDir
    Path folder;

    private final List<Runnable> planned = new ArrayList<>();
    private int asked;
    private List<GameProfile.Property> profile = List.of(new GameProfile.Property("textures", OLD.value(), "sig"));
    private ServerConnection server;

    private final Player player = fake(Player.class, (method, args) -> switch (method) {
        case "getUniqueId" -> ID;
        case "getUsername" -> NAME;
        case "getGameProfileProperties" -> profile;
        case "setGameProfileProperties" -> {
            @SuppressWarnings("unchecked") List<GameProfile.Property> next = (List<GameProfile.Property>) args[0];
            profile = next;
            yield null;
        }
        case "getCurrentServer" -> Optional.ofNullable(server);
        case "isActive" -> true;
        default -> throw new UnsupportedOperationException(method);
    });
    private final ServerConnection opale = fake(ServerConnection.class, (method, args) -> switch (method) {
        case "getPlayer" -> player;
        case "sendPluginMessage" -> {
            asked++;
            yield true;
        }
        default -> throw new UnsupportedOperationException(method);
    });
    private final Store store = new Store();
    private final Choices choices = new Choices(store);
    private final SkinRefresher refresher = new SkinRefresher(null, proxy(), LOG, null, choices, store);

    @Test
    void entreDeuxServeursIlSeMetSurLeSuivant() {
        CompletableFuture<Optional<SkinData>> wanted = new CompletableFuture<>();
        refresher.later(ID, wanted);
        // l'ancien serveur est quitté, le nouveau n'a pas fini d'accueillir le joueur : il a déjà reçu l'ancien skin
        server = null;
        wanted.complete(Optional.of(NEW));
        assertEquals(NEW.value(), worn(), "le proxy le retient pour les serveurs suivants");
        server = opale;
        secondLater();
        assertEquals(1, asked, "proposé au serveur où le joueur vient d'arriver");
        answer(SkinRefresher.BUSY);
        secondLater();
        assertEquals(2, asked, "occupé : reproposé");
        answer(SkinRefresher.APPLIED);
        secondLater();
        assertEquals(2, asked, "porté : plus rien à demander");
    }

    @Test
    void unServiceLentFaitEntrerAvecLeDernierSkin() throws Exception {
        store.last = Optional.of(OLD);
        assertEquals(OLD.value(), enter());
        server = opale;
        choices.wanted.complete(Optional.of(NEW));
        assertEquals(NEW.value(), worn());
        assertEquals(1, asked);
    }

    /** Les textures du profil d'un joueur qui se connecte pendant que le site ne répond pas. */
    private String enter() throws Exception {
        GameProfileRequestEvent event = new GameProfileRequestEvent(fake(InboundConnection.class, (method, args) -> null), new GameProfile(ID, NAME, List.of()), false);
        CompletableFuture<Void> entered = new CompletableFuture<>();
        long start = System.nanoTime();
        new SkinListener(LOG, new PluginConfig(folder, LOG), choices, store, refresher).onGameProfileRequest(event).execute(new Continuation() {
            @Override
            public void resume() {
                entered.complete(null);
            }

            @Override
            public void resumeWithException(Throwable exception) {
                entered.completeExceptionally(exception);
            }
        });
        entered.get(5, TimeUnit.SECONDS);
        assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(2), "personne n'attend son skin");
        return textures(event.getGameProfile().getProperties());
    }

    private String worn() {
        return textures(profile);
    }

    private static String textures(List<GameProfile.Property> properties) {
        return properties.stream().filter(property -> property.getName().equals("textures")).map(GameProfile.Property::getValue).findFirst().orElse("");
    }

    private void secondLater() {
        List<Runnable> due = List.copyOf(planned);
        planned.clear();
        due.forEach(Runnable::run);
    }

    private void answer(int result) {
        refresher.onPluginMessage(new PluginMessageEvent(opale, player, MinecraftChannelIdentifier.from(SkinRefresher.CHANNEL), new byte[]{(byte) result}));
    }

    private static SkinData skin(String letter) {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + letter.repeat(64) + "\"}}}";
        return new SkinData(Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)), "sig");
    }

    /** La base : un dernier skin. */
    private static final class Store extends SkinStorage {
        private Optional<SkinData> last = Optional.empty();

        private Store() {
            super(null, LOG);
        }

        @Override
        public Optional<SkinData> getSkin(UUID playerUUID) {
            return last;
        }

        @Override
        public void saveSkin(UUID playerUUID, String playerName, SkinData skin) {
        }
    }

    /** Le site : un choix qui tarde. */
    private static final class Choices extends SkinService {
        private final CompletableFuture<Optional<SkinData>> wanted = new CompletableFuture<>();

        private Choices(SkinStorage storage) {
            super(LOG, null, storage, null, null, null);
        }

        @Override
        public CompletableFuture<Optional<SkinData>> getSkinData(String playerName, UUID playerUUID, Optional<SkinData> current) {
            return wanted;
        }
    }

    private ProxyServer proxy() {
        Scheduler.TaskBuilder[] builder = new Scheduler.TaskBuilder[1];
        Runnable[] task = new Runnable[1];
        builder[0] = fake(Scheduler.TaskBuilder.class, (method, args) -> {
            if (method.equals("schedule")) {
                planned.add(task[0]);
                return null;
            }
            return builder[0];
        });
        Scheduler scheduler = fake(Scheduler.class, (method, args) -> {
            task[0] = (Runnable) args[1];
            return builder[0];
        });
        ChannelRegistrar channels = fake(ChannelRegistrar.class, (method, args) -> null);
        return fake(ProxyServer.class, (method, args) -> switch (method) {
            case "getPlayer" -> Optional.of(player);
            case "getScheduler" -> scheduler;
            case "getChannelRegistrar" -> channels;
            default -> throw new UnsupportedOperationException(method);
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> T fake(Class<T> type, BiFunction<String, Object[], Object> answers) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(self);
            case "equals" -> self == args[0];
            case "toString" -> type.getSimpleName();
            default -> method.isDefault() ? InvocationHandler.invokeDefault(self, method, args) : answers.apply(method.getName(), args);
        });
    }
}
