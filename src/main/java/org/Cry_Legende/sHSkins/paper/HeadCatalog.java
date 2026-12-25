package org.Cry_Legende.sHSkins.paper;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.Cry_Legende.sHSkins.config.ConfigException;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.slf4j.Logger;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Catalogue des têtes de décor (tetes.yml) : un nom, une texture. Les menus les affichent avec {@code %shskins_tete_<nom>%},
 * les plugins avec {@link org.Cry_Legende.sHSkins.api.SHSkinsAPI} : changer une ligne du fichier change la tête partout.
 * <p>
 * Tout est en mémoire et rien n'est demandé à un site : la texture est une adresse de Mojang que seul le client télécharge.
 */
public final class HeadCatalog {

    public static final String FILE = "tetes.yml";
    /** Tête rendue pour un nom absent du catalogue. */
    public static final String UNKNOWN = "inconnue";

    private static final String RESOURCE = "paper/tetes.yml";
    private static final String TEXTURES = "textures";
    private static final Pattern NAME = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{40,64}");
    private static final Pattern URL_HASH = Pattern.compile("/texture/([0-9a-f]{40,64})");

    private final Path file;
    private final Logger logger;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final Map<String, ItemStack> items = new ConcurrentHashMap<>();
    private volatile Map<String, SkinData> heads = Map.of();

    HeadCatalog(Path dataFolder, Logger logger) {
        this.file = dataFolder.resolve(FILE);
        this.logger = logger;
    }

    /** Lit tetes.yml (créé depuis le jar s'il manque). Un fichier illisible lève une erreur et le catalogue en cours reste. */
    Runnable prepare() throws ConfigException {
        try {
            if (!Files.exists(file)) {
                try (InputStream in = HeadCatalog.class.getClassLoader().getResourceAsStream(RESOURCE)) {
                    Files.createDirectories(file.toAbsolutePath().getParent());
                    Files.write(file, in == null ? new byte[0] : in.readAllBytes());
                }
            }
            Map<String, SkinData> loaded = parse(Files.readString(file, StandardCharsets.UTF_8),
                (name, problem) -> logger.warn("{} : « {} » {}, cette tête est ignorée.", FILE, name, problem));
            return () -> {
                heads = loaded;
                items.clear();
                reported.clear();
            };
        } catch (IOException | RuntimeException e) {
            throw new ConfigException(FILE, e);
        }
    }

    /** Noms du catalogue, dans l'ordre du fichier. */
    public List<String> names() {
        return List.copyOf(heads.keySet());
    }

    public Optional<SkinData> find(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(heads.get(name.strip().toLowerCase(Locale.ROOT)));
    }

    /** Texture du nom, sinon celle de la tête « inconnue » ; le nom manquant est signalé une fois dans la console. */
    Optional<SkinData> findOrUnknown(String name) {
        Optional<SkinData> found = find(name);
        if (found.isEmpty() && reported.add(String.valueOf(name))) {
            logger.warn("Un menu ou un plugin demande la tête « {} », absente de {}.", name, FILE);
        }
        return found.or(() -> find(UNKNOWN));
    }

    /** Tête prête à poser dans un menu. */
    public ItemStack item(String name) {
        String key = String.valueOf(name).strip().toLowerCase(Locale.ROOT);
        return items.computeIfAbsent(key, k -> build(findOrUnknown(k))).clone();
    }

    private static ItemStack build(Optional<SkinData> texture) {
        ItemStack head = ItemStack.of(Material.PLAYER_HEAD);
        texture.ifPresent(skin -> head.editMeta(SkullMeta.class, meta -> {
            PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(skin.value().getBytes(StandardCharsets.UTF_8)));
            profile.setProperty(new ProfileProperty(TEXTURES, skin.value()));
            meta.setPlayerProfile(profile);
        }));
        return head;
    }

    /** Écrit cette tête dans tetes.yml (ligne ajoutée à la fin, ou remplacée) et la met en service. */
    void put(String name, String hash) throws ConfigException {
        try {
            Files.writeString(file, with(Files.readString(file, StandardCharsets.UTF_8), name, hash), StandardCharsets.UTF_8,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw new ConfigException(FILE, e);
        }
        prepare().run();
    }

    // ---------------------------------------------------------------- lecture et écriture du fichier, sans serveur

    static boolean validName(String name) {
        return NAME.matcher(name).matches();
    }

    /** Empreinte d'une texture écrite telle quelle, en adresse textures.minecraft.net ou en base64 (avec ou sans « basehead- »). */
    static Optional<String> hash(String text) {
        String value = text == null ? "" : text.strip();
        if (value.regionMatches(true, 0, "basehead-", 0, 9)) {
            value = value.substring(9);
        }
        if (HASH.matcher(value).matches()) {
            return Optional.of(value);
        }
        Matcher url = URL_HASH.matcher(value);
        if (url.find()) {
            return Optional.of(url.group(1));
        }
        return new SkinData(value, null).skinHash();
    }

    static SkinData texture(String hash) {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
        return new SkinData(Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)), null);
    }

    static Map<String, SkinData> parse(String yaml, BiConsumer<String, String> problem) {
        Map<String, SkinData> out = new LinkedHashMap<>();
        Object loaded = new Yaml().load(new StringReader(yaml));
        if (loaded == null) {
            return out;
        }
        if (!(loaded instanceof Map<?, ?> lines)) {
            throw new IllegalArgumentException("chaque ligne doit s'écrire « nom: texture »");
        }
        lines.forEach((key, value) -> {
            String name = String.valueOf(key);
            if (!validName(name)) {
                problem.accept(name, "ne peut pas servir de nom (minuscules, chiffres et tirets seulement)");
                return;
            }
            hash(value == null ? null : String.valueOf(value)).ifPresentOrElse(hash -> out.put(name, texture(hash)),
                () -> problem.accept(name, "n'a pas de texture lisible"));
        });
        return Collections.unmodifiableMap(out);
    }

    /** Le texte du fichier où cette tête a cette texture : sa ligne est remplacée, sinon ajoutée à la fin. */
    static String with(String yaml, String name, String hash) {
        String line = name + ": " + hash;
        Matcher present = Pattern.compile("(?m)^" + Pattern.quote(name) + "[ \\t]*:[^\\r\\n]*").matcher(yaml);
        if (present.find()) {
            return yaml.substring(0, present.start()) + line + yaml.substring(present.end());
        }
        return yaml + (yaml.isEmpty() || yaml.endsWith("\n") ? "" : "\n") + line + "\n";
    }
}
