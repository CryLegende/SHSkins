package org.Cry_Legende.sHSkins.storage;

import org.Cry_Legende.sHSkins.model.Reason;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.slf4j.Logger;

import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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

    /** Empreintes refusees par le staff, gardees en memoire : aucune connexion ne les attend. */
    private final Set<String> refused = ConcurrentHashMap.newKeySet();
    /** Pseudos (minuscules) dont le skin a ete retire et qui ne le savent pas encore. */
    private final Set<String> toWarn = ConcurrentHashMap.newKeySet();
    private boolean refusalsFailing;

    public SkinStorage(SkinDatabase database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    /** Reglages de la base relus : un changement s'applique tout de suite. */
    public void use(SkinDatabase.Settings settings) {
        database.use(settings);
    }

    /** Relit la table des refus (au demarrage puis regulierement). Sans reponse, ce qui est connu reste. */
    public synchronized void loadRefusals() {
        try {
            Set<String> hashes = new HashSet<>();
            Set<String> names = new HashSet<>();
            for (SkinDatabase.Refusal refusal : database.refusals()) {
                hashes.add(refusal.hash());
                if (!refusal.warned()) {
                    names.add(refusal.name().toLowerCase(Locale.ROOT));
                }
            }
            refused.addAll(hashes);
            refused.retainAll(hashes);
            toWarn.addAll(names);
            toWarn.retainAll(names);
            refusalsFailing = false;
        } catch (SQLException e) {
            if (!refusalsFailing) {
                refusalsFailing = true;
                logger.warn("Table des skins refuses illisible (schema.sql du depot) : {}", Reason.of(e));
            }
        }
    }

    public boolean isRefused(String hash) {
        return hash != null && refused.contains(hash);
    }

    public boolean isRefused(SkinData skin) {
        return !refused.isEmpty() && skin.refusalKey().map(refused::contains).orElse(false);
    }

    /** Refuse des empreintes. Bloquant. */
    public void refuse(Set<String> hashes, UUID uuid, String name, String by) throws SQLException {
        for (String hash : hashes) {
            database.refuse(hash, uuid, name, by);
            refused.add(hash);
        }
        toWarn.add(name.toLowerCase(Locale.ROOT));
    }

    /** Leve les refus d'un joueur. Bloquant. @return nombre d'empreintes rendues */
    public int allow(String name, String by) throws SQLException {
        int count = database.allow(name, by);
        toWarn.remove(name.toLowerCase(Locale.ROOT));
        loadRefusals();
        return count;
    }

    /** Vrai une seule fois par retrait : le joueur est a prevenir. */
    public boolean takeWarning(String name) {
        if (!toWarn.remove(name.toLowerCase(Locale.ROOT))) {
            return false;
        }
        writer.execute(() -> {
            try {
                database.warned(name);
            } catch (SQLException e) {
                logger.warn("Retrait de skin de {} non marque comme dit : {}", name, Reason.of(e));
            }
        });
        return true;
    }

    public Optional<UUID> findUuid(String name) throws SQLException {
        return database.findUuid(name);
    }

    /** Dernier skin applique a ce joueur. */
    public Optional<SkinData> getSkin(UUID playerUUID) {
        try {
            return database.findSkin(playerUUID).map(SkinDatabase.StoredSkin::skin)
                .filter(skin -> !skin.none() && !isRefused(skin));
        } catch (SQLException e) {
            logger.warn("Lecture du skin de {} impossible : {}", playerUUID, Reason.of(e));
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
                logger.warn("Skin de {} non enregistre : {}", playerName, Reason.of(e));
            }
        });
    }

    /** Derniere reponse de Mojang enregistree pour ce joueur, si elle existe. */
    public Optional<SkinDatabase.AccountEntry> getAccount(UUID playerUUID) {
        try {
            return database.findAccount(playerUUID);
        } catch (SQLException e) {
            logger.warn("Lecture du compte Mojang de {} impossible : {}", playerUUID, Reason.of(e));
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
                logger.warn("Compte Mojang de {} non enregistre : {}", playerUUID, Reason.of(e));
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
