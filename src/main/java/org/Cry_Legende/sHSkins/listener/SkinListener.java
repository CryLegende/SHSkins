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
     * La connexion attend au plus connexion-attente-millisecondes que les textures du joueur soient choisies, puis les pose sur son
     * profil. Au-delà, il entre avec son dernier skin : ni Mojang, ni MineSkin, ni le site ne retiennent une connexion, et le nouveau
     * s'applique en jeu dès qu'il arrive ({@link SkinRefresher#later}).
     */
    @Subscribe(order = PostOrder.LATE)
    public EventTask onGameProfileRequest(GameProfileRequestEvent event) {
        GameProfile originalProfile = event.getGameProfile();
        String playerName = event.getUsername();
        UUID playerUUID = originalProfile.getId();

        Optional<SkinData> currentSkin = getExistingSkin(originalProfile);
        refresher.original(playerName, currentSkin);
        refresher.forgetArriving(playerUUID);

        CompletableFuture<Void> work = inTime(skinService.getSkinData(playerName, playerUUID, currentSkin), playerUUID, currentSkin)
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

    /**
     * Le skin voulu s'il est prêt tout de suite, sinon le dernier enregistré. La base peut être la cause du retard : deux secondes pour
     * elle, puis le joueur entre avec les textures de son profil, retirées si le staff les a refusées.
     */
    private CompletableFuture<Optional<SkinData>> inTime(CompletableFuture<Optional<SkinData>> wanted, UUID playerUUID, Optional<SkinData> current) {
        return wanted.copy().completeOnTimeout(null, config.getLoginWaitMillis(), TimeUnit.MILLISECONDS).thenCompose(ready -> {
            if (ready != null) {
                return CompletableFuture.completedFuture(ready);
            }
            refresher.later(playerUUID, wanted);
            return CompletableFuture.supplyAsync(() -> skinStorage.getSkin(playerUUID)).completeOnTimeout(Optional.empty(), 2, TimeUnit.SECONDS)
                .thenApply(last -> last.or(() -> current.filter(skinStorage::isRefused).map(refused -> SkinData.NONE)));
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
            properties.add(new GameProfile.Property(TEXTURES, skin.value(), skin.signature() == null ? "" : skin.signature()));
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
