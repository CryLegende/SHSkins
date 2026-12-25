package org.Cry_Legende.sHSkins.config;

import org.Cry_Legende.socle.FichierYaml;

import java.io.IOException;
import java.nio.file.AccessDeniedException;

/** Fichier de configuration illisible : porte le nom du fichier, et la ligne et la raison de l'erreur. */
public final class ConfigException extends IOException {

    private final String file;
    private final String detail;

    public ConfigException(String file, Throwable cause) {
        super(file + " : " + reason(cause), cause);
        this.file = file;
        this.detail = reason(cause);
    }

    public String file() {
        return file;
    }

    public String detail() {
        return detail;
    }

    private static String reason(Throwable cause) {
        if (cause instanceof FichierYaml.Illisible faux) {
            return (faux.ligne() > 0 ? "ligne " + faux.ligne() + " : " : "") + faux.probleme();
        }
        if (cause instanceof AccessDeniedException) {
            return "le serveur n'a pas le droit de le lire ou de l'écrire, le fichier est à un autre utilisateur";
        }
        String message = cause.getMessage() == null ? cause.toString() : cause.getMessage();
        return message.lines().findFirst().orElse("");
    }
}
