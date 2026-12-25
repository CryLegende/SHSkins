package org.Cry_Legende.sHSkins.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.Cry_Legende.socle.FichierYaml;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Textes de messages.yml, codes couleur &amp;. Une cle absente du fichier prend le texte du jar, une cle vide
 * desactive le message. Un rechargement remplace tous les textes d'un coup.
 */
public final class Messages {

    private static final String RESOURCE = "messages.yml";

    // extractUrls rend le lien du site cliquable dans le chat
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
        .character(LegacyComponentSerializer.AMPERSAND_CHAR)
        .extractUrls()
        .build();

    private final Path file;
    private final String jarResource;
    private final Logger logger;
    private final Map<String, String> defaults;
    private volatile Map<String, String> texts;

    /**
     * Cree messages.yml s'il n'existe pas, y ajoute les messages nouveaux du jar puis le lit. Un fichier illisible est signale et les
     * textes du jar servent.
     *
     * @param jarResource fichier du jar qui sert de modele et de textes par defaut (le proxy et les serveurs Paper
     *                    n'ont pas les memes messages)
     */
    public Messages(Path dataFolder, Logger logger, String jarResource) {
        this.file = dataFolder.resolve(RESOURCE);
        this.jarResource = jarResource;
        this.logger = logger;
        this.defaults = jar(jarResource);
        Map<String, String> loaded = defaults;
        try {
            loaded = merge(read());
        } catch (ConfigException e) {
            logger.error("{}. Les textes du jar servent.", e.getMessage());
        }
        this.texts = loaded;
    }

    /**
     * Lit et valide messages.yml (en y ajoutant les messages nouveaux du jar) sans rien changer d'autre ; renvoie
     * l'etape qui remplace les textes. En cas d'erreur YAML l'exception porte le fichier et l'erreur, et les textes
     * en cours restent en place.
     */
    public Runnable prepareReload() throws ConfigException {
        Map<String, String> loaded = merge(read());
        return () -> this.texts = loaded;
    }

    /** Texte de la cle, ou null s'il est absent ou vide. Chaque paire de {@code pairs} remplace un {nom}. */
    public String text(String key, String... pairs) {
        String text = texts.get(key);
        if (text == null) {
            return null;
        }
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            text = text.replace("{" + pairs[i] + "}", pairs[i + 1]);
        }
        return text;
    }

    /** Composant colore de la cle (liens cliquables), ou null s'il est absent ou vide. */
    public Component component(String key, String... pairs) {
        String text = text(key, pairs);
        return text == null ? null : colored(text);
    }

    /** Texte avec ses codes couleur &amp;. */
    public static Component colored(String text) {
        return LEGACY.deserialize(text);
    }

    private Map<String, Object> read() throws ConfigException {
        try {
            return FichierYaml.lire(RESOURCE, FichierYaml.texte(file, jarResource, logger::info, logger::warn));
        } catch (IOException e) {
            throw new ConfigException(RESOURCE, e);
        }
    }

    private Map<String, String> merge(Map<String, Object> fileValues) {
        Map<String, String> merged = new HashMap<>(defaults);
        merged.putAll(flatten(fileValues));
        merged.values().removeIf(String::isEmpty);
        return merged;
    }

    private static Map<String, String> flatten(Map<String, Object> values) {
        Map<String, String> out = new HashMap<>();
        values.forEach((key, value) -> {
            if (value != null) {
                out.put(key, String.valueOf(value));
            }
        });
        return out;
    }

    private static Map<String, String> jar(String resource) {
        try {
            return flatten(FichierYaml.lire(resource, FichierYaml.duJar(resource)));
        } catch (IOException e) {
            return Map.of();
        }
    }
}
