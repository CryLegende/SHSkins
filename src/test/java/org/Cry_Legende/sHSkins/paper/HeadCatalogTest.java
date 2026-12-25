package org.Cry_Legende.sHSkins.paper;

import org.Cry_Legende.sHSkins.config.ConfigException;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;

import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadCatalogTest {

    private static final String HASH = "93c61afc9f3049fb93c61afc9f3049fb93c61afc9f3049fb93c61afc9f3049fb";
    private static final String OTHER = "d34e063cafb467a5c8de43ec78619399f369f4a52434da8017a983cdd92516a0";

    @TempDir
    Path dossier;

    /** Une texture se colle comme on la trouve : empreinte, adresse, base64 d'un site (même avec un profil), basehead- d'un menu. */
    @Test
    void chaqueEcritureDonneLaMemeTexture() {
        String url = "http://textures.minecraft.net/texture/" + HASH;
        String longue = Base64.getEncoder().encodeToString(("{\n  \"timestamp\" : 1608912815380,\n  \"profileId\" : \"x\",\n  \"textures\" : {\n"
            + "    \"SKIN\" : {\n      \"url\" : \"" + url + "\"\n    }\n  }\n}").getBytes(StandardCharsets.UTF_8));
        String courte = HeadCatalog.texture(HASH).value();
        for (String ecriture : List.of(HASH, " " + HASH + " ", url, url.replace("http:", "https:"), courte, longue, "basehead-" + courte, "BaseHead-" + longue)) {
            assertEquals(Optional.of(HASH), HeadCatalog.hash(ecriture), ecriture);
        }
        for (String faute : new String[]{null, "", "CHEST", "hdb-7822", "eyJ0", "https://minesk.in/abc"}) {
            assertEquals(Optional.empty(), HeadCatalog.hash(faute), String.valueOf(faute));
        }
        assertEquals(Optional.of(HASH), new SkinData(courte, null).skinHash());
    }

    @Test
    void uneLigneFausseNEmpechePasLesAutres() {
        List<String> refus = new ArrayList<>();
        Map<String, SkinData> tetes = HeadCatalog.parse("# entête\nrenne: " + HASH + "\nMauvais Nom: " + HASH + "\nvide:\nfaux: CHEST\nautre: '" + OTHER + "'\n",
            (nom, probleme) -> refus.add(nom));
        assertEquals(List.of("renne", "autre"), List.copyOf(tetes.keySet()));
        assertEquals(List.of("Mauvais Nom", "vide", "faux"), refus);
        assertTrue(HeadCatalog.parse("# rien\n", (n, p) -> {
        }).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> HeadCatalog.parse("- renne", (n, p) -> {
        }));
    }

    @Test
    void ajouterEtRemplacerGardentLeResteDuFichier() {
        String fichier = "# entête\r\nrenne: " + HASH + " # au village\r\nrenne-dore: " + HASH;
        assertEquals(fichier + "\nlapin: " + OTHER + "\n", HeadCatalog.with(fichier, "lapin", OTHER));
        assertEquals("# entête\r\nrenne: " + OTHER + " # au village\r\nrenne-dore: " + HASH, HeadCatalog.with(fichier, "renne", OTHER));
        assertEquals("lapin: " + OTHER + "\n", HeadCatalog.with("", "lapin", OTHER));
    }

    /** Une ligne écrite autrement par le staff se remplace aussi : entre guillemets, sur deux lignes, deux fois, ou sans texture. */
    @Test
    void remplacerTrouveLaLigneTelleQuElleEstEcrite() {
        String autre = "🎁: x\nlapin: " + HASH + "\n";
        for (String ecriture : List.of("'renne': " + HASH + "\n", "renne:\n  " + HASH + "\n", "renne: >-\n  " + HASH + "\n", "renne:\n",
            "renne: " + HASH + "\nrenne: " + HASH + "\n", "\"renne\": '" + HASH + "' # au village\n")) {
            Map<String, SkinData> tetes = lire(HeadCatalog.with(autre + ecriture + "ours: " + HASH, "renne", OTHER));
            assertEquals(Map.of("lapin", HeadCatalog.texture(HASH), "renne", HeadCatalog.texture(OTHER), "ours", HeadCatalog.texture(HASH)), tetes, ecriture);
        }
    }

    /** « off » est un non pour YAML, « 010 » un huit et « 2026-12-25 » une date : le nom reste celui qui est écrit. */
    @Test
    void unNomResteCeluiQuiEstEcrit() {
        for (String nom : List.of("off", "on", "no", "yes", "010", "2026-12-25", "null", "true")) {
            assertEquals(List.of(nom), List.copyOf(lire(HeadCatalog.with("", nom, HASH)).keySet()));
        }
    }

    /** Le jar ne donne que le premier fichier : une tête retirée par le staff ne revient pas, au démarrage comme au rechargement. */
    @Test
    void uneTeteRetireeNeRevientPas() throws Exception {
        Path fichier = dossier.resolve("tetes.yml");
        HeadCatalog catalogue = new HeadCatalog(dossier, NOPLogger.NOP_LOGGER);
        catalogue.prepare().run();
        assertEquals(List.of(HeadCatalog.UNKNOWN), catalogue.names());
        String staff = "# mes têtes\r\nrenne: " + HASH + "\r\n";
        Files.writeString(fichier, staff);
        catalogue.prepare().run();
        assertEquals(List.of("renne"), catalogue.names());
        catalogue.put("lapin", OTHER);
        assertEquals(List.of("renne", "lapin"), catalogue.names());
        assertEquals(staff + "lapin: " + OTHER + "\n", Files.readString(fichier));
    }

    /** Un fichier faux garde le catalogue en cours, dit la ligne en français, et rien n'y est ajouté. */
    @Test
    void unFichierFauxNeChangeRien() throws Exception {
        Path fichier = dossier.resolve("tetes.yml");
        HeadCatalog catalogue = new HeadCatalog(dossier, NOPLogger.NOP_LOGGER);
        catalogue.prepare().run();
        String faux = "renne: " + HASH + "\nlapin '" + OTHER + "\n";
        Files.writeString(fichier, faux);
        for (ConfigException erreur : List.of(assertThrows(ConfigException.class, catalogue::prepare), assertThrows(ConfigException.class, () -> catalogue.put("ours", HASH)))) {
            assertTrue(erreur.detail().startsWith("ligne ") && erreur.detail().contains("il manque « : »"), erreur.detail());
        }
        assertEquals(List.of(HeadCatalog.UNKNOWN), catalogue.names());
        assertEquals(faux, Files.readString(fichier));
    }

    /** Java ne donne que le chemin du fichier : rien ne dit alors au staff ce qui ne va pas. */
    @Test
    void unFichierDUnAutreUtilisateurLeDit() {
        assertTrue(new ConfigException("tetes.yml", new AccessDeniedException("plugins/SHSkins/tetes.yml")).detail().startsWith("le serveur n'a pas le droit"));
    }

    private static Map<String, SkinData> lire(String yaml) {
        return HeadCatalog.parse(yaml, (nom, probleme) -> {
        });
    }

    @Test
    void lesNomsSEcriventPareilPartout() {
        for (String bon : List.of("renne", "cadeau-rouge", "r2-d2", "7")) {
            assertTrue(HeadCatalog.validName(bon), bon);
        }
        for (String mauvais : List.of("", "Renne", "cadeau rouge", "cadeau_rouge", "-renne", "renne-", "bébé", "a--b")) {
            assertFalse(HeadCatalog.validName(mauvais), mauvais);
        }
    }

    /** Le fichier livré se lit sans faute et contient la tête des noms manquants. */
    @Test
    void leFichierLivreEstBon() throws Exception {
        try (var in = HeadCatalog.class.getClassLoader().getResourceAsStream("paper/tetes.yml")) {
            Map<String, SkinData> tetes = HeadCatalog.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), (nom, probleme) -> {
                throw new AssertionError(nom + " " + probleme);
            });
            assertTrue(tetes.containsKey(HeadCatalog.UNKNOWN));
        }
    }
}
