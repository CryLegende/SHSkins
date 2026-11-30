package org.Cry_Legende.sHSkins.storage;

import org.Cry_Legende.sHSkins.model.SkinData;
import org.slf4j.Logger;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Skins et reponses de Mojang du proxy, dans MariaDB ({@link SkinDatabase}). Les lectures sont faites pendant la
 * connexion (deja hors du thread du proxy) ; les ecritures passent par un thread dedie pour ne jamais la retarder.
 * Une base injoignable n'empeche pas les connexions : le joueur recoit son skin du site ou de Mojang, seul le
 * repli sur le dernier skin enregistre manque.
 */
public class SkinStorage {

    private final Logger logger;
    private final SkinDatabase database;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "SHSkins-DB");
        thread.setDaemon(true);
        return thread;
    });

    public SkinStorage(SkinDatabase database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    /** Dernier skin applique a ce joueur. */
    public Optional<SkinData> getSkin(UUID playerUUID) {
        try {
            return database.findSkin(playerUUID).map(SkinDatabase.StoredSkin::skin);
        } catch (SQLException e) {
            logger.warn("Lecture du skin de {} impossible : {}", playerUUID, e.getMessage());
            return Optional.empty();
        }
    }

    /** Enregistre le skin applique a la connexion d'un joueur. */
    public void saveSkin(UUID playerUUID, String playerName, SkinData skin) {
        long now = System.currentTimeMillis();
        writer.execute(() -> {
            try {
                database.saveSkin(playerUUID, playerName, skin, now);
            } catch (SQLException e) {
                logger.warn("Skin de {} non enregistre : {}", playerName, e.getMessage());
            }
        });
    }

    /** Derniere reponse de Mojang enregistree pour ce joueur, si elle existe. */
    public Optional<SkinDatabase.AccountEntry> getAccount(UUID playerUUID) {
        try {
            return database.findAccount(playerUUID);
        } catch (SQLException e) {
            logger.warn("Lecture du compte Mojang de {} impossible : {}", playerUUID, e.getMessage());
            return Optional.empty();
        }
    }

    /** Enregistre la reponse de Mojang (textures du compte ou absence de compte). */
    public void saveAccount(UUID playerUUID, Optional<SkinData> account) {
        long now = System.currentTimeMillis();
        SkinDatabase.AccountEntry entry = account
            .map(skin -> new SkinDatabase.AccountEntry(true, skin.value(), skin.signature(), now))
            .orElseGet(() -> new SkinDatabase.AccountEntry(false, null, null, now));
        writer.execute(() -> {
            try {
                database.saveAccount(playerUUID, entry);
            } catch (SQLException e) {
                logger.warn("Compte Mojang de {} non enregistre : {}", playerUUID, e.getMessage());
            }
        });
    }

    /** Termine les ecritures en attente (arret du proxy). */
    public void shutdown() {
        writer.shutdown();
        try {
            writer.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        database.close();
    }
}
