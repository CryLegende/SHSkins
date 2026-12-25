<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHSkins

*Skins des joueurs appliqués à la connexion sur le proxy, puis fournis aux serveurs et aux autres plugins (API, placeholders, têtes des joueurs hors ligne).*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Velocity-3.5.1-f2a900?style=for-the-badge" alt="Velocity 3.5.1"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale%20%C2%B7%20Proxy-3aa655?style=for-the-badge" alt="SkyHand Opale · Proxy">

</div>

---

## Présentation

Skins des joueurs appliqués à la connexion sur le proxy, puis fournis aux serveurs et aux autres plugins (API, placeholders, têtes des joueurs hors ligne). Catalogue des têtes de décor des menus.

SHSkins gère les skins de tout le réseau. Un seul jar, qui se pose sur le proxy et sur les serveurs Paper :

- **proxy (Velocity)** : choisit le skin de chaque joueur à sa connexion, le lui applique et l'enregistre dans MariaDB ;
- **serveurs (Paper)** : gardent en mémoire le skin de tous les joueurs et le donnent aux autres plugins (API) et aux menus (placeholders), y compris pour les joueurs hors ligne.

Utilisé sur : **Opale · Proxy**.

## Skins et capes (proxy)

À chaque connexion :

1. le skin envoyé sur le site (skin-api), généré par MineSkin avec la cape choisie sur le profil ;
2. sinon le skin du compte Minecraft du même pseudo, avec sa cape, régénéré seulement si le joueur a choisi une autre cape (ou aucune) ;
3. si le site ou Mojang ne répond pas : le dernier skin enregistré du joueur.

Le skin appliqué (ou celui déjà porté par une connexion premium) est enregistré dans `shskins_skins` avec le pseudo. La dernière réponse de Mojang pour le pseudo est gardée dans `shskins_accounts` : un joueur déjà venu se connecte sans attendre Mojang, la réponse est relue en arrière-plan.

Personne n'attend son skin : s'il n'est pas prêt en `connexion-attente-millisecondes` (300, de 100 à 3000), le joueur entre avec le dernier enregistré, et le nouveau s'applique en jeu dès qu'il arrive. Un menu ouvert, une monture ou des ailes déployées le font patienter : il est reproposé chaque seconde pendant 20 secondes, puis toutes les 10 secondes pendant 5 minutes. Sur un serveur sans SHSkins (login, lobby), il est porté à partir du serveur suivant.

La cape se choisit sur le profil du site (carte « Ma cape », plugin skyhandsite) : celle du compte Minecraft (défaut), aucune, ou une cape officielle. MineSkin ne pose une cape que si la clé y a droit (offre Basic ou plus) : SHSkins relit toutes les heures les capes autorisées (`/v2/me/capes`), et sans offre payante les skins du site restent sans cape.

## Skins des joueurs hors ligne (serveurs)

Au démarrage, SHSkins lit toute la table `shskins_skins`, puis toutes les `rafraichissement-secondes` les lignes écrites depuis. Un joueur qui rejoint le serveur est pris tel quel depuis son profil. Les recherches se font en mémoire : elles répondent tout de suite, depuis n'importe quel thread.

Les têtes faites par SHSkins portent les textures du skin : le client les affiche directement, sans rien demander à Mojang (qui ne connaît pas les UUID offline du réseau).

### API (plugins SkyHand)

`org.Cry_Legende.sHSkins.api.SHSkinsAPI` :

| Méthode | Rôle |
|---|---|
| `createHead(OfflinePlayer)`, `createHead(UUID, String)`, `createHead(String)` | tête du joueur avec son skin |
| `applyHead(SkullMeta, UUID, String)` | pose le skin sur une tête existante (nom et lore gardés) |
| `createProfile(UUID, String)` | profil avec les textures (PNJ, bloc de tête) |
| `getSkin(UUID)`, `getSkin(String)`, `getSkin(OfflinePlayer)` | textures (`SkinData` : valeur, signature, `skinUrl()`) |
| `getPieces(SkinData)`, `makePieces(SkinData, PiecePriority)` | morceaux d'un skin, pour une statue articulée (voir plus bas) |
| `isReady()` | SHSkins actif et skins lus depuis la base |
| `getDecorHead(String)`, `createDecorHead(String)` | tête de décor du catalogue, par son nom (voir plus bas) |

