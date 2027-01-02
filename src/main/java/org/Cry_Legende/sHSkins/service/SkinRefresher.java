package org.Cry_Legende.sHSkins.service;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.util.GameProfile;
import org.Cry_Legende.sHSkins.SHSkins;
import org.Cry_Legende.sHSkins.config.Messages;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.Cry_Legende.sHSkins.storage.SkinStorage;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Le skin d'un joueur deja connecte : /skin le relit sur le site et le serveur de jeu l'applique ; /shskins remove et
 * allow le retirent ou le rendent.
 */
public final class SkinRefresher {

    /** Proxy vers serveur : les textures a appliquer. Serveur vers proxy : un octet, le resultat. */
    public static final String CHANNEL = "shskins:apply";
    public static final int APPLIED = 0;
    public static final int RIDING = 1;
    public static final int BUSY = 2;
    /** Aucun serveur n'a repondu : SHSkins n'y est pas installe. */
    private static final int NO_ANSWER = -1;
    private static final long ANSWER_SECONDS = 3;
    /**
     * Un skin arrive apres son joueur se repropose chaque seconde, le temps que le joueur finisse d'entrer, puis toutes
     * les 10 secondes (menu ouvert, monture) pendant 5 minutes ; ensuite il attend son prochain serveur.
     */
    private static final int QUICK_TRIES = 20;
    private static final int TRIES = QUICK_TRIES + 28;
    private static final long SLOW_SECONDS = 10;

    private static final MinecraftChannelIdentifier IDENTIFIER = MinecraftChannelIdentifier.from(CHANNEL);
    private static final String TEXTURES = "textures";

    private final SHSkins plugin;
    private final ProxyServer proxy;
    private final Logger logger;
    private final Messages messages;
    private final SkinService service;
    private final SkinStorage storage;

    /** Textures de connexion des comptes officiels : le point de depart de chaque nouveau choix. */
    private final Map<String, SkinData> originals = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastCommand = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<Integer>> waiting = new ConcurrentHashMap<>();
    /** Skins demandes a la connexion et pas encore portes par leur joueur. */
    private final Map<UUID, CompletableFuture<Optional<SkinData>>> arriving = new ConcurrentHashMap<>();

