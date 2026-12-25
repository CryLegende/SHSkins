package org.Cry_Legende.sHSkins.paper;

import com.destroystokyo.paper.profile.ProfileProperty;
import org.Cry_Legende.sHSkins.api.PiecePriority;
import org.Cry_Legende.sHSkins.config.ConfigException;
import org.Cry_Legende.sHSkins.config.Messages;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.Cry_Legende.sHSkins.service.MojangAccount;
import org.Cry_Legende.sHSkins.storage.SkinDatabase;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * SHSkins sur un serveur Paper : garde en memoire le skin de chaque joueur enregistre par le proxy, et le donne aux
 * autres plugins ({@link org.Cry_Legende.sHSkins.api.SHSkinsAPI}) et aux menus (placeholders %shskins_...%).
 */
public final class SHSkinsPaper extends JavaPlugin implements Listener, TabExecutor {

    private static final String TEXTURES = "textures";
    private static final String PERMISSION_RELOAD = "shskins.admin.reload";
    private static final String PERMISSION_INFO = "shskins.admin.info";
    private static final String PERMISSION_PIECES = "shskins.admin.morceaux";
    private static final String PERMISSION_ACCOUNT = "shskins.admin.compte";
    private static final String PERMISSION_HEADS = "shskins.admin.tetes";

    private static volatile SHSkinsPaper instance;

    private volatile PaperSettings settings;
    private Messages messages;
    private SkinDatabase database;
    private SkinRegistry registry;
    private PieceService pieces;
    private HeadCatalog heads;
    private HeadMenu headMenu;
    private BukkitTask refreshTask;
    private SkinPlaceholders placeholders;

    /** Le plugin actif, ou null s'il n'est pas (ou plus) active. */
    public static SHSkinsPaper instance() {
        return instance;
    }

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        File configFile = new File(getDataFolder(), "config.yml");
        try {
            settings = PaperSettings.load(configFile, getSLF4JLogger());
        } catch (ConfigException e) {
            getSLF4JLogger().error("{} : SHSkins reste desactive.", e.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        messages = new Messages(getDataFolder().toPath(), getSLF4JLogger(), "paper/messages.yml");
        heads = new HeadCatalog(getDataFolder().toPath(), getSLF4JLogger());
        try {
            heads.prepare().run();
        } catch (ConfigException e) {
            getSLF4JLogger().error("{} : aucune tête de décor, corrigez le fichier puis /shskins reload.", e.getMessage());
        }
        headMenu = new HeadMenu(heads, messages);

        database = new SkinDatabase(settings.database(), getSLF4JLogger());
        registry = new SkinRegistry(database, getSLF4JLogger());
        pieces = new PieceService(database, settings.pieces(), getDataFolder().toPath(), getSLF4JLogger());
        instance = this;
        // Joueurs deja la (chargement a chaud) : leur skin est connu avant meme la lecture de la base
        Bukkit.getOnlinePlayers().forEach(this::remember);
        scheduleRefresh();

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(headMenu, this);
        new SkinApplier(this, registry).register();
        PluginCommand command = getCommand("shskins");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholders = new SkinPlaceholders(this);
            placeholders.register();
        }
    }

    @Override
    public void onDisable() {
        instance = null;
        if (refreshTask != null) {
            refreshTask.cancel();
        }
        if (placeholders != null) {
            placeholders.unregister();
        }
        if (pieces != null) {
            pieces.close();
        }
        if (database != null) {
            database.close();
        }
    }

    public SkinRegistry registry() {
        return registry;
    }

    public PieceService pieces() {
        return pieces;
    }

    public HeadCatalog heads() {
        return heads;
    }

    public PaperSettings settings() {
        return settings;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        remember(event.getPlayer());
    }

    /** Le profil d'un joueur connecte porte le skin que le proxy vient de lui appliquer. */
    private void remember(Player player) {
        for (ProfileProperty property : player.getPlayerProfile().getProperties()) {
            if (TEXTURES.equals(property.getName())) {
                registry.remember(player.getUniqueId(), player.getName(), new SkinData(property.getValue(), property.getSignature()));
                return;
            }
        }
    }