Le plugin qui s'en sert déclare `softdepend: [SHSkins]` (ou `depend`) et, en `softdepend`, vérifie `Bukkit.getPluginManager().isPluginEnabled("SHSkins")` avant d'appeler l'API. Dépendance Maven : le jar installé dans le dépôt local (`mvn install`), en `provided`.

### Têtes de décor (menus)

`tetes.yml` donne un nom à chaque tête des menus et des plugins : `cadeau-rouge: 22b7b9e0...`. Un menu DeluxeMenus écrit ce nom, au lieu d'un numéro d'une base extérieure ou d'un long texte en base64 :

```yaml
material: basehead-%shskins_tete_cadeau-rouge%
```

Changer la ligne du fichier change la tête partout. Tout est en mémoire et le serveur ne demande rien à un site : la texture est une adresse de Mojang, que seul le jeu du joueur télécharge. Un nom absent du fichier affiche la tête `inconnue`, et la console dit lequel.

En jeu, `/shskinsadmin tetes` montre tout le catalogue (clic : copier le texte du menu, clic droit : recevoir la tête), et `/shskinsadmin tete ajouter <nom>` y met la tête tenue en main.

### Morceaux de skins (statues articulées)

Le client n'affiche d'une tête que la zone « tête » d'un skin : pour montrer un buste, un bras ou une jambe qui bouge, chaque morceau doit être la tête d'un skin à lui. SHSkins découpe le skin **d'origine** au pixel près (`SkinPart`, dix morceaux), dépose chaque morceau une seule fois et garde son empreinte dans `shskins_pieces`, pour tous les serveurs. Deux morceaux identiques ne font qu'un dépôt.

Un skin n'est découpé que si un plugin le demande (`makePieces`), dans l'ordre de `PiecePriority` : `URGENT` (une statue va se montrer), `NORMAL`, `LATER` (pourrait servir, seulement si le compte est libre). Le nombre de joueurs connectés n'y change rien.

Deux sources déposent **en même temps**, et l'une continue si l'autre s'arrête :

- un **compte Mojang** (`/shskinsadmin compte connecter`, un lien à ouvrir) : 16 dépôts par minute, avec une pause de plus en plus longue après un refus, car Mojang suspend 24 h un compte qui insiste. Son skin change à chaque dépôt : un compte qui ne sert à rien d'autre. Son jeton est dans `compte-mojang.json`, lisible par le serveur seul, jamais dans un dépôt ;
- **MineSkin** : 100 dépôts par heure pour l'adresse du serveur, skins du site compris ; `morceaux.mineskin.reserve` leur en garde toujours, et ce qui ne presse pas en laisse davantage.

### Placeholders (menus et plugins tiers)

| Placeholder | Rendu |
|---|---|
| `%shskins_texture_<pseudo>%` | textures du skin en base64, le format de `basehead-` dans DeluxeMenus |
| `%shskins_url_<pseudo>%` | adresse de l'image du skin |
| `%shskins_texture%`, `%shskins_url%` | la même chose pour le joueur qui regarde |
| `%shskins_tete_<nom>%` | textures d'une tête de décor de `tetes.yml`, en base64 |

Le pseudo peut venir d'un autre placeholder entre accolades. Exemple DeluxeMenus (classements SHTops) :

```yaml
material: 'basehead-%shskins_texture_{shtops_lb_vault_eco_balance_fixed_1_alltime_name}%'
```

Skin inconnu : `placeholders.inconnu` (vide par défaut, la tête garde le skin par défaut).

## Base de données

La table `shskins_refused` (skins refusés par le staff) est à créer avec `schema.sql`, avec les droits SELECT, INSERT et UPDATE pour l'utilisateur `shskins`. Sans elle, les skins marchent mais `/shskins remove` répond que la base ne répond pas.

Tables dans la base de `base-de-donnees.url` : [`schema.sql`](schema.sql). L'utilisateur MariaDB `shskins` n'a que `SELECT, INSERT, UPDATE` sur `shskins_skins` et `shskins_accounts`. Les serveurs ne font que lire.

