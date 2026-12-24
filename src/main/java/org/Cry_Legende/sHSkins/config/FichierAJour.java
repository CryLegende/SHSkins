package org.Cry_Legende.sHSkins.config;

import org.Cry_Legende.socle.FusionYaml;
import org.slf4j.Logger;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Fichier YAML du dossier du plugin tenu a jour avec son modele du jar, sur le proxy comme sur les serveurs Paper
 * (le jar porte les deux jeux de fichiers, d'ou un modele qui n'a pas toujours le nom du fichier).
 * <p>
 * Le fichier est cree depuis le jar s'il manque. Chaque option presente dans le modele mais absente du fichier y est
 * ajoutee telle qu'elle est ecrite dans le jar, avec ses commentaires, a cote des options voisines ; rien d'autre
 * n'est touche ({@link FusionYaml}). Une nouvelle version du plugin apporte donc ses nouvelles options toute seule.
 */
public final class FichierAJour {

    private FichierAJour() {
    }

    /**
     * Texte de {@code fichier}, complete des options nouvelles de {@code modele} (ressource du jar). Un fichier qui
     * n'est pas du YAML valide est rendu tel quel : l'appelant le lit et signale l'erreur.
     */
    public static String lire(Path fichier, String modele, Logger logger) throws IOException {
        String jar = jar(modele);
        if (!Files.exists(fichier) && jar != null) {
            Files.createDirectories(fichier.toAbsolutePath().getParent());
            Files.writeString(fichier, jar, StandardCharsets.UTF_8);
        }
        String texte = Files.readString(fichier, StandardCharsets.UTF_8);
        if (!texte.isEmpty() && texte.charAt(0) == '﻿') {
            texte = texte.substring(1);
        }
        if (jar == null || !lisible(texte)) {
            return texte;
        }

        String nom = fichier.getFileName().toString();
        FusionYaml.Resultat fusion = FusionYaml.completer(texte, jar, List.of());
        if (fusion.erreur != null) {
            logger.warn("{} : options nouvelles non ajoutees ({}), leurs valeurs par defaut s'appliquent.", nom, fusion.erreur);
            return texte;
        }
        if (fusion.ajouts.isEmpty()) {
            return texte;
        }
        try {
            Files.writeString(fichier, fusion.texte, StandardCharsets.UTF_8,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            logger.info("{} : {} option(s) ajoutee(s) : {}", nom, fusion.ajouts.size(), String.join(", ", fusion.ajouts));
        } catch (IOException e) {
            logger.warn("{} : ecriture impossible ({}), les valeurs du jar s'appliquent aux options nouvelles.", nom, e.getMessage());
        }
        return fusion.texte;
    }

    private static boolean lisible(String texte) {
        try {
            new Yaml().load(new StringReader(texte));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String jar(String ressource) throws IOException {
        try (InputStream in = FichierAJour.class.getClassLoader().getResourceAsStream(ressource)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
