package org.Cry_Legende.sHSkins.listener;

import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.util.GameProfile;
import org.Cry_Legende.sHSkins.config.PluginConfig;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.Cry_Legende.sHSkins.service.SkinRefresher;
import org.Cry_Legende.sHSkins.service.SkinService;
import org.Cry_Legende.sHSkins.storage.SkinStorage;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class SkinListener {

    private static final String TEXTURES = "textures";

    private final Logger logger;
    private final SkinService skinService;
    private final SkinStorage skinStorage;
    private final SkinRefresher refresher;
    private final PluginConfig config;

    public SkinListener(Logger logger, PluginConfig config, SkinService skinService, SkinStorage skinStorage, SkinRefresher refresher) {
        this.config = config;
        this.refresher = refresher;
        this.logger = logger;
        this.skinService = skinService;
        this.skinStorage = skinStorage;
    }

    /**
     * La connexion attend que les textures du joueur soient choisies, puis les pose sur son profil. Au bout de
     * connexion-attente-secondes, il entre avec son dernier skin : ni Mojang, ni MineSkin, ni le site ne retiennent une connexion. Le skin
     * demandé continue de se préparer, il sert à la connexion suivante.
     */
    @Subscribe(order = PostOrder.LATE)
    public EventTask onGameProfileRequest(GameProfileRequestEvent event) {
        GameProfile originalProfile = event.getGameProfile();
        String playerName = event.getUsername();
        UUID playerUUID = originalProfile.getId();

        Optional<SkinData> currentSkin = getExistingSkin(originalProfile);
        refresher.original(playerName, currentSkin);

        CompletableFuture<Void> work = inTime(skinService.getSkinData(playerName, playerUUID, currentSkin), playerName, playerUUID)
            .thenAccept(targetSkinOptional -> {
                // Skin que le joueur aura sur le reseau : celui choisi, sinon celui du profil (connexion premium).
                // Enregistre a chaque connexion : c'est lui que les serveurs affichent quand le joueur est hors ligne.
                Optional<SkinData> applied = targetSkinOptional.or(() -> currentSkin);
                applied.ifPresent(skin -> skinStorage.saveSkin(playerUUID, playerName, skin));

                if (targetSkinOptional.isEmpty()) {
                    return;
                }
                SkinData targetSkin = targetSkinOptional.get();

                if (currentSkin.isPresent() && currentSkin.get().equals(targetSkin)) {
                    return;
                }

                event.setGameProfile(withTextures(event.getGameProfile(), targetSkin));
            })
            .exceptionally(throwable -> {
                logger.error("Erreur asynchrone lors du processus de skin pour " + playerName, throwable);
                return null;
            });

        return EventTask.resumeWhenComplete(work);
    }

    private CompletableFuture<Optional<SkinData>> inTime(CompletableFuture<Optional<SkinData>> choice, String playerName, UUID playerUUID) {
        int seconds = config.getLoginWaitSeconds();
        return choice.orTimeout(seconds, TimeUnit.SECONDS).exceptionallyCompose(error -> {
            if (!(error instanceof TimeoutException)) {
                return CompletableFuture.failedFuture(error);
            }
            logger.info("Skin de {} : pas prêt en {} s (le site, Mojang ou MineSkin ne répond pas), il entre avec le dernier enregistré.", playerName, seconds);
            // La base peut etre la cause : quelques secondes pour elle, puis le joueur entre avec les textures de son profil
            return CompletableFuture.supplyAsync(() -> skinStorage.getSkin(playerUUID))
                .completeOnTimeout(Optional.empty(), 5, TimeUnit.SECONDS);
        });
    }

    /**
     * Remplace la propriete "textures" en conservant les autres proprietes du profil.
     */
    private static GameProfile withTextures(GameProfile profile, SkinData skin) {
        List<GameProfile.Property> properties = new ArrayList<>();
        for (GameProfile.Property property : profile.getProperties()) {
            if (!TEXTURES.equals(property.getName())) {
                properties.add(property);
            }
        }
        if (!skin.none()) {
            properties.add(new GameProfile.Property(TEXTURES, skin.value(), skin.signature()));
        }
        return profile.withProperties(properties);
    }

    private Optional<SkinData> getExistingSkin(GameProfile profile) {
        for (GameProfile.Property property : profile.getProperties()) {
            if (TEXTURES.equals(property.getName())) {
                return Optional.of(new SkinData(property.getValue(), property.getSignature()));
            }
        }
        return Optional.empty();
    }
}