## Dépendances

- Optionnelles : `PlaceholderAPI` (serveurs Paper)

## Commandes

### Proxy

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/skin` | `/skins` | Relit le choix fait sur le site et l'applique tout de suite (le serveur du joueur doit avoir SHSkins, sinon au changement de serveur) ; si rien n'a changé, donne le lien. Attente entre deux : `skin-cooldown-seconds`. | aucune |
| `/shskins remove <joueur>` | — | Refuse le skin du joueur : il retrouve celui de son compte Minecraft, la même image renvoyée sur le site reste refusée, il est prévenu en une phrase. | `shskins.admin.skin` |
| `/shskins allow <joueur>` | — | Lève ce refus et remet le skin du site. | `shskins.admin.skin` |
| `/shskins reload` | — | Recharge `config.yml` et `messages.yml` ; si un fichier est illisible, la configuration précédente reste active. Vide le cache mémoire et relit les capes MineSkin. | `shskins.admin.reload` |

### Serveurs Paper

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/shskins info <pseudo>` | `/shskinsadmin` | Skin connu pour ce joueur : adresse de l'image et date où le proxy l'a appliqué. | `shskins.admin.info` |
| `/shskins morceaux [pseudo]` | `/shskinsadmin` | Morceaux de skins faits, en cours, dépôts permis ; avec un pseudo, les siens (les fait au besoin). | `shskins.admin.morceaux` |
| `/shskins morceaux refaire <pseudo>` | `/shskinsadmin` | Refait tous les morceaux d'un joueur. | `shskins.admin.morceaux` |
| `/shskins compte [connecter\|deconnecter]` | `/shskinsadmin` | Compte Mojang qui dépose les morceaux : état, connexion, retrait. | `shskins.admin.compte` |
| `/shskins tetes` | `/shskinsadmin` | Toutes les têtes de décor en images (en jeu). | `shskins.admin.tetes` |
| `/shskins tete <ajouter\|remplacer> <nom>` | `/shskinsadmin` | Met au catalogue la tête tenue en main (en jeu). | `shskins.admin.tetes` |
| `/shskins reload` | `/shskinsadmin` | Recharge `config.yml`, `messages.yml` et `tetes.yml` ; `base-de-donnees` demande un redémarrage du serveur. | `shskins.admin.reload` |

En jeu, `/shskins` est celle du proxy : celle des serveurs se lance avec `/shskinsadmin`, ou depuis leur console.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shskins.admin` | Toute l'administration sur les serveurs (parent des permissions des serveurs ci-dessous). | `op` |
| `shskins.admin.skin` | `/shskins remove` et `allow` (proxy). | — |
| `shskins.admin.info` | `/shskins info` (serveurs). | `op` |
| `shskins.admin.reload` | `/shskins reload` (proxy et serveurs). | `op` |
| `shskins.admin.compte` | `/shskins compte` (serveurs) : connecter ou retirer le compte Mojang qui dépose les morceaux. | `op` |
| `shskins.admin.morceaux` | `/shskins morceaux` (serveurs) : voir, faire et refaire les morceaux de skins. | `op` |
| `shskins.admin.tetes` | `/shskins tetes` et `tete` (serveurs) : voir et compléter le catalogue des têtes de décor. | `op` |

Sous Velocity, il n'y a pas de permission parente ni de valeur par défaut : seules la console et les joueurs à qui le gestionnaire de permissions du proxy accorde `shskins.admin.reload` ou `shskins.admin.skin` ont droit à `/shskins`.

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/shskins/            (proxy)
├── <a href="src/main/resources/config.yml">config.yml</a>
└── <a href="src/main/resources/messages.yml">messages.yml</a>
plugins/SHSkins/            (serveurs Paper)
├── <a href="src/main/resources/paper/config.yml">config.yml</a>
├── <a href="src/main/resources/paper/messages.yml">messages.yml</a>
└── <a href="src/main/resources/paper/tetes.yml">tetes.yml</a>       têtes de décor, jamais complété par le plugin : une tête retirée ne revient pas
</pre>

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`. `mvn install` le met aussi dans le dépôt Maven local pour les plugins qui utilisent l'API.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