    public SkinRefresher(SHSkins plugin, ProxyServer proxy, Logger logger, Messages messages, SkinService service,
                         SkinStorage storage) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.logger = logger;
        this.messages = messages;
        this.service = service;
        this.storage = storage;
        proxy.getChannelRegistrar().register(IDENTIFIER);
    }

    public void original(String playerName, Optional<SkinData> textures) {
        String key = playerName.toLowerCase(Locale.ROOT);
        textures.ifPresentOrElse(skin -> originals.put(key, skin), () -> originals.remove(key));
    }

    private Optional<SkinData> original(Player player) {
        return Optional.ofNullable(originals.get(player.getUsername().toLowerCase(Locale.ROOT)));
    }

    /** /skin : applique tout de suite le choix fait sur le site. */
    public void command(Player player) {
        long now = System.currentTimeMillis();
        long cooldown = plugin.getPluginConfig().getSkinCooldownSeconds() * 1000L;
        Long last = lastCommand.get(player.getUniqueId());
        if (last != null && now - last < cooldown) {
            send(player, "skin-wait", "seconds", String.valueOf((last + cooldown - now + 999) / 1000));
            return;
        }
        lastCommand.put(player.getUniqueId(), now);
        service.choose(player.getUsername(), player.getUniqueId(), original(player), true)
            .whenComplete((choice, error) -> {
                if (error != null) {
                    logger.warn("/skin de {} impossible : {}", player.getUsername(), error.toString());
                    send(player, "skin-failed");
                    return;
                }
                switch (choice.outcome()) {
                    case SITE_DOWN -> send(player, "skin-unreachable");
                    case FAILED -> send(player, "skin-failed");
                    case CHOSEN -> {
                        if (choice.refusedImage()) {
                            send(player, "skin-refused");
                        }
                        Optional<SkinData> target = choice.skin().or(() -> original(player));
                        if (target.orElse(SkinData.NONE).sameLook(worn(player))) {
                            if (!choice.refusedImage()) {
                                send(player, "skin-already");
                                send(player, "skin-command");
                            }
                            return;
                        }
                        apply(player, target.orElse(SkinData.NONE)).thenAccept(result -> send(player, switch (result) {
                            case APPLIED -> "skin-applied";
                            case RIDING -> "skin-riding";
                            case BUSY -> "skin-busy";
                            default -> "skin-later";
                        }));
                    }
                }
            });
    }

    private static SkinData worn(Player player) {
        for (GameProfile.Property property : player.getGameProfileProperties()) {
            if (TEXTURES.equals(property.getName())) {
                return new SkinData(property.getValue(), property.getSignature());
            }
        }
        return SkinData.NONE;
    }

    /** Le joueur entre sans attendre ce skin : il lui sera mis en jeu des qu'il est pret. */
    public void later(UUID id, CompletableFuture<Optional<SkinData>> wanted) {
        arriving.put(id, wanted);
        wanted.whenComplete((skin, error) -> proxy.getPlayer(id).ifPresentOrElse(this::wearArrived,
            // encore en train d'entrer : son premier serveur s'en charge (onServerPostConnect) ; reparti : plus personne
            () -> proxy.getScheduler().buildTask(plugin, () -> arriving.remove(id, wanted)).delay(1, TimeUnit.MINUTES).schedule()));
    }

    public void forgetArriving(UUID id) {
        arriving.remove(id);
    }

    /** Met au joueur le skin qui vient d'arriver, s'il change quelque chose. */
    private void wearArrived(Player player) {
        CompletableFuture<Optional<SkinData>> wanted = arriving.get(player.getUniqueId());
        if (wanted == null || !wanted.isDone() || !arriving.remove(player.getUniqueId(), wanted)
            || wanted.isCompletedExceptionally()) {
            return;
        }
        SkinData skin = wanted.join().or(() -> original(player)).orElse(null);
        if (skin == null || skin.sameLook(worn(player))) {
            return;
        }
        // d'abord sur le proxy : un serveur rejoint a partir de maintenant recoit le bon skin
        keep(player, skin);
        logger.info("Skin de {} arrive apres lui : applique en jeu.", player.getUsername());
        offer(player, skin, 0);
    }

    /**
     * Propose le skin au serveur du joueur jusqu'a ce qu'il le porte. Pas de reponse : ce serveur n'a pas SHSkins, ou le joueur est entre
     * deux serveurs et le suivant a deja recu l'ancien skin.
     */
    private void offer(Player player, SkinData skin, int tried) {
        if (tried >= TRIES || !player.isActive() || !skin.sameLook(worn(player))) {
            return;
        }
        // un /skin qui attend sa reponse n'est pas interrompu
        CompletableFuture<Integer> answer = waiting.containsKey(player.getUniqueId()) ? CompletableFuture.completedFuture(BUSY) : ask(player, skin, true);
        answer.thenAccept(result -> {
            if (result != APPLIED) {
                proxy.getScheduler().buildTask(plugin, () -> offer(player, skin, tried + 1))
                    .delay(tried < QUICK_TRIES ? 1 : SLOW_SECONDS, TimeUnit.SECONDS).schedule();
            }
        });
    }

    /** Demande au serveur du joueur d'appliquer ces textures, puis les garde sur le proxy et en base. */
    private CompletableFuture<Integer> apply(Player player, SkinData skin) {
        // choisi ou retire a l'instant : le skin demande a la connexion et pas encore arrive ne le remplacera pas
        forgetArriving(player.getUniqueId());
        return ask(player, skin, false).thenApply(result -> {
            if (result == APPLIED || result == NO_ANSWER) {
                keep(player, skin);
            }
            return result;
        });
    }

    /** Le proxy transmet ce profil au serveur suivant : le skin y reste. */
    private void keep(Player player, SkinData skin) {
        List<GameProfile.Property> properties = new ArrayList<>();
        for (GameProfile.Property property : player.getGameProfileProperties()) {
            if (!TEXTURES.equals(property.getName())) {
                properties.add(property);
            }
        }
        if (!skin.none()) {
            properties.add(new GameProfile.Property(TEXTURES, skin.value(), skin.signature() == null ? "" : skin.signature()));
        }
        player.setGameProfileProperties(properties);
        storage.saveSkin(player.getUniqueId(), player.getUsername(), skin);
    }

    /** @param gentle le joueur n'a rien demande : le serveur attend qu'il n'ait ni menu ouvert ni ailes deployees */
    private CompletableFuture<Integer> ask(Player player, SkinData skin, boolean gentle) {
        CompletableFuture<Integer> answer = new CompletableFuture<>();
        CompletableFuture<Integer> previous = waiting.put(player.getUniqueId(), answer);
        if (previous != null) {
            previous.complete(BUSY);
        }
        ServerConnection server = player.getCurrentServer().orElse(null);
        if (server == null || !server.sendPluginMessage(IDENTIFIER, payload(skin, gentle))) {
            answer.complete(NO_ANSWER);
        }
        return answer.completeOnTimeout(NO_ANSWER, ANSWER_SECONDS, TimeUnit.SECONDS).thenApply(result -> {
            waiting.remove(player.getUniqueId(), answer);
            return result;
        });
    }

    private static byte[] payload(SkinData skin, boolean gentle) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeUTF(skin.none() ? "" : skin.value());
            out.writeUTF(skin.signature() == null ? "" : skin.signature());
            out.writeBoolean(gentle);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Reponse du serveur de jeu. Un client n'a jamais a parler sur ce canal : rien n'en est transmis. */
    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!IDENTIFIER.equals(event.getIdentifier())) {
            return;
        }
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if (event.getSource() instanceof ServerConnection server && event.getData().length == 1) {
            CompletableFuture<Integer> answer = waiting.get(server.getPlayer().getUniqueId());
            if (answer != null) {
                answer.complete((int) event.getData()[0]);
            }
        }
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        // sur le serveur de connexion, le mot de passe n'est pas encore donné : l'avis attend le suivant
        event.getPlayer().getCurrentServer().map(s -> s.getServerInfo().getName().toLowerCase(Locale.ROOT))
            .filter(s -> !plugin.getPluginConfig().getLoginServers().contains(s)).ifPresent(s -> warn(event.getPlayer()));
        wearArrived(event.getPlayer());
    }

    private void warn(Player player) {
        if (storage.takeWarning(player.getUsername())) {
            send(player, "skin-removed");
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (event.getLoginStatus() == DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN) {
            originals.remove(event.getPlayer().getUsername().toLowerCase(Locale.ROOT));
            lastCommand.remove(id);
            waiting.remove(id);
            arriving.remove(id);
        }
    }

    /** /shskins remove : refuse le skin de ce joueur et lui rend celui de son compte Minecraft. */
    public void remove(String name, String by, java.util.function.BiConsumer<String, String> reply) {
        Player online = proxy.getPlayer(name).orElse(null);
        String player = online != null ? online.getUsername() : name;
        lookup(online, player).thenCompose(uuid -> service.refusalHashes(player, uuid).thenCompose(hashes -> {
            if (hashes.isEmpty()) {
                reply.accept("remove-none", player);
                return CompletableFuture.completedFuture(null);
            }
            try {
                storage.refuse(hashes, uuid, player, by);
            } catch (SQLException e) {
                return CompletableFuture.failedFuture(e);
            }
            logger.info("{} a retire le skin de {} ({})", by, player, String.join(", ", hashes));
            reply.accept("remove-ok", player);
            return restore(online, player, uuid);
        })).exceptionally(error -> {
            logger.warn("/shskins remove {} impossible : {}", player, error.toString());
            reply.accept("remove-error", player);
            return null;
        });
    }

    /** /shskins allow : leve le refus et remet le skin choisi sur le site. */
    public void allow(String name, String by, java.util.function.BiConsumer<String, String> reply) {
        Player online = proxy.getPlayer(name).orElse(null);
        String player = online != null ? online.getUsername() : name;
        lookup(online, player).thenCompose(uuid -> {
            try {
                if (storage.allow(player, by) == 0) {
                    reply.accept("allow-none", player);
                    return CompletableFuture.completedFuture(null);
                }
            } catch (SQLException e) {
                return CompletableFuture.failedFuture(e);
            }
            logger.info("{} a rendu son skin a {}", by, player);
            reply.accept("allow-ok", player);
            return restore(online, player, uuid);
        }).exceptionally(error -> {
            logger.warn("/shskins allow {} impossible : {}", player, error.toString());
            reply.accept("remove-error", player);
            return null;
        });
    }

    /** Le skin voulu apres un retrait ou un retour : applique s'il est connecte, sinon enregistre pour les tetes. */
    private CompletableFuture<Void> restore(Player online, String name, UUID uuid) {
        Optional<SkinData> original = online == null ? Optional.empty() : original(online);
        return service.choose(name, uuid, original, false).thenCompose(choice -> {
            Optional<SkinData> target = choice.skin().or(() -> original);
            if (online != null && online.isActive()) {
                warn(online);
                return apply(online, target.orElse(SkinData.NONE)).thenAccept(result -> {
                });
            }
            storage.saveSkin(uuid, name, target.orElse(SkinData.NONE));
            return CompletableFuture.completedFuture(null);
        });
    }

    private CompletableFuture<UUID> lookup(Player online, String name) {
        if (online != null) {
            return CompletableFuture.completedFuture(online.getUniqueId());
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                return storage.findUuid(name).orElseGet(() -> UUID.nameUUIDFromBytes(
                    ("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void send(Player player, String key, String... pairs) {
        var message = messages.component(key, pairs);
        if (message != null) {
            player.sendMessage(message);
        }
    }

    /** Noms connectes, pour la touche Tab de /shskins. */
    public Set<String> onlineNames() {
        return proxy.getAllPlayers().stream().map(Player::getUsername)
            .collect(java.util.stream.Collectors.toCollection(() -> new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER)));
    }
}