    private void scheduleRefresh() {
        if (refreshTask != null) {
            refreshTask.cancel();
        }
        long period = settings.refreshSeconds() * 20L;
        refreshTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            registry.refresh();
            pieces.refresh();
        }, 0L, period);
    }

    // ---------------------------------------------------------------- /shskins

    @Override
    public boolean onCommand(CommandSender sender, Command command, String typed, String[] args) {
        // « /shskins:shskins » tapé tel quel : l'usage se lit sans le préfixe
        String label = typed.substring(typed.indexOf(':') + 1);
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload") && sender.hasPermission(PERMISSION_RELOAD)) {
            reload(sender);
        } else if (sub.equals("info") && sender.hasPermission(PERMISSION_INFO)) {
            info(sender, label, args);
        } else if (sub.equals("morceaux") && args.length > 1 && sender.hasPermission(PERMISSION_PIECES)) {
            boolean again = args[1].equalsIgnoreCase("refaire");
            pieces(sender, again && args.length > 2 ? args[2] : args[1], again && args.length > 2);
        } else if (sub.equals("morceaux") && sender.hasPermission(PERMISSION_PIECES)) {
            send(sender, "pieces", "ready", String.valueOf(pieces.ready()), "waiting", String.valueOf(pieces.waiting()),
                "left", String.valueOf(pieces.account().left()), "mineskin", String.valueOf(pieces.mineSkinLeft()));
        } else if (sub.equals("compte") && sender.hasPermission(PERMISSION_ACCOUNT)) {
            account(sender, label, args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT));
        } else if ((sub.equals("tetes") || sub.equals("tete")) && sender.hasPermission(PERMISSION_HEADS)) {
            if (!(sender instanceof Player player)) {
                send(sender, "heads-in-game");
            } else if (sub.equals("tetes")) {
                headMenu.open(player, 0);
            } else {
                head(player, label, args);
            }
        } else {
            List<String> allowed = allowedSubcommands(sender);
            send(sender, allowed.isEmpty() ? "unknown-command" : "usage", "label", label, "commands", String.join("|", allowed));
        }
        return true;
    }

    /**
     * Relit config.yml, messages.yml et tetes.yml ; si un fichier est illisible, la configuration en cours reste active.
     * L'intervalle de relecture et le texte des placeholders s'appliquent tout de suite ; base-de-donnees demande un
     * redemarrage du serveur.
     */
    private void reload(CommandSender sender) {
        PaperSettings loaded;
        Runnable applyMessages;
        Runnable applyHeads;
        try {
            loaded = PaperSettings.load(new File(getDataFolder(), "config.yml"), getSLF4JLogger());
            applyMessages = messages.prepareReload();
            applyHeads = heads.prepare();
        } catch (ConfigException e) {
            getSLF4JLogger().error("Rechargement impossible, la configuration precedente reste active : {}", e.getMessage());
            send(sender, "reload-failed", "file", e.file(), "error", e.detail());
            return;
        }
        boolean databaseChanged = !loaded.database().equals(settings.database());
        // La connexion ouverte garde ses reglages jusqu'au redemarrage
        settings = new PaperSettings(settings.database(), loaded.refreshSeconds(), loaded.unknown(), loaded.pieces());
        pieces.configure(loaded.pieces());
        applyMessages.run();
        applyHeads.run();
        scheduleRefresh();
        send(sender, "reloaded", "count", String.valueOf(registry.size()), "heads", String.valueOf(heads.names().size()));
        if (databaseChanged) {
            send(sender, "reloaded-database");
        }
    }

    /** Morceaux du skin d'un joueur : sont-ils faits ? Sinon (ou si on le demande), les fait. */
    private void pieces(CommandSender sender, String name, boolean again) {
        Optional<SkinRegistry.Entry> entry = registry.find(name);
        if (entry.isEmpty()) {
            send(sender, "info-unknown", "player", name);
            return;
        }
        String player = entry.get().name() != null ? entry.get().name() : name;
        if (!again && pieces.find(entry.get().skin()).isPresent()) {
            send(sender, "pieces-ready", "player", player);
            return;
        }
        if (!pieces.enabled()) {
            send(sender, "pieces-off");
            return;
        }
        send(sender, "pieces-making", "player", player);
        long started = System.currentTimeMillis();
        (again ? pieces.remake(entry.get().skin()) : pieces.make(entry.get().skin(), PiecePriority.URGENT)).whenComplete((made, error) -> {
            if (error == null) {
                answer(sender, "pieces-made", "player", player, "seconds", String.valueOf((System.currentTimeMillis() - started) / 1000));
            } else {
                answer(sender, "pieces-failed", "player", player, "error", String.valueOf(error.getMessage()));
            }
        });
    }

    /** Ajoute la tete tenue en main au catalogue, ou donne sa texture a un nom qui y est deja. */
    private void head(Player player, String label, String[] args) {
        String action = args.length < 3 ? "" : args[1].toLowerCase(Locale.ROOT);
        if (!action.equals("ajouter") && !action.equals("remplacer")) {
            send(player, "heads-usage", "label", label);
            return;
        }
        String name = args[2].toLowerCase(Locale.ROOT);
        boolean known = heads.find(name).isPresent();
        if (!HeadCatalog.validName(name)) {
            send(player, "heads-bad-name", "name", name);
        } else if (known && action.equals("ajouter")) {
            send(player, "heads-exists", "name", name, "label", label);
        } else if (!known && action.equals("remplacer")) {
            send(player, "heads-missing", "name", name, "label", label);
        } else {
            Optional<String> hash = heldTexture(player);
            if (hash.isEmpty()) {
                send(player, "heads-hand");
                return;
            }
            try {
                heads.put(name, hash.get());
                getSLF4JLogger().info("{} a mis la tête « {} » dans {} ({}).", player.getName(), name, HeadCatalog.FILE, hash.get());
                send(player, known ? "heads-replaced" : "heads-added", "name", name, "text", HeadMenu.material(name));
            } catch (ConfigException e) {
                send(player, "reload-failed", "file", e.file(), "error", e.detail());
            }
        }
    }

    private static Optional<String> heldTexture(Player player) {
        if (!(player.getInventory().getItemInMainHand().getItemMeta() instanceof SkullMeta skull) || skull.getPlayerProfile() == null) {
            return Optional.empty();
        }
        return skull.getPlayerProfile().getProperties().stream().filter(property -> TEXTURES.equals(property.getName()))
            .findFirst().flatMap(property -> HeadCatalog.hash(property.getValue()));
    }

    /** Compte Mojang qui depose les morceaux : son etat, le connecter, le retirer. */
    private void account(CommandSender sender, String label, String action) {
        MojangAccount account = pieces.account();
        switch (action) {
            case "connecter" -> account.connect(login -> answer(sender, "account-code", "code", login.code(), "url", login.url(),
                "minutes", String.valueOf(login.minutes()))).whenComplete((name, error) -> {
                    if (error == null) {
                        answer(sender, "account-connected", "account", name);
                        pieces.wake();
                    } else {
                        answer(sender, "account-failed", "error", String.valueOf(error.getMessage()));
                    }
                });
            case "deconnecter" -> {
                try {
                    account.disconnect();
                    send(sender, "account-removed");
                } catch (IOException e) {
                    send(sender, "account-failed", "error", String.valueOf(e.getMessage()));
                }
            }
            default -> {
                if (account.name() == null) {
                    send(sender, "account-none", "label", label);
                } else if (account.pausedMinutes() > 0) {
                    send(sender, "account-paused", "account", account.name(), "minutes", String.valueOf(account.pausedMinutes()));
                } else {
                    send(sender, "account-ready", "account", account.name(), "left", String.valueOf(account.left()));
                }
            }
        }
    }

    /** Reponse venue d'un autre thread. */
    private void answer(CommandSender sender, String key, String... pairs) {
        if (isEnabled()) {
            Bukkit.getScheduler().runTask(this, () -> send(sender, key, pairs));
        }
    }

    private void info(CommandSender sender, String label, String[] args) {
        if (args.length != 2) {
            send(sender, "info-usage", "label", label);
            return;
        }
        String name = args[1];
        Optional<SkinRegistry.Entry> entry = registry.find(name);
        if (entry.isEmpty()) {
            send(sender, "info-unknown", "player", name);
            return;
        }
        String url = entry.get().skin().skinUrl().orElse("?");
        String date = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(new Date(entry.get().appliedAt()));
        send(sender, "info-known", "player", entry.get().name() != null ? entry.get().name() : name, "url", url, "date", date);
    }

    private List<String> allowedSubcommands(CommandSender sender) {
        List<String> out = new ArrayList<>();
        if (sender.hasPermission(PERMISSION_INFO)) {
            out.add("info");
        }
        if (sender.hasPermission(PERMISSION_PIECES)) {
            out.add("morceaux");
        }
        if (sender.hasPermission(PERMISSION_ACCOUNT)) {
            out.add("compte");
        }
        if (sender.hasPermission(PERMISSION_HEADS)) {
            out.add("tete");
            out.add("tetes");
        }
        if (sender.hasPermission(PERMISSION_RELOAD)) {
            out.add("reload");
        }
        return out;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return allowedSubcommands(sender).stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("compte") && sender.hasPermission(PERMISSION_ACCOUNT)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("connecter", "deconnecter").stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args[0].equalsIgnoreCase("tete") && sender.hasPermission(PERMISSION_HEADS)) {
            String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
            List<String> choices = args.length == 2 ? List.of("ajouter", "remplacer")
                : args.length == 3 && args[1].equalsIgnoreCase("remplacer") ? heads.names() : List.of();
            return choices.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        boolean pieces = args[0].equalsIgnoreCase("morceaux") && sender.hasPermission(PERMISSION_PIECES);
        boolean again = pieces && args.length == 3 && args[1].equalsIgnoreCase("refaire");
        if ((args.length == 2 && (pieces || (args[0].equalsIgnoreCase("info") && sender.hasPermission(PERMISSION_INFO)))) || again) {
            String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>(Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList());
            if (pieces && !again && "refaire".startsWith(prefix)) {
                out.add("refaire");
            }
            return out;
        }
        return List.of();
    }

    private void send(CommandSender sender, String key, String... pairs) {
        var component = messages.component(key, pairs);
        if (component != null) {
            sender.sendMessage(component);
        }
    }
}
