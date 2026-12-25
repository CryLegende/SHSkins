package org.Cry_Legende.sHSkins.paper;

import org.Cry_Legende.sHSkins.model.SkinData;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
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
        assertEquals("# entête\r\nrenne: " + OTHER + "\r\nrenne-dore: " + HASH, HeadCatalog.with(fichier, "renne", OTHER));
        assertEquals("lapin: " + OTHER + "\n", HeadCatalog.with("", "lapin", OTHER));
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
