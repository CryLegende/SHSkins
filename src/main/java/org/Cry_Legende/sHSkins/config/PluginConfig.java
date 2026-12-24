package org.Cry_Legende.sHSkins.config;

import org.Cry_Legende.sHSkins.storage.SkinDatabase;
import org.Cry_Legende.socle.FichierYaml;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Valeurs de config.yml. Les champs sont lus a chaque connexion par les services qui gardent cet objet : un
 * rechargement les remplace sur place.
 */
public class PluginConfig {

    private final Path dataFolder;
    private final Logger logger;

    private volatile String apiUrl;
    private volatile String capeApiUrl;
    private volatile boolean cacheEnabled;
    private volatile int cacheExpireMinutes;
    private volatile int cacheMaxSize;
    private volatile String mineskinApiKey;
    private volatile boolean debug;
    private volatile int skinCooldownSeconds;
    private volatile int loginWaitSeconds;
    private volatile SkinDatabase.Settings database;

    public PluginConfig(Path dataFolder, Logger logger) {
        this.dataFolder = dataFolder;
        this.logger = logger;
        loadConfig();
    }

    /**
     * Lecture du demarrage : config.yml recoit les options nouvelles du jar ; un fichier illisible est signale puis
     * les valeurs par defaut servent.
     */
    public void loadConfig() {
        try {
            prepareReload().run();
        } catch (ConfigException e) {
            logger.error("{}. Les valeurs par défaut s'appliquent.", e.getMessage());
            apply(Map.of());
        }
    }

    /**
     * Lit et valide config.yml (en y ajoutant les options nouvelles du jar) sans rien changer d'autre ; renvoie
     * l'etape qui applique les valeurs lues. En cas d'erreur YAML l'exception porte le fichier et l'erreur, et la
     * configuration en cours reste en place.
     */
    public Runnable prepareReload() throws ConfigException {
        try {
            Map<String, Object> root = FichierYaml.charger(dataFolder, "config.yml", logger::info, logger::warn);
            return () -> apply(root);
        } catch (IOException e) {
            throw new ConfigException("config.yml", e);
        }
    }

    private void apply(Map<String, Object> root) {
        this.apiUrl = string(root, "api-url", "https://skyhand.fr/api/skin-api/skins/%player%");
        // Vide (ancienne config) : pas de choix de cape, celle du compte Minecraft s'applique
        this.capeApiUrl = string(root, "cape-api-url", "");
        Map<String, Object> cache = section(root, "cache");
        this.cacheEnabled = bool(cache, "enabled", true);
        this.cacheExpireMinutes = integer(cache, "expire-after-write-minutes", 60);
        this.cacheMaxSize = integer(cache, "maximum-size", 1000);
        this.mineskinApiKey = string(section(root, "mineskin"), "api-key", "");
        this.debug = bool(root, "debug", false);
        this.skinCooldownSeconds = integer(root, "skin-cooldown-seconds", 10);
        // Un pseudo choisi sur l'écran de connexion attend deux fois (le sien et celui du launcher), et le proxy coupe une connexion à 30 secondes
        this.loginWaitSeconds = Math.clamp(integer(root, "connexion-attente-secondes", 3), 1, 10);
        Map<String, Object> db = section(root, "base-de-donnees");
        this.database = new SkinDatabase.Settings(
            string(db, "url", "jdbc:mariadb://127.0.0.1:3306/Global"),
            string(db, "utilisateur", "shskins"),
            string(db, "mot-de-passe", ""));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> root, String key) {
        Object v = root.get(key);
        return (v instanceof Map<?, ?> m) ? (Map<String, Object>) m : Map.of();
    }

    private static String string(Map<String, Object> map, String key, String def) {
        Object v = map.get(key);
        return v == null ? def : String.valueOf(v);
    }

    private static boolean bool(Map<String, Object> map, String key, boolean def) {
        Object v = map.get(key);
        return (v instanceof Boolean b) ? b : def;
    }

    private static int integer(Map<String, Object> map, String key, int def) {
        Object v = map.get(key);
        return (v instanceof Number n) ? n.intValue() : def;
    }

    public String getApiUrl() {
        return apiUrl;
    }

    public String getCapeApiUrl() {
        return capeApiUrl;
    }

    public boolean isCacheEnabled() {
        return cacheEnabled;
    }

    public int getCacheExpireMinutes() {
        return cacheExpireMinutes;
    }

    public int getCacheMaxSize() {
        return cacheMaxSize;
    }

    public String getMineskinApiKey() {
        return mineskinApiKey;
    }

    public int getSkinCooldownSeconds() {
        return skinCooldownSeconds;
    }

    public int getLoginWaitSeconds() {
        return loginWaitSeconds;
    }

    public boolean isDebug() {
        return debug;
    }

    public SkinDatabase.Settings getDatabase() {
        return database;
    }
}
